require "active_support/core_ext/integer/time"

Rails.application.configure do
  config.enable_reloading = false
  config.eager_load = true
  config.consider_all_requests_local = false

  # TLS terminates at the ingress; health probes and service-to-service calls are plain HTTP.
  config.assume_ssl = false
  config.force_ssl = false

  # Logs to stdout for Kubernetes.
  config.log_tags = [:request_id]
  config.logger = ActiveSupport::TaggedLogging.logger($stdout)
  config.log_level = ENV.fetch("RAILS_LOG_LEVEL", "info")
  config.silence_healthcheck_path = "/health/ready"

  config.i18n.fallbacks = true
  config.active_support.report_deprecations = false
  config.active_record.attributes_for_inspect = [:id]

  # Called by cluster-internal services by name (globalcorp-retail), so don't restrict Host headers.
  config.hosts.clear

  # Nothing in this API signs or encrypts data, but Rails expects a key to exist.
  config.secret_key_base = ENV.fetch("SECRET_KEY_BASE") { SecureRandom.hex(64) }
end
