//
//  DiveHubiOSCompatibility.swift
//  DiveHub
//
//  iOS 16 fallbacks for APIs introduced in iOS 17+.
//

import SwiftUI
import UIKit

// MARK: - onChange (iOS 17 two-parameter form)

extension View {
    func onValueChange<V: Equatable>(of value: V, perform action: @escaping (V) -> Void) -> some View {
        modifier(OnValueChangeModifier(value: value, action: action))
    }

    func onValueChange<V: Equatable>(
        of value: V,
        perform action: @escaping (_ previous: V, _ current: V) -> Void
    ) -> some View {
        modifier(OnValueChangeWithPreviousModifier(value: value, action: action))
    }
}

private struct OnValueChangeModifier<V: Equatable>: ViewModifier {
    let value: V
    let action: (V) -> Void

    func body(content: Content) -> some View {
        if #available(iOS 17.0, *) {
            content.onChange(of: value) { _, new in action(new) }
        } else {
            content.onChange(of: value, perform: action)
        }
    }
}

private struct OnValueChangeWithPreviousModifier<V: Equatable>: ViewModifier {
    let value: V
    let action: (V, V) -> Void
    @State private var previous: V?

    func body(content: Content) -> some View {
        if #available(iOS 17.0, *) {
            content.onChange(of: value, action)
        } else {
            content
                .onChange(of: value) { new in
                    if let prev = previous {
                        action(prev, new)
                    }
                    previous = new
                }
                .onAppear {
                    previous = value
                }
        }
    }
}

// MARK: - ContentUnavailableView

struct DiveHubContentUnavailable: View {
    let title: String
    let systemImage: String
    let description: Text

    var body: some View {
        if #available(iOS 17.0, *) {
            ContentUnavailableView(title, systemImage: systemImage, description: description)
        } else {
            contentUnavailableFallback()
        }
    }
}

struct DiveHubContentUnavailableWithActions<Actions: View>: View {
    let title: String
    let systemImage: String
    let description: Text
    @ViewBuilder let actions: () -> Actions

    var body: some View {
        if #available(iOS 17.0, *) {
            ContentUnavailableView {
                Label(title, systemImage: systemImage)
            } description: {
                description
            } actions: {
                actions()
            }
        } else {
            contentUnavailableFallback(includeActions: true, actions: actions)
        }
    }

    @ViewBuilder
    private func contentUnavailableFallback(
        includeActions: Bool,
        @ViewBuilder actions: () -> Actions
    ) -> some View {
        VStack(spacing: 20) {
            VStack(spacing: 12) {
                Image(systemName: systemImage)
                    .font(.system(size: 48))
                    .foregroundColor(.secondary)
                Text(title)
                    .font(.title2)
                    .fontWeight(.semibold)
                    .multilineTextAlignment(.center)
                description
                    .font(.subheadline)
                    .foregroundColor(.secondary)
                    .multilineTextAlignment(.center)
            }
            if includeActions {
                VStack(spacing: 12) {
                    actions()
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding()
    }
}

private extension DiveHubContentUnavailable {
    @ViewBuilder
    func contentUnavailableFallback() -> some View {
        VStack(spacing: 12) {
            Image(systemName: systemImage)
                .font(.system(size: 48))
                .foregroundColor(.secondary)
            Text(title)
                .font(.title2)
                .fontWeight(.semibold)
                .multilineTextAlignment(.center)
            description
                .font(.subheadline)
                .foregroundColor(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .padding()
    }
}

// MARK: - sensoryFeedback

extension View {
    func diveHubSelectionHaptic<T: Equatable>(trigger: T) -> some View {
        modifier(DiveHubSelectionHapticModifier(trigger: trigger))
    }
}

private struct DiveHubSelectionHapticModifier<T: Equatable>: ViewModifier {
    let trigger: T

    func body(content: Content) -> some View {
        if #available(iOS 17.0, *) {
            content.sensoryFeedback(.selection, trigger: trigger)
        } else {
            content.onChange(of: trigger) { _ in
                UISelectionFeedbackGenerator().selectionChanged()
            }
        }
    }
}

// MARK: - ScrollView contentMargins

extension View {
    func diveHubHorizontalScrollContentMargins(_ length: CGFloat) -> some View {
        modifier(DiveHubHorizontalScrollContentMarginsModifier(length: length))
    }

    func diveHubScrollContentMarginFallback(_ length: CGFloat) -> some View {
        modifier(DiveHubScrollContentMarginFallbackModifier(length: length))
    }
}

private struct DiveHubHorizontalScrollContentMarginsModifier: ViewModifier {
    let length: CGFloat

    func body(content: Content) -> some View {
        if #available(iOS 17.0, *) {
            content.contentMargins(.horizontal, length, for: .scrollContent)
        } else {
            content
        }
    }
}

private struct DiveHubScrollContentMarginFallbackModifier: ViewModifier {
    let length: CGFloat

    func body(content: Content) -> some View {
        if #available(iOS 17.0, *) {
            content
        } else {
            content.padding(.horizontal, length)
        }
    }
}

// MARK: - safeAreaPadding (iOS 17)

extension View {
    func diveHubSafeAreaPadding(_ edges: Edge.Set = .all, _ length: CGFloat? = nil) -> some View {
        modifier(DiveHubSafeAreaPaddingModifier(edges: edges, length: length))
    }
}

private struct DiveHubSafeAreaPaddingModifier: ViewModifier {
    let edges: Edge.Set
    let length: CGFloat?

    func body(content: Content) -> some View {
        if #available(iOS 17.0, *) {
            if let length {
                content.safeAreaPadding(edges, length)
            } else {
                content.safeAreaPadding(edges)
            }
        } else if let length {
            content.padding(edges, length)
        } else {
            content
        }
    }
}

// MARK: - navigationDestination(item:) (iOS 17; isPresented on iOS 16)

extension View {
    func diveHubNavigationDestination<Item, Destination: View>(
        item: Binding<Item?>,
        @ViewBuilder destination: @escaping (Item) -> Destination
    ) -> some View where Item: Hashable {
        modifier(DiveHubNavigationDestinationModifier(item: item, destination: destination))
    }
}

private struct DiveHubNavigationDestinationModifier<Item: Hashable, Destination: View>: ViewModifier {
    @Binding var item: Item?
    let destination: (Item) -> Destination

    func body(content: Content) -> some View {
        if #available(iOS 17.0, *) {
            content.navigationDestination(item: $item, destination: destination)
        } else {
            content.navigationDestination(
                isPresented: Binding(
                    get: { item != nil },
                    set: { if !$0 { item = nil } }
                )
            ) {
                if let value = item {
                    destination(value)
                }
            }
        }
    }
}
