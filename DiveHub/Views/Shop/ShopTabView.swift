//
//  ShopTabView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Combine

struct ShopTabView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @StateObject private var authService = AuthenticationService.shared
    @State private var selectedTab = 0
    @State private var deepLinkMyBookings: DeepLinkBookingNav?
    @State private var deepLinkAdminBookings: DeepLinkBookingNav?
    @State private var deepLinkChatConversation: ChatConversation?
    @State private var deepLinkChatPeer: DeepLinkChatPeer?

    private struct DeepLinkBookingNav: Identifiable {
        let id = UUID()
        let bookingId: String?
    }

    private struct DeepLinkChatPeer: Identifiable {
        let id = UUID()
        let peerType: String
        let peerId: String
    }

    var body: some View {
        TabView(selection: $selectedTab) {
            ShopDashboardView()
                .tabItem {
                    Label("ui_shop_dashboard".localized, systemImage: "house.fill")
                }
                .tag(0)
            
            ShopsManagementView()
                .tabItem {
                    Label("ui_shop_my_shop".localized, systemImage: "storefront")
                }
                .tag(1)
            
            ShopProductsView()
                .tabItem {
                    Label("ui_shop_products".localized, systemImage: "cube.box")
                }
                .tag(2)
            
            ShopOrdersView()
                .tabItem {
                    Label("ui_shop_orders".localized, systemImage: "cart")
                }
                .tag(3)
            
            ShopAnalyticsView()
                .tabItem {
                    Label("ui_shop_analytics".localized, systemImage: "chart.bar")
                }
                .tag(4)
            
            ProfileTabView()
                .tabItem {
                    Label(localizationService.localizedString("profile"), systemImage: "person.circle")
                }
                .tag(5)
        }
        .accentColor(.divePrimary)
        .onReceive(NotificationCenter.default.publisher(for: .diveHubOpenURL)) { note in
            guard let url = note.object as? URL else { return }
            if handleDiveHubDeepLink(url) {
                DiveHubDeepLinkBus.acknowledge(url)
            }
        }
        .onAppear {
            if let url = DiveHubDeepLinkBus.peekPending(), handleDiveHubDeepLink(url) {
                DiveHubDeepLinkBus.acknowledge(url)
            }
        }
        .sheet(item: $deepLinkMyBookings) { nav in
            NavigationStack {
                MyBookingsView(initialBookingId: nav.bookingId)
            }
        }
        .sheet(item: $deepLinkAdminBookings) { nav in
            NavigationStack {
                BookingManagementView(initialBookingId: nav.bookingId)
            }
        }
        .sheet(item: $deepLinkChatConversation) { conversation in
            NavigationStack {
                ChatDetailView(conversation: conversation)
            }
        }
        .sheet(item: $deepLinkChatPeer) { peer in
            NavigationStack {
                BusinessChatLaunchView(
                    peerType: peer.peerType,
                    peerId: peer.peerId,
                    title: localizationService.localizedString("messages", table: "common")
                )
            }
        }
    }

    private func bookingIdQuery(_ url: URL) -> String? {
        guard let raw = URLComponents(url: url, resolvingAgainstBaseURL: false)?
            .queryItems?
            .first(where: { $0.name.lowercased() == "bookingid" })?
            .value?
            .trimmingCharacters(in: .whitespacesAndNewlines),
              !raw.isEmpty else { return nil }
        return raw
    }

    @discardableResult
    private func handleDiveHubDeepLink(_ url: URL) -> Bool {
        let host = (url.host ?? "").lowercased()
        switch host {
        case "bookings":
            selectedTab = 5
            deepLinkMyBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        case "admin_bookings":
            // Dual-role shop staff who also manage a center (rare) — open admin list.
            deepLinkAdminBookings = DeepLinkBookingNav(bookingId: bookingIdQuery(url))
            return true
        case "chat":
            selectedTab = 5
            let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)
            let conversationId = comps?.queryItems?.first(where: { $0.name.lowercased() == "conversationid" })?.value?
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let peerId = comps?.queryItems?.first(where: { $0.name == "peerId" })?.value?
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let peerType = comps?.queryItems?.first(where: { $0.name == "peerType" })?.value?
                .trimmingCharacters(in: .whitespacesAndNewlines) ?? "user"
            if let conversationId, !conversationId.isEmpty {
                deepLinkChatConversation = ChatConversation.deepLinkStub(id: conversationId)
            } else if let peerId, !peerId.isEmpty {
                deepLinkChatPeer = DeepLinkChatPeer(peerType: peerType.isEmpty ? "user" : peerType, peerId: peerId)
            }
            return true
        default:
            // Leave pending for a capable shell; do not ack unknown hosts.
            return false
        }
    }
}

