#!/usr/bin/env python3
"""Builds the app icon from Yasuda's drawing.

The drawing is Scripts/AppIcon/monogram.png: a 2048-square image, black mark on white. This script only sets it on the
ground each appearance needs. It never redraws, rescales, re-spaces or re-shapes the mark.

    light   the drawing as drawn: black on white
    dark    the same mark, white on #0B0B0C
    tinted  the same mark, 0.20 ink on a 0.94 ground

It writes:
    LunarNotes/Assets.xcassets/AppIcon.appiconset/AppIcon{,-Dark,-Tinted}.png
    LunarNotes/Assets.xcassets/IconPreview-Mono.imageset/IconPreview-Mono{,-Dark}.png
    docs/icon-sheet.png
    optionally, a folder of app-icon-{light,dark,tinted}.png for a look without Xcode

and checks that the mask inside Shared/LunarNotesIcon.swift still matches the drawing pixel for pixel, printing a fresh
one if it doesn't.

    python3 Scripts/AppIcon/make_icon.py LunarNotes/Assets.xcassets docs [preview folder]

Run on macOS with Xcode, or anywhere with Pillow (pip install pillow).
"""
import sys
from pathlib import Path

try:
    from PIL import Image
except ImportError:
    sys.exit("make_icon: needs Pillow — pip install pillow")

HERE = Path(__file__).resolve().parent
DRAWING = HERE / "monogram.png"
CANVAS = 1024

GROUND = {"light": (255, 255, 255), "dark": (11, 11, 12), "tinted": (240, 240, 240)}
INK = {"light": (0, 0, 0), "dark": (255, 255, 255), "tinted": (51, 51, 51)}


def drawing():
    """The mark as a single-channel mask: 255 where the ink is, 0 on the paper."""
    if not DRAWING.exists():
        sys.exit(f"make_icon: missing {DRAWING}")
    src = Image.open(DRAWING).convert("L")
    # One threshold, the same one the app's mask was taken with: everything darker than mid-grey is mark.
    return src.point(lambda v: 255 if v < 128 else 0, mode="1").convert("L")


def render(mask, appearance):
    """The mark in `appearance`, at 1024 square, opaque."""
    ground, ink = GROUND[appearance], INK[appearance]
    size = CANVAS
    paper = Image.new("RGB", (size, size), ground)
    paper.paste(Image.new("RGB", (size, size), ink), (0, 0), mask.resize((size, size), Image.LANCZOS))
    return paper


def masked(image):
    """Round the corners as the Home Screen cuts them."""
    out = image.convert("RGB")
    mask = Image.new("L", out.size, 0)
    from PIL import ImageDraw
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, out.size[0] - 1, out.size[1] - 1],
                                           radius=int(out.size[0] * 0.2237), fill=255)
    # The sheet is drawn on its own paper colour, so a rounded mask is enough there.
    return out, mask


def sheet(images):
    """A single page: the three appearances, then the light icon at Home Screen sizes."""
    margin, large, gap, header = 56, 232, 32, 140
    small = [152, 120, 80, 58, 40]
    width = margin * 2 + (large + gap) * 3 + sum(small) + (len(small) - 1) * 24
    height = margin * 2 + header + large + 64
    page = Image.new("RGB", (width, height), (241, 237, 228))
    from PIL import ImageDraw, ImageFont
    pen = ImageDraw.Draw(page)
    try:
        bold = ImageFont.truetype("DejaVuSans-Bold.ttf", 40)
        label = ImageFont.truetype("DejaVuSans.ttf", 17)
        tiny = ImageFont.truetype("DejaVuSans.ttf", 14)
    except OSError:
        bold = label = tiny = ImageFont.load_default()

    def place(image, size, x, top):
        rounded, mask = masked(image.resize((size, size), Image.LANCZOS))
        page.paste(rounded, (int(x), int(top)), mask)

    pen.text((margin, 44), "Lunar Notes · app icon", fill=(27, 34, 48), font=bold)
    titles = [("light", "LIGHT"), ("dark", "DARK"), ("tinted", "TINTED, ON A TINT")]
    for index, (appearance, title) in enumerate(titles):
        x = margin + (large + gap) * index
        pen.text((x, margin + header - 22), title, fill=(90, 96, 112), font=label)
        image = images[appearance]
        if appearance == "tinted":
            # The tinted Home Screen paints the icon with the user's tint; show it on a warm one.
            wash = Image.new("RGB", image.size, (237, 183, 92))
            image = Image.blend(image, wash, 0.35)
        place(image, large, x, margin + header)
    x = margin + (large + gap) * 3
    pen.text((x, margin + header - 22), "HOME SCREEN SIZES, LIGHT (PX)", fill=(90, 96, 112), font=label)
    for size in small:
        place(images["light"], size, x, margin + header + (large - size) / 2)
        pen.text((x, margin + header + large + 8), str(size), fill=(90, 96, 112), font=tiny)
        x += size + 24
    return page


