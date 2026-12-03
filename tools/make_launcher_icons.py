"""把工作区的 应用图标.png（透明 PNG 音符）加工成 Android 各处用的图标资源。

产出：
1. mipmap-*/ic_launcher.png —— 旧版（API 24/25）启动图标：白色圆角矩形底 + 居中音符
2. drawable-nodpi/ic_launcher_foreground.png —— 自适应图标前景（108dp 画布，音符占 56%）
3. drawable-nodpi/ic_app_note.png —— 关于页用的纯音符（透明底，紧密裁切）
"""
from PIL import Image, ImageDraw
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "应用图标.png"
RES = ROOT / "app" / "src" / "main" / "res"

SS = 4  # 超采样倍数，保证圆角与缩小后的边缘平滑


def load_glyph() -> Image.Image:
    src = Image.open(SRC).convert("RGBA")
    alpha = src.split()[3]
    box = alpha.getbbox()
    if box:
        src = src.crop(box)
    # 轻微外扩成正方形，避免非等比缩放
    w, h = src.size
    side = max(w, h)
    square = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    square.paste(src, ((side - w) // 2, (side - h) // 2), src)
    return square


def rounded_square(size_px: int, radius_ratio: float, color=(255, 255, 255, 255)) -> Image.Image:
    big = size_px * SS
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle(
        [0, 0, big - 1, big - 1], radius=int(big * radius_ratio), fill=color
    )
    return img.resize((size_px, size_px), Image.LANCZOS)


def compose_legacy(glyph: Image.Image, size_px: int) -> Image.Image:
    base = rounded_square(size_px, 0.22)
    inner = int(size_px * 0.54)
    g = glyph.resize((inner, inner), Image.LANCZOS)
    off = (size_px - inner) // 2
    base.alpha_composite(g, (off, off))
    return base


def compose_adaptive_foreground(glyph: Image.Image, size_px: int) -> Image.Image:
    canvas = Image.new("RGBA", (size_px, size_px), (0, 0, 0, 0))
    inner = int(size_px * 0.56)
    g = glyph.resize((inner, inner), Image.LANCZOS)
    off = (size_px - inner) // 2
    canvas.alpha_composite(g, (off, off))
    return canvas


def main() -> None:
    glyph = load_glyph()
    print("glyph:", glyph.size)

    for density, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)):
        d = RES / f"mipmap-{density}"
        d.mkdir(parents=True, exist_ok=True)
        # 旧版图标必须由系统按原样展示，用 192 打底再缩，边缘最干净
        compose_legacy(glyph, 192).resize((px, px), Image.LANCZOS).save(d / "ic_launcher.png")
        print("wrote", d / "ic_launcher.png")

    nodpi = RES / "drawable-nodpi"
    nodpi.mkdir(parents=True, exist_ok=True)
    compose_adaptive_foreground(glyph, 432).save(nodpi / "ic_launcher_foreground.png")
    glyph.resize((512, 512), Image.LANCZOS).save(nodpi / "ic_app_note.png")
    print("wrote", nodpi / "ic_launcher_foreground.png")
    print("wrote", nodpi / "ic_app_note.png")


if __name__ == "__main__":
    main()
