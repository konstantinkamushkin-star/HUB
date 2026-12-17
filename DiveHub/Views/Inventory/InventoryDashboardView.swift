//
//  InventoryDashboardView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Charts

struct InventoryDashboardView: View {
    @EnvironmentObject private var viewModel: InventoryViewModel
    var onOpenList: () -> Void = {}
    var onOpenMaintenance: () -> Void = {}
    var onOpenReports: () -> Void = {}
    @StateObject private var localizationService = LocalizationService.shared
    @State private var showAddItem = false
    @State private var selectedLocationId: String?
    @State private var showWarnings = true
    
    var body: some View {
        ScrollView {
            VStack(spacing: 20) {
                if viewModel.remoteStale {
                    Text(
                        localizationService.localizedString("staleBanner", table: "inventory")
                    )
                    .font(.footnote)
                    .foregroundStyle(.orange)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(Color.orange.opacity(0.12))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                // Header with location selector
                headerSection
                
                // KPI Cards
                if let kpis = viewModel.kpis {
                    kpiSection(kpis: kpis)
                } else if viewModel.isLoading {
                    kpiLoadingSection
                }
                
                // Warnings Section
                if !viewModel.warnings.isEmpty {
                    warningsSection
                }
                
                // Quick Actions
                quickActionsSection
                    .disabled(viewModel.remoteStale)
                    .opacity(viewModel.remoteStale ? 0.45 : 1)
                
                // Charts Section
                chartsSection
            }
            .padding()
        }
        .navigationTitle("ui_inventory_inventory_dashboard".localized)
        .refreshable {
            await viewModel.loadAllData()
        }
        .task {
            await viewModel.loadAllData()
        }
        .sheet(isPresented: $showAddItem) {
            AddEditItemView(item: nil, viewModel: viewModel)
        }
        .alert("ui_logbook_error".localized, isPresented: .constant(viewModel.error != nil)) {
            Button("ok".localized) {
                viewModel.error = nil
            }
        } message: {
            if let error = viewModel.error {
                Text(NetworkError.userFacingMessage(error))
            }
        }
    }
    
    // MARK: - Header Section
    private var headerSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("ui_inventory_dive_center_inventory".localized)
                .font(.largeTitle)
                .fontWeight(.bold)
            
            // Location Picker
            if !viewModel.locations.isEmpty {
                Picker("ui_admin_location".localized, selection: $selectedLocationId) {
                    Text("ui_inventory_all_locations".localized).tag(nil as String?)
                    ForEach(viewModel.locations.filter { $0.isActive }) { location in
                        Text(location.name).tag(location.id as String?)
                    }
                }
                .pickerStyle(.menu)
                .onValueChange(of: selectedLocationId) { newValue in
                    viewModel.selectedLocationId = newValue
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
    
    private func invDash(_ key: String) -> String {
        localizationService.localizedString(key, table: "inventory")
    }

    private func openList(
        status: GearItem.GearStatus? = nil,
        condition: GearItem.GearCondition? = nil,
        overdue: Bool = false
    ) {
        viewModel.selectedStatus = status
        viewModel.selectedCondition = condition
        viewModel.filterInspectionOverdue = overdue
        onOpenList()
    }

    // MARK: - KPI Section
    private func kpiSection(kpis: InventoryKPIs) -> some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("ui_inventory_key_metrics".localized)
                .font(.title2)
                .fontWeight(.semibold)
            
            LazyVGrid(columns: [
                GridItem(.flexible()),
                GridItem(.flexible())
            ], spacing: 16) {
                KPICard(
                    title: invDash("kpiTotalItems"),
                    value: "\(kpis.totalItems)",
                    subtitle: String(format: invDash("kpiUniqueSkus"), kpis.uniqueSKUs),
                    color: .blue,
                    action: { openList() }
                )
                
                KPICard(
                    title: invDash("kpiAvailableNow"),
                    value: "\(kpis.availableNow)",
                    subtitle: invDash("kpiReadyToIssue"),
                    color: .green,
                    action: { openList(status: .available) }
                )
                
                KPICard(
                    title: invDash("kpiInMaintenance"),
                    value: "\(kpis.inMaintenance)",
                    subtitle: invDash("kpiBeingServiced"),
                    color: .orange,
                    action: { openList(status: .maintenance) }
                )
                
                KPICard(
                    title: invDash("kpiIssuedNow"),
                    value: "\(kpis.issuedNow)",
                    subtitle: invDash("kpiWithClients"),
                    color: .purple,
                    action: { openList(status: .issued) }
                )
                
                KPICard(
                    title: invDash("kpiInspectionOverdue"),
                    value: "\(kpis.inspectionOverdue)",
                    subtitle: invDash("kpiRequiresAttention"),
                    color: .red,
                    action: { openList(overdue: true) }
                )
                
                KPICard(
                    title: invDash("kpiNeedsService"),
                    value: "\(kpis.needsService)",
                    subtitle: invDash("kpiServiceRequired"),
                    color: .red,
                    action: { openList(condition: .needsService) }
                )
            }
        }
    }
    
    private var kpiLoadingSection: some View {
        VStack(alignment: .leading, spacing: 16) {
            Text("ui_inventory_key_metrics".localized)
                .font(.title2)
                .fontWeight(.semibold)
            
            LazyVGrid(columns: [
                GridItem(.flexible()),
                GridItem(.flexible())
            ], spacing: 16) {
                ForEach(0..<6) { _ in
                    RoundedRectangle(cornerRadius: 12)
                        .fill(Color.gray.opacity(0.2))
                        .frame(height: 100)
                        .shimmer()
                }
            }
        }
    }
    
    // MARK: - Warnings Section
    private var warningsSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("ui_inventory_warnings_alerts".localized)
                    .font(.title2)
                    .fontWeight(.semibold)
                
                Spacer()
                
                Button(action: { showWarnings.toggle() }) {
                    Image(systemName: showWarnings ? "chevron.up" : "chevron.down")
                }
            }
            