struct ShopDashboardView: View {
    @StateObject private var viewModel = ShopDashboardViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        NavigationView {
            ScrollView {
                VStack(spacing: 20) {
                    // Stats Cards
                    LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 16) {
                        ShopStatCard(
                            title: "ui_shop_total_orders".localized,
                            value: "\(viewModel.stats.totalOrders)",
                            icon: "cart",
                            color: .blue
                        )
                        ShopStatCard(
                            title: "ui_shop_pending_orders".localized,
                            value: "\(viewModel.stats.pendingOrders)",
                            icon: "clock",
                            color: .orange
                        )
                        ShopStatCard(
                            title: "ui_shop_today_revenue".localized,
                            value: String(format: "$%.0f", viewModel.stats.todayRevenue),
                            icon: "dollarsign.circle",
                            color: .green
                        )
                        ShopStatCard(
                            title: "ui_shop_total_products".localized,
                            value: "\(viewModel.stats.totalProducts)",
                            icon: "cube.box",
                            color: .purple
                        )
                    }
                    .padding()
                    
                    // Quick Actions
                    Section(header: Text("ui_shop_quick_actions".localized)
                        .font(.headline)
                        .padding(.horizontal)) {
                        LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 16) {
                            QuickActionButton(
                                title: "ui_shop_my_shop".localized,
                                icon: "storefront",
                                destination: AnyView(ShopsManagementView())
                            )
                            QuickActionButton(
                                title: "ui_shop_products".localized,
                                icon: "cube.box",
                                destination: AnyView(ShopProductsView())
                            )
                            QuickActionButton(
                                title: "ui_shop_orders".localized,
                                icon: "cart",
                                destination: AnyView(ShopOrdersView())
                            )
                            QuickActionButton(
                                title: "ui_shop_analytics".localized,
                                icon: "chart.bar",
                                destination: AnyView(ShopAnalyticsView())
                            )
                        }
                        .padding(.horizontal)
                    }
                }
            }
            .navigationTitle("ui_shop_shop_dashboard".localized)
            .onAppear {
                Task {
                    await viewModel.loadStats()
                }
            }
        }
    }
}

struct ShopStatCard: View {
    let title: String
    let value: String
    let icon: String
    let color: Color
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Image(systemName: icon)
                    .font(.title2)
                    .foregroundColor(color)
                Spacer()
            }
            Text(value)
                .font(.title)
                .fontWeight(.bold)
            Text(title)
                .font(.caption)
                .foregroundColor(.secondary)
        }
        .padding()
        .background(Color(.systemGray6))
        .cornerRadius(12)
    }
}

struct QuickActionButton: View {
    let title: String
    let icon: String
    let destination: AnyView
    
    var body: some View {
        NavigationLink(destination: destination) {
            VStack(spacing: 8) {
                Image(systemName: icon)
                    .font(.title2)
                    .foregroundColor(.divePrimary)
                
                Text(title)
                    .font(.subheadline)
                    .foregroundColor(.primary)
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity, minHeight: 90)
            .padding(.horizontal, 8)
            .background(Color(.systemGray6))
            .cornerRadius(12)
        }
        .buttonStyle(.plain)
    }
}

