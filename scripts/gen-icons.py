#!/usr/bin/env python3
"""Generate hy2desk icons from one vector definition.

The mark is the same slanting "H" as Hy2droid's launcher icon (same plate,
white bars, amber crossbar), so the two apps read as siblings. Run from the
repo root:

    python3 scripts/gen-icons.py

Outputs (committed):
    desktopApp/src/main/resources/icons/app-icon.png   window / README icon
    desktopApp/src/main/resources/icons/icon.png       Linux package icon
    desktopApp/src/main/resources/icons/icon.ico       Windows package icon
    desktopApp/src/main/resources/icons/icon.icns      macOS package icon
    desktopApp/src/main/resources/icons/tray-{off,on,busy}.png
"""
from PIL import Image, ImageDraw
import io
import math
import os
import struct

OUT = "desktopApp/src/main/resources/icons"
SS = 4  # supersampling factor for crisp edges

PLATE_TOP = (61, 66, 74)
PLATE_BOTTOM = (42, 46, 53)
BAR = (242, 242, 242)
ACCENT = (255, 188, 0)

# Hy2droid's 108-unit launcher viewport: plate 18.36..89.64, mark below.
OLD_MIN, OLD_SPAN = 18.36, 71.28
BAR1 = [(41.5368, 34.1389), (49.555, 34.1389), (45.4608, 81), (37.4407, 81)]
BAR2 = [(59.3584, 57.5713), (67.301, 57.5713), (65.2586, 81), (57.316, 81)]
ACC = [(54.33, 49.971), (40.1525, 49.971), (39.4887, 57.5713), (67.8853, 57.5713), (70.5593, 27)]


def map_pt(x, y, size, inset=0.047, cover=0.906):
    """Map a point in the old 108-unit plate space onto a size x size canvas."""
    nx = inset + (x - OLD_MIN) / OLD_SPAN * cover
    ny = inset + (y - OLD_MIN) / OLD_SPAN * cover
    return nx * size, ny * size


def rounded_mask(size, inset, radius):
    m = Image.new("L", (size * SS, size * SS), 0)
    d = ImageDraw.Draw(m)
    i = int(inset * size * SS)
    r = int(radius * size * SS)
    d.rounded_rectangle([i, i, size * SS - i, size * SS - i], radius=r, fill=255)
    return m.resize((size, size), Image.LANCZOS)


def vertical_gradient(size, top, bottom):
    g = Image.new("RGB", (1, size))
    for y in range(size):
        t = y / max(1, size - 1)
        g.putpixel((0, y), tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3)))
    return g.resize((size, size))


