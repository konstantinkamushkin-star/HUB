//
//  ReportsView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI

struct ReportsView: View {
    @StateObject private var viewModel = InventoryViewModel()
    @State private var selectedReport: ReportType?
    @State private var exportMessage: String?

    enum ReportType: String, CaseIterable {
        case usage = "Usage Report"
        case maintenance = "Maintenance Costs"
        case inspections = "Inspection Compliance"
        case roi = "ROI Analysis"

        var icon: String {
            switch self {
            case .usage: return "chart.line.uptrend.xyaxis"
            case .maintenance: return "dollarsign.circle"
            case .inspections: return "checkmark.shield"
            case .roi: return "chart.bar"
            }
        }

        var titleKey: String {
            switch self {
            case .usage: return "ui_inventory_usage_report"
            case .maintenance: return "ui_inventory_maintenance_costs"
            case .inspections: return "ui_inventory_inspection_compliance"
            case .roi: return "ui_inventory_roi_analysis"
            }
        }
    }

    var body: some View {
        List {
            Section("ui_available_reports".localized) {
                ForEach(ReportType.allCases, id: \.self) { reportType in
                    NavigationLink(destination: reportDetailView(for: reportType)) {
                        HStack {
                            Image(systemName: reportType.icon)
                                .foregroundColor(.blue)
                                .frame(width: 30)

                            Text(reportType.titleKey.localized)
                        }
                    }
                }
            }

            Section("ui_export_options".localized) {
                Button {
                    exportMessage = exportCSV()
                } label: {
                    Label("ui_inventory_export_all_data_csv".localized, systemImage: "square.and.arrow.up")
                }

                Button {
                    exportMessage = exportSummaryText()
                } label: {
                    Label("ui_inventory_export_all_data_pdf".localized, systemImage: "doc.text")
                }
            }
        }
        .navigationTitle("ui_inventory_reports".localized)
        .task { await viewModel.loadAllData() }
        .alert(
            "ui_inventory_reports".localized,
            isPresented: Binding(
                get: { exportMessage != nil },
                set: { if !$0 { exportMessage = nil } }
            )
        ) {
            Button("ok".localized, role: .cancel) { exportMessage = nil }
        } message: {
            Text(exportMessage ?? "")
        }
    }

    @ViewBuilder
    private func reportDetailView(for type: ReportType) -> some View {
        switch type {
        case .usage:
            UsageReportView(viewModel: viewModel)
        case .maintenance:
            MaintenanceCostReportView(viewModel: viewModel)
        case .inspections:
            InspectionComplianceReportView(viewModel: viewModel)
        case .roi:
            ROIReportView(viewModel: viewModel)
        }
    }

    private func exportCSV() -> String {
        let rows = viewModel.gearItems.filter { !$0.isDeleted }
        var csv = "id,name,category,status,condition,purchasePrice,lastInspection,nextInspection\n"
        for item in rows {
            let price = item.purchasePrice.map { String($0) } ?? ""
            let last = item.lastInspectionDate.map { ISO8601DateFormatter().string(from: $0) } ?? ""
            let next = item.nextInspectionDate.map { ISO8601DateFormatter().string(from: $0) } ?? ""
            csv += "\(item.id),\"\(item.name)\",\(item.category.rawValue),\(item.status.rawValue),\(item.condition.rawValue),\(price),\(last),\(next)\n"
        }
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("divehub-inventory-\(Int(Date().timeIntervalSince1970)).csv")
        do {
            try csv.write(to: url, atomically: true, encoding: .utf8)
            SharePresenter.present(items: [url])
            return String(format: invReport("reportCsvSharedFormat"), rows.count)
        } catch {
            return error.localizedDescription
        }
    }

    private func exportSummaryText() -> String {
        let active = viewModel.gearItems.filter { !$0.isDeleted }
        let overdue = active.filter(\.isInspectionOverdue).count
        let maintenanceCost = viewModel.maintenanceTickets.compactMap { $0.actualCost ?? $0.estimatedCost }.reduce(0, +)
        let text = """
        \(invReport("reportSummaryTitle"))
        \(String(format: invReport("reportSummaryItems"), active.count))
        \(String(format: invReport("reportSummaryOpenCheckouts"), viewModel.checkouts.filter { $0.status == .open || $0.status == .overdue }.count))
        \(String(format: invReport("reportSummaryInspectionOverdue"), overdue))
        \(String(format: invReport("reportSummaryMaintenance"), String(format: "%.2f", maintenanceCost)))
        """
        SharePresenter.present(items: [text])
        return invReport("reportSummaryShared")
    }
}

struct UsageReportView: View {
    @ObservedObject var viewModel: InventoryViewModel

    private var openCheckouts: [Checkout] {
        viewModel.checkouts.filter { $0.status == .open || $0.status == .overdue }
    }

    private var returnedCheckouts: [Checkout] {
        viewModel.checkouts.filter { $0.status == .returned }
    }

