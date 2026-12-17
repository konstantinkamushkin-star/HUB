//
//  InventoryViewModel.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import Foundation
import SwiftUI
import Combine

@MainActor
class InventoryViewModel: ObservableObject {
    @Published var gearItems: [GearItem] = []
    @Published var locations: [Location] = []
    @Published var inspections: [Inspection] = []
    @Published var checkouts: [Checkout] = []
    @Published var maintenanceTickets: [MaintenanceTicket] = []
    @Published var checklistTemplates: [ChecklistTemplate] = []
    @Published var eventLogs: [EventLog] = []
    @Published var kpis: InventoryKPIs?
    @Published var warnings: [WarningItem] = []
    
    @Published var isLoading = false
    @Published var error: Error?
    @Published var errorMessage: String?
    /// True when last remote load failed and UI is showing cache — block mutations (Android parity).
    @Published var remoteStale: Bool = false
    
    @Published var selectedLocationId: String?
    @Published var searchText: String = ""
    @Published var selectedCategory: GearItem.GearCategory?
    @Published var selectedStatus: GearItem.GearStatus?
    @Published var selectedCondition: GearItem.GearCondition?
    @Published var filterInspectionOverdue = false
    @Published var sortOption: SortOption = .name
    
    @Published var selectedItems: Set<String> = [] // For multi-select
    
    private let networkService = NetworkService.shared
    private let storageService = StorageService.shared

    /// Raw admin inventory payloads (checkout fields live here, not on GearItem).
    private var remoteItemsById: [String: NetworkService.CenterInventoryItemDTO] = [:]
    
    enum SortOption: String, CaseIterable {
        case name = "name"
        case lastInspection = "last_inspection"
        case status = "status"
        case checkoutTime = "checkout_time"
        case category = "category"
        
        var displayName: String {
            let key: String
            switch self {
            case .name: key = "sortName"
            case .lastInspection: key = "sortLastInspection"
            case .status: key = "sortStatus"
            case .checkoutTime: key = "sortCheckoutTime"
            case .category: key = "sortCategory"
            }
            return LocalizationService.shared.localizedString(key, table: "inventory")
        }
    }
    
    // MARK: - Filtered Items
    var filteredItems: [GearItem] {
        var items = gearItems.filter { !$0.isDeleted }
        
        // Location filter
        if let locationId = selectedLocationId {
            items = items.filter { $0.locationId == locationId }
        }
        
        // Category filter
        if let category = selectedCategory {
            items = items.filter { $0.category == category }
        }
        
        // Status filter
        if let status = selectedStatus {
            items = items.filter { $0.status == status }
        }
        
        // Condition filter
        if let condition = selectedCondition {
            items = items.filter { $0.condition == condition }
        }

        if filterInspectionOverdue {
            items = items.filter { $0.isInspectionOverdue && !$0.isDeleted }
        }
        
        // Search filter
        if !searchText.isEmpty {
            let searchLower = searchText.lowercased()
            items = items.filter { item in
                item.name.lowercased().contains(searchLower) ||
                item.manufacturer?.lowercased().contains(searchLower) ?? false ||
                item.model?.lowercased().contains(searchLower) ?? false ||
                item.serialNumber?.lowercased().contains(searchLower) ?? false ||
                item.barcode?.lowercased().contains(searchLower) ?? false ||
                item.qrCode?.lowercased().contains(searchLower) ?? false
            }
        }
        
        // Sort
        items = sortedItems(items)
        
        return items
    }
    
    private func sortedItems(_ items: [GearItem]) -> [GearItem] {
        switch sortOption {
        case .name:
            return items.sorted { $0.displayName < $1.displayName }
        case .lastInspection:
            return items.sorted { item1, item2 in
                let date1 = item1.lastInspectionDate ?? Date.distantPast
                let date2 = item2.lastInspectionDate ?? Date.distantPast
                return date1 > date2
            }
        case .status:
            return items.sorted { $0.status.rawValue < $1.status.rawValue }
        case .checkoutTime:
            // Sort by most recently checked out
            return items.sorted { item1, item2 in
                let checkout1 = checkouts.first { $0.gearItemIds.contains(item1.id) && $0.status == .open }
                let checkout2 = checkouts.first { $0.gearItemIds.contains(item2.id) && $0.status == .open }
                let date1 = checkout1?.createdAt ?? Date.distantPast
                let date2 = checkout2?.createdAt ?? Date.distantPast
                return date1 > date2
            }
        case .category:
            return items.sorted { $0.category.rawValue < $1.category.rawValue }
        }
    }
    
    // MARK: - Grouped Items
    var groupedByCategory: [GearItem.GearCategory: [GearItem]] {
        Dictionary(grouping: filteredItems, by: { $0.category })
    }
    
