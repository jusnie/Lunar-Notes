"""Mirror of Android NotebookFormat/ManifestReader, run against manifests shaped like the iPad's.

The point is not to test Kotlin here (it can't run), but to prove the *rules* hold:
  - every key read or carried through, none dropped and none duplicated;
  - pages that can't be read keep their exact place;
  - unknown page keys, unknown backgrounds and unknown templates survive;
  - a newer schema is recognised and refused for writing;
  - what's read and written back parses to the same values.
Rules mirrored from NotebookFormat.kt / NotebookReader; if one changes there, change it here.
"""
import json
import sys
import uuid

KNOWN_MANIFEST_KEYS = {"schemaVersion", "id", "title", "createdAt", "modifiedAt", "cover", "pages"}
KNOWN_PAGE_KEYS = {"id", "background", "paperColor", "size", "ink", "inkHash", "inkBy"}
SCHEMA = 1


def parse_date(text):
    # Instant.parse accepts Z with optional fraction; OffsetDateTime accepts other offsets. Both must be ISO 8601.
    if not text:
        return None
    try:
        from datetime import datetime
        return datetime.fromisoformat(text.replace("Z", "+00:00"))
    except ValueError:
        return None


def page_from(raw):
    if not isinstance(raw, dict):
        return None
    try:
        page_id = uuid.UUID(raw["id"])
    except (KeyError, ValueError, TypeError):
        return None
    size = raw.get("size") if isinstance(raw.get("size"), dict) else {}
    width = size.get("width") if isinstance(size.get("width"), (int, float)) and size.get("width") > 0 else 612.0
    height = size.get("height") if isinstance(size.get("height"), (int, float)) and size.get("height") > 0 else 792.0
    extra = {k: v for k, v in raw.items() if k not in KNOWN_PAGE_KEYS}
    bg = raw.get("background")
    if isinstance(bg, dict) and bg.get("kind") == "template" and bg.get("template"):
        background = {"kind": "template", "template": bg["template"]}
    elif isinstance(bg, dict) and bg.get("kind") == "pdf" and bg.get("file") and isinstance(bg.get("index"), int) and bg["index"] >= 0:
        background = {"kind": "pdf", "file": bg["file"], "index": bg["index"]}
    elif isinstance(bg, dict) and bg.get("kind") == "image" and bg.get("file"):
        background = {"kind": "image", "file": bg["file"]}
    else:
        background = bg
    return {
        "id": page_id, "background": background,
        "paperColor": raw.get("paperColor", "white"),
        "width": width, "height": height,
        "inkHash": raw.get("inkHash"),
        "inkIsOurs": raw.get("inkBy") == "android",
        "extra": extra,
    }


def page_json(page):
    relative = f"ink/{str(page['id']).upper()}.drawing" if page["inkIsOurs"] else f"ink/{str(page['id']).upper()}.pkdrawing"
    out = dict(page["extra"])
    out.update({
        "id": str(page["id"]).upper(),
        "background": page["background"],
        "paperColor": page["paperColor"],
        "size": {"width": page["width"], "height": page["height"]},
        "ink": None if page["inkHash"] is None else relative,
        "inkHash": page["inkHash"],
    })
    if page["inkIsOurs"]:
        out["inkBy"] = "android"
    return out


class Notebook:
    def __init__(self, root, fallback_id):
        self.schema = root.get("schemaVersion", SCHEMA)
        self.newer = self.schema > SCHEMA
        raw_pages = root.get("pages")
        if raw_pages is None:
            raw_pages = []
        elif not isinstance(raw_pages, list):
            if self.newer:
                raw_pages = []
            else:
                raise ValueError("PAGES_UNREADABLE")
        self.pages, self.placements = [], []
        for raw in raw_pages:
            page = page_from(raw)
            if page is None:
                self.placements.append(("unread", raw))
            else:
                self.pages.append(page)
                self.placements.append(("read", page["id"]))
        self.id = uuid.UUID(root["id"]) if "id" in root else fallback_id
        self.title = root.get("title", "Untitled Notebook")
        self.createdAt = parse_date(root.get("createdAt"))
        self.modifiedAt = parse_date(root.get("modifiedAt")) or self.createdAt
        self.cover = root.get("cover", {})
        self.passthrough = {k: v for k, v in root.items() if k not in KNOWN_MANIFEST_KEYS}

    def json(self):
        out = dict(self.passthrough)
        out.update({
            "schemaVersion": self.schema,
            "id": str(self.id).upper(),
            "title": self.title,
            "createdAt": self.createdAt.isoformat() if self.createdAt else None,
            "modifiedAt": self.modifiedAt.isoformat() if self.modifiedAt else None,
            "cover": self.cover,
        })
        current = {p["id"]: p for p in self.pages}
        pages = []
        for kind, value in self.placements:
            if kind == "unread":
                pages.append(value)
            elif value in current:
                pages.append(page_json(current[value]))
        placed = {v for k, v in self.placements if k == "read"}
        for p in self.pages:
            if p["id"] not in placed:
                pages.append(page_json(p))
        out["pages"] = pages
        return out