struct ShopProductsView: View {
    @StateObject private var viewModel = ShopProductsViewModel()
    @State private var showingAddProduct = false
    
    var body: some View {
        NavigationView {
            VStack {
                if let errorMessage = viewModel.errorMessage, !errorMessage.isEmpty {
                    Text(errorMessage)
                        .font(.subheadline)
                        .foregroundColor(.red)
                        .multilineTextAlignment(.center)
                        .padding()
                }
                
                if viewModel.isLoading && viewModel.products.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if viewModel.products.isEmpty {
                    VStack(spacing: 16) {
                        Image(systemName: "cube.box")
                            .font(.system(size: 60))
                            .foregroundColor(.gray)
                        Text("ui_shop_no_products_yet".localized)
                            .font(.headline)
                            .foregroundColor(.gray)
                        Button("ui_add_first_product".localized) {
                            showingAddProduct = true
                        }
                        .buttonStyle(.borderedProminent)
                        .disabled(viewModel.resolvedShopId == nil)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List(viewModel.products) { product in
                        ProductRowView(product: product)
                    }
                    .listStyle(.plain)
                    .refreshable {
                        await viewModel.loadProducts()
                    }
                }
            }
            .navigationTitle("ui_shop_products".localized)
            .toolbar {
                ToolbarItem(placement: .navigationBarTrailing) {
                    Button(action: { showingAddProduct = true }) {
                        Image(systemName: "plus")
                    }
                    .disabled(viewModel.resolvedShopId == nil && !viewModel.isLoading)
                }
            }
            .sheet(isPresented: $showingAddProduct) {
                AddShopProductView { name, price, stock, status in
                    try await viewModel.createProduct(
                        name: name,
                        price: price,
                        stock: stock,
                        status: status
                    )
                }
            }
            .task {
                await viewModel.loadProducts()
            }
        }
    }
}

struct ProductRowView: View {
    let product: NetworkService.ShopProductDTO
    
    var body: some View {
        HStack(spacing: 12) {
            RoundedRectangle(cornerRadius: 8)
                .fill(Color.gray.opacity(0.3))
                .frame(width: 60, height: 60)
                .overlay(
                    Image(systemName: "cube.box")
                        .foregroundColor(.gray)
                )
            
            VStack(alignment: .leading, spacing: 4) {
                Text(product.name)
                    .font(.headline)
                Text(localizedProductStatus(product.status))
                    .font(.caption)
                    .foregroundColor(.secondary)
                HStack(spacing: 8) {
                    Text(String(format: "%.2f", product.price))
                        .font(.subheadline)
                        .fontWeight(.semibold)
                    Text("\("ui_shop_product_stock".localized): \(product.stock)")
                        .font(.caption)
                        .foregroundColor(.secondary)
                }
            }
            
            Spacer()
        }
        .padding(.vertical, 4)
    }
    
    private func localizedProductStatus(_ status: String) -> String {
        switch status.lowercased() {
        case "active":
            return "ui_shop_product_status_active".localized
        case "draft":
            return "ui_shop_product_status_draft".localized
        case "archived":
            return "ui_shop_product_status_archived".localized
        default:
            return status.capitalized
        }
    }
}

struct AddShopProductView: View {
    let onSave: (String, Double, Int, String) async throws -> Void
    
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var priceText = ""
    @State private var stockText = "0"
    @State private var status = "active"
    @State private var isSaving = false
    @State private var errorMessage: String?
    
    private let statuses = ["active", "draft", "archived"]
    
    private var canSave: Bool {
        !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && Double(priceText.replacingOccurrences(of: ",", with: ".")) != nil
            && Int(stockText) != nil
            && !isSaving
    }
    