            if showWarnings {
                ForEach(viewModel.warnings.prefix(5)) { warning in
                    WarningRow(warning: warning)
                }
                
                if viewModel.warnings.count > 5 {
                    NavigationLink(invDash("kpiViewAllWarnings")) {
                        WarningsListView(warnings: viewModel.warnings)
                    }
                    .font(.subheadline)
                    .foregroundColor(.blue)
                }
            }
        }
        .padding()
        .background(Color(.systemBackground))
        .cornerRadius(12)
        .shadow(color: .black.opacity(0.1), radius: 5, x: 0, y: 2)
    }
    
    // MARK: - Quick Actions
    private var quickActionsSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("ui_shop_quick_actions".localized)
                .font(.title2)
                .fontWeight(.semibold)
            
            LazyVGrid(columns: [
                GridItem(.flexible()),
                GridItem(.flexible())
            ], spacing: 16) {
                InventoryQuickActionButton(
                    title: invDash("addItem"),
                    icon: "plus.circle.fill",
                    color: .green
                ) {
                    showAddItem = true
                }

                InventoryQuickActionButton(
                    title: "ui_inventory_inventory".localized,
                    icon: "tray.fill",
                    color: .blue
                ) {
                    onOpenList()
                }

                InventoryQuickActionButton(
                    title: "ui_inventory_maintenance".localized,
                    icon: "wrench.and.screwdriver.fill",
                    color: .orange
                ) {
                    onOpenMaintenance()
                }

                InventoryQuickActionButton(
                    title: "ui_inventory_reports".localized,
                    icon: "doc.text.fill",
                    color: .purple
                ) {
                    onOpenReports()
                }
            }
        }
    }
    
    // MARK: - Charts Section
    private var chartsSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("ui_inventory_trends".localized)
                .font(.title2)
                .fontWeight(.semibold)
            
            if let kpis = viewModel.kpis, !kpis.checkoutsLast30Days.isEmpty {
                Chart {
                    ForEach(kpis.checkoutsLast30Days, id: \.date) { dataPoint in
                        LineMark(
                            x: .value("Date", dataPoint.date, unit: .day),
                            y: .value("Count", dataPoint.count)
                        )
                        .foregroundStyle(.blue)
                    }
                }
                .frame(height: 200)
                .padding()
                .background(Color(.systemBackground))
                .cornerRadius(12)
            } else {
                Text("ui_inventory_no_data_available".localized)
                    .foregroundColor(.secondary)
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding()
            }
        }
    }
}

