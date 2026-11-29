# Validates and normalizes :username for every /users/:username route.
module CustomerScoped
  extend ActiveSupport::Concern

  included do
    before_action :load_username
  end

  private

  attr_reader :username

  def load_username
    # path_parameters, not params: reading params makes Rails parse the request body first,
    # and a malformed body must still reach the controller (contract: 200, success false).
    @username = Retail::Service.normalize_username(request.path_parameters[:username])
    return if @username

    render status: :bad_request, content_type: "application/problem+json", json: {
      type: "about:blank", title: "Invalid username", status: 400,
      detail: "Usernames are 1-64 characters: letters, numbers and . _ @ -",
    }
  end
end