    // MARK: - Load Data
    func loadAllData() async {
        isLoading = true
        error = nil
        errorMessage = nil
        
        do {
            let centerId = try await resolveCenterId()
            async let remoteItems = networkService.listInventoryItems(centerId: centerId)
            async let remoteTickets = networkService.listInventoryTickets(centerId: centerId)
            let (items, tickets) = try await (remoteItems, remoteTickets)
            applyRemoteItems(items, centerId: centerId)
            applyRemoteTickets(tickets, centerId: centerId)
            remoteStale = false
            await loadLocations()
            await loadChecklistTemplates()
            await loadKPIs()
            await generateWarnings()
        } catch {
            if NetworkError.isCancellation(error) { return }
            self.error = error
            self.errorMessage = NetworkError.userFacingMessage(error)
            remoteStale = true
            // Offline / failure fallback to last local cache
            if let stored = try? storageService.load([GearItem].self, forKey: "gearItems") {
                gearItems = stored
            }
            if let stored = try? storageService.load([MaintenanceTicket].self, forKey: "maintenanceTickets") {
                maintenanceTickets = stored
            }
            await loadKPIs()
            await generateWarnings()
        }
        
        isLoading = false
    }
    
    func loadGearItems() async {
        do {
            let centerId = try await resolveCenterId()
            let items = try await networkService.listInventoryItems(centerId: centerId)
            applyRemoteItems(items, centerId: centerId)
            remoteStale = false
        } catch {
            if NetworkError.isCancellation(error) { return }
            self.error = error
            self.errorMessage = NetworkError.userFacingMessage(error)
            remoteStale = true
            if let stored = try? storageService.load([GearItem].self, forKey: "gearItems") {
                gearItems = stored
            }
        }
    }

    /// Blocks writes against cached/stale inventory until a successful refresh.
    private func assertRemoteFresh() throws {
        guard !remoteStale else { throw InventoryError.remoteStale }
    }
    
    func loadLocations() async {
        if let stored = try? storageService.load([Location].self, forKey: "locations") {
            locations = stored
        }
    }
    
    func loadInspections() async {
        if let stored = try? storageService.load([Inspection].self, forKey: "inspections") {
            inspections = stored
        }
    }
    
    func loadCheckouts() async {
        // Derived from remote inventory items in applyRemoteItems
    }
    
    func loadMaintenanceTickets() async {
        do {
            let centerId = try await resolveCenterId()
            let tickets = try await networkService.listInventoryTickets(centerId: centerId)
            applyRemoteTickets(tickets, centerId: centerId)
            // Tickets-only refresh does not clear item-level stale; full loadAllData does.
        } catch {
            if NetworkError.isCancellation(error) { return }
            self.error = error
            self.errorMessage = NetworkError.userFacingMessage(error)
            remoteStale = true
            if let stored = try? storageService.load([MaintenanceTicket].self, forKey: "maintenanceTickets") {
                maintenanceTickets = stored
            }
        }
    }
    
    func loadChecklistTemplates() async {
        if let stored = try? storageService.load([ChecklistTemplate].self, forKey: "checklistTemplates") {
            checklistTemplates = stored
        }
    }
    
    func loadKPIs() async {
        // Calculate KPIs from loaded data
        let totalItems = gearItems.filter { !$0.isDeleted }.count
        let uniqueSKUs = Set(gearItems.map { "\($0.manufacturer ?? "")-\($0.model ?? "")-\($0.size ?? "")" }).count
        let availableNow = gearItems.filter { $0.status == .available && !$0.isDeleted }.count
        let inMaintenance = gearItems.filter { $0.status == .maintenance && !$0.isDeleted }.count
        let issuedNow = gearItems.filter { $0.status == .issued && !$0.isDeleted }.count
        let inspectionOverdue = gearItems.filter { $0.isInspectionOverdue && !$0.isDeleted }.count
        let needsService = gearItems.filter { $0.condition == .needsService && !$0.isDeleted }.count
        let expiringInspections = gearItems.filter { $0.inspectionExpiringSoon && !$0.isDeleted }.count
        let damagedItems = gearItems.filter { $0.condition == .damaged && !$0.isDeleted }.count
        let lostItems = gearItems.filter { $0.status == .lost && !$0.isDeleted }.count
        
        kpis = InventoryKPIs(
            totalItems: totalItems,
            uniqueSKUs: uniqueSKUs,
            availableNow: availableNow,
            inMaintenance: inMaintenance,
            issuedNow: issuedNow,
            inspectionOverdue: inspectionOverdue,
            needsService: needsService,
            expiringInspections: expiringInspections,
            damagedItems: damagedItems,
            lostItems: lostItems,
            checkoutsLast30Days: [],
            checkoutsLast90Days: [],
            maintenanceLast30Days: [],
            maintenanceLast90Days: []
        )
    }
    