    var body: some View {
        List {
            Section("ui_inventory_usage_report".localized) {
                reportRow(invReport("reportOpenOverdue"), "\(openCheckouts.count)")
                reportRow(invReport("reportReturned"), "\(returnedCheckouts.count)")
                reportRow(invReport("reportUniqueCheckedOut"), "\(Set(openCheckouts.flatMap(\.gearItemIds)).count)")
            }
            if !openCheckouts.isEmpty {
                Section(invReport("reportOpenSection")) {
                    ForEach(openCheckouts.prefix(40)) { checkout in
                        VStack(alignment: .leading, spacing: 4) {
                            Text(checkout.issuedToName ?? checkout.issuedTo)
                                .font(.headline)
                            Text(String(format: invReport("reportItemsDueFormat"), checkout.gearItemIds.count, checkout.dueDate.formatted(date: .abbreviated, time: .omitted)))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    }
                }
            }
        }
        .navigationTitle("ui_inventory_usage_report".localized)
        .task { await viewModel.loadAllData() }
    }
}

struct MaintenanceCostReportView: View {
    @ObservedObject var viewModel: InventoryViewModel

    private var tickets: [MaintenanceTicket] { viewModel.maintenanceTickets }

    private var totalActual: Double {
        tickets.compactMap(\.actualCost).reduce(0, +)
    }

    private var totalEstimated: Double {
        tickets.compactMap(\.estimatedCost).reduce(0, +)
    }

    var body: some View {
        List {
            Section("ui_inventory_maintenance_costs".localized) {
                reportRow(invReport("reportTickets"), "\(tickets.count)")
                reportRow(invReport("reportActualSpend"), String(format: "%.2f", totalActual))
                reportRow(invReport("reportEstimated"), String(format: "%.2f", totalEstimated))
                reportRow(
                    invReport("reportOpenInProgress"),
                    "\(tickets.filter { $0.status == .open || $0.status == .inProgress || $0.status == .awaitingParts }.count)"
                )
            }
            Section(invReport("reportTickets")) {
                ForEach(tickets.prefix(50)) { ticket in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(ticket.title).font(.headline)
                        Text(ticket.status.displayName)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        if let cost = ticket.actualCost ?? ticket.estimatedCost {
                            Text(String(format: "%.2f %@", cost, ticket.currency))
                                .font(.caption)
                        }
                    }
                }
            }
        }
        .navigationTitle("ui_inventory_maintenance_costs".localized)
        .task { await viewModel.loadAllData() }
    }
}

struct InspectionComplianceReportView: View {
    @ObservedObject var viewModel: InventoryViewModel

    private var active: [GearItem] { viewModel.gearItems.filter { !$0.isDeleted } }
    private var overdue: [GearItem] { active.filter(\.isInspectionOverdue) }
    private var soon: [GearItem] { active.filter { $0.inspectionExpiringSoon && !$0.isInspectionOverdue } }

    var body: some View {
        List {
            Section("ui_inventory_inspection_compliance".localized) {
                reportRow(invReport("reportActiveItems"), "\(active.count)")
                reportRow(invReport("reportOverdue"), "\(overdue.count)")
                reportRow(invReport("reportDueSoon"), "\(soon.count)")
                reportRow(
                    invReport("reportCompliance"),
                    active.isEmpty
                        ? "—"
                        : String(format: "%.0f%%", 100.0 * Double(active.count - overdue.count) / Double(active.count))
                )
            }
            if !overdue.isEmpty {
                Section(invReport("reportOverdue")) {
                    ForEach(overdue.prefix(40)) { item in
                        Text(item.displayName)
                    }
                }
            }
        }
        .navigationTitle("ui_inventory_inspection_compliance".localized)
        .task { await viewModel.loadAllData() }
    }
}

struct ROIReportView: View {
    @ObservedObject var viewModel: InventoryViewModel

    private var active: [GearItem] { viewModel.gearItems.filter { !$0.isDeleted } }

    private var purchaseTotal: Double {
        active.compactMap(\.purchasePrice).reduce(0, +)
    }

    private var maintenanceTotal: Double {
        viewModel.maintenanceTickets.compactMap { $0.actualCost ?? $0.estimatedCost }.reduce(0, +)
    }

    private var rentalPotential: Double {
        active.compactMap { $0.rentalPrice?.amount }.reduce(0, +)
    }

    var body: some View {
        List {
            Section("ui_inventory_roi_analysis".localized) {
                reportRow(invReport("reportFleetPurchase"), String(format: "%.2f", purchaseTotal))
                reportRow(invReport("reportMaintenanceSpend"), String(format: "%.2f", maintenanceTotal))
                reportRow(invReport("reportListedRental"), String(format: "%.2f", rentalPotential))
                reportRow(
                    invReport("reportMaintVsPurchase"),
                    purchaseTotal > 0
                        ? String(format: "%.1f%%", 100.0 * maintenanceTotal / purchaseTotal)
                        : "—"
                )
            }
        }
        .navigationTitle("ui_inventory_roi_analysis".localized)
        .task { await viewModel.loadAllData() }
    }
}

private func invReport(_ key: String) -> String {
    LocalizationService.shared.localizedString(key, table: "inventory")
}

private func reportRow(_ label: String, _ value: String) -> some View {
    HStack {
        Text(label)
        Spacer()
        Text(value).foregroundStyle(.secondary)
    }
}

#Preview {
    NavigationView {
        ReportsView()
    }
}
