import SwiftUI

/// Settings › Assistant: whether it's on, what answers, and the key or server if a cloud model is chosen. Once a key is
/// saved, the app asks the provider which models that key can use and offers them, rather than guessing. A server of the
/// person's own takes an address, and either shape of request. The key is kept in the keychain; nothing is sent anywhere
/// until it is asked, or a question is asked from the editor's panel.
struct AssistantSettingsSection: View {
    @AppStorage(AssistantSettings.enabledKey) private var enabled = true
    @State private var cloud: AssistantSettings.Cloud?
    @State private var key = ""
    @State private var saved = false
    @State private var address = ""
    @State private var wire = AssistantSettings.Wire.auto
    @State private var models: [CloudModel] = []
    @State private var chosen = ""
    @State private var loading = false
    @State private var modelError: String?
    @State private var testing = false
    @State private var testResult: String?
    @State private var testFailed = false

    private var onDevice: Bool { AssistantSettings.onDeviceAvailable }

    /// Whether there is enough saved for this provider to be used at all: a key, or for a server of one's own, an
    /// address. A key is optional there, as a server on this device or the local network usually wants none.
    /// Whether there is enough saved for `provider` to be used at all.
    private func canUse(_ provider: AssistantSettings.Cloud) -> Bool {
        if CloudModels.usesFakeModels { return true }
        if provider.isCustom { return AssistantSettings.customBase != nil }
        return AssistantKeys.hasKey(for: provider)
    }

