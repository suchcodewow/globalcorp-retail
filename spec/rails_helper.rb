ENV["RAILS_ENV"] ||= "test"
ENV["STORAGE_MODE"] ||= "memory"
require_relative "../config/environment"
abort("The Rails environment is running in production mode!") if Rails.env.production?
require "rspec/rails"

# No database for unit specs: the default STORAGE_MODE is memory and ActiveRecord only connects
# on first use. PostgreSQL specs live in integration_spec/ (see integration_spec/integration_helper.rb).
RSpec.configure do |config|
  config.use_active_record = false
  # rspec-rails always mixes ActiveRecord::TestFixtures into example groups, and with
  # use_active_record = false it skips applying our settings, so ActiveRecord's default
  # (a transaction, hence a connection, around every example) wins. Switch it off per group.
  config.include(Module.new do
    extend ActiveSupport::Concern
    included { self.use_transactional_tests = false if respond_to?(:use_transactional_tests=) }
  end)
  config.infer_spec_type_from_file_location!
  config.filter_rails_from_backtrace!
end

# A frozen clock so generated data is deterministic.
TEST_TODAY = Date.new(2026, 6, 15)

def test_generator = Retail::Generator.new(clock: -> { TEST_TODAY })