    var body: some View {
        NavigationView {
            Form {
                if let errorMessage, !errorMessage.isEmpty {
                    Section {
                        Text(errorMessage)
                            .foregroundColor(.red)
                    }
                }
                
                Section {
                    TextField("name".localized, text: $name)
                    TextField("ui_shop_product_price".localized, text: $priceText)
                        .keyboardType(.decimalPad)
                    TextField("ui_shop_product_stock".localized, text: $stockText)
                        .keyboardType(.numberPad)
                    Picker("ui_shop_product_status".localized, selection: $status) {
                        ForEach(statuses, id: \.self) { value in
                            Text(localizedStatus(value)).tag(value)
                        }
                    }
                }
            }
            .navigationTitle("ui_shop_create_product".localized)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("cancel".localized) { dismiss() }
                        .disabled(isSaving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    if isSaving {
                        ProgressView()
                    } else {
                        Button("save".localized) {
                            Task { await save() }
                        }
                        .disabled(!canSave)
                    }
                }
            }
        }
    }
    
    private func localizedStatus(_ status: String) -> String {
        switch status {
        case "active": return "ui_shop_product_status_active".localized
        case "draft": return "ui_shop_product_status_draft".localized
        case "archived": return "ui_shop_product_status_archived".localized
        default: return status.capitalized
        }
    }
    
    private func save() async {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let price = Double(priceText.replacingOccurrences(of: ",", with: ".")),
              let stock = Int(stockText) else { return }
        isSaving = true
        errorMessage = nil
        do {
            try await onSave(trimmed, price, stock, status)
            dismiss()
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
        isSaving = false
    }
}

struct ShopOrdersView: View {
    @StateObject private var viewModel = ShopOrdersViewModel()
    
    var body: some View {
        NavigationView {
            VStack {
                if let errorMessage = viewModel.errorMessage, !errorMessage.isEmpty {
                    Text(errorMessage)
                        .font(.subheadline)
                        .foregroundColor(.red)
                        .multilineTextAlignment(.center)
                        .padding()
                }
                
                if viewModel.isLoading && viewModel.orders.isEmpty {
                    ProgressView()
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else if viewModel.orders.isEmpty {
                    VStack(spacing: 16) {
                        Image(systemName: "cart")
                            .font(.system(size: 60))
                            .foregroundColor(.gray)
                        Text("ui_shop_no_orders_yet".localized)
                            .font(.headline)
                            .foregroundColor(.gray)
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    List(viewModel.orders) { order in
                        OrderRowView(order: order)
                    }
                    .listStyle(.plain)
                    .refreshable {
                        await viewModel.loadOrders()
                    }
                }
            }
            .navigationTitle("ui_shop_orders".localized)
            .task {
                await viewModel.loadOrders()
            }
        }
    }
}

struct OrderRowView: View {
    let order: NetworkService.ShopOrderDTO
    @StateObject private var localizationService = LocalizationService.shared
    
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("\(localizationService.localizedString("ui_shop_order_prefix", table: "ui"))\(order.id.prefix(8))")
                    .font(.headline)
                Spacer()
                Text(localizedOrderStatus(order.status))
                    .font(.caption)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(isPendingLike(order.status) ? Color.orange.opacity(0.2) : Color.green.opacity(0.2))
                    .cornerRadius(8)
            }
            Text(order.customerName)
                .font(.subheadline)
                .foregroundColor(.secondary)
            Text(String(format: "%.2f", order.total))
                .font(.headline)
            if let created = order.createdAt {
                Text(created.formatted(date: .abbreviated, time: .shortened))
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(.vertical, 4)
    }

    private func isPendingLike(_ status: String) -> Bool {
        let s = status.lowercased()
        return s == "new" || s == "pending" || s == "processing" || s == "paid"
    }

    private func localizedOrderStatus(_ status: String) -> String {
        shopLocalizedOrderStatus(status)
    }
}

func shopLocalizedOrderStatus(_ status: String) -> String {
    let normalized = status.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
    let key = "ui_shop_order_status_\(normalized.isEmpty ? "unknown" : normalized)"
    let value = LocalizationService.shared.localizedString(key, table: "ui")
    return value == key ? status.capitalized : value
}

struct ShopAnalyticsView: View {
    @StateObject private var viewModel = ShopAnalyticsViewModel()
    @StateObject private var localizationService = LocalizationService.shared

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                if let error = viewModel.errorMessage {
                    Text(error)
                        .font(.subheadline)
                        .foregroundStyle(.red)
                        .padding(.horizontal)
                }

                LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
                    ShopAnalyticsStatCard(title: "ui_shop_orders".localized, value: "\(viewModel.totalOrders)")
                    ShopAnalyticsStatCard(title: "ui_shop_pending_orders".localized, value: "\(viewModel.pendingOrders)")
                    ShopAnalyticsStatCard(
                        title: "ui_shop_today_revenue".localized,
                        value: String(format: "%.0f", viewModel.totalRevenue)
                    )
                    ShopAnalyticsStatCard(title: "ui_shop_products".localized, value: "\(viewModel.totalProducts)")
                }
                .padding(.horizontal)

                VStack(alignment: .leading, spacing: 8) {
                    Text(localizationService.localizedString("ui_shop_orders_by_status", table: "common"))
                        .font(.headline)
                        .padding(.horizontal)
                    ForEach(viewModel.statusCounts, id: \.status) { row in
                        HStack {
                            Text(shopLocalizedOrderStatus(row.status))
                            Spacer()
                            Text("\(row.count)")
                                .foregroundStyle(.secondary)
                        }
                        .padding(.horizontal)
                        .padding(.vertical, 4)
                    }
                    if viewModel.statusCounts.isEmpty {
                        Text("ui_shop_no_orders_yet".localized)
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                            .padding(.horizontal)
                    }
                }
                .padding(.top, 8)
            }
            .padding(.vertical)
        }
        .navigationTitle("ui_shop_analytics".localized)
        .task { await viewModel.load() }
        .refreshable { await viewModel.load() }
    }
}

private struct ShopAnalyticsStatCard: View {
    let title: String
    let value: String

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.caption)
                .foregroundStyle(.secondary)
            Text(value)
                .font(.title2.weight(.semibold))
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(14)
        .background(Color(.secondarySystemBackground), in: RoundedRectangle(cornerRadius: 12))
    }
}

@MainActor
final class ShopAnalyticsViewModel: ObservableObject {
    @Published var totalOrders = 0
    @Published var pendingOrders = 0
    @Published var totalRevenue = 0.0
    @Published var totalProducts = 0
    @Published var statusCounts: [(status: String, count: Int)] = []
    @Published var errorMessage: String?