    var body: some View {
        SettingsSection("Assistant", note: "The assistant answers from what was written on the pages, using Apple's on-device model where it's available. Choose a cloud model to use a stronger one: then the notes on show and your question are sent to that model, and your key is kept in this device's keychain only. A server of your own can be used instead, by its address. The model list is the one your key can actually use.") {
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
                if cloud.isCustom {
                    addressRow
                    wireRow
                }
                keyRow(cloud)
                if canUse(cloud) {
                    modelRows(cloud)
                    testRow(cloud)
                }
            }
        }
        .task {
            cloud = AssistantSettings.cloud
            address = AssistantSettings.address
            wire = AssistantSettings.style
            if let cloud, canUse(cloud) { await load(cloud) }
        }
        .onChange(of: cloud) { _, picked in
            let leftCustom = cloud != picked && cloud?.isCustom == true
            AssistantSettings.cloud = picked
            if leftCustom { AssistantSettings.setModel(nil, for: .custom) }
            reset()
            key = picked.flatMap { AssistantKeys.key(for: $0) } ?? ""
            if let picked, canUse(picked) { Task { await load(picked) } }
        }
    }

    /// Where a server of the person's own answers, written as people write it: a host, or a whole address.
    private var addressRow: some View {
        VStack(alignment: .leading, spacing: Space.x2) {
            Text("Server Address").font(.subheadline.weight(.medium)).foregroundStyle(Color.ink)
            TextField("Server Address", text: $address, prompt: Text(verbatim: "http://localhost:11434/v1").foregroundStyle(Color.textSecondary))
                .textFieldStyle(.plain)
                .font(.system(.footnote, design: .monospaced))
                .autocorrectionDisabled()
                .textInputAutocapitalization(.never)
                .keyboardType(.URL)
                .padding(Space.x3)
                .background(Color.well)
                .clipShape(.rect(cornerRadius: Radius.plate, style: .continuous))
                .overlay { RoundedRectangle(cornerRadius: Radius.plate, style: .continuous).strokeBorder(Color.hairline) }
                .accessibilityIdentifier("settings.assistant.address")
            HStack(spacing: Space.x3) {
                Button("Save Address") { saveAddress() }
                    .buttonStyle(.lunarNotes(.primary, compact: true))
                    .disabled(CustomServer.base(from: address) == nil)
                if !AssistantSettings.address.isEmpty {
                    Button("Remove Server", role: .destructive) {
                        AssistantSettings.address = ""
                        address = ""
                        AssistantSettings.setModel(nil, for: .custom)
                        AssistantSettings.style = .auto
                        wire = .auto
                        reset()
                    }
                    .buttonStyle(.lunarNotes(.secondary, compact: true))
                }
                if saved {
                    Text("Saved").font(.footnote).foregroundStyle(Color.textSecondary)
                }
            }
            Text("Where the server answers, such as http://192.168.1.20:11434/v1. A server on this device or your network needs no key.")
                .font(.footnote).foregroundStyle(Color.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.vertical, Space.x2)
        .settingsRow()
    }

    /// Which shape of request the server takes, left to be worked out or said outright.
    private var wireRow: some View {
        SettingsChoiceRow(title: "Request", value: wire.name, selection: $wire) {
            ForEach(AssistantSettings.Wire.allCases) { shape in
                Text(shape.name).tag(shape)
            }
        }
        .accessibilityIdentifier("settings.assistant.wire")
        .onChange(of: wire) { _, shape in
            AssistantSettings.style = shape
            if AssistantSettings.customBase != nil { Task { await load(.custom) } }
        }
    }

    private func saveAddress() {
        guard let base = CustomServer.base(from: address) else { return }
        // A model picked from the old server's list belongs to that server, so it doesn't carry over to a new one. One
        // typed by hand may well be the same on both, and is kept.
        let changing = AssistantSettings.address != base.absoluteString
        let pickedFromList = models.contains { $0.id == chosen }
        AssistantSettings.address = base.absoluteString
        address = base.absoluteString
        saved = true
        if changing, pickedFromList {
            AssistantSettings.setModel(nil, for: .custom)
            chosen = ""
        }
        Task { await load(.custom) }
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
                if AssistantKeys.hasKey(for: cloud) {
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
        } else if cloud.isCustom {
            // A server that lists no models still answers, so the model is written by hand rather than left blank.
            VStack(alignment: .leading, spacing: Space.x2) {
                Text("Model").font(.subheadline.weight(.medium)).foregroundStyle(Color.ink)
                TextField("Model", text: $chosen, prompt: Text("llama3.2").foregroundStyle(Color.textSecondary))
                    .textFieldStyle(.plain)
                    .font(.system(.footnote, design: .monospaced))
                    .autocorrectionDisabled()
                    .textInputAutocapitalization(.never)
                    .padding(Space.x3)
                    .background(Color.well)
                    .clipShape(.rect(cornerRadius: Radius.plate, style: .continuous))
                    .overlay { RoundedRectangle(cornerRadius: Radius.plate, style: .continuous).strokeBorder(Color.hairline) }
                    .accessibilityIdentifier("settings.assistant.model-text")
                    .onChange(of: chosen) { _, id in
                        var trimmed = id.trimmingCharacters(in: .whitespacesAndNewlines)
                        if trimmed.count > 200 { trimmed = String(trimmed.prefix(200)) }
                        AssistantSettings.setModel(trimmed.isEmpty ? nil : trimmed, for: .custom)
                    }
            }
            .padding(.vertical, Space.x2)
            .settingsRow()
        }
    }

    /// Asks the provider one small question, with no notes in it, and says whether it worked.
    private func testRow(_ cloud: AssistantSettings.Cloud) -> some View {
        VStack(alignment: .leading, spacing: Space.x2) {
            HStack(spacing: Space.x3) {
                Button(testing ? String(localized: "Testing…") : String(localized: "Test")) { runTest(cloud) }
                    .buttonStyle(.lunarNotes(.secondary, compact: true))
                    .disabled(testing)
                    .accessibilityIdentifier("settings.assistant.test")
                if let testResult {
                    Text(testResult)
                        .font(.footnote)
                        .foregroundStyle(testFailed ? Color.textSecondary : Color.ink)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("settings.assistant.test.result")
                }
            }
        }
        .padding(.vertical, Space.x2)
        .settingsRow()
    }

    private func runTest(_ cloud: AssistantSettings.Cloud) {
        guard !testing else { return }
        testing = true
        testResult = nil
        testFailed = false
        Task {
            defer { testing = false }
            do {
                let result = try await AssistantCheck.run(cloud: cloud, key: AssistantKeys.key(for: cloud) ?? "")
                // A provider names itself in the row already; a server's address is what the person wants to see back.
                testResult = cloud.isCustom ? "\(result.source) · \(result.spoken())" : result.spoken()
                testFailed = false
                // A server that answered, and a shape that was found out, can list its models now, keeping the pick.
                await load(cloud, keepingPick: true)
            } catch {
                testResult = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
                testFailed = true
            }
        }
    }

    private func readable(_ id: String, of cloud: AssistantSettings.Cloud) -> String {
        models.first { $0.id == id }?.name ?? CloudModel.readable(id: id, displayName: nil)
    }

    /// Clears what belonged to the provider that was chosen before. A server's own model name is its address's
    /// companion, so it stays until the server does.
    private func reset() {
        saved = false
        models = []
        modelError = nil
        testResult = nil
        testFailed = false
        chosen = AssistantSettings.model(for: .custom)
    }

    /// Asks the provider which models the key can use, and keeps the pick if it is still there.
    private func load(_ cloud: AssistantSettings.Cloud, keepingPick: Bool = false) async {
        // A saved key, or a server's address, is what makes a list worth asking for; the scripted list a UI test uses
        // asks for none.
        let key: String
        if CloudModels.usesFakeModels {
            key = ""
        } else if cloud.isCustom {
            guard AssistantSettings.customBase != nil else { return }
            key = AssistantKeys.key(for: cloud) ?? ""
        } else {
            guard let saved = AssistantKeys.key(for: cloud) else { return }
            key = saved
        }
        loading = true
        modelError = nil
        do {
            let found = try await CloudModels.list(for: cloud, key: key)
            models = found
            let saved = AssistantSettings.model(for: cloud)
            // A server of one's own may list nothing, or list things its owner didn't choose: what they wrote or picked
            // already stays, rather than being replaced by the load that followed a test.
            if cloud.isCustom, found.isEmpty || keepingPick {
                chosen = saved
            } else {
                chosen = found.contains { $0.id == saved } ? saved : (found.first?.id ?? "")
                if !chosen.isEmpty { AssistantSettings.setModel(chosen, for: cloud) }
            }
        } catch {
            modelError = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        }
        loading = false
    }
}
