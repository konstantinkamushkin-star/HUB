//
//  VideoProcessProgressChaos.swift
//  DiveHub
//
//  Fake-but-moving progress while UVM has no byte stream after upload.
//  Monotonic high-water + soft wobble; accelerates when download begins.
//

import Foundation

enum VideoProcessProgressChaos {
    /// Server-thinking band: ~14% → ~88%, never freezes flat.
    static func fraction01(
        elapsedSec: Double,
        sourceDurationSec: Double,
        highWater: Double,
        downloading: Bool
    ) -> (value: Double, newHighWater: Double) {
        var tau = max(22.0, sourceDurationSec * 1.85)
        if elapsedSec > tau * 0.75 {
            // Stretch estimate so the bar keeps creeping instead of parking.
            tau = max(tau, elapsedSec * 0.88)
        }

        let asym = 1.0 - exp(-elapsedSec / max(1.0, tau))
        // Ease that accelerates slightly in the second half of the expected window.
        let accel = pow(min(1.0, elapsedSec / max(1.0, tau)), 1.15)
        let wobble =
            0.014 * sin(elapsedSec * 1.21)
            + 0.009 * sin(elapsedSec * 0.51 + 1.4)
            + 0.005 * sin(elapsedSec * 2.4 + 0.6)
        let damp = max(0.12, 1.0 - asym)

        var p = 0.14 + min(0.74, asym * 0.62 + accel * 0.12 + wobble * damp)

        // Always creep a little so the UI never looks stuck for long.
        var hw = max(highWater, 0.14)
        hw = min(0.88, max(hw, p))
        hw = min(0.88, hw + 0.0022)
        p = max(p, hw)

        if downloading {
            // Response headers / body arriving — accelerate toward finish band.
            let pull = min(0.96, 0.90 + min(0.06, elapsedSec * 0.004))
            p = max(p, pull)
            hw = max(hw, p)
        }

        p = min(downloading ? 0.97 : 0.88, max(0.14, p))
        return (p, max(highWater, hw, p))
    }

    static func etaSec(elapsedSec: Double, sourceDurationSec: Double) -> Double {
        var processEst = max(32.0, sourceDurationSec * 2.2)
        if elapsedSec > processEst * 0.65 {
            processEst = max(processEst, elapsedSec / 0.70)
        }
        let remainFrac = max(0.06, 1.0 - elapsedSec / processEst)
        return max(8, processEst * remainFrac)
    }
}
