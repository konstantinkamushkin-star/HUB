//
//  ProfileAvatarPickerSheet.swift
//  DiveHub
//
//  Action-sheet style avatar source picker: diving presets + library/camera.
//

import SwiftUI
import UIKit

struct ProfileAvatarPickerSheet: View {
    let selectedPresetURL: String?
    let onSelectPreset: (ProfileAvatarPresets.Item) -> Void
    let onPickPhoto: () -> Void
    let onTakePhoto: () -> Void
    let onCancel: () -> Void

    private let localizationService = LocalizationService.shared
    private let cameraAvailable = UIImagePickerController.isSourceTypeAvailable(.camera)

    var body: some View {
        VStack(spacing: 12) {
            VStack(spacing: 0) {
                Text(localizationService.localizedString("editProfileAvatarSourceTitle", table: "common"))
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 20)
                    .padding(.top, 16)
                    .padding(.bottom, 14)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 12) {
                        ForEach(ProfileAvatarPresets.all) { item in
                            let selected = selectedPresetURL == item.avatarURLValue
                            Button {
                                onSelectPreset(item)
                            } label: {
                                Image(item.assetName)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(width: 72, height: 72)
                                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                                            .stroke(selected ? Color.divePrimary : Color.clear, lineWidth: 3)
                                    )
                                    .shadow(color: Color.divePrimary.opacity(selected ? 0.35 : 0), radius: 8, y: 2)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel(item.id)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 14)
                }

                Divider()

                sheetActionButton(
                    title: localizationService.localizedString("editProfileAvatarPhoto", table: "common"),
                    action: onPickPhoto
                )

                if cameraAvailable {
                    Divider()
                    sheetActionButton(
                        title: localizationService.localizedString("editProfileAvatarCamera", table: "common"),
                        action: onTakePhoto
                    )
                }
            }
            .background(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(Color(.secondarySystemGroupedBackground))
            )

            Button(action: onCancel) {
                Text(localizationService.localizedString("cancel", table: "common"))
                    .font(.body.weight(.semibold))
                    .foregroundStyle(Color.divePrimary)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 16)
            }
            .buttonStyle(.plain)
            .background(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(Color(.secondarySystemGroupedBackground))
            )
        }
        .padding(.horizontal, 12)
        .padding(.bottom, 8)
        .padding(.top, 4)
        .background(Color.clear)
    }

    private func sheetActionButton(title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.body)
                .foregroundStyle(Color.divePrimary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 16)
        }
        .buttonStyle(.plain)
    }
}
