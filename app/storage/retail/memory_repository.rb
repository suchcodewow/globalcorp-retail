require "securerandom"

module Retail
  # Process-local storage. Lost on restart, but regenerated identically from the username.
  class MemoryRepository
    Book = Struct.new(:lock, :orders)

    def initialize
      @books = {}
      @create_lock = Mutex.new
    end

    def catalog = Catalog::PRODUCTS

    def ensure_customer(username, generator)
      return if @books.key?(username)

      @create_lock.synchronize do # one generation per user, even under concurrent first requests
        @books[username] ||= Book.new(Mutex.new, generator.generate(username).orders.dup)
      end
    end

    # Newest first: latest placed date, then most recently recorded.
    def orders(username)
      book = book(username)
      book.lock.synchronize do
        book.orders.reverse.each_with_index.sort_by { |o, i| [-o.placed_date.jd, i] }.map(&:first)
      end
    end

    def order(username, order_id)
      book = book(username)
      book.lock.synchronize { book.orders.find { |o| o.id == order_id } }
    end

    def place_order(username, items, placed_date)
      book = book(username)
      book.lock.synchronize do
        used = book.orders.to_set(&:order_number)
        order = Order.new(id: SecureRandom.uuid, order_number: Generator.order_number(Random.new, used),
                          placed_date: placed_date, status: "PROCESSING", items: items.freeze,
                          total: Generator.total(items))
        book.orders << order
        order
      end
    end

    def ready? = true

    private

    def book(username)
      @books.fetch(username) { raise KeyError, "Customer #{username.inspect} has not been ensured" }
    end
  end
end
