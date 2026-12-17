//
//  ItemDetailView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct ItemDetailView: View {
    let item: GearItem
    @ObservedObject var viewModel: InventoryViewModel
    @StateObject private var localizationService = LocalizationService.shared
    @State private var selectedTab: DetailTab = .overview
    @State private var showEdit = false
    @State private var showCheckout = false
    @State private var showInspection = false
    @State private var showCreateTicket = false
    @State private var actionError: String?
    @State private var isDeleting = false
    @Environment(\.dismiss) var dismiss
    
    enum DetailTab: String, CaseIterable {
        case overview = "Overview"
        case history = "History"
        case maintenance = "Maintenance"
        case rentals = "Rentals"
        case inspections = "Inspections"
    }

    private func inv(_ key: String) -> String {
        localizationService.localizedString(key, table: "inventory")
    }

    private func tabTitle(_ tab: DetailTab) -> String {
        switch tab {
        case .overview:
            return inv("details")
        case .history:
            return inv("tabHistory")
        case .maintenance:
            return "ui_inventory_maintenance".localized
        case .rentals:
            return inv("rentalDetails")
        case .inspections:
            return "ui_inventory_inspection".localized
        }
    }
    
    private var mutationsEnabled: Bool { !viewModel.remoteStale }

    var body: some View {
        NavigationView {
            VStack(spacing: 0) {
                if viewModel.remoteStale {
                    Text(inv("staleBanner"))
                        .font(.footnote)
                        .foregroundStyle(.orange)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.horizontal)
                        .padding(.vertical, 8)
                        .background(Color.orange.opacity(0.12))
                }
                // Header with photo carousel
                headerSection
                
                // Tab selector
                tabSelector
                
                // Tab content
                tabContent
            }
            .navigationTitle(item.displayName)
            .task { await viewModel.loadInspections() }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Menu {
                        if currentItem.status == .issued {
                            Button(action: { Task { await checkInItem() } }) {
                                Label(inv("checkIn"), systemImage: "arrow.down.circle")
                            }
                            .disabled(!mutationsEnabled)
                        } else if currentItem.status == .available {
                            Button(action: { showCheckout = true }) {
                                Label("ui_inventory_check_out".localized, systemImage: "arrow.up.circle")
                            }
                            .disabled(!mutationsEnabled)
                        }
                        
                        Button(action: { showInspection = true }) {
                            Label("ui_inventory_inspection".localized, systemImage: "checkmark.shield")
                        }
                        .disabled(!mutationsEnabled)
                        
                        Button(action: { showEdit = true }) {
                            Label("ui_feed_edit".localized, systemImage: "pencil")
                        }
                        .disabled(!mutationsEnabled)
                        
                        Divider()
                        
                        Button(role: .destructive, action: {
                            Task { await deleteItem() }
                        }) {
                            Label("ui_inventory_delete".localized, systemImage: "trash")
                        }
                        .disabled(isDeleting || !mutationsEnabled)
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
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
            .sheet(isPresented: $showEdit) {
                AddEditItemView(item: item, viewModel: viewModel)
            }
            .sheet(isPresented: $showCheckout) {
                CheckoutView(items: [item], viewModel: viewModel)
            }
            .sheet(isPresented: $showInspection) {
                InspectionView(item: item, viewModel: viewModel)
            }
            .sheet(isPresented: $showCreateTicket) {
                CreateMaintenanceTicketView(viewModel: viewModel, preselectedGearItemId: item.id)
            }
        }
    }

    /// Prefer live VM row so check-in updates status without a stale `let item` snapshot.
    private var currentItem: GearItem {
        viewModel.gearItems.first(where: { $0.id == item.id }) ?? item
    }

    private func checkInItem() async {
        do {
            try await viewModel.checkInItem(item.id)
        } catch {
            actionError = NetworkError.userFacingMessage(error)
        }
    }

    private func deleteItem() async {
        guard !isDeleting else { return }
        isDeleting = true
        defer { isDeleting = false }
        do {
            try await viewModel.deleteGearItem(item.id)
            dismiss()
        } catch {
            actionError = NetworkError.userFacingMessage(error)
        }
    }
    
    // MARK: - Header Section
    private var headerSection: some View {
        VStack(spacing: 0) {
            // Photo carousel
            if !item.photos.isEmpty {
                TabView {
                    ForEach(item.photos, id: \.self) { photoUrl in
                        AsyncImage(url: URL(string: photoUrl)) { image in
                            image
                                .resizable()
                                .aspectRatio(contentMode: .fill)
                        } placeholder: {
                            Color.gray.opacity(0.3)
                        }
                    }
                }
                .tabViewStyle(.page)
                .frame(height: 250)
            } else {
                Color.gray.opacity(0.3)
                    .frame(height: 250)
                    .overlay(
                        Image(systemName: "photo")
                            .font(.system(size: 50))
                            .foregroundColor(.secondary)
                    )
            }
            
            // Status and condition badges
            HStack {
                StatusBadge(status: currentItem.status)
                ConditionBadge(condition: currentItem.condition)
                
                if item.isInspectionOverdue {
                    Label("ui_inventory_inspection_overdue".localized, systemImage: "exclamationmark.triangle.fill")
                        .font(.caption)
                        .foregroundColor(.red)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(Color.red.opacity(0.1))
                        .cornerRadius(8)
                }
                
                Spacer()
            }
            .padding()
            .background(Color(.systemBackground))
        }
    }
    
    // MARK: - Tab Selector
    private var tabSelector: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 0) {
                ForEach(DetailTab.allCases, id: \.self) { tab in
                    Button(action: { selectedTab = tab }) {
                        VStack(spacing: 4) {
                            Text(tabTitle(tab))
                                .font(.subheadline)
                                .fontWeight(selectedTab == tab ? .semibold : .regular)
                            
                            Rectangle()
                                .fill(selectedTab == tab ? Color.blue : Color.clear)
                                .frame(height: 2)
                        }
                        .foregroundColor(selectedTab == tab ? .blue : .secondary)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                    }
                }
            }
        }
        .background(Color(.systemGray6))
    }
    
    // MARK: - Tab Content
    @ViewBuilder
    private var tabContent: some View {
        ScrollView {
            switch selectedTab {
            case .overview:
                overviewTab
            case .history:
                historyTab
            case .maintenance:
                maintenanceTab
            case .rentals:
                rentalsTab
            case .inspections:
                inspectionsTab
            }
        }
    }
    
    // MARK: - Overview Tab
    private var overviewTab: some View {
        let item = currentItem
        return VStack(alignment: .leading, spacing: 20) {
            // Basic Information
            SectionView(title: inv("basicInformation")) {
                ItemInfoRow(label: inv("category"), value: item.category.displayName)
                if let manufacturer = item.manufacturer, !manufacturer.isEmpty {
                    ItemInfoRow(label: inv("manufacturer"), value: manufacturer)
                }
                if let model = item.model, !model.isEmpty {
                    ItemInfoRow(label: inv("model"), value: model)
                }
                if let size = item.size, !size.isEmpty {
                    ItemInfoRow(label: inv("size"), value: size)
                }
                if let serialNumber = item.serialNumber, !serialNumber.isEmpty {
                    ItemInfoRow(label: inv("serialNumber"), value: serialNumber)
                }
                if let barcode = item.barcode {
                    ItemInfoRow(label: inv("barcode"), value: barcode)
                }
                if let qrCode = item.qrCode {
                    ItemInfoRow(label: inv("qrCode"), value: qrCode)
                }
            }
            
            // Location & Responsibility
            SectionView(title: inv("locationResponsibility")) {
                ItemInfoRow(label: inv("location"), value: item.locationName ?? inv("notAssigned"))
                ItemInfoRow(label: inv("recipient"), value: item.responsibleUserName ?? inv("notAssigned"))
            }
            
            // Purchase Information
            if item.purchaseDate != nil || item.supplier != nil {
                SectionView(title: inv("purchaseInformation")) {
                    if let purchaseDate = item.purchaseDate {
                        ItemInfoRow(label: inv("purchaseDate"), value: formatDate(purchaseDate))
                    }
                    if let supplier = item.supplier, !supplier.isEmpty {
                        ItemInfoRow(label: inv("supplier"), value: supplier)
                    }
                    if let price = item.purchasePrice {
                        ItemInfoRow(label: inv("purchasePrice"), value: String(format: "%.2f", price))
                    }
                    if let warranty = item.warrantyExpiresAt {
                        ItemInfoRow(label: inv("dueDate"), value: formatDate(warranty))
                    }
                }
            }
            
            // Technical Details
            if item.productionYear != nil || item.maxPressure != nil || item.material != nil {
                SectionView(title: inv("technicalDetails")) {
                    if let year = item.productionYear {
                        ItemInfoRow(label: inv("productionYear"), value: "\(year)")
                    }
                    if let pressure = item.maxPressure {
                        ItemInfoRow(label: inv("maxPressureBar"), value: "\(pressure) bar")
                    }
                    if let material = item.material, !material.isEmpty {
                        ItemInfoRow(label: inv("material"), value: material)
                    }
                }
            }
            
            if item.lastInspectionDate != nil || item.nextInspectionDate != nil || item.inspectionIntervalDays != nil {
            SectionView(title: inv("inspectionSchedule")) {
                if let lastInspection = item.lastInspectionDate {
                    ItemInfoRow(label: inv("inspection"), value: formatDate(lastInspection))
                }
                
                if let nextInspection = item.nextInspectionDate {
                    HStack {
                        Text("ui_inventory_next_inspection".localized)
                            .foregroundColor(.secondary)
                        Spacer()
                        VStack(alignment: .trailing, spacing: 4) {
                            Text(formatDate(nextInspection))
                            if item.isInspectionOverdue {
                                Text("ui_inventory_overdue".localized)
                                    .font(.caption2)
                                    .fontWeight(.bold)
                                    .foregroundColor(.red)
                            } else if let days = item.daysUntilInspection {
                                Text("\(days) \(localizationService.localizedString("days", table: "common"))")
                                    .font(.caption)
                                    .foregroundColor(days <= 30 ? .orange : .secondary)
                            }
                        }
                    }
                }
                
                if let interval = item.inspectionIntervalDays {
                    ItemInfoRow(label: inv("inspectionIntervalDays"), value: "\(interval) \(localizationService.localizedString("days", table: "common"))")
                }
            }
            }
            
            // Notes
            if let notes = item.notes, !notes.isEmpty {
                SectionView(title: inv("notes")) {
                    Text(notes)
                        .font(.body)
                }
            }
            
            // Tags
            if !item.tags.isEmpty {
                SectionView(title: inv("tags")) {
                    FlowLayout(items: item.tags) { tag in
                        Text(tag)
                            .font(.caption)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 4)
                            .background(Color.blue.opacity(0.1))
                            .foregroundColor(.blue)
                            .cornerRadius(8)
                    }
                }
            }
        }
        .padding()
    }
    
    // MARK: - History Tab
    private var historyEntries: [GearHistoryEntry] {
        var rows: [GearHistoryEntry] = []
        for inspection in viewModel.inspections where inspection.gearItemId == item.id {
            rows.append(
                GearHistoryEntry(
                    id: "inspection-\(inspection.id)",
                    title: inv("inspection"),
                    detail: inspection.result.displayName,
                    person: inspection.performedByName,
                    date: inspection.date
                )
            )
        }
        for checkout in viewModel.checkouts where checkout.gearItemIds.contains(item.id) {
            rows.append(
                GearHistoryEntry(
                    id: "checkout-\(checkout.id)",
                    title: inv("checkout_open"),
                    detail: checkout.issuedToName ?? checkout.issuedTo,
                    person: checkout.issuedByName,
                    date: checkout.createdAt
                )
            )
            if let returnedAt = checkout.returnedAt {
                rows.append(
                    GearHistoryEntry(
                        id: "return-\(checkout.id)",
                        title: inv("checkout_returned"),
                        detail: checkout.issuedToName ?? checkout.issuedTo,
                        person: checkout.issuedByName,
                        date: returnedAt
                    )
                )
            }
        }
        for ticket in viewModel.maintenanceTickets where ticket.gearItemId == item.id {
            rows.append(
                GearHistoryEntry(
                    id: "ticket-\(ticket.id)",
                    title: ticket.title,
                    detail: ticket.status.displayName,
                    person: ticket.initiatedByName,
                    date: ticket.openedAt
                )
            )
        }
        if let inspected = currentItem.lastInspectionDate,
           !rows.contains(where: { $0.id.hasPrefix("inspection-") }) {
            rows.append(
                GearHistoryEntry(
                    id: "last-inspection",
                    title: inv("inspection"),
                    detail: nil,
                    person: nil,
                    date: inspected
                )
            )
        }
        return rows.sorted { $0.date > $1.date }
    }

    private var historyTab: some View {
        VStack(alignment: .leading, spacing: 16) {
            if historyEntries.isEmpty {
                Text("ui_inventory_no_history_available".localized)
                    .foregroundColor(.secondary)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding()
            } else {
                ForEach(historyEntries) { entry in
                    HistoryRow(
                        title: entry.title,
                        detail: entry.detail,
                        person: entry.person,
                        date: entry.date
                    )
                }
            }
        }
        .padding()
    }
    
    // MARK: - Maintenance Tab
    private var maintenanceTab: some View {
        VStack(alignment: .leading, spacing: 16) {
            let itemTickets = viewModel.maintenanceTickets.filter { $0.gearItemId == item.id }
            
            if itemTickets.isEmpty {
                VStack(spacing: 16) {
                    Text("ui_inventory_no_maintenance_tickets".localized)
                        .foregroundColor(.secondary)
                    
                    Button(action: { showCreateTicket = true }) {
                        Label("ui_inventory_create_maintenance_ticket".localized, systemImage: "wrench.and.screwdriver")
                            .padding()
                            .background(Color.blue)
                            .foregroundColor(.white)
                            .cornerRadius(10)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding()
            } else {
                ForEach(itemTickets) { ticket in
                    MaintenanceTicketRow(ticket: ticket)
                }

                Button(action: { showCreateTicket = true }) {
                    Label("ui_inventory_create_maintenance_ticket".localized, systemImage: "wrench.and.screwdriver")
                        .frame(maxWidth: .infinity)
                        .padding()
                        .background(Color.blue.opacity(0.12))
                        .foregroundColor(.blue)
                        .cornerRadius(10)
                }
            }
        }
        .padding()
    }
    
    // MARK: - Rentals Tab
    private var rentalsTab: some View {
        VStack(alignment: .leading, spacing: 16) {
            let itemCheckouts = viewModel.checkouts.filter { $0.gearItemIds.contains(item.id) }
            
            if itemCheckouts.isEmpty {
                Text("ui_inventory_no_rental_history".localized)
                    .foregroundColor(.secondary)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding()
            } else {
                ForEach(itemCheckouts.sorted(by: { $0.createdAt > $1.createdAt })) { checkout in
                    CheckoutRow(checkout: checkout)
                }
            }
        }
        .padding()
    }
    
    // MARK: - Inspections Tab
    private var inspectionsTab: some View {
        VStack(alignment: .leading, spacing: 16) {
            let itemInspections = viewModel.inspections.filter { $0.gearItemId == item.id }
            
            if itemInspections.isEmpty {
                VStack(spacing: 16) {
                    Text("ui_inventory_no_inspections_yet".localized)
                        .foregroundColor(.secondary)
                    
                    Button(action: { showInspection = true }) {
                        Label("ui_inventory_start_inspection".localized, systemImage: "checkmark.shield")
                            .padding()
                            .background(Color.blue)
                            .foregroundColor(.white)
                            .cornerRadius(10)
                    }
                }
                .frame(maxWidth: .infinity)
                .padding()
            } else {
                ForEach(itemInspections.sorted(by: { $0.date > $1.date })) { inspection in
                    InspectionRow(inspection: inspection)
                }
            }
        }
        .padding()
    }
    
    private func formatDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter.string(from: date)
    }
}

