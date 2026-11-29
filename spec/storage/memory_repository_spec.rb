require "rails_helper"

RSpec.describe Retail::MemoryRepository do
  subject(:repo) { described_class.new }

  let(:generator) { test_generator }
  let(:items) { [Retail::OrderItem.new(sku: "GC-1002", name: "4K Streaming Stick", quantity: 1, unit_price: BigDecimal("49.99"))] }

  it "generates once under concurrent first requests and never regenerates" do
    Array.new(16) { Thread.new { repo.ensure_customer("racer", generator) } }.each(&:join)
    placed = repo.place_order("racer", items, TEST_TODAY)
    Array.new(16) { Thread.new { repo.ensure_customer("racer", generator) } }.each(&:join)
    expect(repo.orders("racer").first.id).to eq(placed.id)
  end

  it "records concurrent orders with unique numbers" do
    repo.ensure_customer("busy", generator)
    before = repo.orders("busy").size
    Array.new(30) { Thread.new { repo.place_order("busy", items, TEST_TODAY) } }.each(&:join)
    numbers = repo.orders("busy").map(&:order_number)
    expect(numbers.size).to eq(before + 30)
    expect(numbers.uniq.size).to eq(numbers.size)
  end

  it "lists same-day orders newest first" do
    repo.ensure_customer("order", generator)
    first = repo.place_order("order", items, TEST_TODAY)
    second = repo.place_order("order", items, TEST_TODAY)
    expect(repo.orders("order").first(2).map(&:id)).to eq([second.id, first.id])
  end

  it "treats reading an unknown customer as a programming error" do
    expect { repo.orders("ghost") }.to raise_error(KeyError)
  end

  it "serves the built-in catalog" do
    expect(repo.catalog).to eq(Retail::Catalog::PRODUCTS)
  end
end
