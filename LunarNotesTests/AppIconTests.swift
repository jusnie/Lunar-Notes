import XCTest
@testable import LunarNotes

@MainActor
final class AppIconTests: XCTestCase {
    /// One icon, declared as the primary, with nothing to switch to.
    func testTheIconIsThePrimaryOne() throws {
        let icons = try XCTUnwrap(Bundle.main.object(forInfoDictionaryKey: "CFBundleIcons~ipad") as? [String: Any])
        let primary = try XCTUnwrap(icons["CFBundlePrimaryIcon"] as? [String: Any])
        XCTAssertEqual(primary["CFBundleIconName"] as? String, "AppIcon")
        XCTAssertNil(icons["CFBundleAlternateIcons"])
        XCTAssertEqual(AppIconChoice.allCases, [.mono])
        XCTAssertNil(AppIconChoice.mono.iconName)
    }

    /// Settings shows the icon's preview for light and dark.
    func testThePreviewLoads() {
        for style in [UIUserInterfaceStyle.light, .dark] {
            let traits = UITraitCollection(userInterfaceStyle: style)
            XCTAssertNotNil(UIImage(named: AppIconChoice.mono.previewName, in: .main, compatibleWith: traits), "\(style.rawValue)")
        }
    }

    /// The mark is one black ribbon on white by day, and white on near-black at night.
    func testTheMarkInvertsWithTheAppearance() {
        let light = LunarNotesIcon.palette(.light), dark = LunarNotesIcon.palette(.dark)
        XCTAssertEqual(light.ink.r, 0)
        XCTAssertEqual(light.ground.r, 1)
        XCTAssertEqual(dark.ink.r, 1)
        XCTAssertLessThan(dark.ground.r, 0.05)
    }

    /// The drawing travels with the app as its mask, at the drawing's own proportions: the mark is wider than it is
    /// tall, about 63% of the square across, its top 30% down and its left edge 19% in. If these drift, the icon has
    /// stopped being the drawing.
    func testTheDrawingIsTheMask() throws {
        let mask = try XCTUnwrap(LunarNotesIconMask.image, "the drawing's mask didn't decode")
        XCTAssertEqual(mask.alphaInfo, .premultipliedLast, "the mask is coverage, so a tint can recolour it")
        let side = mask.width
        XCTAssertEqual(side, Int(LunarNotesIconArt.canvas))
        XCTAssertEqual(mask.height, side)

        let pixels = try XCTUnwrap(mask.dataProvider?.data) as Data
        let row = mask.bytesPerRow
        var minX = side, maxX = 0, minY = side, maxY = 0
        for y in 0..<side {
            for x in 0..<side where pixels[y * row + x * 4 + 3] > 127 {
                minX = min(minX, x); maxX = max(maxX, x)
                minY = min(minY, y); maxY = max(maxY, y)
            }
        }
        XCTAssertLessThan(minX, maxX, "the mask is empty")
        let box = CGRect(x: minX, y: minY, width: maxX - minX + 1, height: maxY - minY + 1)
        XCTAssertGreaterThan(box.width, box.height, "the mark is wider than it is tall")
        XCTAssertEqual(box.width / CGFloat(side), 0.627, accuracy: 0.02)
        XCTAssertEqual(box.height / CGFloat(side), 0.395, accuracy: 0.02)
        XCTAssertEqual(box.minX / CGFloat(side), 0.187, accuracy: 0.02)
        XCTAssertEqual(box.minY / CGFloat(side), 0.302, accuracy: 0.02)
    }

    /// Light is the drawing on white; dark is the same silhouette in white on near-black, with no alpha left over.
    func testEachAppearanceDrawsTheMarkOpaque() throws {
        for appearance in LunarNotesIconAppearance.allCases {
            let side = 64
            let ctx = try XCTUnwrap(CGContext(data: nil, width: side, height: side, bitsPerComponent: 8, bytesPerRow: 0,
                                              space: CGColorSpaceCreateDeviceRGB(),
                                              bitmapInfo: CGImageAlphaInfo.noneSkipLast.rawValue))
            LunarNotesIcon.draw(in: ctx, size: CGFloat(side), appearance: appearance)
            let pixels = ctx.data!.bindMemory(to: UInt8.self, capacity: side * side * 4)
            let corners = [(0, 0), (side - 1, 0), (0, side - 1), (side - 1, side - 1)]
            let ground = LunarNotesIcon.palette(appearance).ground
            for (x, y) in corners {
                let p = pixels + (y * side + x) * 4
                XCTAssertEqual(CGFloat(p[0]) / 255, ground.r, accuracy: 0.02, "\(appearance.rawValue) corner")
            }
        }
    }
}
