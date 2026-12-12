import SwiftUI

struct LunarNotesMarkPart: Sendable {
    let path: Path
    let fill: Color?
    let stroke: Color?
    let lineWidth: CGFloat
    let lineCap: CGLineCap
}

/// The art's parts in the groups the mark draws, converted once per palette.
struct LunarNotesMarkGroups: Sendable {
    enum Group: CaseIterable, Sendable {
        case moon, sparkle, asterisk, owl, eyes, features, pencil
    }

    let skyTop: Color?
    let skyBottom: Color?
    let glow: Color?
    private let groups: [Group: [LunarNotesMarkPart]]

    static let launchLight = LunarNotesMarkGroups(.launchLight)
    static let launchDark = LunarNotesMarkGroups(.launchDark)

    init(_ palette: LunarNotesPalette) {
        skyTop = palette.skyTop.map(Color.init)
        skyBottom = palette.skyBottom.map(Color.init)
        glow = palette.glow.map(Color.init)
        var groups: [Group: [LunarNotesMarkPart]] = [:]
        for part in LunarNotesArt.parts(palette, includesSky: false) {
            let group: Group
            switch part.layer {
            case .sky, .glow: continue
            case .moon: group = .moon
            case .stars: group = part.name == "starSparkle" ? .sparkle : .asterisk
            case .body, .wings, .belly, .feet, .head, .face, .tuft: group = .owl
            case .eyes: group = .eyes
            case .glasses, .beak, .pad: group = .features
            case .pencil: group = .pencil
            }
            groups[group, default: []].append(LunarNotesMarkPart(path: Path(part.path), fill: part.fill.map(Color.init), stroke: part.stroke.map(Color.init),
                                                              lineWidth: part.lineWidth, lineCap: part.lineCap))
        }
        self.groups = groups
    }

    func parts(_ group: Group) -> [LunarNotesMarkPart] { groups[group] ?? [] }
}

extension Color {
    init(_ rgba: LunarNotesRGBA) { self.init(.sRGB, red: rgba.r, green: rgba.g, blue: rgba.b, opacity: rgba.a) }
}

/// The owl on its moon as a square tile, as Settings › About shows it.
struct LunarNotesMark: View {
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let groups: LunarNotesMarkGroups = colorScheme == .dark ? .launchDark : .launchLight
        ZStack {
            if let top = groups.skyTop {
                TileShape()
                    .fill(LinearGradient(colors: [top, groups.skyBottom ?? top], startPoint: .top, endPoint: .bottom))
            }
            MoonLayer(groups: groups)
            PartsLayer(parts: groups.parts(.sparkle))
            PartsLayer(parts: groups.parts(.asterisk))
            PartsLayer(parts: groups.parts(.owl))
            PartsLayer(parts: groups.parts(.eyes))
            PartsLayer(parts: groups.parts(.features))
            PartsLayer(parts: groups.parts(.pencil))
        }
        .aspectRatio(1, contentMode: .fit)
        .clipShape(TileShape())
    }
}

/// The icon's corner: 22.5% of the side, continuous.
private struct TileShape: Shape {
    func path(in rect: CGRect) -> Path {
        Path(roundedRect: rect, cornerRadius: rect.width * 0.225, style: .continuous)
    }
}

private struct PartsLayer: View {
    let parts: [LunarNotesMarkPart]

    var body: some View {
        Canvas { context, size in
            context.draw(parts, scale: size.width / LunarNotesArt.canvas)
        }
    }
}

/// The moon over its halo: a faint disc and two soft shadows in the glow colour, as the icon draws it.
private struct MoonLayer: View {
    let groups: LunarNotesMarkGroups

    var body: some View {
        Canvas { context, size in
            let scale = size.width / LunarNotesArt.canvas
            let parts = groups.parts(.moon)
            if let glow = groups.glow, let moon = parts.first {
                let halo = (LunarNotesArt.moonRadius + 120) * scale
                let pivot = CGPoint(x: LunarNotesArt.moonPivot.x * scale, y: LunarNotesArt.moonPivot.y * scale)
                context.fill(Path(ellipseIn: CGRect(x: pivot.x - halo, y: pivot.y - halo, width: halo * 2, height: halo * 2)), with: .color(glow.opacity(0.14)))
                for (blur, alpha) in [(46.0, 0.5), (22.0, 0.55)] {
                    context.drawLayer { layer in
                        layer.addFilter(.shadow(color: glow.opacity(alpha), radius: blur * scale))
                        layer.draw([moon], scale: scale)
                    }
                }
            }
            context.draw(parts, scale: scale)
        }
    }
}

private extension GraphicsContext {
    func draw(_ parts: [LunarNotesMarkPart], scale: CGFloat) {
        let transform = CGAffineTransform(scaleX: scale, y: scale)
        for part in parts {
            let path = part.path.applying(transform)
            if let fill = part.fill { self.fill(path, with: .color(fill)) }
            if let stroke = part.stroke {
                self.stroke(path, with: .color(stroke), style: StrokeStyle(lineWidth: part.lineWidth * scale, lineCap: part.lineCap, lineJoin: .round))
            }
        }
    }
}
