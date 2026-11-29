class ApplicationController < ActionController::API
  private

  def retail = Rails.application.config.x.retail_service
end
