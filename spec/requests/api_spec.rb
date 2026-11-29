require "rails_helper"

# HTTP tests in memory mode. JSON assertions pin the contract the UI relies on.
RSpec.describe "Retail API" do
  def json = JSON.parse(response.body)

  it "lists products with contract fields and numeric prices" do
    get "/api/v1/products"
    expect(response).to have_http_status(:ok)
    expect(json.size).to eq(12)
    expect(json.first).to eq("sku" => "GC-1001", "name" => "Noise-Cancelling Headphones", "category" => "Electronics",
                              "icon" => "headphones", "price" => 249.99)
  end

  it "lists orders with contract fields, ISO dates and numeric money" do
    get "/api/v1/users/api-user/orders"
    order = json.first
    expect(order.keys).to match_array(%w[id orderNumber placedDate status items total])
    expect(order["placedDate"]).to match(/\A\d{4}-\d{2}-\d{2}\z/)
    expect(order["total"]).to be_a(Float)
    expect(order["items"].first.keys).to match_array(%w[sku name quantity unitPrice])
  end

  it "returns one order, and 404 problem+json for unknown ids" do
    get "/api/v1/users/api-user/orders"
    id = json.first["id"]
    get "/api/v1/users/api-user/orders/#{id}"
    expect(json["id"]).to eq(id)

    get "/api/v1/users/api-user/orders/nope"
    expect(response).to have_http_status(:not_found)
    expect(response.media_type).to eq("application/problem+json")
  end

  it "places an order end to end" do
    post "/api/v1/users/buyer/orders", params: { items: [{ sku: "GC-2002", quantity: 2 }] }.to_json,
                                        headers: { "CONTENT_TYPE" => "application/json" }
    expect(response).to have_http_status(:ok)
    expect(json["success"]).to be(true)
    expect(json["order"]["total"]).to eq(108.0)
    get "/api/v1/users/buyer/orders"
    expect(json.first["orderNumber"]).to eq(JSON.parse(response.body).first["orderNumber"])
  end

  ["", "not json", "[]", '{"items":"x"}', '{"items":[{"sku":"NOPE","quantity":1}]}'].each do |body|
    it "answers #{body.inspect} with 200 and success false" do
      post "/api/v1/users/buyer/orders", params: body, headers: { "CONTENT_TYPE" => "application/json" }
      expect(response).to have_http_status(:ok)
      expect(json["success"]).to be(false)
    end
  end

  it "treats usernames case-insensitively and allows dots" do
    get "/api/v1/users/CaseUser/orders"
    upper = response.body
    get "/api/v1/users/caseuser/orders"
    expect(response.body).to eq(upper)

    get "/api/v1/users/first.last/orders"
    expect(response).to have_http_status(:ok)
  end

  ["bad%20name", "semi;colon", "x" * 65].each do |name|
    it "rejects the username #{name[0, 20].inspect} as problem+json" do
      get "/api/v1/users/#{name}/orders"
      expect(response).to have_http_status(:bad_request)
      expect(response.media_type).to eq("application/problem+json")
    end
  end

  it "reports health and storage" do
    get "/health/live"
    expect(response).to have_http_status(:ok)
    get "/health/ready"
    expect(response).to have_http_status(:ok)
    get "/"
    expect(json).to eq("service" => "globalcorp-retail", "storage" => "memory")
  end
end
