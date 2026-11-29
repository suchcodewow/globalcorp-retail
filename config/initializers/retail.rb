# Storage selection: STORAGE_MODE=memory (default) or db (PostgreSQL).
Rails.application.config.after_initialize do
  mode = ENV.fetch("STORAGE_MODE", "memory").strip.downcase
  repository =
    case mode
    when "memory" then Retail::MemoryRepository.new
    when "db", "postgres", "postgresql" then Retail::PostgresRepository.new
    else raise ArgumentError, "Unknown STORAGE_MODE #{mode.inspect}. Use 'memory' or 'db'."
    end

  Rails.application.config.x.retail_storage = repository.is_a?(Retail::PostgresRepository) ? "db" : "memory"
  Rails.application.config.x.retail_service =
    Retail::Service.new(repository: repository, generator: Retail::Generator.new)
  Rails.logger.info("globalcorp-retail starting with #{Rails.application.config.x.retail_storage} storage")
end