// MARK: - Supporting Views
struct SectionView<Content: View>: View {
    let title: String
    let content: Content
    
    init(title: String, @ViewBuilder content: () -> Content) {
        self.title = title
        self.content = content()
    }
    
    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title)
                .font(.headline)
                .foregroundColor(.primary)
            
            VStack(alignment: .leading, spacing: 8) {
                content
            }
            .padding()
            .background(Color(.systemGray6))
            .cornerRadius(10)
        }
    }
}

struct ItemInfoRow: View {
    let label: String
    let value: String
    
    var body: some View {
        HStack {
            Text(label)
                .foregroundColor(.secondary)
            Spacer()
            Text(value)
                .fontWeight(.medium)
        }
    }
}

private struct GearHistoryEntry: Identifiable {
    let id: String
    let title: String
    let detail: String?
    let person: String?
    let date: Date
}

struct HistoryRow: View {
    let title: String
    let detail: String?
    let person: String?
    let date: Date
    
    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            Circle()
                .fill(Color.blue)
                .frame(width: 8, height: 8)
                .padding(.top, 6)
            
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.headline)
                
                if let detail, !detail.isEmpty {
                    Text(detail)
                        .font(.subheadline)
                        .foregroundColor(.secondary)
                }
                
                HStack {
                    if let person, !person.isEmpty {
                        Text(person)
                            .font(.caption)
                            .foregroundColor(.secondary)
                    }
                    
                    Text(formatDate(date))
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
            }
            
            Spacer()
        }
        .padding()
        .background(Color(.systemGray6))
        .cornerRadius(10)
    }
    
    private func formatDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.dateStyle = .short
        formatter.timeStyle = .short
        return formatter.string(from: date)
    }
}

