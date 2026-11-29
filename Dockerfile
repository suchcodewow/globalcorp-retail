# syntax=docker/dockerfile:1
# Globalcorp Retail API. Tests run in the pipeline's Test step, not here.

FROM ruby:3.4.13 AS build
WORKDIR /app
ENV BUNDLE_DEPLOYMENT=1 BUNDLE_WITHOUT="development:test" BUNDLE_PATH=/usr/local/bundle
COPY Gemfile Gemfile.lock .ruby-version ./
RUN bundle install --jobs 4 && rm -rf /usr/local/bundle/cache "${BUNDLE_PATH}"/ruby/*/cache
COPY . .
RUN bundle exec bootsnap precompile --gemfile app/ lib/ config/

FROM ruby:3.4.13-slim
LABEL org.opencontainers.image.title="globalcorp-retail" \
      org.opencontainers.image.description="Globalcorp Retail API (catalog and orders)"
WORKDIR /app
ENV RAILS_ENV=production BUNDLE_DEPLOYMENT=1 BUNDLE_WITHOUT="development:test" BUNDLE_PATH=/usr/local/bundle \
    RAILS_LOG_TO_STDOUT=1 STORAGE_MODE=memory PORT=8080 \
    BOOTSNAP_CACHE_DIR=/tmp/bootsnap
# Numeric UID so Kubernetes runAsNonRoot can verify it.
RUN groupadd -g 10001 app && useradd -u 10001 -g app -M -s /usr/sbin/nologin app
COPY --from=build /usr/local/bundle /usr/local/bundle
COPY --from=build --chown=10001:10001 /app /app
USER 10001:10001
EXPOSE 8080
CMD ["bundle", "exec", "puma", "-C", "config/puma.rb"]
