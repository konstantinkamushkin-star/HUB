//
//  SearchView.swift
//  DiveHub
//
//  Created by admin on 16.01.2026.
//

import SwiftUI
import Combine

struct SearchView: View {
    var initialQuery: String? = nil
    @State private var searchText = ""
    @State private var searchCategory: SearchCategory = .all
    @StateObject private var viewModel = SearchViewModel()
    @StateObject private var localizationService = LocalizationService.shared
    @Environment(\.dismiss) var dismiss
    
    enum SearchCategory: String, CaseIterable {
        case all
        case sites
        case centers
        case instructors

    }
    
    var body: some View {
        NavigationView {
            VStack(spacing: 0) {
                HStack {
                    TextField(localizationService.localizedString("search", table: "common"), text: $searchText)
                        .textFieldStyle(RoundedBorderTextFieldStyle())
                        .onSubmit {
                            viewModel.search(query: searchText, category: searchCategory)
                        }
                        .onValueChange(of: searchText) { _, newValue in
                            viewModel.scheduleSearch(query: newValue, category: searchCategory)
                        }
                    
                    Button(localizationService.localizedString("cancel")) {
                        dismiss()
                    }
                }
                .padding()
                
                Picker(localizationService.localizedString("category", table: "inventory"), selection: $searchCategory) {
                    ForEach(SearchCategory.allCases, id: \.self) { category in
                        Text(categoryTitle(category)).tag(category)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal)
                .onValueChange(of: searchCategory) { _, newCategory in
                    viewModel.search(query: searchText, category: newCategory)
                }
                
                if viewModel.isLoading {
                    Spacer()
                    ProgressView()
                    Spacer()
                } else if let error = viewModel.errorMessage {
                    Spacer()
                    VStack(spacing: 12) {
                        Text(error)
                            .font(.subheadline)
                            .foregroundStyle(.red)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal)
                        Button(localizationService.localizedString("retry")) {
                            viewModel.search(query: searchText, category: searchCategory)
                        }
                        .buttonStyle(.borderedProminent)
                    }
                    Spacer()
                } else if !viewModel.hasResults && !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    Spacer()
                    VStack(spacing: 16) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 50))
                            .foregroundColor(.secondary)
                        Text("ui_search_no_results_found".localized)
                            .font(.headline)
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                } else {
                    List {
                        if !viewModel.diveSites.isEmpty {
                            Section(localizationService.localizedString("diveSites", table: "explore")) {
                                ForEach(viewModel.diveSites) { site in
                                    NavigationLink(destination: DiveSiteDetailView(site: site)) {
                                        SearchResultRow(
                                            title: site.displayName,
                                            subtitle: site.siteType.displayName,
                                            icon: "divehub.logo"
                                        )
                                    }
                                }
                            }
                        }
                        
                        if !viewModel.diveCenters.isEmpty {
                            Section(localizationService.localizedString("diveCenters", table: "explore")) {
                                ForEach(viewModel.diveCenters) { center in
                                    NavigationLink(destination: DiveCenterDetailView(center: center)) {
                                        SearchResultRow(
                                            title: center.name,
                                            subtitle: center.location.city,
                                            icon: "building.2"
                                        )
                                    }
                                }
                            }
                        }
                        
                        if !viewModel.instructors.isEmpty {
                            Section(localizationService.localizedString("instructors", table: "admin")) {
                                ForEach(viewModel.instructors) { instructor in
                                    NavigationLink(destination: InstructorDetailView(instructor: instructor)) {
                                        SearchResultRow(
                                            title: instructor.name,
                                            subtitle: instructor.certifications.joined(separator: ", "),
                                            icon: "person.circle"
                                        )
                                    }
                                }
                            }
                        }
                    }
                    .listStyle(.insetGrouped)
                }
            }
            .navigationTitle(localizationService.localizedString("search", table: "common"))
            .navigationBarTitleDisplayMode(.inline)
            .task {
                guard let q = initialQuery?.trimmingCharacters(in: .whitespacesAndNewlines), !q.isEmpty else { return }
                searchText = q
                viewModel.search(query: q, category: searchCategory)
            }
        }
    }

    private func categoryTitle(_ category: SearchCategory) -> String {
        switch category {
        case .all:
            return localizationService.localizedString("all", table: "common")
        case .sites:
            return localizationService.localizedString("diveSites", table: "explore")
        case .centers:
            return localizationService.localizedString("diveCenters", table: "explore")
        case .instructors:
            return localizationService.localizedString("instructors", table: "admin")
        }
    }
}

