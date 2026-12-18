import Foundation

/// The on-device assistant: Apple's Foundation Models. Free, private and offline. Available on devices that carry the
/// model; elsewhere the panel says so and offers a cloud model instead.
@MainActor
enum OnDeviceAssistant {
    /// Whether this device can answer without a network.
    static var isAvailable: Bool {
        if #available(iOS 26.0, macOS 26.0, *) {
            return SystemAssistant.isAvailable
        }
        return false
    }

    static func answer(_ request: AssistantRequest) async throws -> AssistantAnswer {
        guard #available(iOS 26.0, macOS 26.0, *) else {
            throw AssistantError.unavailable(String(localized: "This device has no on-device model. Add an API key in Settings › Assistant."))
        }
        return try await SystemAssistant.answer(request)
    }
}

#if canImport(FoundationModels)
import FoundationModels

/// The thin part that touches Apple's model, kept behind an availability check so the app builds on older SDKs.
@MainActor
@available(iOS 26.0, macOS 26.0, *)
enum SystemAssistant {
    static var isAvailable: Bool {
        switch SystemLanguageModel.default.availability {
        case .available: true
        default: false
        }
    }

    static func answer(_ request: AssistantRequest) async throws -> AssistantAnswer {
        let model = SystemLanguageModel.default
        let availability = model.availability
        guard case .available = availability else {
            throw AssistantError.unavailable(unavailableReason(availability))
        }
        let session = LanguageModelSession(instructions: AssistantPrompts.instructions(for: request.task))
        var text = ""
        do {
            for try await snapshot in session.streamResponse(to: AssistantPrompts.prompt(for: request)) {
                text = String(describing: snapshot.content)
            }
        } catch {
            throw AssistantError.transport(error.localizedDescription)
        }
        return AssistantAnswer(lines: AssistantOutput.parse(text, for: request.task), source: .onDevice)
    }

    private static func unavailableReason(_ availability: SystemLanguageModel.Availability) -> String {
        switch availability {
        case .available:
            String(localized: "The on-device model is ready.")
        case .unavailable(.deviceNotEligible):
            String(localized: "This device doesn't carry Apple's on-device model. Add an API key in Settings › Assistant.")
        case .unavailable(.appleIntelligenceNotEnabled):
            String(localized: "Turn on Apple Intelligence in Settings to use the on-device assistant.")
        case .unavailable(.modelNotReady):
            String(localized: "The on-device model is still getting ready. Try again in a moment.")
        case .unavailable:
            String(localized: "The on-device model isn't available. Add an API key in Settings › Assistant.")
        }
    }
}
#endif
