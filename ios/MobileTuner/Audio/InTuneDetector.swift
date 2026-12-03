/// Decides that a string is tuned: the stabilized reading stays live and within
/// `inTuneCents` of the target for `holdSeconds` in a row.
///
/// DSP thread only: created on the main thread, then handed to the DSP thread and never shared.
nonisolated final class InTuneDetector: @unchecked Sendable {
    static let inTuneCents: Float = 5
    static let holdSeconds = 1.5

    private let holdHops: Int
    private var hops = 0

    init(hopsPerSecond: Double, holdSeconds: Double = InTuneDetector.holdSeconds) {
        holdHops = max(1, Int(hopsPerSecond * holdSeconds))
    }

    /// Starts a new streak, for example when the target note changes.
    func reset() {
        hops = 0
    }

    /// True exactly once per streak, on the hop it reaches the hold time.
    func update(_ reading: PitchStabilizer.Reading?) -> Bool {
        guard let reading, reading.isLive, abs(reading.cents) <= Self.inTuneCents else {
            hops = 0
            return false
        }
        hops += 1
        return hops == holdHops
    }
}
