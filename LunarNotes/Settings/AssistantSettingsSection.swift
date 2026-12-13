import SwiftUI

/// Settings › Assistant: whether it's on, what answers, and the key if a cloud model is chosen. The key is kept in the
/// keychain; nothing is sent anywhere until a question is asked from the editor's panel.
struct AssistantSettingsSection: View {
    @AppStorage(AssistantSettings.enabledKey) private var enabled = true
    @State private var cloud: AssistantSettings.Cloud?
    @State private var key = ""
    @State private var saved = false

    private var onDevice: Bool { AssistantSettings.onDeviceAvailable }

    var body: some View {
        SettingsSection("Assistant", note: "The assistant answers from what was written on the pages, using Apple's on-device model where it's available. Choose a cloud model to use a stronger one: then the notes on show and your question are sent to that model, and your key is kept in this device's keychain only.") {
            Toggle("Assistant", isOn: $enabled)
                .settingsRow()
                .accessibilityIdentifier("settings.assistant.on")
            SettingsValueRow(title: "On This Device", value: onDevice ? String(localized: "Ready") : String(localized: "Not available"))
                .accessibilityIdentifier("settings.assistant.onDevice")
            SettingsChoiceRow(title: "Cloud Model", value: cloud?.name ?? String(localized: "None"), selection: $cloud) {
                Text("None").tag(AssistantSettings.Cloud?.none)
                ForEach(AssistantSettings.Cloud.allCases) { model in
                    Text(model.name).tag(AssistantSettings.Cloud?.some(model))
                }
            }
            .accessibilityIdentifier("settings.assistant.cloud")
            if let cloud {
                keyRow(cloud)
            }
        }
        .task { cloud = AssistantSettings.cloud }
        .onChange(of: cloud) { _, chosen in
            AssistantSettings.cloud = chosen
            saved = false
            key = chosen.flatMap { AssistantKeys.key(for: $0) } ?? ""
        }
    }

    /// The key for the chosen cloud model, with Save and Remove. It is never shown once saved.
    private func keyRow(_ cloud: AssistantSettings.Cloud) -> some View {
        VStack(alignment: .leading, spacing: Space.x2) {
            Text("API Key").font(.subheadline.weight(.medium)).foregroundStyle(Color.ink)
            SecureField(cloud.keyHint, text: $key)
                .textFieldStyle(.plain)
                .font(.system(.footnote, design: .monospaced))
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .padding(Space.x3)
                .background(Color.well)
                .clipShape(.rect(cornerRadius: Radius.plate, style: .continuous))
                .overlay { RoundedRectangle(cornerRadius: Radius.plate, style: .continuous).strokeBorder(Color.hairline) }
                .accessibilityIdentifier("settings.assistant.key")
            HStack(spacing: Space.x3) {
                Button("Save Key") {
                    AssistantKeys.setKey(key, for: cloud)
                    saved = true
                }
                .buttonStyle(.lunarNotes(.primary, compact: true))
                .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if AssistantKeys.hasKey(for: cloud) {
                    Button("Remove Key", role: .destructive) {
                        AssistantKeys.setKey(nil, for: cloud)
                        key = ""
                        saved = false
                    }
                    .buttonStyle(.lunarNotes(.secondary, compact: true))
                }
                if saved {
                    Text("Saved").font(.footnote).foregroundStyle(Color.textSecondary)
                }
            }
        }
        .padding(.vertical, Space.x2)
        .settingsRow()
    }
}
