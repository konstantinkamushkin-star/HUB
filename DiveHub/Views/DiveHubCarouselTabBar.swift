//
//  DiveHubCarouselTabBar.swift
//  DiveHub
//
//  Общая нижняя панель (карусель) в стиле вкладок дайвера.
//

import SwiftUI
import UIKit

struct CarouselTabItem: Identifiable {
    let id: Int
    let title: String
    let systemImage: String
    let accessibilityLabel: String?
    /// Unread count shown as a red badge on the tab icon (nil / 0 = hidden).
    var badgeCount: Int? = nil
}

enum DiveHubTabBarStyle {
    static let rowHeight: CGFloat = 62
    static let selectionCorner: CGFloat = 18
    static let iconSize: CGFloat = 26
    static let iconSquare: CGFloat = 28
    static let iconLabelSpacing: CGFloat = 4
    static let selectionPaddingH: CGFloat = 6
    static let selectionPaddingV: CGFloat = 5
    static let hStackSpacing: CGFloat = 6
    static let rowHorizontalPadding: CGFloat = 16
    static let scrollContentMarginH: CGFloat = 12
    static let slotEdgePadding: CGFloat = 16
    static let slotInterItem: CGFloat = 6
    static let slotMin: CGFloat = 54
    static let slotMax: CGFloat = 70
    /// Доп. зазор между контентом и таб-баром.
    static let contentBottomExtra: CGFloat = 14
    /// Доля нижнего safe area (home indicator), учитываемая в отступах.
    static let bottomSafeAreaFactor: CGFloat = 0.5
}

private struct SystemChromeTabBarBlur: UIViewRepresentable {
    func makeUIView(context: Context) -> UIVisualEffectView {
        let view = UIVisualEffectView(effect: UIBlurEffect(style: .systemChromeMaterial))
        view.isUserInteractionEnabled = false
        return view
    }

    func updateUIView(_ uiView: UIVisualEffectView, context: Context) {}
}

func diveHubReferenceTabBarWidth() -> CGFloat {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
    if let w = scene?.windows.first(where: \.isKeyWindow)?.bounds.width ?? scene?.windows.first?.bounds.width {
        return w
    }
    return UIScreen.main.bounds.width
}

/// Полноширинная нижняя карусель: blur, линия сверху, скролл, капсула выбора.
struct DiveHubCarouselTabBar: View {
    let items: [CarouselTabItem]
    @Binding var selectedTab: Int
    /// Если `nil`, используется `min(5, max(2, items.count))` — как у дайверов при нескольких вкладках.
    var visibleColumnBasis: CGFloat? = nil
    /// Измените значение (например при смене набора вкладок), чтобы снова проскроллить к выбранной.
    var scrollAnchorNonce: Int = 0

    @Environment(\.displayScale) private var displayScale
    @Environment(\.colorScheme) private var colorScheme

    /// Home indicator / нижний safe area активного окна.
    static func bottomSafeAreaInset() -> CGFloat {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
        let window = scene?.windows.first(where: \.isKeyWindow) ?? scene?.windows.first
        return max(window?.safeAreaInsets.bottom ?? 0, 0)
    }

    private static func effectiveBottomSafeArea() -> CGFloat {
        bottomSafeAreaInset() * DiveHubTabBarStyle.bottomSafeAreaFactor
    }

    static func contentBottomInset(displayScale: CGFloat) -> CGFloat {
        _ = displayScale
        return DiveHubTabBarStyle.rowHeight
            + DiveHubTabBarStyle.contentBottomExtra
            + effectiveBottomSafeArea()
    }

    private var tabBarChromeHeight: CGFloat {
        DiveHubTabBarStyle.rowHeight + Self.effectiveBottomSafeArea()
    }

    private var tabBarBottomSafePadding: CGFloat {
        Self.effectiveBottomSafeArea()
    }

    private var resolvedColumnBasis: CGFloat {
        if let explicit = visibleColumnBasis { return explicit }
        return min(5, CGFloat(max(2, items.count)))
    }

    private var tabSlotWidth: CGFloat {
        let w = diveHubReferenceTabBarWidth()
        let edgePadding = DiveHubTabBarStyle.slotEdgePadding
        let interItem = DiveHubTabBarStyle.slotInterItem
        let visibleColumns = resolvedColumnBasis
        let gaps = interItem * max(0, visibleColumns - 1)
        let usable = w - edgePadding * 2 - gaps
        return max(DiveHubTabBarStyle.slotMin, min(DiveHubTabBarStyle.slotMax, floor(usable / visibleColumns)))
    }

