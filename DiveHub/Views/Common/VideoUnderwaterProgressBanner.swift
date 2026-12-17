//
//  VideoUnderwaterProgressBanner.swift
//  DiveHub
//

import SwiftUI

struct VideoUnderwaterProgressBanner: View {
    let progress: VideoUnderwaterProcessingProgress
    @State private var displayedFraction: Double = 0

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ProgressView(value: displayedFraction, total: 1)
                .tint(.divePrimary)
                .animation(.easeInOut(duration: 0.45), value: displayedFraction)
            HStack {
                Text("\(percentString)%")
                    .fontWeight(.medium)
                Spacer()
                if progress.estimatedSecondsRemaining > 0.5, displayedFraction < 0.995 {
                    Text(
                        String(
                            format: LocalizationService.shared.localizedString("videoProcessingRemainingAbout", table: "imageEditing"),
                            formatClock(progress.estimatedSecondsRemaining)
                        )
                    )
                }
            }
            .font(.caption.monospacedDigit())
            .foregroundColor(.diveTextSecondary)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .background(Color.diveCard.opacity(0.9))
        .cornerRadius(12)
        .onAppear {
            displayedFraction = progress.fraction01
        }
        .onValueChange(of: progress.fraction01) { newValue in
            let target = max(displayedFraction, newValue)
            withAnimation(.easeInOut(duration: 0.45)) {
                displayedFraction = target
            }
        }
    }

    private var percentString: String {
        let p = Int((displayedFraction * 100).rounded(.down))
        return String(min(100, max(0, p)))
    }

    private func formatClock(_ t: TimeInterval) -> String {
        let s = max(0, Int(ceil(t)))
        let m = s / 60
        let r = s % 60
        return String(format: "%d:%02d", m, r)
    }
}
