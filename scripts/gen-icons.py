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
    """64x64 opaque status-bar glyph.

    The tray image is deliberately opaque: on Linux the AWT tray path renders
    transparent PNG pixels as white, which turns a transparent glyph into a
    white square with the icon lost inside. A dark rounded tile with the H mark
    and a status dot reads the same on dark and light panels.
    """
    size = 64
    ss = size * SS
    img = Image.new("RGBA", (ss, ss), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # Full-bleed dark plate: no alpha, so no compositor can turn it white.
    top = (66, 72, 82) if state != "off" else (56, 62, 70)
    bottom = (36, 40, 47) if state != "off" else (32, 36, 42)
    for y in range(ss):
        t = y / (ss - 1)
        c = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (255,)
        d.line([(0, y), (ss, y)], fill=c)
    if state == "off":
        bars, accent, dot = (170, 182, 194, 255), (128, 140, 154, 255), (140, 156, 172, 255)
    elif state == "on":
        bars, accent, dot = (242, 242, 242, 255), (255, 188, 0, 255), (125, 223, 176, 255)
    else:
        bars, accent, dot = (242, 242, 242, 255), (255, 188, 0, 255), (243, 181, 98, 255)
    mark = draw_mark(size, bars, accent, inset=0.09, cover=0.78)
    img.alpha_composite(mark.resize((ss, ss), Image.LANCZOS))
    small = img.resize((size, size), Image.LANCZOS).convert("RGBA")
    sd = ImageDraw.Draw(small)
    cx, cy, r = size - 12, size - 12, 6
    sd.ellipse([cx - r - 2, cy - r - 2, cx + r + 2, cy + r + 2], fill=(20, 25, 31, 255))
    sd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=dot)
    return small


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
