class HealthController < ApplicationController
  def info
    render json: { service: "globalcorp-retail", storage: Rails.application.config.x.retail_storage }
  end

  def live
    render json: { status: "Healthy" }
  end

  def ready
    if retail.catalog_ready?
      render json: { status: "Healthy" }
    else
      render status: :service_unavailable, json: {
        status: "Unhealthy", detail: "Database unreachable or schema not applied (run the Liquibase changelog).",
      }
    end
  end
end
