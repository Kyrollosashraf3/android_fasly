import os
from PIL import Image, ImageDraw

RES = "androidApp/src/main/res"
SS = 8  # supersampling factor


def render(size=512):
    n = size * SS
    k = n / 64.0

    # vertical gradient background #1E2A4A -> #141D33
    grad = Image.new("RGBA", (1, n))
    for y in range(n):
        t = y / max(1, n - 1)
        grad.putpixel((0, y), (
            int(0x1E + (0x14 - 0x1E) * t),
            int(0x2A + (0x1D - 0x2A) * t),
            int(0x4A + (0x33 - 0x4A) * t),
            255,
        ))
    grad = grad.resize((n, n))
    canvas = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    mask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, n - 1, n - 1], radius=int(14 * k), fill=255)
    canvas.paste(grad, (0, 0), mask)
    d = ImageDraw.Draw(canvas, "RGBA")

    # faint gold circle outline
    cx = cy = 32 * k
    r = 25 * k
    d.ellipse([cx - r, cy - r, cx + r, cy + r], outline=(244, 196, 48, 140), width=max(1, int(1.4 * k)))

    # gold cross
    gold = (244, 196, 48, 255)
    w = int(7.4 * k)
    d.line([(32 * k, 15 * k), (32 * k, 49 * k)], fill=gold, width=w)
    d.line([(15 * k, 32 * k), (49 * k, 32 * k)], fill=gold, width=w)
    # round the line ends
    for px, py in [(32, 15), (32, 49), (15, 32), (49, 32)]:
        d.ellipse([px * k - w / 2, py * k - w / 2, px * k + w / 2, py * k + w / 2], fill=gold)

    # small navy square at the centre
    x0, y0, x1, y1 = 28.6 * k, 28.6 * k, 35.4 * k, 35.4 * k
    d.rounded_rectangle([x0, y0, x1, y1], radius=int(1.6 * k), fill=(0x14, 0x1D, 0x33, 255))

    # white book line
    bx0, by0, bx1, by1 = 20 * k, 49 * k, 44 * k, 52 * k
    d.rounded_rectangle([bx0, by0, bx1, by1], radius=int(1.5 * k), fill=(255, 255, 255, 235))

    return canvas.resize((size, size), Image.LANCZOS)


base = render(512)


def rounded(im, ratio=0.22):
    w, h = im.size
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, w - 1, h - 1], radius=int(w * ratio), fill=255)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(im, (0, 0), mask)
    return out


def circle(im):
    w, h = im.size
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, w - 1, h - 1], fill=255)
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    out.paste(im, (0, 0), mask)
    return out


sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
fg_sizes = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
for name, size in sizes.items():
    folder = os.path.join(RES, "mipmap-" + name)
    os.makedirs(folder, exist_ok=True)
    im = base.resize((size, size), Image.LANCZOS)
    rounded(im).save(os.path.join(folder, "ic_launcher.png"))
    circle(im).save(os.path.join(folder, "ic_launcher_round.png"))

for name, size in fg_sizes.items():
    folder = os.path.join(RES, "mipmap-" + name)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    inner = int(size * 0.66)
    icon = rounded(base.resize((inner, inner), Image.LANCZOS), 0.24)
    off = (size - inner) // 2
    canvas.paste(icon, (off, off), icon)
    canvas.save(os.path.join(folder, "ic_launcher_foreground.png"))

drawable = os.path.join(RES, "drawable")
os.makedirs(drawable, exist_ok=True)
for old in (
    os.path.join(drawable, "ic_launcher_background.xml"),
    os.path.join(RES, "drawable-v24", "ic_launcher_foreground.xml"),
):
    if os.path.exists(old):
        os.remove(old)
values = os.path.join(RES, "values")
os.makedirs(values, exist_ok=True)
with open(os.path.join(values, "colors.xml"), "w", encoding="utf-8") as f:
    f.write('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#17233F</color>\n</resources>\n')

adaptive = '''<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/ic_launcher_background" />
    <foreground android:drawable="@mipmap/ic_launcher_foreground" />
</adaptive-icon>
'''
for fn in ("ic_launcher.xml", "ic_launcher_round.xml"):
    p = os.path.join(RES, "mipmap-anydpi-v26", fn)
    with open(p, "w", encoding="utf-8") as f:
        f.write(adaptive)

base.save(os.path.join("..", "front_fasly", "desktop_build_icon.png"))
base.save(os.path.join("..", "front_fasly", "desktop_build_icon.ico"), sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
print("icons done")