    func generateWarnings() async {
        var warningsList: [WarningItem] = []
        let loc = LocalizationService.shared

        func inv(_ key: String) -> String {
            loc.localizedString(key, table: "inventory")
        }

        func named(_ key: String, _ name: String) -> String {
            String(format: inv(key), name)
        }
        
        for item in gearItems.filter({ !$0.isDeleted }) {
            if item.condition == .needsService {
                warningsList.append(WarningItem(
                    id: UUID().uuidString,
                    gearItemId: item.id,
                    type: .needsService,
                    title: inv("warnNeedsServiceTitle"),
                    message: named("warnNeedsServiceMessage", item.displayName),
                    severity: .high,
                    gearItemName: item.displayName
                ))
            }
            
            if item.isInspectionOverdue {
                warningsList.append(WarningItem(
                    id: UUID().uuidString,
                    gearItemId: item.id,
                    type: .inspectionOverdue,
                    title: inv("warnInspectionOverdueTitle"),
                    message: named("warnInspectionOverdueMessage", item.displayName),
                    severity: .critical,
                    gearItemName: item.displayName
                ))
            }
            
            if let days = item.daysUntilInspection, days > 0 && days <= 30 {
                warningsList.append(WarningItem(
                    id: UUID().uuidString,
                    gearItemId: item.id,
                    type: .inspectionExpiring,
                    title: inv("warnInspectionExpiringTitle"),
                    message: String(format: inv("warnInspectionExpiringMessage"), item.displayName, days),
                    severity: .medium,
                    gearItemName: item.displayName
                ))
            }
            
            if item.condition == .damaged {
                warningsList.append(WarningItem(
                    id: UUID().uuidString,
                    gearItemId: item.id,
                    type: .damaged,
                    title: inv("warnDamagedTitle"),
                    message: named("warnDamagedMessage", item.displayName),
                    severity: .high,
                    gearItemName: item.displayName
                ))
            }
        }
        
        for checkout in checkouts.filter({ $0.isOverdue }) {
            for itemId in checkout.gearItemIds {
                if let item = gearItems.first(where: { $0.id == itemId }) {
                    warningsList.append(WarningItem(
                        id: UUID().uuidString,
                        gearItemId: itemId,
                        type: .checkoutOverdue,
                        title: inv("warnCheckoutOverdueTitle"),
                        message: named("warnCheckoutOverdueMessage", item.displayName),
                        severity: .high,
                        gearItemName: item.displayName
                    ))
                }
            }
        }
        
        for ticket in maintenanceTickets.filter({ $0.isOverdue }) {
            if let item = gearItems.first(where: { $0.id == ticket.gearItemId }) {
                warningsList.append(WarningItem(
                    id: UUID().uuidString,
                    gearItemId: ticket.gearItemId,
                    type: .maintenanceOverdue,
                    title: inv("warnMaintenanceOverdueTitle"),
                    message: named("warnMaintenanceOverdueMessage", item.displayName),
                    severity: .high,
                    gearItemName: item.displayName
                ))
            }
        }
        
        warnings = warningsList.sorted { warning1, warning2 in
            let severityOrder: [WarningItem.WarningSeverity] = [.critical, .high, .medium, .low]
            let order1 = severityOrder.firstIndex(of: warning1.severity) ?? 999
            let order2 = severityOrder.firstIndex(of: warning2.severity) ?? 999
            return order1 < order2
        }
    }
    
    // MARK: - CRUD Operations
    func createGearItem(_ item: GearItem) async throws {
        try assertRemoteFresh()
        let centerId = try await resolveCenterId()
        let body = makeUpsertBody(from: item, centerId: centerId, forceInsert: true)
        let saved = try await networkService.upsertInventoryItem(centerId: centerId, item: body)
        remoteItemsById[saved.id] = saved
        let mapped = mapRemoteItem(saved, centerId: centerId)
        gearItems.insert(mapped, at: 0)
        cacheGearItems()
        await loadKPIs()
        await generateWarnings()
    }
    
    func updateGearItem(_ item: GearItem) async throws {
        try assertRemoteFresh()
        let centerId = try await resolveCenterId()
        let body = makeUpsertBody(from: item, centerId: centerId, forceInsert: false)
        let saved = try await networkService.upsertInventoryItem(centerId: centerId, item: body)
        remoteItemsById[saved.id] = saved
        if let index = gearItems.firstIndex(where: { $0.id == item.id || $0.id == saved.id }) {
            gearItems[index] = mapRemoteItem(saved, centerId: centerId)
        } else {
            gearItems.append(mapRemoteItem(saved, centerId: centerId))
        }
        rebuildCheckouts(centerId: centerId)
        cacheGearItems()
        await loadKPIs()
        await generateWarnings()
    }
    
