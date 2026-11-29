require_relative "boot"

require "rails"
require "active_model/railtie"
require "active_record/railtie"
require "action_controller/railtie"

Bundler.require(*Rails.groups)

module GlobalcorpRetail
  class Application < Rails::Application
    config.load_defaults 8.1
    config.autoload_lib(ignore: %w[assets tasks])
    config.api_only = true
    config.time_zone = "UTC"

    # The schema is owned by Liquibase (db/changelog), not Rails migrations or schema dumps.
    config.active_record.dump_schema_after_migration = false
    config.active_record.migration_error = false

    # No sessions, cookies or encrypted credentials in this API.
    config.require_master_key = false
  end
end
