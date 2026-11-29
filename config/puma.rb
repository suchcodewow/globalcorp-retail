# Single mode (no workers) keeps memory small enough for a shared namespace.
threads_count = ENV.fetch("RAILS_MAX_THREADS", 3)
threads threads_count, threads_count
port ENV.fetch("PORT", 8080)
pidfile ENV["PIDFILE"] if ENV["PIDFILE"]
