source "https://rubygems.org"

ruby "~> 3.4.0"

gem "rails", "8.1.4.1"
gem "pg", "1.7.0"          # precompiled for Linux; no compiler needed for PostgreSQL
gem "puma", "8.0.3"
gem "bootsnap", "1.26.0", require: false

group :development, :test do
  # Harness Test Intelligence supports rspec-rails 7.x through 8.x. Don't move past 8.x.
  gem "rspec-rails", "8.1.0"
  gem "rspec_junit_formatter", "0.6.0"
end
