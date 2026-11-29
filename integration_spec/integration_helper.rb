require "uri"


# PostgreSQL integration specs. Run against a disposable database:
#
#   docker compose --profile test run --rm integration
#
# RETAIL_IT_DATABASE_URL must name a database ending in "_test". This helper drops and
# recreates its public schema, then applies the real Liquibase changelog SQL.
url = ENV.fetch("RETAIL_IT_DATABASE_URL") { abort "Set RETAIL_IT_DATABASE_URL (a postgres:// URL to a *_test database)" }
abort "Refusing to reset #{url}: the database name must end in _test" unless URI(url).path.delete_prefix("/").end_with?("_test")

ENV["STORAGE_MODE"] = "db"
ENV["RETAIL_DB_CONNECTION"] = url
ENV["RAILS_MAX_THREADS"] ||= "10" # concurrency specs need several pooled connections
require_relative "../spec/rails_helper"

changes = Dir[File.expand_path("../db/changelog/changes/*.sql", __dir__)].sort
ActiveRecord::Base.connection_pool.with_connection do |conn|
  conn.execute("DROP SCHEMA public CASCADE; CREATE SCHEMA public;")
  # Liquibase directives ("--changeset", "--rollback") are plain SQL comments in PostgreSQL.
  changes.each { |file| conn.execute(File.read(file)) }
end
