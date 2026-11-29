require "securerandom"

module Retail
  # Generates a believable order history from a username. Deterministic: the same username and
  # "today" always produce the same orders (Random with an integer seed is stable across Rubies).
  class Generator
    def initialize(clock: -> { Date.current }, catalog: Catalog::PRODUCTS)
      @clock = clock
      @catalog = catalog
    end

    def today = @clock.call

    def generate(username)
      rnd = Random.new(Seeds.for_user(username))
      today = self.today
      used_numbers = Set.new
      orders = Array.new(3 + rnd.rand(8)) do
        items = []
        (1 + rnd.rand(3)).times do
          product = @catalog[rnd.rand(@catalog.size)]
          next if items.any? { |i| i.sku == product.sku }

          items << OrderItem.new(sku: product.sku, name: product.name, quantity: 1 + rnd.rand(2), unit_price: product.price)
        end
        age = rnd.rand(365)
        status = if age < 3 then "PROCESSING"
                 elsif age < 8 then "SHIPPED"
                 elsif rnd.rand(12).zero? then "RETURNED"
                 else "DELIVERED"
                 end
        Order.new(id: Generator.uuid(rnd), order_number: Generator.order_number(rnd, used_numbers),
                  placed_date: today - age, status: status, items: items.freeze, total: Generator.total(items))
      end
      GeneratedCustomer.new(orders: orders.sort_by(&:placed_date).freeze)
    end

    def self.total(items) = items.sum(BigDecimal("0"), &:line_total)

    def self.order_number(rnd, used)
      loop do
        number = "GC#{10_000_000 + rnd.rand(89_999_999)}"
        return number if used.add?(number)
      end
    end

    # A UUID-formatted id from the seeded RNG, so ids are stable per username.
    def self.uuid(rnd)
      hex = rnd.bytes(16).unpack1("H*")
      "#{hex[0, 8]}-#{hex[8, 4]}-#{hex[12, 4]}-#{hex[16, 4]}-#{hex[20, 12]}"
    end
  end
end