def table(mask):
    """The drawing as the run-length table Shared/LunarNotesIcon.swift carries: one row per scanline of ink runs."""
    width, height = mask.size
    pixels = mask.load()
    rows = []
    for y in range(height):
        runs, x = [], 0
        while x < width:
            if pixels[x, y]:
                start = x
                while x < width and pixels[x, y]:
                    x += 1
                runs.append(f"{start},{x - start}")
            else:
                x += 1
        rows.append(" ".join(runs))
    return "\n".join(rows)


def payload(mask):
    import base64, zlib
    return zlib.compress(table(mask).encode(), 9)


def check_mask(mask):
    """The app carries the drawing; say so loudly if the two have parted ways."""
    import base64, re, zlib
    source = (HERE.parent.parent / "Shared" / "LunarNotesIcon.swift").read_text()
    found = re.search(r'private static let payload = """\n(.*?)\n"""', source, re.S)
    if not found:
        sys.exit("make_icon: Shared/LunarNotesIcon.swift has no payload to check")
    embedded = zlib.decompress(base64.b64decode("".join(found.group(1).split()))).decode()
    if embedded == table(mask):
        return
    fresh = base64.b64encode(payload(mask)).decode()
    sys.exit(
        "make_icon: the mask in Shared/LunarNotesIcon.swift no longer matches Scripts/AppIcon/monogram.png.\n"
        "Paste this in place of the payload string:\n\n" + "\n".join(fresh[i:i + 120] for i in range(0, len(fresh), 120))
    )


def main():
    if len(sys.argv) not in (3, 4):
        sys.exit("usage: make_icon.py <Assets.xcassets> <docs folder> [preview folder]")
    catalog, docs = Path(sys.argv[1]), Path(sys.argv[2])
    preview = Path(sys.argv[3]) if len(sys.argv) == 4 else None

    mask = drawing()
    check_mask(mask)
    images = {appearance: render(mask, appearance) for appearance in GROUND}

    icon_set = catalog / "AppIcon.appiconset"
    icon_set.mkdir(parents=True, exist_ok=True)
    entries = []
    for appearance, name in (("light", "AppIcon.png"), ("dark", "AppIcon-Dark.png"), ("tinted", "AppIcon-Tinted.png")):
        images[appearance].save(icon_set / name, optimize=True)
        entry = {"filename": name, "idiom": "universal", "platform": "ios", "size": "1024x1024"}
        if appearance != "light":
            entry["appearances"] = [{"appearance": "luminosity", "value": appearance}]
        entries.append(entry)
    write_json(icon_set / "Contents.json", {"images": entries, "info": {"author": "xcode", "version": 1}})

    preview_set = catalog / "IconPreview-Mono.imageset"
    preview_set.mkdir(parents=True, exist_ok=True)
    for appearance, suffix in (("light", ""), ("dark", "-Dark")):
        images[appearance].resize((180, 180), Image.LANCZOS).save(preview_set / f"IconPreview-Mono{suffix}.png", optimize=True)
    write_json(preview_set / "Contents.json", {
        "images": [{"filename": "IconPreview-Mono.png", "idiom": "universal"},
                   {"appearances": [{"appearance": "luminosity", "value": "dark"}],
                    "filename": "IconPreview-Mono-Dark.png", "idiom": "universal"}],
        "info": {"author": "xcode", "version": 1}})

    docs.mkdir(parents=True, exist_ok=True)
    sheet(images).save(docs / "icon-sheet.png", optimize=True)

    if preview:
        preview.mkdir(parents=True, exist_ok=True)
        for appearance, image in images.items():
            image.save(preview / f"app-icon-{appearance}.png", optimize=True)
        print(f"make_icon: also wrote the three appearances to {preview}")
    print("make_icon: wrote the icon set, the previews and docs/icon-sheet.png")


def write_json(path, object_):
    import json
    path.write_text(json.dumps(object_, indent=2, sort_keys=True) + "\n")


if __name__ == "__main__":
    main()
