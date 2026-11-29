require_relative "integration_helper"

RSpec.describe "Retail API in db mode", type: :request do
  def json = JSON.parse(response.body)

  it "serves the contract from PostgreSQL" do
    get "/"
    expect(json["storage"]).to eq("db")
    get "/health/ready"
    expect(response).to have_http_status(:ok)

    get "/api/v1/products"
    expect(json.size).to eq(12)

    post "/api/v1/users/db-api-user/orders", params: { items: [{ sku: "GC-3002", quantity: 3 }] }.to_json,
                                              headers: { "CONTENT_TYPE" => "application/json" }
    expect(json["success"]).to be(true), json.inspect
    id = json["order"]["id"]
    get "/api/v1/users/db-api-user/orders/#{id}"
    expect(json["total"]).to eq(96.0)
  end
end
