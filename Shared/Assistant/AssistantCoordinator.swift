import Foundation

/// Hands a question to the on-device model, and only to a cloud model when the person has chosen one: on device
/// first, so a note never leaves the device unless they asked for a stronger model.
@MainActor
enum AssistantCoordinator {
    static func answer(_ request: AssistantRequest) async throws -> AssistantAnswer {
        if AssistantSettings.onDeviceAvailable {
            do {
                return try await OnDeviceAssistant.answer(request)
            } catch {
                // The on-device model declined this one; a cloud model may still answer it.
                guard let cloud = AssistantSettings.cloud,
                      let key = AssistantKeys.key(for: cloud) ?? emptyKey(for: cloud) else { throw error }
                return try await CloudAssistant(cloud: cloud, key: key).answer(request)
            }
        }
        guard let cloud = AssistantSettings.cloud, let key = AssistantKeys.key(for: cloud) ?? emptyKey(for: cloud) else {
            throw AssistantError.unavailable(String(localized: "This device has no on-device model. Add an API key in Settings › Assistant to use a cloud model instead."))
        }
        return try await CloudAssistant(cloud: cloud, key: key).answer(request)
    }

    /// A server of the person's own may ask for no key at all; its address is the whole of its settings.
    private static func emptyKey(for cloud: AssistantSettings.Cloud) -> String? {
        guard cloud.isCustom, AssistantSettings.customBase != nil else { return nil }
        return ""
    }
}
