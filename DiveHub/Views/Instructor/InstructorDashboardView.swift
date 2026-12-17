//
//  InstructorDashboardView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct InstructorDashboardView: View {
    @StateObject private var viewModel = InstructorViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    
    var todayBookings: [InstructorViewModel.ScheduleItem] {
        viewModel.schedule.filter { Calendar.current.isDateInToday($0.date) }
    }
    
    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 20) {
                    // Statistics Cards
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 16) {
                        InstructorStatCard(
                            title: localizationService.localizedString("today", table: "instructor"),
                            value: "\(viewModel.todayBookingsCount)",
                            icon: "calendar.badge.clock",
                            color: .blue
                        )
                        InstructorStatCard(
                            title: localizationService.localizedString("thisWeek", table: "instructor"),
                            value: "\(viewModel.thisWeekBookingsCount)",
                            icon: "calendar",
                            color: .green
                        )
                        InstructorStatCard(
                            title: localizationService.localizedString("upcoming", table: "instructor"),
                            value: "\(viewModel.upcomingBookingsCount)",
                            icon: "clock",
                            color: .orange
                        )
                        InstructorStatCard(
                            title: localizationService.localizedString("completed", table: "instructor"),
                            value: "\(viewModel.completedBookingsCount)",
                            icon: "checkmark.circle",
                            color: .purple
                        )
                    }
                    .padding()
                    
                    // Today's Schedule
                    if !todayBookings.isEmpty {
                        Section(header: Text(localizationService.localizedString("todaySchedule", table: "instructor"))
                            .font(.headline)
                            .padding(.horizontal)) {
                            ForEach(todayBookings) { item in
                                ScheduleItemRow(item: item, viewModel: viewModel)
                            }
                        }
                    } else {
                        Section(header: Text(localizationService.localizedString("todaySchedule", table: "instructor"))
                            .font(.headline)
                            .padding(.horizontal)) {
                            Text(localizationService.localizedString("noBookingsToday", table: "instructor"))
                                .foregroundColor(.secondary)
                                .padding()
                        }
                    }
                }
                .padding(.vertical)
            }
            .navigationTitle(localizationService.localizedString("dashboard", table: "instructor"))
            .refreshable {
                await viewModel.loadMyBookings()
            }
            .task {
                await viewModel.loadMyBookings()
            }
            .alert(
                localizationService.localizedString("error", table: "common"),
                isPresented: Binding(
                    get: { viewModel.error != nil },
                    set: { if !$0 { viewModel.error = nil } }
                )
            ) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    viewModel.error = nil
                }
            } message: {
                Text(viewModel.error.map { NetworkError.userFacingMessage($0) } ?? "")
            }
        }
    }
}

struct InstructorStatCard: View {
    let title: String
    let value: String
    let icon: String
    let color: Color
    
