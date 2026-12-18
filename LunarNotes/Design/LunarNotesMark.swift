import SwiftUI

extension Color {
    init(_ rgba: LunarNotesRGBA) { self.init(.sRGB, red: rgba.r, green: rgba.g, blue: rgba.b, opacity: rgba.a) }
}

/// The app icon as a square tile, as Settings › About shows it: the drawing itself, in the appearance's two colours, so
/// the mark and the Home Screen icon can't drift apart.
struct LunarNotesMark: View {
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let appearance: LunarNotesIconAppearance = colorScheme == .dark ? .dark : .light
        let colours = LunarNotesIcon.palette(appearance)
        ZStack {
            Color(colours.ground)
            if let mark = LunarNotesIconMask.image {
                // The mask uses alpha for coverage, so `.template` inks it in the appearance's colour.
                Image(decorative: mark, scale: 1)
                    .renderingMode(.template)
                    .resizable()
                    .interpolation(.high)
                    .scaledToFit()
                    .foregroundStyle(Color(colours.ink))
                    .accessibilityLabel("Lunar Notes")
            }
        }
        .aspectRatio(1, contentMode: .fit)
        .clipShape(TileShape())
    }
}

/// The icon's corner: 22.37% of the side, as the Home Screen cuts it.
private struct TileShape: Shape {
    func path(in rect: CGRect) -> Path {
        Path(roundedRect: rect, cornerRadius: rect.width * 0.2237, style: .continuous)
    }
}
