module Retail
  # Business rules. Storage-agnostic: identical in memory and PostgreSQL modes.
  class Service
    USERNAME = /\A[a-z0-9._@-]{1,64}\z/
    MAX_LINES = 20
    MAX_QUANTITY = 99

    # Lower-cases and validates a username from the URL; nil if invalid.
    def self.normalize_username(raw)
      value = raw.to_s.strip.downcase
      USERNAME.match?(value) ? value : nil
    end

    def initialize(repository:, generator:)
      @repository = repository
      @generator = generator
    end

    def catalog = @repository.catalog

    def catalog_ready? = @repository.ready?

    def orders(username)
      @repository.ensure_customer(username, @generator)
      @repository.orders(username)
    end

    def order(username, order_id)
      @repository.ensure_customer(username, @generator)
      @repository.order(username, order_id)
    end

    # request: { "items" => [{ "sku" => ..., "quantity" => ... }] } with string keys, from JSON.
    def place_order(username, request)
      lines = request.is_a?(Hash) ? request["items"] : nil
      return OrderResult.fail("Your cart is empty.") unless lines.is_a?(Array) && lines.any?
      return OrderResult.fail("Orders are limited to #{MAX_LINES} different items.") if lines.size > MAX_LINES

      by_sku = catalog.to_h { |p| [p.sku, p] }
      quantities = Hash.new(0)
      lines.each do |line|
        product = line.is_a?(Hash) ? by_sku[line["sku"]] : nil
        quantity = line.is_a?(Hash) ? line["quantity"] : nil
        return OrderResult.fail("One or more items are unavailable.") if product.nil? || !valid_quantity?(quantity)

        quantities[product] += quantity
      end
      if quantities.values.any? { |q| q > MAX_QUANTITY }
        return OrderResult.fail("One or more items are unavailable.")
      end

      items = quantities.map do |product, quantity|
        OrderItem.new(sku: product.sku, name: product.name, quantity: quantity, unit_price: product.price)
      end
      @repository.ensure_customer(username, @generator)
      order = @repository.place_order(username, items, @generator.today)
      OrderResult.new(success: true, message: "Order #{order.order_number} placed.", order: order)
    end

    private

    def valid_quantity?(quantity) = quantity.is_a?(Integer) && quantity.between?(1, MAX_QUANTITY)
  end
end
