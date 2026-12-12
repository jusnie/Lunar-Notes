import SwiftUI

/// The Home Screen icon: Yasuda's LN monogram, built by `Scripts/AppIcon/make_icon.py`. There is one icon, so there is
/// nothing to pick — this is what Settings › App Icon shows, and what the About tile is built from.
enum AppIconChoice: String, CaseIterable, Identifiable {
    case mono

    var id: String { rawValue }

    /// The primary icon, so no alternate has to be set.
    var iconName: String? { nil }

    var previewName: String { "IconPreview-Mono" }

    var displayName: String { String(localized: "Mono") }

    var accessibilityName: String { String(localized: "Mono icon") }

    init(iconName: String?) {
        self = .mono
    }
}

/// The icon, as the one tile Settings › App Icon shows. It isn't a button: with a single icon there is nothing to
/// change, and the row says so in words rather than offering a switch that would do nothing.
struct AppIconPicker: View {
    var body: some View {
        HStack(alignment: .center, spacing: Space.x3) {
            AppIconTile(choice: .mono)
            Text("The app uses this icon on the Home Screen, in light and in dark.")
                .font(.footnote)
                .foregroundStyle(Color.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(AppIconChoice.mono.accessibilityName)
        .accessibilityAddTraits(.isImage)
        .accessibilityIdentifier("appIcon.mono")
    }
}

private struct AppIconTile: View {
    let choice: AppIconChoice

    private let shape = RoundedRectangle(cornerRadius: 13.5, style: .continuous)

    var body: some View {
        VStack(spacing: Space.x1) {
            Image(choice.previewName)
                .resizable()
                .interpolation(.high)
                .frame(width: 60, height: 60)
                .clipShape(shape)
                .overlay { shape.strokeBorder(Color.hairline) }
                .padding(Space.x2)
            Text(choice.displayName)
                .font(.caption)
                .foregroundStyle(Color.textSecondary)
        }
    }
}