struct SearchResultRow: View {
    let title: String
    let subtitle: String
    let icon: String
    
    var body: some View {
        HStack {
            DiveHubSystemIcon(name: icon, color: .divePrimary, size: 22)
                .frame(width: 30)
            VStack(alignment: .leading, spacing: 4) {
                Text(title)
                    .font(.headline)
                Text(subtitle)
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
        }
        .padding(.vertical, 4)
    }
}

@MainActor
class SearchViewModel: ObservableObject {
    @Published var diveSites: [DiveSite] = []
    @Published var diveCenters: [DiveCenter] = []
    @Published var instructors: [Instructor] = []
    @Published var isLoading = false
    @Published var errorMessage: String?
    
    private var debounceTask: Task<Void, Never>?
    
    var hasResults: Bool {
        !diveSites.isEmpty || !diveCenters.isEmpty || !instructors.isEmpty
    }
    
    func scheduleSearch(query: String, category: SearchView.SearchCategory) {
        debounceTask?.cancel()
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= 2 else {
            diveSites = []
            diveCenters = []
            instructors = []
            errorMessage = nil
            isLoading = false
            return
        }
        debounceTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            search(query: trimmed, category: category)
        }
    }
    
    func search(query: String, category: SearchView.SearchCategory) {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= 2 else { return }
        isLoading = true
        errorMessage = nil
        
        Task {
            do {
                let needle = trimmed.lowercased()
                var sites: [DiveSite] = []
                var centers: [DiveCenter] = []
                var instructorRows: [Instructor] = []
                
                if category == .all || category == .sites {
                    let fetched = try await NetworkService.shared.getDiveSites(page: 1, limit: 120)
                    sites = fetched.filter { site in
                        site.displayName.lowercased().contains(needle) ||
                        (site.location.address?.lowercased().contains(needle) ?? false) ||
                        site.siteType.displayName.lowercased().contains(needle)
                    }
                }
                
                if category == .all || category == .centers {
                    let fetched = try await NetworkService.shared.getDiveCenters(page: 1, limit: 120)
                    centers = fetched.filter { center in
                        center.name.lowercased().contains(needle) ||
                        center.location.city.lowercased().contains(needle) ||
                        center.location.country.lowercased().contains(needle)
                    }
                }
                
                if category == .all || category == .instructors {
                    let users = try await NetworkService.shared.searchUsers(query: trimmed)
                    instructorRows = users
                        .filter { $0.role == .instructor }
                        .map { user in
                            Instructor(
                                id: user.id,
                                userId: user.id,
                                name: user.displayName,
                                avatarURL: user.avatarURL,
                                photoURL: user.avatarURL,
                                certifications: [],
                                languages: [],
                                bio: nil,
                                localizedBio: nil,
                                description: nil,
                                localizedDescription: nil,
                                trainingSystems: [],
                                credentials: [],
                                averageRating: 0,
                                reviewCount: 0,
                                aiSummary: nil,
                                schedule: nil,
                                diveCenterId: user.diveCenterId
                            )
                        }
                }
                
                diveSites = sites
                diveCenters = centers
                instructors = instructorRows
                isLoading = false
            } catch {
                if NetworkError.isCancellation(error) { return }
                errorMessage = NetworkError.userFacingMessage(error)
                isLoading = false
            }
        }
    }
}

#Preview {
    SearchView()
}
