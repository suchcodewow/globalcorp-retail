module Retail
  Product = Data.define(:sku, :name, :category, :icon, :price) do
    def as_json(*) = { "sku" => sku, "name" => name, "category" => category, "icon" => icon,
                       "price" => Json.money(price) }
  end
end
