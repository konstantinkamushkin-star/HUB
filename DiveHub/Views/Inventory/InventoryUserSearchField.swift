//
//  InventoryUserSearchField.swift
//  DiveHub
//
//  Search/select DiveHub users for inventory recipient / responsible fields.
//

import SwiftUI

struct InventoryUserSearchField: View {
    @Binding var selectedUserId: String
    @Binding var selectedUserName: String
    var placeholder: String

    @State private var query = ""
    @State private var results: [User] = []
    @State private var isSearching = false
    @State private var searchError: String?
    @State private var searchTask: Task<Void, Never>?

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            TextField(placeholder, text: $query)
                .textFieldStyle(.roundedBorder)
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .onValueChange(of: query) { _, newValue in
                    scheduleSearch(newValue)
                }

            if !selectedUserName.isEmpty {
                HStack {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundColor(.divePrimary)
                    Text(selectedUserName)
                        .font(.subheadline)
                    Spacer()
                    Button {
                        selectedUserId = ""
                        selectedUserName = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundColor(.secondary)
                    }
                    .buttonStyle(.plain)
                }
            }

            if isSearching {
                ProgressView()
                    .frame(maxWidth: .infinity)
            } else if let searchError {
                Text(searchError)
                    .font(.caption)
                    .foregroundColor(.red)
            } else if !results.isEmpty {
                ForEach(results.prefix(8)) { user in
                    Button {
                        selectedUserId = user.id
                        selectedUserName = user.displayName
                        query = user.displayName
                        results = []
                    } label: {
                        HStack {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(user.displayName)
                                    .foregroundColor(.primary)
                                Text(user.email)
                                    .font(.caption)
                                    .foregroundColor(.secondary)
                            }
                            Spacer()
                            if selectedUserId == user.id {
                                Image(systemName: "checkmark")
                                    .foregroundColor(.divePrimary)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func scheduleSearch(_ raw: String) {
        searchTask?.cancel()
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count >= 2 else {
            results = []
            searchError = nil
            isSearching = false
            return
        }
        // Keep free-text name when user types without selecting.
        if selectedUserId.isEmpty {
            selectedUserName = trimmed
        } else if trimmed != selectedUserName {
            selectedUserId = ""
            selectedUserName = trimmed
        }
        searchTask = Task {
            try? await Task.sleep(nanoseconds: 350_000_000)
            guard !Task.isCancelled else { return }
            await MainActor.run {
                isSearching = true
                searchError = nil
            }
            do {
                let found = try await NetworkService.shared.searchUsers(query: trimmed)
                guard !Task.isCancelled else { return }
                await MainActor.run {
                    results = found
                    isSearching = false
                }
            } catch {
                guard !Task.isCancelled else { return }
                await MainActor.run {
                    searchError = NetworkError.userFacingMessage(error)
                    results = []
                    isSearching = false
                }
            }
        }
    }
}