def draw_mark(size, bars, accent, inset=0.047, cover=0.906):
    layer = Image.new("RGBA", (size * SS, size * SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    for poly in (BAR1, BAR2):
        d.polygon([tuple(v * SS for v in map_pt(x, y, size, inset, cover)) for x, y in poly], fill=bars)
    d.polygon([tuple(v * SS for v in map_pt(x, y, size, inset, cover)) for x, y in ACC], fill=accent)
    return layer.resize((size, size), Image.LANCZOS)


def app_icon(size=1024):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    mask = rounded_mask(size, 0.047, 0.225)
    plate = vertical_gradient(size, PLATE_TOP, PLATE_BOTTOM).convert("RGBA")
    img.paste(plate, (0, 0), mask)
    mark = draw_mark(size, BAR + (255,), ACCENT + (255,))
    img.alpha_composite(mark)
    return img


def tray_icon(state):
    """64x64 opaque status-bar tile matching the V1 design draft.

    Three states share the power glyph from the UI: off (grey), on (blue tile,
    accent glyph, green badge) and busy/error (amber glyph and badge). The image
    stays fully opaque because the AWT tray path on Linux renders transparent
    pixels as white, which would erase a transparent tile on a dark panel.
    """
    size = 64
    ss = size * SS
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if state == "on":
        top, bottom = (53, 76, 100), (38, 57, 77)
        glyph, dot = (169, 199, 251, 255), (125, 223, 176, 255)
    elif state == "off":
        top, bottom = (45, 58, 72), (34, 45, 57)
        glyph, dot = (143, 163, 182, 255), (107, 124, 141, 255)
    else:
        top, bottom = (46, 56, 64), (35, 44, 54)
        glyph, dot = (243, 181, 98, 255), (243, 181, 98, 255)
    for y in range(ss):
        t = y / (ss - 1)
        c = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (255,)
        d.line([(0, y), (ss, y)], fill=c)

    # Power glyph from the draft SVG (24-unit viewport): vertical stem from
    # (12,3) to (12,12), plus the open 3/4 arc centred at (12, 12.41) r=8.
    cover = ss * 0.56
    ox = (ss - cover) / 2
    oy = (ss - cover) / 2
    unit = cover / 24.0
    stroke = max(2, round(unit * 1.8))

    def pt(x, y):
        return ox + x * unit, oy + y * unit

    def dot_at(x, y, r, fill):
        cx, cy = pt(x, y)
        d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=fill)

    cx, cy = 12.0, 12.41
    r = 8.0
    arc = []
    for i in range(121):
        ang = math.radians(-44.5 + (224.5 - (-44.5)) * i / 120.0)
        arc.append(pt(cx + r * math.cos(ang), cy + r * math.sin(ang)))
    d.line(arc, fill=glyph, width=stroke, joint="curve")
    sx, sy = pt(12, 3)
    ex, ey = pt(12, 12)
    d.line([(sx, sy), (ex, ey)], fill=glyph, width=stroke)
    for x, y in ((12, 3), (12, 12),
                 (cx + r * math.cos(math.radians(-44.5)), cy + r * math.sin(math.radians(-44.5))),
                 (cx + r * math.cos(math.radians(224.5)), cy + r * math.sin(math.radians(224.5)))):
        dot_at(x, y, stroke / 2, glyph)

    # Bottom-right status badge, like the draft's .ti .badge.
    bx, by = ss * (52 / 64), ss * (52 / 64)
    outer = ss * (10.5 / 64)
    border = ss * (3.8 / 64)
    d.ellipse([bx - outer, by - outer, bx + outer, by + outer], fill=(28, 38, 48, 255))
    inner = outer - border
    d.ellipse([bx - inner, by - inner, bx + inner, by + inner], fill=dot)
    return img.resize((size, size), Image.LANCZOS).convert("RGBA")


def write_icns(path, icon):
    # PNG-based ICNS chunks (types understood by modern macOS).
    chunks = [
        ("icp4", 16), ("icp5", 32), ("icp6", 64),
        ("ic07", 128), ("ic08", 256), ("ic09", 512), ("ic10", 1024),
        ("ic11", 32), ("ic12", 64), ("ic13", 256), ("ic14", 512),
    ]
    body = b""
    for kind, sz in chunks:
        buf = io.BytesIO()
        icon.resize((sz, sz), Image.LANCZOS).save(buf, format="PNG")
        data = buf.getvalue()
        body += kind.encode("ascii") + struct.pack(">I", 8 + len(data)) + data
    with open(path, "wb") as f:
        f.write(b"icns" + struct.pack(">I", 8 + len(body)) + body)


def main():
    os.makedirs(OUT, exist_ok=True)
    icon = app_icon(1024)
    icon.save(os.path.join(OUT, "app-icon.png"))
    icon.resize((512, 512), Image.LANCZOS).save(os.path.join(OUT, "icon.png"))
    ico = icon.resize((256, 256), Image.LANCZOS)
    ico.save(
        os.path.join(OUT, "icon.ico"),
        format="ICO",
        sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)],
    )
    write_icns(os.path.join(OUT, "icon.icns"), icon)
    for state in ("off", "on", "busy"):
        tray_icon(state).save(os.path.join(OUT, f"tray-{state}.png"))
    print("written to", OUT)


if __name__ == "__main__":
    main()
