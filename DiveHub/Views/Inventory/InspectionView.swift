//
//  InspectionView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import UIKit

struct InspectionView: View {
    let item: GearItem
    @ObservedObject var viewModel: InventoryViewModel
    @Environment(\.dismiss) var dismiss
    @StateObject private var localizationService = LocalizationService.shared
    
    @State private var selectedTemplate: ChecklistTemplate?
    @State private var checklistItems: [Inspection.ChecklistItem] = []
    @State private var notes: String = ""
    @State private var result: Inspection.InspectionResult = .passed
    @State private var signature: UIImage?
    @State private var showSignaturePad = false
    @State private var currentItemIndex = 0
    @State private var isSaving = false
    @State private var saveError: String?

    private func inv(_ key: String) -> String {
        localizationService.localizedString(key, table: "inventory")
    }
    
    var body: some View {
        NavigationView {
            VStack(spacing: 0) {
                if checklistItems.isEmpty {
                    templateSelectionView
                } else {
                    checklistView
                }
            }
            .navigationTitle("\(inv("inspection")): \(item.displayName)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .navigationBarLeading) {
                    Button(inv("cancel")) {
                        dismiss()
                    }
                    .disabled(isSaving)
                }
            }
            .alert("ui_logbook_error".localized, isPresented: Binding(
                get: { saveError != nil },
                set: { if !$0 { saveError = nil } }
            )) {
                Button("ok".localized, role: .cancel) { saveError = nil }
            } message: {
                Text(saveError ?? "")
            }
        }
    }
    
    // MARK: - Template Selection
    private var templateSelectionView: some View {
        Form {
            Section(inv("selectChecklistTemplate")) {
                if viewModel.checklistTemplates.isEmpty {
                    Text(inv("noTemplatesAvailable"))
                        .foregroundColor(.secondary)
                } else {
                    ForEach(viewModel.checklistTemplates.filter { $0.category == item.category || $0.category == .other }) { template in
                        Button(action: {
                            selectedTemplate = template
                            loadTemplate(template)
                        }) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(template.name)
                                    .font(.headline)
                                    .foregroundColor(.primary)
                                
                                if let description = template.description {
                                    Text(description)
                                        .font(.caption)
                                        .foregroundColor(.secondary)
                                }
                                
                                Text("\(template.items.count) \(inv("items"))")
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                        }
                    }
                }
            }
            
            Section {
                Button(inv("startWithoutTemplate")) {
                    startWithoutTemplate()
                }
            }
        }
    }
    
    // MARK: - Checklist View
    private var checklistView: some View {
        VStack(spacing: 0) {
            // Progress indicator
            if checklistItems.count > 1 {
                ProgressView(value: Double(currentItemIndex + 1), total: Double(checklistItems.count))
                    .padding()
            }
            
            // Checklist items
            TabView(selection: $currentItemIndex) {
                ForEach(Array(checklistItems.enumerated()), id: \.element.id) { index, item in
                    ChecklistItemView(
                        item: item,
                        onUpdate: { updatedItem in
                            checklistItems[index] = updatedItem
                        }
                    )
                    .tag(index)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            
            // Navigation
            HStack {
                if currentItemIndex > 0 {
                    Button(inv("previous")) {
                        withAnimation {
                            currentItemIndex -= 1
                        }
                    }
                }
                
                Spacer()
                
                if currentItemIndex < checklistItems.count - 1 {
                    Button(inv("next")) {
                        withAnimation {
                            currentItemIndex += 1
                        }
                    }
                } else {
                    Button(inv("complete")) {
                        showCompletionView = true
                    }
                }
            }
            .padding()
            
            // Completion view
            if showCompletionView {
                completionView
            }
        }
    }
    
    @State private var showCompletionView = false
    
    // MARK: - Completion View
    private var completionView: some View {
        Form {
            Section(inv("inspectionResult")) {
                Picker(inv("result"), selection: $result) {
                    Text(inv("passed")).tag(Inspection.InspectionResult.passed)
                    Text(inv("failed")).tag(Inspection.InspectionResult.failed)
                    Text(inv("conditional")).tag(Inspection.InspectionResult.conditional)
                }
            }
            
            Section(inv("notes")) {
                TextEditor(text: $notes)
                    .frame(height: 100)
            }
            
            Section(inv("signature")) {
                if let signature = signature {
                    Image(uiImage: signature)
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                        .frame(height: 150)
                        .border(Color.gray, width: 1)
                }
                
                Button(inv("addSignature")) {
                    showSignaturePad = true
                }
            }
            
            Section {
                Button(inv("saveInspection")) {
                    saveInspection()
                }
                .disabled(signature == nil || isSaving)
            }
        }
        .sheet(isPresented: $showSignaturePad) {
            SimpleSignaturePadView(signature: $signature)
        }
    }
    
    private func loadTemplate(_ template: ChecklistTemplate) {
        checklistItems = template.items.map { templateItem in
            Inspection.ChecklistItem(
                id: templateItem.id,
                title: templateItem.title,
                description: templateItem.description,
                isRequired: templateItem.isRequired,
                status: .notChecked,
                comment: nil,
                photos: [],
                checkedAt: nil
            )
        }
    }
    
    private func startWithoutTemplate() {
        // Create basic checklist
        checklistItems = [
            Inspection.ChecklistItem(
                id: UUID().uuidString,
                title: inv("visualInspection"),
                description: inv("checkVisibleDamage"),
                isRequired: true,
                status: .notChecked,
                comment: nil,
                photos: [],
                checkedAt: nil
            ),
            Inspection.ChecklistItem(
                id: UUID().uuidString,
                title: inv("functionalityTest"),
                description: inv("testBasicFunctionality"),
                isRequired: true,
                status: .notChecked,
                comment: nil,
                photos: [],
                checkedAt: nil
            )
        ]
    }
    
    private func saveInspection() {
        guard !isSaving else { return }
        isSaving = true
        saveError = nil
        Task {
            do {
                try await viewModel.completeInspection(
                    item: item,
                    result: result,
                    notes: notes.isEmpty ? nil : notes,
                    checklistTitles: checklistItems.map(\.title),
                    signatureBase64: signature?.pngData()?.base64EncodedString(),
                    nextInspectionDate: calculateNextInspectionDate()
                )
                await MainActor.run {
                    isSaving = false
                    dismiss()
                }
            } catch {
                await MainActor.run {
                    isSaving = false
                    saveError = NetworkError.userFacingMessage(error)
                }
            }
        }
    }
    
    private func calculateNextInspectionDate() -> Date? {
        let interval = item.inspectionIntervalDays ?? selectedTemplate?.inspectionIntervalDays ?? 90
        return Calendar.current.date(byAdding: .day, value: interval, to: Date())
    }
}

// MARK: - Checklist Item View
struct ChecklistItemView: View {
    let item: Inspection.ChecklistItem
    let onUpdate: (Inspection.ChecklistItem) -> Void
    
    @State private var status: Inspection.ChecklistItem.ChecklistItemStatus = .notChecked
    @State private var comment: String = ""
    @StateObject private var localizationService = LocalizationService.shared

    private func inv(_ key: String) -> String {
        localizationService.localizedString(key, table: "inventory")
    }
    
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                Text(item.title)
                    .font(.title2)
                    .fontWeight(.bold)
                
                if let description = item.description {
                    Text(description)
                        .font(.body)
                        .foregroundColor(.secondary)
                }
                
                if item.isRequired {
                    Text(inv("required"))
                        .font(.caption)
                        .foregroundColor(.red)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(Color.red.opacity(0.1))
                        .cornerRadius(8)
                }
                
                Divider()
                
                Text(inv("status"))
                    .font(.headline)
                
                Picker(inv("status"), selection: $status) {
                    Text(inv("notChecked")).tag(Inspection.ChecklistItem.ChecklistItemStatus.notChecked)
                    Text(inv("passed")).tag(Inspection.ChecklistItem.ChecklistItemStatus.passed)
                    Text(inv("failed")).tag(Inspection.ChecklistItem.ChecklistItemStatus.failed)
                    Text(inv("na")).tag(Inspection.ChecklistItem.ChecklistItemStatus.notApplicable)
                }
                .pickerStyle(.segmented)
                .onValueChange(of: status) { _ in
                    updateItem()
                }
                
                if status != .notChecked && status != .notApplicable {
                    Text(inv("comment"))
                        .font(.headline)
                    
                    TextEditor(text: $comment)
                        .frame(height: 100)
                        .border(Color.gray, width: 1)
                        .onValueChange(of: comment) { _ in
                            updateItem()
                        }
                }
            }
            .padding()
        }
        .onAppear {
            status = item.status
            comment = item.comment ?? ""
        }
    }
    
    private func updateItem() {
        var updated = item
        updated.status = status
        updated.comment = comment.isEmpty ? nil : comment
        if status != .notChecked {
            updated.checkedAt = Date()
        }
        onUpdate(updated)
    }
}

