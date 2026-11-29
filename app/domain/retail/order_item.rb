module Retail
  OrderItem = Data.define(:sku, :name, :quantity, :unit_price) do
    def line_total = unit_price * quantity

    def as_json(*) = { "sku" => sku, "name" => name, "quantity" => quantity,
                       "unitPrice" => Json.money(unit_price) }
  end
end
