//
//  MyDiveSiteContributionsView.swift
//  DiveHub — list dive-site suggestions + retry support chat when thread missing.
//

import SwiftUI

struct MyDiveSiteContributionsView: View {
    @StateObject private var localizationService = LocalizationService.shared
    @State private var rows: [NetworkService.DiveSiteContributionMineItem] = []
    @State private var loading = true
    @State private var refreshing = false
    @State private var errorText: String?
    @State private var chatBusyId: String?
    @State private var chatError: String?
    @State private var openConversation: ChatConversation?

    var body: some View {
        Group {
            if loading && rows.isEmpty {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if let errorText, rows.isEmpty {
                VStack(spacing: 12) {
                    Text(errorText)
                        .foregroundColor(.red)
                        .multilineTextAlignment(.center)
                    Button(localizationService.localizedString("retry", table: "common")) {
                        Task { await load() }
                    }
                }
                .padding()
            } else if rows.isEmpty {
                Text(localizationService.localizedString("contributionEmptyList", table: "diveSite"))
                    .foregroundColor(.secondary)
                    .padding()
            } else {
                List {
                    ForEach(rows) { row in
                        contributionRow(row)
                    }
                }
                .listStyle(.insetGrouped)
                .refreshable { await load(isRefresh: true) }
            }
        }
        .navigationTitle(localizationService.localizedString("myDiveSiteContributions", table: "diveSite"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .navigationBarTrailing) {
                Button {
                    Task { await load(isRefresh: true) }
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .disabled(loading || refreshing)
            }
        }
        .task { await load() }
        .alert(
            localizationService.localizedString("error", table: "common"),
            isPresented: Binding(
                get: { chatError != nil },
                set: { if !$0 { chatError = nil } }
            )
        ) {
            Button(localizationService.localizedString("ok", table: "common"), role: .cancel) {
                chatError = nil
            }
        } message: {
            Text(chatError ?? "")
        }
        .sheet(item: $openConversation) { conversation in
            NavigationStack {
                ChatDetailView(conversation: conversation)
            }
        }
    }

    @ViewBuilder
    private func contributionRow(_ row: NetworkService.DiveSiteContributionMineItem) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text(typeLabel(row.contributionType))
                    .font(.caption)
                    .fontWeight(.semibold)
                    .foregroundColor(.divePrimary)
                Spacer()
                Text(statusLabel(row.status))
                    .font(.caption)
                    .foregroundColor(.secondary)
            }
            if let siteName = row.diveSiteName?.trimmingCharacters(in: .whitespacesAndNewlines),
               !siteName.isEmpty {
                Text(
                    "\(localizationService.localizedString("diveSite", table: "logbook")): \(siteName)"
                )
                .font(.caption)
                .foregroundColor(.secondary)
            }
            if let message = row.message, !message.isEmpty {
                Text(message)
                    .font(.body)
            }
            if let reason = row.rejectionReason, !reason.isEmpty {
                Text(
                    String(
                        format: localizationService.localizedString("contributionRowRejection", table: "diveSite"),
                        reason
                    )
                )
                .font(.caption)
                .foregroundColor(.red)
            }
            if let created = row.createdAt, !created.isEmpty {
                Text(created)
                    .font(.caption2)
                    .foregroundColor(.secondary)
            }

            let missingChat = row.chatConversationId == nil || row.chatConversationId?.isEmpty == true
            if missingChat {
                Text(localizationService.localizedString("contributionChatMissingHint", table: "diveSite"))
                    .font(.caption)
                    .foregroundColor(.orange)
            }
            Button {
                Task { await openOrRetryChat(for: row) }
            } label: {
                HStack {
                    if chatBusyId == row.id {
                        ProgressView()
                    }
                    Text(
                        localizationService.localizedString(
                            missingChat ? "contributionRetrySupportChat" : "contributionOpenSupportChat",
                            table: "diveSite"
                        )
                    )
                }
            }
            .disabled(chatBusyId != nil)
        }
        .padding(.vertical, 4)
    }

    private func typeLabel(_ raw: String) -> String {
        switch raw.lowercased() {
        case "correction":
            return localizationService.localizedString("contributionTypeCorrection", table: "diveSite")
        case "new_site":
            return localizationService.localizedString("contributionTypeNewSite", table: "diveSite")
        default:
            return raw
        }
    }

    private func statusLabel(_ raw: String) -> String {
        switch raw.lowercased() {
        case "pending":
            return localizationService.localizedString("contributionStatusPending", table: "diveSite")
        case "approved":
            return localizationService.localizedString("contributionStatusApproved", table: "diveSite")
        case "rejected":
            return localizationService.localizedString("contributionStatusRejected", table: "diveSite")
        default:
            return raw
        }
    }

    private func load(isRefresh: Bool = false) async {
        if isRefresh { refreshing = true } else if rows.isEmpty { loading = true }
        errorText = nil
        defer {
            loading = false
            refreshing = false
        }
        do {
            rows = try await NetworkService.shared.listMyDiveSiteContributions()
        } catch {
            if rows.isEmpty {
                errorText = NetworkError.userFacingMessage(error)
            }
        }
    }

    private func openOrRetryChat(for row: NetworkService.DiveSiteContributionMineItem) async {
        guard chatBusyId == nil else { return }
        chatBusyId = row.id
        chatError = nil
        defer { chatBusyId = nil }
        do {
            let conv = try await NetworkService.shared.openContributionSupportChat(
                contributionId: row.id
            )
            if let idx = rows.firstIndex(where: { $0.id == row.id }) {
                rows[idx].chatConversationId = conv.id
            }
            openConversation = conv
        } catch {
            chatError = NetworkError.userFacingMessage(error)
        }
    }
}