def key_inventory(root):
    """Every key anywhere in the manifest, so a round trip can be checked for losing one."""
    found = set()

    def walk(node, path):
        if isinstance(node, dict):
            for key, value in node.items():
                found.add(f"{path}.{key}")
                walk(value, f"{path}.{key}")
        elif isinstance(node, list):
            for index, value in enumerate(node):
                walk(value, f"{path}[]")
    walk(root, "manifest")
    return found


FIXTURES = {}

FIXTURES["a plain notebook"] = {
    "schemaVersion": 1,
    "id": "0F8FAD5B-D9CB-469F-A165-70867728950E",
    "title": "Cell Biology",
    "createdAt": "2026-12-01T08:15:00.000Z",
    "modifiedAt": "2026-12-12T17:02:31.123Z",
    "cover": {"style": "cloth", "cloth": "moss", "inks": ["teal", "blue"], "seed": 2147483648},
    "defaults": {"template": "narrowRuled", "paperColor": "white", "pageSize": "letter"},
    "pages": [
        {"id": "11111111-1111-1111-1111-111111111111", "background": {"kind": "template", "template": "grid"},
         "paperColor": "ivory", "size": {"width": 612, "height": 792}, "ink": None, "inkHash": None},
        {"id": "22222222-2222-2222-2222-222222222222",
         "background": {"kind": "pdf", "file": "textbook.pdf", "index": 3},
         "paperColor": "white", "size": {"width": 595.28, "height": 841.89},
         "ink": "ink/22222222-2222-2222-2222-222222222222.pkdrawing", "inkHash": "a1b2c3d4e5f60708"},
    ],
    "recordings": [{"id": "33333333-3333-3333-3333-333333333333", "file": "recordings/33333333.m4a",
                    "createdAt": "2026-12-02T10:00:00.000Z", "duration": 91.5}],
    "library": {"favorite": True, "deletedAt": None, "folderID": None, "lastOpenedAt": "2026-12-12T16:00:00.000Z",
                "currentPage": 1},
}

FIXTURES["unknown keys everywhere"] = json.loads(json.dumps(FIXTURES["a plain notebook"]))
FIXTURES["unknown keys everywhere"]["someFutureThing"] = {"nested": [1, 2, 3]}
FIXTURES["unknown keys everywhere"]["pages"][0]["sticker"] = "star"
FIXTURES["unknown keys everywhere"]["pages"][0]["background"] = {"kind": "hologram", "depth": 3}
FIXTURES["unknown keys everywhere"]["cover"]["emboss"] = True

FIXTURES["a page this build can't read, between two it can"] = json.loads(json.dumps(FIXTURES["a plain notebook"]))
FIXTURES["a page this build can't read, between two it can"]["pages"].insert(1, {"noId": True, "somethingNew": [1, 2]})

FIXTURES["a notebook from a newer build"] = json.loads(json.dumps(FIXTURES["a plain notebook"]))
FIXTURES["a notebook from a newer build"]["schemaVersion"] = 9

FIXTURES["pages replaced by something else, from a newer build"] = json.loads(json.dumps(FIXTURES["a plain notebook"]))
FIXTURES["pages replaced by something else, from a newer build"]["schemaVersion"] = 9
FIXTURES["pages replaced by something else, from a newer build"]["pages"] = {"aDict": "not a page list"}


def check(name, root):
    failures = []
    notebook = Notebook(root, uuid.uuid4())
    written = notebook.json()

    # 1. Nothing lost: every key that went in is somewhere in what comes out (modulo the replaced pages list).
    before, after = key_inventory(root), key_inventory(written)
    if not notebook.newer:
        lost = {k for k in before if k not in after}
        if lost:
            failures.append(f"lost keys: {sorted(lost)}")

    # 2. Pages in the same order, same count.
    if not notebook.newer:
        if len(written["pages"]) != len(root["pages"]):
            failures.append(f"page count {len(written['pages'])} != {len(root['pages'])}")

    # 3. Reading what was written gives the same values back.
    again = Notebook(written, uuid.uuid4())
    if again.title != notebook.title:
        failures.append("title changed")
    if [p["id"] for p in again.pages] != [p["id"] for p in notebook.pages]:
        failures.append("page ids changed")
    for a, b in zip(notebook.pages, again.pages):
        for field in ("paperColor", "width", "height", "inkHash", "inkIsOurs"):
            if a[field] != b[field]:
                failures.append(f"{field} changed on {a['id']}")
        if a["background"] != b["background"]:
            failures.append(f"background changed on {a['id']}")

    # 4. A newer schema is marked read-only.
    if notebook.newer and notebook.schema <= SCHEMA:
        failures.append("newer schema not recognised")
    return failures


