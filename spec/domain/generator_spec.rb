require "rails_helper"

RSpec.describe Retail::Generator do
  subject(:generator) { test_generator }

  let(:users) { %w[a b c d e f g h jdoe zz-top] }

  it "always generates the same customer for the same username" do
    expect(generator.generate("jdoe")).to eq(test_generator.generate("jdoe"))
  end

  it "generates different customers for different usernames" do
    expect(generator.generate("alice")).not_to eq(generator.generate("bob"))
  end

  it "gives every customer 3 to 10 orders within the last year, oldest first" do
    users.each do |user|
      orders = generator.generate(user).orders
      expect(orders.size).to be_between(3, 10)
      expect(orders.map(&:placed_date)).to eq(orders.map(&:placed_date).sort)
      expect(orders.map(&:placed_date)).to all(be_between(TEST_TODAY - 364, TEST_TODAY))
    end
  end

  it "uses only catalog items, without duplicate lines, at catalog prices" do
    users.flat_map { |u| generator.generate(u).orders }.each do |order|
      expect(order.items).not_to be_empty
      expect(order.items.map(&:sku).uniq.size).to eq(order.items.size)
      order.items.each do |item|
        product = Retail::Catalog::BY_SKU.fetch(item.sku)
        expect([item.name, item.unit_price]).to eq([product.name, product.price])
        expect(item.quantity).to be_between(1, 2)
      end
    end
  end

  it "totals each order from its lines" do
    users.flat_map { |u| generator.generate(u).orders }.each do |order|
      expect(order.total).to eq(order.items.sum(BigDecimal("0"), &:line_total))
    end
  end

  it "derives status from order age" do
    users.flat_map { |u| generator.generate(u).orders }.each do |order|
      age = (TEST_TODAY - order.placed_date).to_i
      expected = if age < 3 then %w[PROCESSING]
                 elsif age < 8 then %w[SHIPPED]
                 else %w[DELIVERED RETURNED]
                 end
      expect(expected).to include(order.status)
    end
  end

  it "uses unique UUID-shaped ids and order numbers" do
    orders = users.flat_map { |u| generator.generate(u).orders }
    expect(orders.map(&:id)).to all(match(/\A\h{8}-\h{4}-\h{4}-\h{4}-\h{12}\z/))
    expect(orders.map(&:id).uniq.size).to eq(orders.size)
    users.each do |u|
      numbers = generator.generate(u).orders.map(&:order_number)
      expect(numbers).to all(match(/\AGC\d{8}\z/))
      expect(numbers.uniq.size).to eq(numbers.size)
    end
  end
end