    func deleteGearItem(_ itemId: String) async throws {
        try assertRemoteFresh()
        let isCheckedOut = checkouts.contains { checkout in
            checkout.gearItemIds.contains(itemId) && checkout.status == .open
        }
        if isCheckedOut {
            throw InventoryError.itemCurrentlyCheckedOut
        }
        try await networkService.deleteInventoryItem(itemId: itemId)
        gearItems.removeAll { $0.id == itemId }
        remoteItemsById.removeValue(forKey: itemId)
        maintenanceTickets.removeAll { $0.gearItemId == itemId }
        rebuildCheckouts(centerId: gearItems.first?.diveCenterId ?? "")
        cacheGearItems()
        cacheTickets()
        await loadKPIs()
        await generateWarnings()
    }
    
    func restoreGearItem(_ itemId: String) async throws {
        // Remote inventory uses hard delete — soft-restore would only revive a
        // stale local row and lie about server state.
        _ = itemId
        throw InventoryError.restoreNotSupported
    }

    // MARK: - Checkout / Inspection / Tickets

    func completeCheckout(
        items: [GearItem],
        issuedToName: String,
        issuedToId: String,
        issuedToType: Checkout.IssuedToType,
        dueDate: Date,
        notes: String?,
        signatureBase64: String?,
        handedOffBy: String?,
        conditions: [Checkout.ItemCondition]
    ) async throws {
        try assertRemoteFresh()
        let centerId = try await resolveCenterId()
        let dueAt = Self.isoString(from: dueDate)
        let now = Date()
        let staff = handedOffBy?.trimmingCharacters(in: .whitespacesAndNewlines).nilIfEmpty
            ?? AuthenticationService.shared.currentUser?.displayName

        var succeededIds: [String] = []
        var failedNames: [String] = []
        var firstFailure: Error?

        var sawConflict = false
        for item in items {
            do {
                var remote = makeUpsertBody(from: item, centerId: centerId, forceInsert: false)
                remote.status = GearItem.GearStatus.issued.rawValue
                remote.issuedToName = issuedToName
                remote.dueAt = dueAt
                remote.checkoutNotes = notes
                remote.checkoutHandedOffBy = staff
                remote.checkoutHandedOffAt = now
                remote.checkoutSignatureBase64 = signatureBase64
                let saved = try await networkService.upsertInventoryItem(centerId: centerId, item: remote)
                remoteItemsById[saved.id] = saved
                if let index = gearItems.firstIndex(where: { $0.id == item.id || $0.id == saved.id }) {
                    gearItems[index] = mapRemoteItem(saved, centerId: centerId)
                }
                succeededIds.append(saved.id)
            } catch {
                if NetworkError.isCancellation(error) { throw error }
                if NetworkError.isConflict(error) { sawConflict = true }
                failedNames.append(item.displayName)
                if firstFailure == nil { firstFailure = error }
            }
        }

        if let firstFailure {
            // Keep succeeded server writes visible; do not invent a full multi-item checkout.
            // 409: refetch so UI shows the concurrent assignee instead of stale "available".
            if sawConflict {
                await loadGearItems()
            } else {
                rebuildCheckouts(centerId: centerId)
                cacheGearItems()
                await loadKPIs()
                await generateWarnings()
            }
            throw InventoryError.partialBatchUpdate(
                succeeded: succeededIds.count,
                failed: failedNames.count,
                failedNames: failedNames,
                underlying: firstFailure
            )
        }

        let checkout = Checkout(
            id: UUID().uuidString,
            diveCenterId: centerId,
            gearItemIds: succeededIds,
            issuedBy: AuthenticationService.shared.currentUser?.id ?? "",
            issuedByName: staff,
            issuedTo: issuedToId,
            issuedToName: issuedToName,
            issuedToType: issuedToType,
            bookingId: nil,
            dueDate: dueDate,
            returnedAt: nil,
            status: .open,
            conditionAtIssue: conditions,
            conditionAtReturn: nil,
            notes: notes,
            signature: signatureBase64,
            depositAmount: nil,
            depositCurrency: "USD",
            depositReturned: false,
            createdAt: now,
            updatedAt: now
        )
        checkouts.removeAll { open in
            open.status == .open && open.gearItemIds.contains(where: { id in succeededIds.contains(id) })
        }
        checkouts.insert(checkout, at: 0)
        cacheGearItems()
        await loadKPIs()
        await generateWarnings()
    }

    func checkInItem(_ itemId: String) async throws {
        try await checkInItems([itemId])
    }