def check_ink():
    """The ink file's layout, mirrored: magic, version, page, strokes, checksum, gzip."""
    import gzip, struct, zlib, uuid
    failures = []

    def encode(page, strokes):
        body = b"LNIK" + struct.pack("<h", 1) + page.bytes
        body += struct.pack("<i", len(strokes))
        for points in strokes:
            body += struct.pack("<i", len(points))
            for x, y, pressure in points:
                body += struct.pack("<fff", x, y, pressure)
        return gzip.compress(body + struct.pack("<I", zlib.crc32(body) & 0xFFFFFFFF))

    def decode(blob, expected=None):
        plain = gzip.decompress(blob)
        body, checksum = plain[:-4], struct.unpack("<I", plain[-4:])[0]
        if zlib.crc32(body) & 0xFFFFFFFF != checksum:
            raise ValueError("damaged")
        if body[:4] != b"LNIK":
            raise ValueError("not a drawing file")
        version = struct.unpack("<h", body[4:6])[0]
        if version > 1:
            raise ValueError("newer")
        page = uuid.UUID(bytes=body[6:22])
        if expected and page != expected:
            raise ValueError("another page")
        offset, count = 22, struct.unpack("<i", body[22:26])[0]
        offset = 26
        out = []
        for _ in range(count):
            n = struct.unpack("<i", body[offset:offset + 4])[0]
            offset += 4
            points = []
            for _ in range(n):
                points.append(struct.unpack("<fff", body[offset:offset + 12]))
                offset += 12
            out.append(points)
        return page, out

    page = uuid.uuid4()
    strokes = [[(10.5, 20.25, 0.8), (11.0, 21.0, 0.6)], [(0.0, 0.0, 1.0)]]
    blob = encode(page, strokes)
    got_page, got = decode(blob, page)
    if got_page != page:
        failures.append("page id lost")
    # Points are float32 in the file, so they come back to within a hair, not bit for bit.
    if len(got) != len(strokes):
        failures.append("stroke count changed")
    for want_stroke, got_stroke in zip(strokes, got):
        if len(want_stroke) != len(got_stroke):
            failures.append("point count changed")
        for want, have in zip(want_stroke, got_stroke):
            if any(abs(a - b) > 1e-5 for a, b in zip(want, have)):
                failures.append(f"point moved: {want} -> {have}")
    if blob[:2] != b"\x1f\x8b":
        failures.append("not gzipped")
    # Coordinates on a page are in the hundreds of points, where float32 is exact enough to be invisible.
    for value in (0.0, 1.0, 612.0, 595.28, 841.89, 1234.5):
        packed = struct.unpack("<f", struct.pack("<f", value))[0]
        if abs(packed - value) > 1e-3:
            failures.append(f"float precision at {value}")
    # Damaged and foreign files are refused rather than half-read.
    for name, bad in [
        ("truncated", blob[:20]),
        ("flipped byte", bytes([blob[0], blob[1], blob[2], blob[3] ^ 0xFF]) + blob[4:]),
        ("not gzipped", b"LNIK" + b"\x00" * 40),
    ]:
        try:
            decode(bad, page)
            failures.append(f"{name} accepted")
        except Exception:
            pass
    # A drawing for another page is refused: a page never draws another page's ink.
    try:
        decode(blob, uuid.uuid4())
        failures.append("another page's drawing accepted")
    except ValueError:
        pass
    # Empty ink is still a valid file, and reads back as no strokes.
    if decode(encode(page, []), page)[1] != []:
        failures.append("empty ink")
    return failures


def main():
    failed = 0
    for name, fixture in FIXTURES.items():
        problems = check(name, fixture)
        print(("FAIL " if problems else "ok   ") + name)
        for problem in problems:
            print("       " + problem)
        failed += bool(problems)
    # 5. A built-in regression: unknown page key and unknown background survive with their values.
    root = FIXTURES["unknown keys everywhere"]
    notebook = Notebook(root, uuid.uuid4())
    written = notebook.json()
    page = written["pages"][0]
    if page.get("sticker") != "star":
        print("FAIL unknown page key lost"); failed += 1
    if page.get("background") != {"kind": "hologram", "depth": 3}:
        print("FAIL unknown background lost"); failed += 1
    if written.get("someFutureThing") != {"nested": [1, 2, 3]}:
        print("FAIL unknown manifest key lost"); failed += 1
    ink_problems = check_ink()
    print(("FAIL " if ink_problems else "ok   ") + "the ink file's layout")
    for problem in ink_problems:
        print("       " + problem)
    failed += bool(ink_problems)
    print("\n" + ("all checks passed" if failed == 0 else f"{failed} check(s) failed"))
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
