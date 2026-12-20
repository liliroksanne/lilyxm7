#!/usr/bin/env python3
"""
Convierte todos los archivos .gif en C:\\Git\\lilyxm7\\app\\gifs\\
a una matriz ASCII compacta en Kotlin:
  C:\\Git\\lilyxm7\\app\\app\\src\\main\\java\\com\\lilyxm7\\vitara\\AvatarGifData.kt

Uso:
  python tools/gifs_to_kotlin.py
Requiere:
  pip install pillow
"""

import io
import zipfile
from pathlib import Path
from PIL import Image, ImageSequence

GIFS_DIR = Path(r"C:\Git\lilyxm7\app\gifs")
OUT_KT = Path(r"C:\Git\lilyxm7\app\app\src\main\java\com\lilyxm7\vitara\AvatarGifData.kt")
OUT_MON_KT = Path(r"C:\Git\moncarplay\app\src\main\java\com\lilyroksanne\mon\AvatarGifData.kt")

ASCII_RAMP = " .:-=+*#%@AYys"
MAX_COLS = 72
MAX_ROWS = 52
CHAR_ASPECT = 0.54  # ancho/alto típico de fuente monospace


def detect_bg_is_dark_or_light(rgba_img: Image.Image) -> tuple[bool, int]:
    """Detecta si las esquinas son sólidas (blanco o negro) para quitar el fondo."""
    w, h = rgba_img.size
    corners = [
        rgba_img.getpixel((0, 0)),
        rgba_img.getpixel((w - 1, 0)),
        rgba_img.getpixel((0, h - 1)),
        rgba_img.getpixel((w - 1, h - 1)),
    ]
    transparent_corners = sum(1 for c in corners if c[3] < 60)
    if transparent_corners >= 2:
        return False, -1  # Ya tiene canal alfa transparente
    grays = [int(0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) for c in corners]
    avg = sum(grays) // 4
    if avg >= 230:
        return True, 232  # Fondo blanco
    if avg <= 22:
        return True, 24   # Fondo negro (umbral <= 24)
    return False, -1


def frame_to_ascii(rgba_img: Image.Image, cols: int, rows: int, bg_mode: tuple[bool, int]) -> str:
    w, h = rgba_img.size
    scale = min(cols * CHAR_ASPECT / w, rows / h)
    sw = max(1, min(cols, int(round(w * scale / CHAR_ASPECT))))
    sh = max(1, min(rows, int(round(h * scale))))

    resized = rgba_img.resize((sw, sh), Image.Resampling.BILINEAR)
    ox = (cols - sw) // 2
    oy = (rows - sh) // 2

    has_solid_bg, bg_thresh = bg_mode
    is_white_bg = has_solid_bg and bg_thresh >= 200
    is_black_bg = has_solid_bg and bg_thresh <= 30

    grid = [[" " for _ in range(cols)] for _ in range(rows)]
    px = resized.load()
    ramp_len = len(ASCII_RAMP)

    for y in range(sh):
        for x in range(sw):
            r, g, b, a = px[x, y]
            if a < 60:
                continue
            gray = (r * 77 + g * 150 + b * 29) >> 8
            if is_white_bg and gray >= bg_thresh:
                continue
            if is_black_bg and gray <= bg_thresh:
                continue
            if is_black_bg:
                # Invertir para que partes claras del cuerpo tengan caracteres densos
                gray = 255 - gray
            idx = (gray * (ramp_len - 1)) // 255
            ch = ASCII_RAMP[idx]
            if ch != " ":
                grid[oy + y][ox + x] = ch

    return "\n".join("".join(row).rstrip() for row in grid)


def escape_kt(s: str) -> str:
    return (
        s.replace("\\", "\\\\")
        .replace('"', '\\"')
        .replace("$", "\\$")
        .replace("\n", "\\n")
    )


def convert_all():
    GIFS_DIR.mkdir(parents=True, exist_ok=True)
    gifs = sorted(GIFS_DIR.glob("*.gif"))
    zips = sorted(GIFS_DIR.glob("*.zip"))

    clips_kt = []
    for gif_path in gifs:
        name = gif_path.stem.lower()
        with Image.open(gif_path) as im:
            durations = []
            ascii_frames = []
            bg_mode = None
            for idx, frame in enumerate(ImageSequence.Iterator(im)):
                rgba = frame.convert("RGBA")
                if bg_mode is None:
                    bg_mode = detect_bg_is_dark_or_light(rgba)
                durations.append(int(frame.info.get("duration", 85) or 85))
                ascii_frames.append(frame_to_ascii(rgba, MAX_COLS, MAX_ROWS, bg_mode))

            if not ascii_frames:
                continue
            avg_delay = max(40, min(250, sum(durations) // len(durations)))
            frames_literal = ",\n                ".join(f'"{escape_kt(f)}"' for f in ascii_frames)
            clips_kt.append(
                f'''        AsciiGifClip(
            name = "{escape_kt(name)}",
            cols = {MAX_COLS},
            rows = {MAX_ROWS},
            frameDelayMs = {avg_delay}L,
            frames = arrayOf(
                {frames_literal}
            )
        )'''
            )
            print(f"[OK] {gif_path.name}: {len(ascii_frames)} cuadros @ {avg_delay}ms")

    for zip_path in zips:
        name = zip_path.stem.lower()
        ascii_frames = []
        bg_mode = None
        with zipfile.ZipFile(zip_path, "r") as zf:
            img_names = sorted(
                [n for n in zf.namelist() if n.lower().endswith((".png", ".jpg", ".jpeg", ".webp"))]
            )
            for img_name in img_names:
                data = zf.read(img_name)
                with Image.open(io.BytesIO(data)) as im:
                    rgba = im.convert("RGBA")
                    if bg_mode is None:
                        bg_mode = detect_bg_is_dark_or_light(rgba)
                    ascii_frames.append(frame_to_ascii(rgba, MAX_COLS, MAX_ROWS, bg_mode))
        if not ascii_frames:
            continue
        avg_delay = 140
        frames_literal = ",\n                ".join(f'"{escape_kt(f)}"' for f in ascii_frames)
        clips_kt.append(
            f'''        AsciiGifClip(
            name = "{escape_kt(name)}",
            cols = {MAX_COLS},
            rows = {MAX_ROWS},
            frameDelayMs = {avg_delay}L,
            frames = arrayOf(
                {frames_literal}
            )
        )'''
        )
        print(f"[OK] {zip_path.name}: {len(ascii_frames)} cuadros @ {avg_delay}ms")

    clips_block = ",\n".join(clips_kt)
    body = f'''/**
 * Archivo autogenerado por tools/gifs_to_kotlin.py
 * a partir de los .gif y .zip en C:\\Git\\lilyxm7\\app\\gifs\\
 * NO editar a mano; volver a correr el script tras agregar o cambiar GIFs/ZIPs.
 */
data class AsciiGifClip(
    val name: String,
    val cols: Int,
    val rows: Int,
    val frameDelayMs: Long,
    val frames: Array<String>
)

object AvatarGifData {{
    val clips: List<AsciiGifClip> = listOf(
{clips_block}
    )
}}
'''
    for pkg, out_file in [("com.lilyxm7.vitara", OUT_KT), ("com.lilyroksanne.mon", OUT_MON_KT)]:
        out_file.parent.mkdir(parents=True, exist_ok=True)
        out_file.write_text(f"package {pkg}\n\n{body}", encoding="utf-8")
        print(f"Generado: {out_file} ({len(clips_kt)} clips)")


if __name__ == "__main__":
    convert_all()