    var body: some View {
        VStack(spacing: 0) {
            ScrollViewReader { proxy in
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .center, spacing: DiveHubTabBarStyle.hStackSpacing) {
                        ForEach(items) { item in
                            tabItemButton(item: item, isSelected: selectedTab == item.id)
                                .frame(width: tabSlotWidth)
                                .id(item.id)
                        }
                    }
                    .padding(.horizontal, DiveHubTabBarStyle.rowHorizontalPadding)
                    .frame(height: DiveHubTabBarStyle.rowHeight)
                }
                .scrollContentBackground(.hidden)
                .diveHubHorizontalScrollContentMargins(DiveHubTabBarStyle.scrollContentMarginH)
                .frame(height: DiveHubTabBarStyle.rowHeight)
                .onAppear {
                    proxy.scrollTo(selectedTab, anchor: .center)
                }
                .onValueChange(of: selectedTab) { _, new in
                    withAnimation(.easeInOut(duration: 0.24)) {
                        proxy.scrollTo(new, anchor: .center)
                    }
                }
                .onValueChange(of: scrollAnchorNonce) { _, _ in
                    withAnimation(.easeInOut(duration: 0.24)) {
                        proxy.scrollTo(selectedTab, anchor: .center)
                    }
                }
            }
            .padding(.bottom, tabBarBottomSafePadding)
        }
        .frame(maxWidth: .infinity)
        .frame(height: tabBarChromeHeight)
        .background {
            SystemChromeTabBarBlur()
                .ignoresSafeArea(edges: .bottom)
        }
    }

    private func tabItemButton(item: CarouselTabItem, isSelected: Bool) -> some View {
        Button {
            withAnimation(.spring(response: 0.4, dampingFraction: 0.78)) {
                selectedTab = item.id
            }
        } label: {
            VStack(spacing: DiveHubTabBarStyle.iconLabelSpacing) {
                ZStack(alignment: .topTrailing) {
                    Image(systemName: item.systemImage)
                        .font(.system(size: DiveHubTabBarStyle.iconSize, weight: isSelected ? .semibold : .medium))
                        .symbolRenderingMode(.hierarchical)
                        .foregroundStyle(isSelected ? Color.divePrimary : Color.primary.opacity(0.42))
                        .frame(width: DiveHubTabBarStyle.iconSquare, height: DiveHubTabBarStyle.iconSquare, alignment: .center)
                    if let badge = item.badgeCount, badge > 0 {
                        Text(badge > 99 ? "99+" : "\(badge)")
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, badge > 9 ? 4 : 5)
                            .padding(.vertical, 2)
                            .background(Capsule().fill(Color.red))
                            .offset(x: 8, y: -6)
                            .accessibilityLabel("\(badge) unread")
                    }
                }
                Text(item.title)
                    .font(.caption2)
                    .fontWeight(isSelected ? .semibold : .medium)
                    .tracking(-0.15)
                    .lineLimit(1)
                    .minimumScaleFactor(0.72)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .foregroundStyle(isSelected ? Color.divePrimary : Color.primary.opacity(0.48))
            }
            .padding(.horizontal, DiveHubTabBarStyle.selectionPaddingH)
            .padding(.vertical, DiveHubTabBarStyle.selectionPaddingV)
            .background {
                if isSelected {
                    ZStack {
                        RoundedRectangle(cornerRadius: DiveHubTabBarStyle.selectionCorner, style: .continuous)
                            .fill(.ultraThinMaterial)
                        RoundedRectangle(cornerRadius: DiveHubTabBarStyle.selectionCorner, style: .continuous)
                            .fill(Color.divePrimary.opacity(colorScheme == .dark ? 0.22 : 0.14))
                        RoundedRectangle(cornerRadius: DiveHubTabBarStyle.selectionCorner, style: .continuous)
                            .strokeBorder(Color.divePrimary.opacity(0.38), lineWidth: 1)
                    }
                }
            }
            .frame(maxWidth: .infinity, minHeight: DiveHubTabBarStyle.rowHeight, maxHeight: DiveHubTabBarStyle.rowHeight, alignment: .center)
            .contentShape(Rectangle())
        }
        .buttonStyle(DiveHubTabBarButtonStyle())
        .accessibilityLabel({
            let base = item.accessibilityLabel ?? item.title
            if let badge = item.badgeCount, badge > 0 {
                return "\(base), \(badge) unread"
            }
            return base
        }())
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }
}

private struct DiveHubTabBarButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.94 : 1)
            .animation(.spring(response: 0.28, dampingFraction: 0.72), value: configuration.isPressed)
    }
}
