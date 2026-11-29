module Retail
  # status: PROCESSING | SHIPPED | DELIVERED | RETURNED
  Order = Data.define(:id, :order_number, :placed_date, :status, :items, :total) do
    def as_json(*) = { "id" => id, "orderNumber" => order_number, "placedDate" => placed_date.iso8601,
                       "status" => status, "items" => items.map(&:as_json), "total" => Json.money(total) }
  end
end
