//
//  AddToGroupTripSheet.swift
//  DiveHub
//
//  Pick a social group trip to attach a dive site / dive center from Explore.
//

import SwiftUI

struct AddToGroupTripTarget: Identifiable, Equatable {
    enum Kind: Equatable {
        case diveSite
        case diveCenter
    }

    let id: String
    let kind: Kind
    let title: String

    var diveSiteId: String? { kind == .diveSite ? id : nil }
    var diveCenterId: String? { kind == .diveCenter ? id : nil }
}

struct AddToGroupTripSheet: View {
    let target: AddToGroupTripTarget
    var onDone: (() -> Void)? = nil

    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var trips: [GroupTripAPI] = []
    @State private var isLoading = true
    @State private var isSaving = false
    @State private var errorMessage: String?
    @State private var successMessage: String?
    @State private var showCreateTrip = false

    private func tripsString(_ key: String) -> String {
        localizationService.localizedString(key, table: "trips")
    }

    private func commonString(_ key: String) -> String {
        localizationService.localizedString(key, table: "common")
    }

    var body: some View {
        NavigationStack {
            Group {
                if isLoading {
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if trips.isEmpty {
                    VStack(spacing: 16) {
                        Text(tripsString("noGroupTripsForAdd"))
                            .multilineTextAlignment(.center)
                            .foregroundStyle(.secondary)
                            .padding(.horizontal)
                        Button(tripsString("createGroupTrip")) {
                            showCreateTrip = true
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List {
                        Section {
                            Text(target.title)
                                .font(.subheadline)
                                .foregroundStyle(.secondary)
                        } header: {
                            Text(tripsString("addingToTripItem"))
                        }

                        Section(tripsString("selectGroupTrip")) {
                            ForEach(trips) { trip in
                                Button {
                                    Task { await add(to: trip) }
                                } label: {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(trip.name)
                                                .foregroundStyle(.primary)
                                            if let dest = trip.destination, !dest.isEmpty {
                                                Text(dest)
                                                    .font(.caption)
                                                    .foregroundStyle(.secondary)
                                            }
                                        }
                                        Spacer()
                                        if isSaving {
                                            ProgressView()
                                        } else {
                                            Image(systemName: "plus.circle.fill")
                                                .foregroundStyle(Color.divePrimary)
                                        }
                                    }
                                }
                                .disabled(isSaving)
                            }
                        }
                    }
                }
            }
            .navigationTitle(tripsString("addToTripTitle"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(commonString("cancel")) { dismiss() }
                }
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(tripsString("createGroupTrip")) {
                        showCreateTrip = true
                    }
                }
            }
            .task { await loadTrips() }
            .sheet(isPresented: $showCreateTrip) {
                CreateGroupTripQuickSheet { created in
                    trips.insert(created, at: 0)
                    showCreateTrip = false
                    Task { await add(to: created) }
                }
            }
            .alert(
                commonString("error"),
                isPresented: Binding(
                    get: { errorMessage != nil },
                    set: { if !$0 { errorMessage = nil } }
                )
            ) {
                Button(commonString("ok"), role: .cancel) { errorMessage = nil }
            } message: {
                Text(errorMessage ?? "")
            }
            .alert(
                commonString("success"),
                isPresented: Binding(
                    get: { successMessage != nil },
                    set: { if !$0 { successMessage = nil } }
                )
            ) {
                Button(commonString("ok")) {
                    successMessage = nil
                    onDone?()
                    dismiss()
                }
            } message: {
                Text(successMessage ?? "")
            }
        }
    }

    private func loadTrips() async {
        isLoading = true
        defer { isLoading = false }
        do {
            trips = try await NetworkService.shared.getGroupTrips()
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
            trips = []
        }
    }

    private func add(to trip: GroupTripAPI) async {
        isSaving = true
        defer { isSaving = false }
        let date: Date = {
            if let s = trip.startDate,
               let d = ISO8601DateFormatter().date(from: s + "T00:00:00Z") {
                return d
            }
            return Date()
        }()
        do {
            _ = try await NetworkService.shared.addGroupTripItineraryItem(
                tripId: trip.id,
                activity: target.title,
                date: date,
                time: "09:00",
                diveSiteId: target.diveSiteId,
                diveCenterId: target.diveCenterId
            )
            successMessage = String(
                format: tripsString("addedToTripSuccess"),
                trip.name
            )
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
}

/// Minimal create sheet so Explore can make a trip without leaving the flow.
private struct CreateGroupTripQuickSheet: View {
    let onCreated: (GroupTripAPI) -> Void

    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var name = ""
    @State private var destination = ""
    @State private var startDate = Date()
    @State private var isSaving = false
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            Form {
                TextField(localizationService.localizedString("name", table: "trips"), text: $name)
                TextField(localizationService.localizedString("destination", table: "settings"), text: $destination)
                DatePicker(
                    localizationService.localizedString("startDate", table: "trips"),
                    selection: $startDate,
                    displayedComponents: .date
                )
            }
            .navigationTitle(localizationService.localizedString("createGroupTrip", table: "trips"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(localizationService.localizedString("save", table: "common")) {
                        Task { await create() }
                    }
                    .disabled(name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isSaving)
                }
            }
            .alert(
                localizationService.localizedString("error", table: "common"),
                isPresented: Binding(
                    get: { errorMessage != nil },
                    set: { if !$0 { errorMessage = nil } }
                )
            ) {
                Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                    errorMessage = nil
                }
            } message: {
                Text(errorMessage ?? "")
            }
        }
    }

    private func create() async {
        isSaving = true
        defer { isSaving = false }
        do {
            let trip = try await NetworkService.shared.createGroupTrip(
                name: name.trimmingCharacters(in: .whitespacesAndNewlines),
                description: nil,
                destination: destination.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty,
                startDate: startDate,
                endDate: nil,
                memberUserIds: []
            )
            onCreated(trip)
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
}

private extension String {
    var nilIfEmpty: String? {
        let t = trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }
}
