Rails.application.routes.draw do
  # Usernames may contain dots ("a.b"), which Rails would otherwise read as a format extension.
  username = /[^\/]+/
  # Order ids are UUIDs; anything else falls through to the controller as "not found".
  scope "/api/v1", module: "api/v1", defaults: { format: :json } do
    get "products", to: "products#index"
    scope "users/:username", constraints: { username: username } do
      get "orders", to: "orders#index"
      get "orders/:id", to: "orders#show", constraints: { id: /[^\/]+/ }
      post "orders", to: "orders#create"
    end
  end

  get "health/live", to: "health#live"
  get "health/ready", to: "health#ready"
  root to: "health#info"
end