    func load() async {
        errorMessage = nil
        guard let shopId = await ShopCommerceSupport.resolveShopId() else {
            errorMessage = "ui_shop_no_shop_linked".localized
            return
        }
        do {
            async let products = NetworkService.shared.listShopProducts(shopId: shopId)
            async let orders = NetworkService.shared.listShopOrders(shopId: shopId)
            let (productList, orderList) = try await (products, orders)
            totalProducts = productList.count
            totalOrders = orderList.count
            let calendar = Calendar.current
            let today = Date()
            totalRevenue = orderList.reduce(0.0) { sum, order in
                guard let created = order.createdAt,
                      calendar.isDate(created, inSameDayAs: today) else { return sum }
                return sum + order.total
            }
            pendingOrders = orderList.filter {
                let s = $0.status.lowercased()
                return s == "pending" || s == "processing" || s == "new"
            }.count
            var counts: [String: Int] = [:]
            for order in orderList {
                let key = order.status.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                let status = key.isEmpty ? "unknown" : key
                counts[status, default: 0] += 1
            }
            statusCounts = counts
                .map { (status: $0.key, count: $0.value) }
                .sorted { $0.count > $1.count }
        } catch {
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
}

// MARK: - Shop ID resolution

enum ShopCommerceSupport {
    /// Prefer `user.shopId`, otherwise first shop owned by the user.
    static func resolveShopId() async -> String? {
        if let sid = AuthenticationService.shared.currentUser?.shopId?.trimmingCharacters(in: .whitespacesAndNewlines),
           !sid.isEmpty {
            return sid
        }
        guard let userId = AuthenticationService.shared.currentUser?.id else { return nil }
        return await ShopService.shared.getUserShop(userId: userId)?.id
    }
}

// ViewModels
@MainActor
class ShopDashboardViewModel: ObservableObject {
    @Published var stats = ShopStats()
    @Published var errorMessage: String?
    
    func loadStats() async {
        errorMessage = nil
        guard let shopId = await ShopCommerceSupport.resolveShopId() else {
            stats = ShopStats()
            errorMessage = "ui_shop_no_shop_linked".localized
            return
        }
        do {
            async let products = NetworkService.shared.listShopProducts(shopId: shopId)
            async let orders = NetworkService.shared.listShopOrders(shopId: shopId)
            let (productList, orderList) = try await (products, orders)
            let calendar = Calendar.current
            let today = Date()
            let todayRevenue = orderList.reduce(0.0) { sum, order in
                guard let created = order.createdAt,
                      calendar.isDate(created, inSameDayAs: today) else { return sum }
                return sum + order.total
            }
            let pending = orderList.filter {
                let s = $0.status.lowercased()
                return s == "pending" || s == "processing" || s == "new"
            }.count
            stats = ShopStats(
                totalOrders: orderList.count,
                pendingOrders: pending,
                todayRevenue: todayRevenue,
                totalProducts: productList.count
            )
        } catch {
            stats = ShopStats()
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
}

struct ShopStats {
    var totalOrders: Int = 0
    var pendingOrders: Int = 0
    var todayRevenue: Double = 0
    var totalProducts: Int = 0
}

@MainActor
class ShopProductsViewModel: ObservableObject {
    @Published var products: [NetworkService.ShopProductDTO] = []
    @Published var isLoading = false
    @Published var errorMessage: String?
    @Published private(set) var resolvedShopId: String?
    
    func loadProducts() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        
        guard let shopId = await ShopCommerceSupport.resolveShopId() else {
            resolvedShopId = nil
            products = []
            errorMessage = "ui_shop_no_shop_linked".localized
            return
        }
        resolvedShopId = shopId
        
        do {
            products = try await NetworkService.shared.listShopProducts(shopId: shopId)
        } catch {
            products = []
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
    
    func createProduct(name: String, price: Double, stock: Int, status: String) async throws {
        let shopId: String
        if let existing = resolvedShopId {
            shopId = existing
        } else if let resolved = await ShopCommerceSupport.resolveShopId() {
            shopId = resolved
            resolvedShopId = resolved
        } else {
            let message = "ui_shop_no_shop_linked".localized
            errorMessage = message
            throw NetworkError.serverErrorWithDetail(400, message)
        }
        
        let body = NetworkService.ShopProductUpsertBody(
            id: nil,
            shopId: shopId,
            name: name,
            price: price,
            stock: stock,
            status: status,
            updatedAt: nil
        )
        _ = try await NetworkService.shared.saveShopProduct(shopId: shopId, body: body)
        await loadProducts()
    }
}

@MainActor
class ShopOrdersViewModel: ObservableObject {
    @Published var orders: [NetworkService.ShopOrderDTO] = []
    @Published var isLoading = false
    @Published var errorMessage: String?
    
    func loadOrders() async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        
        guard let shopId = await ShopCommerceSupport.resolveShopId() else {
            orders = []
            errorMessage = "ui_shop_no_shop_linked".localized
            return
        }
        
        do {
            orders = try await NetworkService.shared.listShopOrders(shopId: shopId)
        } catch {
            orders = []
            errorMessage = NetworkError.userFacingMessage(error)
        }
    }
}

#Preview {
    ShopTabView()
}
