require_relative "integration_helper"

RSpec.describe Retail::PostgresRepository do
  subject(:repo) { described_class.new }

  let(:generator) { test_generator }
  let(:items) { [Retail::OrderItem.new(sku: "GC-1002", name: "4K Streaming Stick", quantity: 2, unit_price: BigDecimal("49.99"))] }

  def new_user = "it-#{SecureRandom.hex(6)}"

  it "serves exactly the catalog the Liquibase seed inserted, matching the Ruby catalog" do
    expect(repo.catalog).to eq(Retail::Catalog::PRODUCTS)
  end

  it "stores exactly what the generator produces" do
    user = new_user
    repo.ensure_customer(user, generator)
    expect(repo.orders(user).sort_by(&:id)).to eq(generator.generate(user).orders.sort_by(&:id))
  end

  it "orders history the same way as the in-memory store" do
    user = new_user
    memory = Retail::MemoryRepository.new
    [memory, repo].each do |store|
      store.ensure_customer(user, generator)
      3.times { store.place_order(user, items, TEST_TODAY) }
    end
    strip = ->(orders) { orders.map { |o| [o.placed_date, o.total, o.items.map(&:sku)] } }
    expect(strip[repo.orders(user)]).to eq(strip[memory.orders(user)])
  end

  it "creates a customer once under concurrent first requests" do
    user = new_user
    Array.new(8) { Thread.new { repo.ensure_customer(user, generator) } }.each(&:join)
    expect(repo.orders(user).size).to eq(generator.generate(user).orders.size)
  end

  it "persists placed orders with items, newest first" do
    user = new_user
    repo.ensure_customer(user, generator)
    placed = repo.place_order(user, items, TEST_TODAY)
    expect(repo.orders(user).first).to eq(placed)
    expect(repo.order(user, placed.id)).to eq(placed)
  end

  it "records concurrent orders with unique numbers" do
    user = new_user
    repo.ensure_customer(user, generator)
    before = repo.orders(user).size
    Array.new(20) { Thread.new { repo.place_order(user, items, TEST_TODAY) } }.each(&:join)
    numbers = repo.orders(user).map(&:order_number)
    expect(numbers.size).to eq(before + 20)
    expect(numbers.uniq.size).to eq(numbers.size)
  end

  ["missing", "", "'; DROP TABLE orders; --", SecureRandom.uuid].each do |bad_id|
    it "returns nil for the order id #{bad_id.inspect[0, 30]}" do
      user = new_user
      repo.ensure_customer(user, generator)
      expect(repo.order(user, bad_id)).to be_nil
    end
  end

  it "never returns another customer's order" do
    owner, intruder = new_user, new_user
    [owner, intruder].each { |u| repo.ensure_customer(u, generator) }
    expect(repo.order(intruder, repo.orders(owner).first.id)).to be_nil
  end

  it "keeps historic prices when the catalog price changes" do
    user = new_user
    repo.ensure_customer(user, generator)
    placed = repo.place_order(user, items, TEST_TODAY)
    ActiveRecord::Base.connection_pool.with_connection do |c|
      c.execute("UPDATE products SET price = 59.99 WHERE sku = 'GC-1002'")
    end
    expect(repo.order(user, placed.id).items.first.unit_price).to eq(BigDecimal("49.99"))
  ensure
    ActiveRecord::Base.connection_pool.with_connection do |c|
      c.execute("UPDATE products SET price = 49.99 WHERE sku = 'GC-1002'")
    end
  end

  it "is ready when the schema is applied" do
    expect(repo).to be_ready
  end
end

RSpec.describe "Retail schema" do
  it "keeps order history readable after a product is removed from the catalog" do
    repo = Retail::PostgresRepository.new
    user = "it-#{SecureRandom.hex(6)}"
    repo.ensure_customer(user, test_generator)
    item = Retail::OrderItem.new(sku: "GC-4001", name: "Hardcover Notebook 3-Pack", quantity: 1, unit_price: BigDecimal("18.75"))
    placed = repo.place_order(user, [item], TEST_TODAY)
    ActiveRecord::Base.connection_pool.with_connection do |c|
      c.transaction do
        c.execute("DELETE FROM products WHERE sku = 'GC-4001'") # must not be blocked by order history
        expect(repo.order(user, placed.id).items.first.name).to eq("Hardcover Notebook 3-Pack")
        raise ActiveRecord::Rollback # restore the catalog for other specs
      end
    end
  end
end