// MARK: - KPI Card
struct KPICard: View {
    let title: String
    let value: String
    let subtitle: String
    let color: Color
    let action: () -> Void
    
    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 8) {
                Text(title)
                    .font(.caption)
                    .foregroundColor(.secondary)
                
                Text(value)
                    .font(.title)
                    .fontWeight(.bold)
                    .foregroundColor(.primary)
                
                Text(subtitle)
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding()
            .background(color.opacity(0.1))
            .cornerRadius(12)
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(color.opacity(0.3), lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Warning Row
struct WarningRow: View {
    let warning: WarningItem
    
    var body: some View {
        HStack(spacing: 12) {
            // Severity indicator
            Circle()
                .fill(severityColor)
                .frame(width: 8, height: 8)
            
            VStack(alignment: .leading, spacing: 4) {
                Text(warning.title)
                    .font(.headline)
                
                Text(warning.message)
                    .font(.subheadline)
                    .foregroundColor(.secondary)
            }
            
            Spacer()
            
            Image(systemName: "chevron.right")
                .foregroundColor(.secondary)
                .font(.caption)
        }
        .padding(.vertical, 8)
        .padding(.horizontal, 12)
        .background(Color(.systemGray6))
        .cornerRadius(8)
    }
    
    private var severityColor: Color {
        switch warning.severity {
        case .critical: return .red
        case .high: return .orange
        case .medium: return .yellow
        case .low: return .blue
        }
    }
}

// MARK: - Quick Action Button
struct InventoryQuickActionButton: View {
    let title: String
    let icon: String
    let color: Color
    let action: () -> Void
    
    var body: some View {
        Button(action: action) {
            VStack(spacing: 8) {
                Image(systemName: icon)
                    .font(.title)
                    .foregroundColor(color)
                
                Text(title)
                    .font(.caption)
                    .foregroundColor(.primary)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding()
            .background(Color(.systemBackground))
            .cornerRadius(12)
            .shadow(color: .black.opacity(0.1), radius: 5, x: 0, y: 2)
        }
    }
}

// MARK: - Shimmer Effect
extension View {
    func shimmer() -> some View {
        self.modifier(ShimmerModifier())
    }
}

struct ShimmerModifier: ViewModifier {
    @State private var phase: CGFloat = 0
    
    func body(content: Content) -> some View {
        content
            .overlay(
                GeometryReader { geometry in
                    LinearGradient(
                        gradient: Gradient(colors: [
                            Color.clear,
                            Color.white.opacity(0.3),
                            Color.clear
                        ]),
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                    .frame(width: geometry.size.width * 2)
                    .offset(x: -geometry.size.width + phase * geometry.size.width * 2)
                }
            )
            .onAppear {
                withAnimation(.linear(duration: 1.5).repeatForever(autoreverses: false)) {
                    phase = 1
                }
            }
    }
}

// MARK: - Warnings List View
struct WarningsListView: View {
    let warnings: [WarningItem]
    
    var body: some View {
        List {
            ForEach(warnings) { warning in
                WarningRow(warning: warning)
            }
        }
        .navigationTitle("ui_inventory_all_warnings".localized)
    }
}

#Preview {
    NavigationView {
        InventoryDashboardView()
    }
    .environmentObject(InventoryViewModel())
}
