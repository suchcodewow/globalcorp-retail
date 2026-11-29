require "digest"

module Retail
  # Per-customer seeds, identical to every other Globalcorp service: the most significant
  # 64 bits of a type-3 (MD5) UUID of "<domain>:<username>" (Java's
  # UUID.nameUUIDFromBytes(...).getMostSignificantBits()).
  module Seeds
    DOMAIN = "retail".freeze

    def self.for_user(username, domain = DOMAIN)
      # MD5 only derives a stable demo seed; it is not used for security.
      bytes = Digest::MD5.digest("#{domain}:#{username}").bytes
      bytes[6] = (bytes[6] & 0x0f) | 0x30 # version 3
      bytes[8] = (bytes[8] & 0x3f) | 0x80 # IETF variant
      bytes[0, 8].pack("C*").unpack1("q>")
    end
  end
end
