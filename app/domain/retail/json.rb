module Retail
  # JSON helpers. Money is a JSON number per the Globalcorp API contract
  # (BigDecimal#as_json would otherwise produce a string).
  module Json
    def self.money(value) = value.to_f
  end
end