    var body: some View {
        VStack(spacing: 8) {
            Image(systemName: icon)
                .font(.title2)
                .foregroundColor(color)
            Text(value)
                .font(.title)
                .fontWeight(.bold)
            Text(title)
                .font(.caption)
                .foregroundColor(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding()
        .background(Color.diveCard)
        .cornerRadius(12)
    }
}

struct ScheduleItemRow: View {
    let item: InstructorViewModel.ScheduleItem
    @ObservedObject var viewModel: InstructorViewModel
    @State private var isCompleting = false
    /// Shown after complete fails due to catalog mismatch / underquote.
    @State private var showCompleteOverride = false
    @State private var finalPriceInput = ""
    @State private var manualNoteInput = ""
    @State private var completeError: String?
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                VStack(alignment: .leading) {
                    Text(item.date.formatted(date: .abbreviated, time: .omitted))
                        .font(.headline)
                    Text(item.time)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
                Spacer()
                Text(item.booking.status.displayName)
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(statusColor(for: item.booking.status))
                    .foregroundColor(.white)
                    .cornerRadius(8)
            }
            
            Text(LocalizationService.shared.localizedString("client", table: "instructor") + ": \(item.clientName)")
                .font(.subheadline)
            
            // Instructor trip holds (null dive center) stay pending until complete.
            let canComplete =
                item.booking.status == .confirmed
                || (item.booking.status == .pending
                    && (item.booking.diveCenterId?.isEmpty ?? true))
            if canComplete {
                if showCompleteOverride {
                    VStack(alignment: .leading, spacing: 8) {
                        if let completeError, !completeError.isEmpty {
                            Text(completeError)
                                .font(.caption)
                                .foregroundColor(.red)
                        }
                        Text("ui_admin_manual_price_verification".localized)
                            .font(.caption.weight(.semibold))
                        TextField("ui_admin_final_amount".localized, text: $finalPriceInput)
                            .keyboardType(.decimalPad)
                        TextField("ui_admin_note_for_diver_optional".localized, text: $manualNoteInput, axis: .vertical)
                            .lineLimit(2...4)
                        Text("ui_admin_if_amount_is_empty_status_change_will_not_overwrite_curr".localized)
                            .font(.caption2)
                            .foregroundColor(.secondary)
                        Button(LocalizationService.shared.localizedString("markCompleted", table: "instructor")) {
                            Task { await markCompleted(withOverride: true) }
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(isCompleting)
                    }
                } else {
                    Button(LocalizationService.shared.localizedString("markCompleted", table: "instructor")) {
                        Task { await markCompleted(withOverride: false) }
                    }
                    .buttonStyle(.borderedProminent)
                    .disabled(isCompleting)
                }
            }
        }
        .padding()
        .background(Color.diveCard)
        .cornerRadius(12)
        .padding(.horizontal)
        .onAppear {
            if item.booking.payment.amount > 0 {
                finalPriceInput = String(format: "%.2f", item.booking.payment.amount)
            }
        }
    }

    private func markCompleted(withOverride: Bool) async {
        guard !isCompleting else { return }
        isCompleting = true
        defer { isCompleting = false }
        completeError = nil
        do {
            let amount: Double?
            let note: String?
            if withOverride {
                amount = parseAmount(finalPriceInput)
                let trimmed = manualNoteInput.trimmingCharacters(in: .whitespacesAndNewlines)
                note = trimmed.isEmpty ? nil : trimmed
            } else {
                amount = nil
                note = nil
            }
            try await viewModel.markDiveCompleted(
                item.booking.id,
                finalPriceAmount: amount,
                finalPriceCurrency: withOverride
                    ? (item.booking.payment.currency.isEmpty ? "USD" : item.booking.payment.currency)
                    : nil,
                manualVerificationNote: note
            )
            showCompleteOverride = false
        } catch {
            let msg = NetworkError.userFacingMessage(error)
            completeError = msg
            if Self.isCatalogMismatchCompleteError(msg) {
                showCompleteOverride = true
                if finalPriceInput.isEmpty, item.booking.payment.amount > 0 {
                    finalPriceInput = String(format: "%.2f", item.booking.payment.amount)
                }
            } else {
                viewModel.error = error
            }
        }
    }

    private func parseAmount(_ raw: String) -> Double? {
        let normalized = raw.replacingOccurrences(of: ",", with: ".").trimmingCharacters(in: .whitespacesAndNewlines)
        guard !normalized.isEmpty else { return nil }
        return Double(normalized)
    }

    private static func isCatalogMismatchCompleteError(_ message: String) -> Bool {
        let m = message.lowercased()
        return m.contains("live catalog")
            || m.contains("finalpriceamount")
            || m.contains("provide finalpriceamount")
            || m.contains("manualverificationnote")
            || m.contains("underquote")
            || m.contains("does not match")
    }
    
    private func statusColor(for status: Booking.BookingStatus) -> Color {
        switch status {
        case .pending: return .orange
        case .needsReview: return .orange
        case .quoted: return .purple
        case .confirmed: return .blue
        case .completed: return .green
        case .cancelled: return .red
        case .refunded: return .gray
        }
    }
}

#Preview {
    InstructorDashboardView()
}
