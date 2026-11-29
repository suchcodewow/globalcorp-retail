module Retail
  OrderResult = Data.define(:success, :message, :order) do
    def self.fail(message) = new(success: false, message: message, order: nil)

    def as_json(*) = { "success" => success, "message" => message, "order" => order&.as_json }
  end
end