    /// Check in multiple issued items. Succeeded rows stay updated; failures surface a clear partial error.
    func checkInItems(_ itemIds: [String]) async throws {
        try assertRemoteFresh()
        let centerId = try await resolveCenterId()
        var succeeded = 0
        var failedNames: [String] = []
        var firstFailure: Error?
        var sawConflict = false

        for itemId in itemIds {
            do {
                guard var remote = remoteItemsById[itemId] else {
                    throw InventoryError.itemNotFound
                }
                remote.status = GearItem.GearStatus.available.rawValue
                remote.issuedToName = nil
                remote.dueAt = nil
                remote.checkoutNotes = nil
                remote.checkoutHandedOffBy = nil
                remote.checkoutHandedOffAt = nil
                remote.checkoutSignatureBase64 = nil
                let saved = try await networkService.upsertInventoryItem(centerId: centerId, item: remote)
                remoteItemsById[saved.id] = saved
                if let index = gearItems.firstIndex(where: { $0.id == itemId || $0.id == saved.id }) {
                    gearItems[index] = mapRemoteItem(saved, centerId: centerId)
                }
                succeeded += 1
            } catch {
                if NetworkError.isCancellation(error) { throw error }
                if NetworkError.isConflict(error) { sawConflict = true }
                let name = gearItems.first(where: { $0.id == itemId })?.displayName ?? itemId
                failedNames.append(name)
                if firstFailure == nil { firstFailure = error }
            }
        }

        if sawConflict {
            await loadGearItems()
        } else {
            rebuildCheckouts(centerId: centerId)
            cacheGearItems()
            await loadKPIs()
            await generateWarnings()
        }

        if let firstFailure {
            if itemIds.count == 1,
               let inv = firstFailure as? InventoryError,
               case .itemNotFound = inv {
                throw firstFailure
            }
            throw InventoryError.partialBatchUpdate(
                succeeded: succeeded,
                failed: failedNames.count,
                failedNames: failedNames,
                underlying: firstFailure
            )
        }
    }

    /// Persists an inspection as a maintenance ticket (Android inventory parity) and updates item status.
    func completeInspection(
        item: GearItem,
        result: Inspection.InspectionResult,
        notes: String?,
        checklistTitles: [String],
        signatureBase64: String?,
        nextInspectionDate: Date?
    ) async throws {
        try assertRemoteFresh()
        let centerId = try await resolveCenterId()
        let now = Date()
        let user = AuthenticationService.shared.currentUser
        let signedBy = user?.displayName

        // For failed/conditional: ticket first so we never leave an item in maintenance
        // without a ticket if the second write fails. Passed inspections update the item first.
        var remote = makeUpsertBody(from: item, centerId: centerId, forceInsert: false)
        switch result {
        case .failed, .conditional:
            remote.status = GearItem.GearStatus.maintenance.rawValue
            remote.condition = GearItem.GearCondition.needsService.rawValue
        case .passed:
            break
        }
        if let notes, !notes.isEmpty {
            let stamp = String(
                format: LocalizationService.shared.localizedString("inspectionNoteStamp", table: "inventory"),
                Self.isoString(from: now),
                result.displayName,
                notes
            )
            remote.notes = [remote.notes, stamp].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: "\n")
        }

