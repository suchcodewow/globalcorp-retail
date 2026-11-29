require "securerandom"

module Retail
  # PostgreSQL storage through ActiveRecord's connection pool, with parameterized SQL.
  # The schema (and the products reference data) is owned by the Liquibase changelog in
  # db/changelog, applied by Harness Database DevOps. This class never creates or alters tables.
  class PostgresRepository
    UUID = /\A\h{8}-\h{4}-\h{4}-\h{4}-\h{12}\z/

    def catalog
      rows("SELECT sku, name, category, icon, price FROM products WHERE active ORDER BY sku").map do |r|
        Product.new(sku: r["sku"], name: r["name"], category: r["category"], icon: r["icon"], price: BigDecimal(r["price"].to_s))
      end
    end

    def ensure_customer(username, generator)
      # No in-process "known users" cache on purpose: a demo database reset must regenerate
      # customers immediately, without restarting pods.
      ActiveRecord::Base.transaction do
        # ON CONFLICT DO NOTHING waits on a concurrent insert of the same key until that
        # transaction commits, then inserts nothing, so only one request generates the customer.
        created = rows("INSERT INTO customers (username) VALUES (?) ON CONFLICT DO NOTHING RETURNING username", username)
        generator.generate(username).orders.each { |o| insert_order(username, o) } if created.any?
      end
    end

    def orders(username)
      load_orders("WHERE o.username = ?", username)
    end

    def order(username, order_id)
      return nil unless UUID.match?(order_id.to_s) # a malformed id would be a SQL error, not "not found"

      load_orders("WHERE o.username = ? AND o.id = ?", username, order_id).first
    end

    def place_order(username, items, placed_date)
      attempts = 0
      begin
        ActiveRecord::Base.transaction do
          order = Order.new(id: SecureRandom.uuid, order_number: Generator.order_number(Random.new, Set.new),
                            placed_date: placed_date, status: "PROCESSING", items: items.freeze,
                            total: Generator.total(items))
          insert_order(username, order)
          order
        end
      rescue ActiveRecord::RecordNotUnique
        attempts += 1
        retry if attempts < 5 # the rare order-number collision
        raise
      end
    end

    def ready?
      ActiveRecord::Base.connection_pool.with_connection do |conn|
        conn.select_value("SELECT 1 FROM customers LIMIT 1") # fails until the changelog is applied
      end
      true
    rescue StandardError
      false
    end

    private

    def insert_order(username, order)
      execute("INSERT INTO orders (id, username, order_number, placed_date, status, total) VALUES (?, ?, ?, ?, ?, ?)",
              order.id, username, order.order_number, order.placed_date, order.status, order.total)
      order.items.each_with_index do |item, line_no|
        execute("INSERT INTO order_items (order_id, line_no, sku, name, quantity, unit_price) VALUES (?, ?, ?, ?, ?, ?)",
                order.id, line_no, item.sku, item.name, item.quantity, item.unit_price)
      end
    end

    def load_orders(where, *binds)
      sql = <<~SQL
        SELECT o.id::text AS id, o.order_number, o.placed_date, o.status, o.total,
               i.sku, i.name, i.quantity, i.unit_price
        FROM orders o JOIN order_items i ON i.order_id = o.id
        #{where}
        ORDER BY o.placed_date DESC, o.seq DESC, i.line_no
      SQL
      rows(sql, *binds).chunk_while { |a, b| a["id"] == b["id"] }.map do |group|
        first = group.first
        items = group.map do |r|
          OrderItem.new(sku: r["sku"], name: r["name"], quantity: r["quantity"].to_i, unit_price: BigDecimal(r["unit_price"].to_s))
        end
        Order.new(id: first["id"], order_number: first["order_number"], placed_date: to_date(first["placed_date"]),
                  status: first["status"], items: items.freeze, total: BigDecimal(first["total"].to_s))
      end
    end

    def to_date(value) = value.is_a?(Date) ? value : Date.iso8601(value.to_s)

    def rows(sql, *binds)
      ActiveRecord::Base.connection_pool.with_connection do |conn|
        conn.select_all(ActiveRecord::Base.sanitize_sql_array([sql, *binds])).to_a
      end
    end

    def execute(sql, *binds)
      ActiveRecord::Base.connection_pool.with_connection do |conn|
        conn.exec_update(ActiveRecord::Base.sanitize_sql_array([sql, *binds]))
      end
    end
  end
end
