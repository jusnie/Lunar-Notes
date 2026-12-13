import SwiftUI

/// Settings › Assistant: whether it's on, what answers, and the key if a cloud model is chosen. Once a key is saved,
/// the app asks the provider which models that key can use and offers them, rather than guessing. The key is kept in
/// the keychain; nothing is sent anywhere until it is asked, or a question is asked from the editor's panel.
struct AssistantSettingsSection: View {
    @AppStorage(AssistantSettings.enabledKey) private var enabled = true
    @State private var cloud: AssistantSettings.Cloud?
    @State private var key = ""
    @State private var saved = false
    @State private var models: [CloudModel] = []
    @State private var chosen = ""
    @State private var loading = false
    @State private var modelError: String?

    private var onDevice: Bool { AssistantSettings.onDeviceAvailable }
    private var hasKey: Bool {
        if CloudModels.usesFakeModels, cloud != nil { return true }
        return cloud.map { AssistantKeys.hasKey(for: $0) } ?? false
    }

    var body: some View {
        SettingsSection("Assistant", note: "The assistant answers from what was written on the pages, using Apple's on-device model where it's available. Choose a cloud model to use a stronger one: then the notes on show and your question are sent to that model, and your key is kept in this device's keychain only. The model list is the one your key can actually use.") {
            Toggle("Assistant", isOn: $enabled)
                .settingsRow()
                .accessibilityIdentifier("settings.assistant.on")
            SettingsValueRow(title: "On This Device", value: onDevice ? String(localized: "Ready") : String(localized: "Not available"))
                .accessibilityIdentifier("settings.assistant.on-device")
            SettingsChoiceRow(title: "Cloud Model", value: cloud?.name ?? String(localized: "None"), selection: $cloud) {
                Text("None").tag(AssistantSettings.Cloud?.none)
                ForEach(AssistantSettings.Cloud.allCases) { provider in
                    Text(provider.name).tag(AssistantSettings.Cloud?.some(provider))
                }
            }
            .accessibilityIdentifier("settings.assistant.cloud-model")
            if let cloud {
                keyRow(cloud)
                if hasKey {
                    modelRows(cloud)
                }
            }
        }
        .task {
            cloud = AssistantSettings.cloud
            if let cloud, AssistantKeys.hasKey(for: cloud) { await load(cloud) }
        }
        .onChange(of: cloud) { _, picked in
            AssistantSettings.cloud = picked
            saved = false
            models = []
            modelError = nil
            key = picked.flatMap { AssistantKeys.key(for: $0) } ?? ""
            if let picked, AssistantKeys.hasKey(for: picked) { Task { await load(picked) } }
        }
    }

    /// The key for the chosen provider, with Save and Remove. It is never shown once saved.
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
                .accessibilityIdentifier("settings.assistant.key-field")
            HStack(spacing: Space.x3) {
                Button("Save Key") {
                    AssistantKeys.setKey(key, for: cloud)
                    saved = true
                    Task { await load(cloud) }
                }
                .buttonStyle(.lunarNotes(.primary, compact: true))
                .disabled(key.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if hasKey {
                    Button("Remove Key", role: .destructive) {
                        AssistantKeys.setKey(nil, for: cloud)
                        key = ""
                        saved = false
                        models = []
                        modelError = nil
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

    /// What the key can reach: a menu of the provider's own models, a way to ask again, and what went wrong if it did.
    @ViewBuilder
    private func modelRows(_ cloud: AssistantSettings.Cloud) -> some View {
        if loading {
            SettingsValueRow(title: "Model", value: String(localized: "Asking the provider…"))
                .accessibilityIdentifier("settings.assistant.model.loading")
        } else if let modelError {
            VStack(alignment: .leading, spacing: Space.x2) {
                Text(modelError).font(.footnote).foregroundStyle(Color.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
                Button("Try Again") { Task { await load(cloud) } }
                    .buttonStyle(.lunarNotes(.secondary, compact: true))
            }
            .padding(.vertical, Space.x2)
            .settingsRow()
            .accessibilityIdentifier("settings.assistant.model.error")
        } else if !models.isEmpty {
            SettingsChoiceRow(title: "Model", value: readable(chosen, of: cloud), selection: $chosen) {
                // A model saved earlier that the key no longer lists is still shown, so the picker never reads blank.
                if !chosen.isEmpty, !models.contains(where: { $0.id == chosen }) {
                    Text(readable(chosen, of: cloud)).tag(chosen)
                }
                ForEach(models) { model in
                    Text(model.name).tag(model.id)
                }
            }
            .accessibilityIdentifier("settings.assistant.model")
            .onChange(of: chosen) { _, id in
                AssistantSettings.setModel(id, for: cloud)
            }
        }
    }

    private func readable(_ id: String, of cloud: AssistantSettings.Cloud) -> String {
        models.first { $0.id == id }?.name ?? CloudModel.readable(id: id, displayName: nil)
    }

    /// Asks the provider which models the key can use, and keeps the pick if it is still there.
    private func load(_ cloud: AssistantSettings.Cloud) async {
        // A saved key is what makes a list worth asking for, except in the scripted list a UI test asks for.
        guard let key = AssistantKeys.key(for: cloud) ?? (CloudModels.usesFakeModels ? "" : nil) else { return }
        loading = true
        modelError = nil
        do {
            let found = try await CloudModels.list(for: cloud, key: key)
            models = found
            let saved = AssistantSettings.model(for: cloud)
            chosen = found.contains { $0.id == saved } ? saved : (found.first?.id ?? "")
            if !chosen.isEmpty { AssistantSettings.setModel(chosen, for: cloud) }
        } catch {
            modelError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
        loading = false
    }
}
