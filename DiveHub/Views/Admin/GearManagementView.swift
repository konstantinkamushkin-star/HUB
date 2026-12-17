//
//  GearManagementView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct GearManagementView: View {
    @StateObject private var viewModel = AdminViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @State private var selectedStatus: String = "all"
    @State private var showAddGear = false
    @State private var actionError: String?
    
    var filteredGear: [GearItem] {
        if selectedStatus == "all" {
            return viewModel.gearItems
        }
        if let status = GearItem.GearStatus(rawValue: selectedStatus) {
            return viewModel.gearItems.filter { $0.status == status }
        }
        return viewModel.gearItems
    }
    
    var body: some View {
        VStack(spacing: 0) {
            List {
                // Filter Picker
                Section {
                    Picker(localizationService.localizedString("filterByStatus", table: "admin"), selection: $selectedStatus) {
                        Text(localizationService.localizedString("all", table: "common")).tag("all")
                        ForEach([GearItem.GearStatus.available, .issued, .maintenance, .scrapped], id: \.self) { status in
                            Text(status.displayName).tag(status.rawValue)
                        }
                    }
                }

                if let loadErr = viewModel.error {
                    Section {
                        Text(NetworkError.userFacingMessage(loadErr))
                            .font(.caption)
                            .foregroundStyle(.red)
                        Button(localizationService.localizedString("retry", table: "common")) {
                            Task { await viewModel.loadGear() }
                        }
                    }
                }

                // Gear List
                Section {
                    ForEach(filteredGear) { gear in
                        GearManagementRow(gear: gear, viewModel: viewModel) { error in
                            actionError = NetworkError.userFacingMessage(error)
                        }
                    }
                }
            }
        }
        .navigationTitle(localizationService.localizedString("gear", table: "admin"))
        .diveHubNavigationChrome()
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button(action: { showAddGear = true }) {
                    Image(systemName: "plus.circle.fill")
                        .font(.title3)
                }
            }
        }
        .sheet(isPresented: $showAddGear) {
            AddAdminGearSheet(viewModel: viewModel) {
                showAddGear = false
            }
        }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { actionError != nil },
                set: { if !$0 { actionError = nil } }
            )
        ) {
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                actionError = nil
            }
        } message: {
            Text(actionError ?? "")
        }
        .task {
            await viewModel.loadGear()
        }
        .refreshable {
            await viewModel.loadGear()
        }
    }
}

struct AddAdminGearSheet: View {
    @ObservedObject var viewModel: AdminViewModel
    var onDone: () -> Void
    @Environment(\.dismiss) private var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    @State private var name = ""
    @State private var category: GearItem.GearCategory = .other
    @State private var manufacturer = ""
    @State private var isSaving = false
    @State private var errorMessage: String?

    var body: some View {
        NavigationView {
            Form {
                if let errorMessage, !errorMessage.isEmpty {
                    Section {
                        Text(errorMessage)
                            .foregroundColor(.red)
                            .font(.subheadline)
                    }
                }
                Section {
                    TextField(localizationService.localizedString("name", table: "common"), text: $name)
                    Picker(localizationService.localizedString("category", table: "inventory"), selection: $category) {
                        ForEach(GearItem.GearCategory.allCases, id: \.self) { cat in
                            Text(cat.localizedTitle(using: localizationService)).tag(cat)
                        }
                    }
                    TextField(
                        localizationService.localizedString("manufacturer", table: "inventory"),
                        text: $manufacturer
                    )
                }
            }
            .navigationTitle("ui_admin_add_gear_form".localized)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(localizationService.localizedString("cancel", table: "common")) {
                        dismiss()
                        onDone()
                    }
                    .disabled(isSaving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(localizationService.localizedString("save", table: "common")) {
                        Task { await save() }
                    }
                    .disabled(isSaving || name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
        }
    }

    private func save() async {
        guard !isSaving else { return }
        isSaving = true
        errorMessage = nil
        do {
            try await viewModel.createGear(
                name: name,
                category: category.rawValue,
                manufacturer: manufacturer
            )
            dismiss()
            onDone()
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
        isSaving = false
    }
}

struct GearManagementRow: View {
    let gear: GearItem
    @ObservedObject var viewModel: AdminViewModel
    var onError: (Error) -> Void = { _ in }
    @State private var isUpdatingStatus = false
    
    var body: some View {
        HStack {
            VStack(alignment: .leading, spacing: 4) {
                Text(gear.name)
                    .font(.headline)
                Text(gear.category.displayName)
                    .font(.caption)
                    .foregroundColor(.secondary)
                if let manufacturer = gear.manufacturer {
                    Text(manufacturer)
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
            }
            Spacer()
            VStack(alignment: .trailing) {
                Text(gear.status.displayName)
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(statusColor(for: gear.status))
                    .foregroundColor(.white)
                    .cornerRadius(8)
                Menu {
                    ForEach([GearItem.GearStatus.available, .issued, .maintenance, .scrapped], id: \.self) { status in
                        Button(status.displayName) {
                            Task { await changeStatus(to: status) }
                        }
                        .disabled(isUpdatingStatus)
                    }
                } label: {
                    Text(LocalizationService.shared.localizedString("changeStatus", table: "admin"))
                        .font(.caption)
                }
                .disabled(isUpdatingStatus)
            }
        }
    }

    private func changeStatus(to status: GearItem.GearStatus) async {
        guard !isUpdatingStatus else { return }
        isUpdatingStatus = true
        defer { isUpdatingStatus = false }
        do {
            try await viewModel.updateGearStatus(gear.id, status: status)
        } catch {
            onError(error)
        }
    }
    
    private func statusColor(for status: GearItem.GearStatus) -> Color {
        switch status {
        case .available: return .green
        case .issued: return .blue
        case .maintenance: return .orange
        case .lost: return .purple
        case .retired: return .gray
        case .scrapped: return .red
        }
    }
}

#Preview {
    GearManagementView()
}
