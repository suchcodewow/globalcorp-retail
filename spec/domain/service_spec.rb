require "rails_helper"

RSpec.describe Retail::Service do
  subject(:service) { described_class.new(repository: Retail::MemoryRepository.new, generator: test_generator) }

  def place(items) = service.place_order("jdoe", { "items" => items })

  it "places an order, totals it from catalog prices and lists it first" do
    result = place([{ "sku" => "GC-1002", "quantity" => 2 }, { "sku" => "GC-4001", "quantity" => 1 }])

    expect(result.success).to be(true)
    expect(result.message).to eq("Order #{result.order.order_number} placed.")
    expect(result.order.status).to eq("PROCESSING")
    expect(result.order.placed_date).to eq(TEST_TODAY)
    expect(result.order.total).to eq(BigDecimal("118.73"))
    expect(service.orders("jdoe").first).to eq(result.order)
  end

  it "merges repeated lines for the same sku" do
    order = place([{ "sku" => "GC-1002", "quantity" => 1 }, { "sku" => "GC-1002", "quantity" => 2 }]).order
    expect(order.items.map { |i| [i.sku, i.quantity] }).to eq([["GC-1002", 3]])
  end

  it "keeps order numbers unique for a customer" do
    25.times { place([{ "sku" => "GC-1002", "quantity" => 1 }]) }
    numbers = service.orders("jdoe").map(&:order_number)
    expect(numbers.uniq.size).to eq(numbers.size)
  end

  [
    [nil, "Your cart is empty."],
    [{}, "Your cart is empty."],
    [{ "items" => [] }, "Your cart is empty."],
    [{ "items" => "GC-1002" }, "Your cart is empty."],
    [[1, 2], "Your cart is empty."],
    [{ "items" => [{ "sku" => "NOPE", "quantity" => 1 }] }, "One or more items are unavailable."],
    [{ "items" => [{ "sku" => "GC-1002", "quantity" => 0 }] }, "One or more items are unavailable."],
    [{ "items" => [{ "sku" => "GC-1002", "quantity" => 100 }] }, "One or more items are unavailable."],
    [{ "items" => [{ "sku" => "GC-1002", "quantity" => "2" }] }, "One or more items are unavailable."],
    [{ "items" => [{ "sku" => "GC-1002", "quantity" => 1.5 }] }, "One or more items are unavailable."],
    [{ "items" => [{ "sku" => "GC-1002", "quantity" => 60 }, { "sku" => "GC-1002", "quantity" => 60 }] },
     "One or more items are unavailable."],
    [{ "items" => ["GC-1002"] }, "One or more items are unavailable."],
    [{ "items" => Array.new(21) { { "sku" => "GC-1002", "quantity" => 1 } } }, "Orders are limited to 20 different items."],
  ].each do |request, message|
    it "rejects #{request.inspect[0, 60]} with #{message.inspect}" do
      result = service.place_order("jdoe", request)
      expect([result.success, result.message, result.order]).to eq([false, message, nil])
    end
  end

  it "finds an order by id and returns nil for unknown ids" do
    order = service.orders("jdoe").first
    expect(service.order("jdoe", order.id)).to eq(order)
    expect(service.order("jdoe", "missing")).to be_nil
  end

  it "keeps an existing customer's orders across requests" do
    placed = place([{ "sku" => "GC-3002", "quantity" => 1 }]).order
    expect(service.orders("jdoe").first.id).to eq(placed.id)
  end

  {
    "JDoe" => "jdoe", "  a.b_c@d-e " => "a.b_c@d-e", "bad name" => nil, "" => nil, nil => nil,
    "semi;colon" => nil, "a" * 65 => nil,
  }.each do |raw, expected|
    it "normalizes #{raw.inspect[0, 20]} to #{expected.inspect}" do
      expect(described_class.normalize_username(raw)).to eq(expected)
    end
  end
end