struct MaintenanceTicketRow: View {
    let ticket: MaintenanceTicket
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(ticket.title)
                    .font(.headline)
                Spacer()
                Text(ticket.status.displayName)
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(statusColor.opacity(0.2))
                    .foregroundColor(statusColor)
                    .cornerRadius(8)
            }
            
            Text(ticket.description)
                .font(.subheadline)
                .foregroundColor(.secondary)
                .lineLimit(2)
            
            HStack {
                Label(ticket.priority.displayName, systemImage: "exclamationmark.circle")
                    .font(.caption)
                Spacer()
                Text(formatDate(ticket.openedAt))
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding()
        .background(Color(.systemGray6))
        .cornerRadius(10)
    }
    
    private var statusColor: Color {
        switch ticket.status {
        case .open: return .blue
        case .inProgress: return .orange
        case .awaitingParts: return .yellow
        case .completed, .closed: return .green
        case .cancelled: return .gray
        }
    }
    
    private func formatDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.dateStyle = .short
        return formatter.string(from: date)
    }
}

struct CheckoutRow: View {
    let checkout: Checkout
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(checkout.issuedToName ?? "unknown".localized)
                    .font(.headline)
                Spacer()
                Text(checkout.status.displayName)
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(statusColor.opacity(0.2))
                    .foregroundColor(statusColor)
                    .cornerRadius(8)
            }
            
            HStack {
                Text("\("ui_label_due".localized): \(formatDate(checkout.dueDate))")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                
                if checkout.isOverdue {
                    Text("ui_inventory_overdue".localized)
                        .font(.caption2)
                        .fontWeight(.bold)
                        .foregroundColor(.red)
                }
            }
        }
        .padding()
        .background(Color(.systemGray6))
        .cornerRadius(10)
    }
    
    private var statusColor: Color {
        switch checkout.status {
        case .open: return checkout.isOverdue ? .red : .blue
        case .returned: return .green
        case .overdue: return .red
        case .lost: return .red
        case .cancelled: return .gray
        }
    }
    
    private func formatDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.dateStyle = .short
        return formatter.string(from: date)
    }
}