        let ticketBody = NetworkService.CenterInventoryTicketDTO(
            id: "",
            diveCenterId: centerId,
            itemId: item.id,
            itemName: item.name,
            title: LocalizationService.shared.localizedString(
                result == .passed ? "inspectionPassed" : "inspectionServiceRequired",
                table: "inventory"
            ),
            status: result == .passed ? "closed" : "open",
            priority: result == .failed ? "high" : "medium",
            description: notes,
            checklist: checklistTitles,
            signedBy: signedBy,
            signedAt: signedBy == nil ? nil : now,
            startedAt: nil,
            completedAt: result == .passed ? now : nil,
            events: [
                NetworkService.CenterInventoryTicketEventDTO(
                    type: "opened",
                    at: now,
                    note: [notes, checklistTitles.joined(separator: ", ")].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " | ").nilIfEmpty
                )
            ],
            createdAt: now
        )

        let savedItem: NetworkService.CenterInventoryItemDTO
        let savedTicket: NetworkService.CenterInventoryTicketDTO
        switch result {
        case .failed, .conditional:
            savedTicket = try await networkService.upsertInventoryTicket(centerId: centerId, ticket: ticketBody)
            savedItem = try await networkService.upsertInventoryItem(centerId: centerId, item: remote)
        case .passed:
            savedItem = try await networkService.upsertInventoryItem(centerId: centerId, item: remote)
            var passedTicket = ticketBody
            passedTicket.itemId = savedItem.id
            passedTicket.itemName = savedItem.name
            savedTicket = try await networkService.upsertInventoryTicket(centerId: centerId, ticket: passedTicket)
        }
        remoteItemsById[savedItem.id] = savedItem

        var mapped = mapRemoteItem(savedItem, centerId: centerId)
        mapped.lastInspectionDate = now
        mapped.nextInspectionDate = nextInspectionDate
        if let index = gearItems.firstIndex(where: { $0.id == item.id || $0.id == savedItem.id }) {
            gearItems[index] = mapped
        }

        let mappedTicket = mapRemoteTicket(savedTicket, centerId: centerId)
        maintenanceTickets.insert(mappedTicket, at: 0)

        let inspection = Inspection(
            id: UUID().uuidString,
            gearItemId: savedItem.id,
            checklistTemplateId: nil,
            performedBy: user?.id ?? "",
            performedByName: signedBy,
            date: now,
            status: .completed,
            result: result,
            notes: notes,
            checklistItems: checklistTitles.map {
                Inspection.ChecklistItem(
                    id: UUID().uuidString,
                    title: $0,
                    description: nil,
                    isRequired: true,
                    status: .passed,
                    comment: nil,
                    photos: [],
                    checkedAt: now
                )
            },
            photos: [],
            signature: signatureBase64,
            nextInspectionDate: nextInspectionDate,
            createdAt: now,
            updatedAt: now
        )
        inspections.insert(inspection, at: 0)
        try? storageService.save(inspections, forKey: "inspections")

        cacheGearItems()
        cacheTickets()
        await loadKPIs()
        await generateWarnings()
    }

    func createMaintenanceTicket(
        gearItemId: String,
        title: String,
        description: String,
        priority: MaintenanceTicket.Priority
    ) async throws {
        try assertRemoteFresh()
        let centerId = try await resolveCenterId()
        guard let item = gearItems.first(where: { $0.id == gearItemId }) else {
            throw InventoryError.itemNotFound
        }
        let now = Date()
        let user = AuthenticationService.shared.currentUser

        // Ticket first, then item status — avoids maintenance without a ticket on partial failure.
        let ticketBody = NetworkService.CenterInventoryTicketDTO(
            id: "",
            diveCenterId: centerId,
            itemId: item.id,
            itemName: item.name,
            title: title,
            status: "open",
            priority: priority.rawValue,
            description: description.isEmpty ? nil : description,
            checklist: [],
            signedBy: user?.displayName,
            signedAt: user?.displayName == nil ? nil : now,
            startedAt: nil,
            completedAt: nil,
            events: [
                NetworkService.CenterInventoryTicketEventDTO(
                    type: "opened",
                    at: now,
                    note: description.isEmpty ? nil : description
                )
            ],
            createdAt: now
        )
        let saved = try await networkService.upsertInventoryTicket(centerId: centerId, ticket: ticketBody)
        maintenanceTickets.insert(mapRemoteTicket(saved, centerId: centerId), at: 0)

        var remote = makeUpsertBody(from: item, centerId: centerId, forceInsert: false)
        remote.status = GearItem.GearStatus.maintenance.rawValue
        remote.condition = GearItem.GearCondition.needsService.rawValue
        let savedItem = try await networkService.upsertInventoryItem(centerId: centerId, item: remote)
        remoteItemsById[savedItem.id] = savedItem
        if let index = gearItems.firstIndex(where: { $0.id == gearItemId }) {
            gearItems[index] = mapRemoteItem(savedItem, centerId: centerId)
        }
        cacheGearItems()
        cacheTickets()
        await loadKPIs()
        await generateWarnings()
    }
    
    // MARK: - Multi-select
    func toggleSelection(_ itemId: String) {
        if selectedItems.contains(itemId) {
            selectedItems.remove(itemId)
        } else {
            selectedItems.insert(itemId)
        }
    }
    
    func selectAll() {
        selectedItems = Set(filteredItems.map { $0.id })
    }
    
    func deselectAll() {
        selectedItems.removeAll()
    }
    
    // MARK: - Bulk Operations
    func bulkUpdateLocation(_ locationId: String) async throws {
        let ids = Array(selectedItems)
        var succeeded = 0
        var failedNames: [String] = []
        var firstFailure: Error?
        for itemId in ids {
            guard let index = gearItems.firstIndex(where: { $0.id == itemId }) else { continue }
            do {
                gearItems[index].locationId = locationId
                if let location = locations.first(where: { $0.id == locationId }) {
                    gearItems[index].locationName = location.name
                }
                try await updateGearItem(gearItems[index])
                succeeded += 1
            } catch {
                if NetworkError.isCancellation(error) { throw error }
                failedNames.append(gearItems[index].displayName)
                if firstFailure == nil { firstFailure = error }
            }
        }
        selectedItems.removeAll()
        if let firstFailure {
            throw InventoryError.partialBatchUpdate(
                succeeded: succeeded,
                failed: failedNames.count,
                failedNames: failedNames,
                underlying: firstFailure
            )
        }
    }
    
    func bulkUpdateStatus(_ status: GearItem.GearStatus) async throws {
        let ids = Array(selectedItems)
        var succeeded = 0
        var failedNames: [String] = []
        var firstFailure: Error?
        for itemId in ids {
            guard let index = gearItems.firstIndex(where: { $0.id == itemId }) else { continue }
            do {
                gearItems[index].status = status
                try await updateGearItem(gearItems[index])
                succeeded += 1
            } catch {
                if NetworkError.isCancellation(error) { throw error }
                failedNames.append(gearItems[index].displayName)
                if firstFailure == nil { firstFailure = error }
            }
        }
        selectedItems.removeAll()
        await loadKPIs()
        await generateWarnings()
        if let firstFailure {
            throw InventoryError.partialBatchUpdate(
                succeeded: succeeded,
                failed: failedNames.count,
                failedNames: failedNames,
                underlying: firstFailure
            )
        }
    }

    // MARK: - Mapping / helpers

    /// Profile center, else first managed center (Android `resolveInventoryCenterId` parity).
    /// Mutations must call this and fail closed — never write with an empty `diveCenterId`.
    func requireCenterId() async throws -> String {
        try await resolveCenterId()
    }

    private func resolveCenterId() async throws -> String {
        if let id = AuthenticationService.shared.currentUser?.diveCenterId?.trimmingCharacters(in: .whitespacesAndNewlines),
           !id.isEmpty {
            return id
        }
        let managed = try await networkService.listManagedDiveCenters()
        if let first = managed.first {
            return first.id
        }
        throw InventoryError.missingCenter
    }

    private func applyRemoteItems(_ items: [NetworkService.CenterInventoryItemDTO], centerId: String) {
        remoteItemsById = Dictionary(uniqueKeysWithValues: items.map { ($0.id, $0) })
        gearItems = items.map { mapRemoteItem($0, centerId: centerId) }
        rebuildCheckouts(centerId: centerId)
        cacheGearItems()
    }

    private func applyRemoteTickets(_ tickets: [NetworkService.CenterInventoryTicketDTO], centerId: String) {
        maintenanceTickets = tickets.map { mapRemoteTicket($0, centerId: centerId) }
        cacheTickets()
    }

    private func rebuildCheckouts(centerId: String) {
        checkouts = remoteItemsById.values.compactMap { remote -> Checkout? in
            guard remote.status == GearItem.GearStatus.issued.rawValue else { return nil }
            let due = Self.parseFlexibleDate(remote.dueAt) ?? Date().addingTimeInterval(86400)
            return Checkout(
                id: "checkout-\(remote.id)",
                diveCenterId: remote.diveCenterId ?? centerId,
                gearItemIds: [remote.id],
                issuedBy: "",
                issuedByName: remote.checkoutHandedOffBy,
                issuedTo: "",
                issuedToName: remote.issuedToName,
                issuedToType: .client,
                bookingId: nil,
                dueDate: due,
                returnedAt: nil,
                status: .open,
                conditionAtIssue: [],
                conditionAtReturn: nil,
                notes: remote.checkoutNotes,
                signature: remote.checkoutSignatureBase64,
                depositAmount: nil,
                depositCurrency: nil,
                depositReturned: false,
                createdAt: remote.checkoutHandedOffAt ?? remote.createdAt,
                updatedAt: remote.checkoutHandedOffAt ?? remote.createdAt
            )
        }
    }

    private func mapRemoteItem(_ remote: NetworkService.CenterInventoryItemDTO, centerId: String) -> GearItem {
        GearItem(
            id: remote.id,
            diveCenterId: remote.diveCenterId ?? centerId,
            name: remote.name,
            description: "",
            category: GearItem.GearCategory(rawValue: remote.category) ?? .other,
            size: remote.size,
            status: GearItem.GearStatus(rawValue: remote.status) ?? .available,
            condition: GearItem.GearCondition(rawValue: remote.condition) ?? .good,
            createdAt: remote.createdAt,
            updatedAt: remote.createdAt,
            locationName: remote.location,
            responsibleUserName: remote.issuedToName,
            notes: remote.notes
        )
    }

    private func mapRemoteTicket(_ remote: NetworkService.CenterInventoryTicketDTO, centerId: String) -> MaintenanceTicket {
        let status = MaintenanceTicket.TicketStatus(rawValue: remote.status) ?? .open
        let priority = MaintenanceTicket.Priority(rawValue: remote.priority) ?? .medium
        let checklist = (remote.checklist ?? []).map { title in
            MaintenanceTicket.WorkChecklistItem(
                id: UUID().uuidString,
                title: title,
                isCompleted: false,
                completedAt: nil,
                completedBy: nil
            )
        }
        return MaintenanceTicket(
            id: remote.id,
            diveCenterId: remote.diveCenterId ?? centerId,
            gearItemId: remote.itemId,
            title: remote.title,
            description: remote.description ?? "",
            priority: priority,
            status: status,
            initiatedBy: remote.signedBy ?? "",
            initiatedByName: remote.signedBy,
            assignedTo: nil,
            assignedToName: nil,
            estimatedCost: nil,
            actualCost: nil,
            currency: "USD",
            estimatedHours: nil,
            actualHours: nil,
            partsUsed: [],
            photos: [],
            workLog: [],
            checklist: checklist,
            documents: [],
            openedAt: remote.createdAt,
            startedAt: remote.startedAt,
            completedAt: remote.completedAt,
            closedAt: status == .closed ? remote.completedAt : nil,
            createdAt: remote.createdAt,
            updatedAt: remote.completedAt ?? remote.startedAt ?? remote.createdAt
        )
    }

    private func makeUpsertBody(from item: GearItem, centerId: String, forceInsert: Bool) -> NetworkService.CenterInventoryItemDTO {
        let existing = remoteItemsById[item.id]
        let idForApi: String
        if forceInsert {
            idForApi = ""
        } else if Self.isServerUUID(item.id) {
            idForApi = item.id
        } else {
            idForApi = ""
        }
        return NetworkService.CenterInventoryItemDTO(
            id: idForApi,
            diveCenterId: item.diveCenterId.isEmpty ? centerId : item.diveCenterId,
            name: item.name,
            category: item.category.rawValue,
            status: item.status.rawValue,
            condition: item.condition.rawValue,
            location: item.locationName ?? existing?.location,
            size: item.size,
            notes: item.notes,
            issuedToName: existing?.issuedToName,
            dueAt: existing?.dueAt,
            checkoutNotes: existing?.checkoutNotes,
            checkoutHandedOffBy: existing?.checkoutHandedOffBy,
            checkoutHandedOffAt: existing?.checkoutHandedOffAt,
            checkoutSignatureBase64: existing?.checkoutSignatureBase64,
            createdAt: existing?.createdAt ?? item.createdAt
        )
    }

    private func cacheGearItems() {
        try? storageService.save(gearItems, forKey: "gearItems")
    }

    private func cacheTickets() {
        try? storageService.save(maintenanceTickets, forKey: "maintenanceTickets")
    }

    private static func isServerUUID(_ value: String) -> Bool {
        let pattern = #"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-5][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$"#
        return value.range(of: pattern, options: .regularExpression) != nil
    }

    private static func isoString(from date: Date) -> String {
        ISO8601DateFormatter().string(from: date)
    }

    private static func parseFlexibleDate(_ raw: String?) -> Date? {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else { return nil }
        let isoFrac = ISO8601DateFormatter()
        isoFrac.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = isoFrac.date(from: raw) { return d }
        let iso = ISO8601DateFormatter()
        iso.formatOptions = [.withInternetDateTime]
        if let d = iso.date(from: raw) { return d }
        let df = DateFormatter()
        df.locale = Locale(identifier: "en_US_POSIX")
        for format in ["yyyy-MM-dd HH:mm", "yyyy-MM-dd", "dd.MM.yyyy", "MM/dd/yyyy"] {
            df.dateFormat = format
            if let d = df.date(from: raw) { return d }
        }
        return nil
    }
}

