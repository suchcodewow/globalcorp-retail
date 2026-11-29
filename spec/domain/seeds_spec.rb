require "rails_helper"

RSpec.describe Retail::Seeds do
  # Reference values from Java: UUID.nameUUIDFromBytes("retail:<user>").getMostSignificantBits()
  {
    "jdoe" => -5_287_352_057_812_733_822,
    "alice" => 7_159_036_336_654_596_638,
    "webtester" => 6_662_561_961_412_409_497,
  }.each do |username, expected|
    it "matches the Java derivation for #{username}" do
      expect(described_class.for_user(username)).to eq(expected)
    end
  end

  it "matches the finance and insurance domains too" do
    expect(described_class.for_user("jdoe", "finance")).to eq(4_513_881_073_111_416_469)
    expect(described_class.for_user("jdoe", "insurance")).to eq(-1_381_217_435_203_715_840)
  end
end