// MARK: - Simple Signature Pad
struct SimpleSignaturePadView: View {
    @Binding var signature: UIImage?
    @Environment(\.dismiss) var dismiss
    @State private var strokes: [[CGPoint]] = []
    @State private var currentStroke: [CGPoint] = []
    @State private var canvasSize: CGSize = .zero
    @StateObject private var localizationService = LocalizationService.shared

    private func inv(_ key: String) -> String {
        localizationService.localizedString(key, table: "inventory")
    }

    private var hasInk: Bool {
        !strokes.isEmpty || currentStroke.count >= 2
    }
    
    var body: some View {
        NavigationView {
            VStack {
                Canvas { context, size in
                    let style = StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round)
                    for stroke in strokes where stroke.count >= 2 {
                        var path = Path()
                        path.addLines(stroke)
                        context.stroke(path, with: .color(.black), style: style)
                    }
                    if currentStroke.count >= 2 {
                        var path = Path()
                        path.addLines(currentStroke)
                        context.stroke(path, with: .color(.black), style: style)
                    }
                }
                .frame(height: 300)
                .background(Color.white)
                .background(
                    GeometryReader { geo in
                        Color.clear.preference(key: SignatureCanvasSizeKey.self, value: geo.size)
                    }
                )
                .onPreferenceChange(SignatureCanvasSizeKey.self) { canvasSize = $0 }
                .gesture(
                    DragGesture(minimumDistance: 0)
                        .onChanged { value in
                            if currentStroke.isEmpty {
                                currentStroke = [value.location]
                            } else {
                                currentStroke.append(value.location)
                            }
                        }
                        .onEnded { _ in
                            if currentStroke.count >= 2 {
                                strokes.append(currentStroke)
                            }
                            currentStroke = []
                        }
                )
                
                HStack {
                    Button(inv("clear")) {
                        strokes = []
                        currentStroke = []
                    }
                    
                    Spacer()
                    
                    Button(inv("cancel")) {
                        dismiss()
                    }
                    
                    Button(inv("done")) {
                        if let image = renderSignatureImage() {
                            signature = image
                            dismiss()
                        }
                    }
                    .disabled(!hasInk)
                }
                .padding()
            }
            .navigationTitle(inv("signature"))
        }
    }

    private func renderSignatureImage() -> UIImage? {
        var all = strokes
        if currentStroke.count >= 2 {
            all.append(currentStroke)
        }
        guard !all.isEmpty else { return nil }

        let source = canvasSize.width > 1 && canvasSize.height > 1
            ? canvasSize
            : CGSize(width: 900, height: 300)
        let scale: CGFloat = 2
        let pixelSize = CGSize(width: source.width * scale, height: source.height * scale)
        let renderer = UIGraphicsImageRenderer(size: pixelSize)
        return renderer.image { ctx in
            UIColor.white.setFill()
            ctx.fill(CGRect(origin: .zero, size: pixelSize))
            UIColor.black.setStroke()
            for stroke in all where stroke.count >= 2 {
                let path = UIBezierPath()
                path.lineWidth = 3 * scale
                path.lineCapStyle = .round
                path.lineJoinStyle = .round
                path.move(to: CGPoint(x: stroke[0].x * scale, y: stroke[0].y * scale))
                for point in stroke.dropFirst() {
                    path.addLine(to: CGPoint(x: point.x * scale, y: point.y * scale))
                }
                path.stroke()
            }
        }
    }
}

private struct SignatureCanvasSizeKey: PreferenceKey {
    static var defaultValue: CGSize = .zero
    static func reduce(value: inout CGSize, nextValue: () -> CGSize) {
        value = nextValue()
    }
}

#Preview {
    let viewModel = InventoryViewModel()
    let sampleItem = GearItem(
        id: "1",
        diveCenterId: "dc1",
        name: "Regulator",
        category: .regulator,
        status: .available,
        condition: .good
    )
    return InspectionView(item: sampleItem, viewModel: viewModel)
}