struct InspectionRow: View {
    let inspection: Inspection
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(formatDate(inspection.date))
                    .font(.headline)
                Spacer()
                Text(inspection.result.displayName)
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(resultColor.opacity(0.2))
                    .foregroundColor(resultColor)
                    .cornerRadius(8)
            }
            
            if let performedBy = inspection.performedByName {
                Text("\("ui_label_by".localized): \(performedBy)")
                    .font(.subheadline)
                    .foregroundColor(.secondary)
            }
            
            if let notes = inspection.notes {
                Text(notes)
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .lineLimit(2)
            }
        }
        .padding()
        .background(Color(.systemGray6))
        .cornerRadius(10)
    }
    
    private var resultColor: Color {
        switch inspection.result {
        case .passed: return .green
        case .failed: return .red
        case .conditional: return .orange
        }
    }
    
    private func formatDate(_ date: Date) -> String {
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        return formatter.string(from: date)
    }
}

// MARK: - Flow Layout
struct FlowLayout: View {
    let items: [String]
    let content: (String) -> AnyView
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            GeometryReader { geometry in
                self.generateContent(in: geometry)
            }
        }
    }
    
    private func generateContent(in geometry: GeometryProxy) -> some View {
        var width = CGFloat.zero
        var height = CGFloat.zero
        
        return ZStack(alignment: .topLeading) {
            ForEach(items, id: \.self) { item in
                content(item)
                    .padding(.trailing, 4)
                    .padding(.bottom, 4)
                    .alignmentGuide(.leading, computeValue: { d in
                        if abs(width - d.width) > geometry.size.width {
                            width = 0
                            height -= d.height
                        }
                        let result = width
                        if item == items.last {
                            width = 0
                        } else {
                            width -= d.width
                        }
                        return result
                    })
                    .alignmentGuide(.top, computeValue: { _ in
                        let result = height
                        if item == items.last {
                            height = 0
                        }
                        return result
                    })
            }
        }
    }
}

extension FlowLayout {
    init(items: [String], @ViewBuilder content: @escaping (String) -> some View) {
        self.items = items
        self.content = { AnyView(content($0)) }
    }
}

#Preview {
    let viewModel = InventoryViewModel()
    let sampleItem = GearItem(
        id: "1",
        diveCenterId: "dc1",
        name: "Regulator Set",
        category: .regulator,
        manufacturer: "Scubapro",
        model: "MK25",
        status: .available,
        condition: .good
    )
    return ItemDetailView(item: sampleItem, viewModel: viewModel)
}