private extension String {
    var nilIfEmpty: String? {
        let t = trimmingCharacters(in: .whitespacesAndNewlines)
        return t.isEmpty ? nil : t
    }
}

// MARK: - Errors
enum InventoryError: LocalizedError {
    case itemCurrentlyCheckedOut
    case itemNotFound
    case invalidData
    case networkError
    case missingCenter
    case remoteStale
    case restoreNotSupported
    /// Some items in a multi-item check-out/in or bulk update succeeded; others did not.
    case partialBatchUpdate(succeeded: Int, failed: Int, failedNames: [String], underlying: Error)
    
    var errorDescription: String? {
        switch self {
        case .itemCurrentlyCheckedOut:
            return LocalizationService.shared.localizedString("errCheckedOut", table: "inventory")
        case .itemNotFound:
            return LocalizationService.shared.localizedString("errNotFound", table: "inventory")
        case .invalidData:
            return LocalizationService.shared.localizedString("errInvalid", table: "inventory")
        case .networkError:
            return LocalizationService.shared.localizedString("errNetwork", table: "inventory")
        case .missingCenter:
            return LocalizationService.shared.localizedString("errNoCenter", table: "inventory")
        case .remoteStale:
            return LocalizationService.shared.localizedString(
                "mutationsBlocked",
                table: "inventory"
            )
        case .restoreNotSupported:
            return LocalizationService.shared.localizedString("errRestoreUnsupported", table: "inventory")
        case .partialBatchUpdate(let succeeded, let failed, let failedNames, let underlying):
            let names = failedNames.prefix(3).joined(separator: ", ")
            let more = failedNames.count > 3 ? " +\(failedNames.count - 3)" : ""
            let detail = NetworkError.userFacingMessage(underlying)
            if names.isEmpty {
                return String(
                    format: LocalizationService.shared.localizedString("errBatch", table: "inventory"),
                    succeeded,
                    failed,
                    detail
                )
            }
            return String(
                format: LocalizationService.shared.localizedString("errBatchNames", table: "inventory"),
                succeeded,
                failed,
                names + more,
                detail
            )
        }
    }
}
