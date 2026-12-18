import CoreGraphics
import Foundation

enum LunarNotesIconAppearance: String, CaseIterable, Sendable {
    case light, dark, tinted
}

/// The app icon: Yasuda's LN monogram. The artwork is the drawing itself — the mark's outline was taken from the pixels
/// of the supplied drawing and travels with the app as the mask below, so no edge is ever invented. This file only
/// chooses the two colours an appearance needs: the mark is never redrawn, restretched or re-spaced.
enum LunarNotesIcon {
    static func palette(_ appearance: LunarNotesIconAppearance) -> (ground: LunarNotesRGBA, ink: LunarNotesRGBA) {
        switch appearance {
        case .light: return (LunarNotesRGBA(white: 1), LunarNotesRGBA(white: 0))
        case .dark: return (LunarNotesRGBA(hex: 0x0B0B0C), LunarNotesRGBA(white: 1))
        case .tinted: return (LunarNotesRGBA(white: 0.94), LunarNotesRGBA(white: 0.20))
        }
    }

    static func draw(in ctx: CGContext, size: CGFloat, appearance: LunarNotesIconAppearance) {
        let colours = palette(appearance)
        LunarNotesIconArt.draw(in: ctx, size: size, ground: colours.ground, ink: colours.ink)
    }
}

/// The monogram, drawn as it is.
enum LunarNotesIconArt {
    /// The drawing's own square: 2048 units, the size of the supplied artwork.
    static let canvas: CGFloat = 2048

    /// Draws the mark for an appearance, keeping every edge the drawing has: `ground` fills the square and `ink` fills
    /// the mark, so light is black on white and dark is white on near-black.
    static func draw(in ctx: CGContext, size: CGFloat, ground: LunarNotesRGBA, ink: LunarNotesRGBA) {
        let rect = CGRect(x: 0, y: 0, width: size, height: size)
        ctx.saveGState()
        ctx.interpolationQuality = .high
        ctx.setFillColor(ground.cgColor)
        ctx.fill(rect)
        if let mark = LunarNotesIconMask.image {
            // Paint the ink, then keep it only where the drawing has ink: the mask is the drawing's own coverage.
            ctx.saveGState()
            ctx.clip(to: rect, mask: mark)
            ctx.setFillColor(ink.cgColor)
            ctx.fill(rect)
            ctx.restoreGState()
        }
        ctx.restoreGState()
    }
}

/// The drawing's mask, decoded once.
///
/// The mark as a 2048-row run-length table, straight from the drawing's pixels — each row is `start,length` runs of ink
/// — deflated and base64'd. 4 KB, so the app carries the drawing itself instead of a redraw of it.
/// `Scripts/AppIcon/make_icon.py` prints a fresh table if the drawing ever changes.
enum LunarNotesIconMask {
    /// The mark's outline, 8 bits of coverage per pixel: 255 inside the mark, 0 on the paper.
    static let image: CGImage? = {
        guard let rows = table else { return nil }
        let side = Int(LunarNotesIconArt.canvas)
        var alpha = [UInt8](repeating: 0, count: side * side)
        for (y, row) in rows.enumerated() where y < side {
            for (start, length) in row {
                let end = min(start + length, side)
                guard start >= 0, start < end else { continue }
                for x in start..<end { alpha[y * side + x] = 255 }
            }
        }
        return mask(alpha, side: side)
    }()

    /// One entry per row, of the row's ink runs.
    private static let table: [[(Int, Int)]]? = {
        guard let compressed = Data(base64Encoded: payload, options: .ignoreUnknownCharacters),
              let text = decompressed(compressed).flatMap({ String(data: $0, encoding: .utf8) })
        else { return nil }
        return text.split(separator: "\n", omittingEmptySubsequences: false).map { line in
            line.split(separator: " ").compactMap { run -> (Int, Int)? in
                let parts = run.split(separator: ",")
                guard parts.count == 2, let start = Int(parts[0]), let length = Int(parts[1]) else { return nil }
                return (start, length)
            }
        }
    }()

    /// zlib, without a dependency: CoreGraphics has no decompressor, but libcompression ships with the system.
    private static func decompressed(_ data: Data) -> Data? {
        try? (data as NSData).decompressed(using: .zlib) as Data
    }

    /// The coverage as an alpha-only image: opaque inside the mark, clear on the paper, so it can mask a fill in
    /// CoreGraphics and tint an `Image` in SwiftUI with the same pixels.
    private static func mask(_ alpha: [UInt8], side: Int) -> CGImage? {
        // Premultiplied white with the drawing's coverage as alpha.
        let pixels = alpha.flatMap { value in [value, value, value, value] }
        guard let provider = CGDataProvider(data: Data(pixels) as CFData) else { return nil }
        return CGImage(width: side, height: side, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: side * 4,
                       space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.premultipliedLast.rawValue),
                       provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)
    }

    /// The drawing's runs, deflated and base64'd.
    private static let payload = """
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
"""
}
