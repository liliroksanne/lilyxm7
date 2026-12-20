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

import gzip
import io
import json
import sys
import zipfile
from pathlib import Path
from PIL import Image, ImageSequence

GIFS_DIR = Path(r"C:\Git\lilyxm7\app\gifs")
OUT_KT = Path(r"C:\Git\lilyxm7\app\app\src\main\java\com\lilyxm7\vitara\AvatarGifData.kt")
OUT_MON_KT = Path(r"C:\Git\moncarplay\app\src\main\java\com\lilyroksanne\mon\AvatarGifData.kt")

ASCII_RAMP = " .:-=+*#%@AYys"
MAX_COLS = 104
MAX_ROWS = 76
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


def convert_all(scanner_only: bool = False):
    GIFS_DIR.mkdir(parents=True, exist_ok=True)
    gifs = sorted(GIFS_DIR.rglob("*.gif"))
    zips = sorted(GIFS_DIR.rglob("*.zip"))

    clip_records = []

    def add_clip(name: str, category: str, delay: int, ascii_frames: list[str]):
        clip_records.append({
            "n": name,
            "c": category,
            "w": MAX_COLS,
            "h": MAX_ROWS,
            "d": delay,
            "f": ascii_frames,
        })

    for gif_path in gifs:
        name = gif_path.stem.lower()
        rel_parent = gif_path.parent.name.lower() if gif_path.parent != GIFS_DIR else ""
        category = rel_parent if rel_parent in ("dance", "idle", "talk") else (
            "talk" if "talk" in name or "tlak" in name else ("idle" if "idle" in name else "dance")
        )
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
            add_clip(name, category, avg_delay, ascii_frames)
            print(f"[OK] {category}/{gif_path.name}: {len(ascii_frames)} cuadros @ {avg_delay}ms")

    for zip_path in zips:
        name = zip_path.stem.lower()
        category = "dance"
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
        add_clip(name, category, avg_delay, ascii_frames)
        print(f"[OK] {zip_path.name}: {len(ascii_frames)} cuadros @ {avg_delay}ms")

    assets_out = OUT_KT.parents[4] / "assets" / "avatar_clips.dat"
    assets_out.parent.mkdir(parents=True, exist_ok=True)
    raw_json = json.dumps(clip_records, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
    compressed = gzip.compress(raw_json, compresslevel=9)
    assets_out.write_bytes(compressed)
    print(f"Generado asset comprimido: {assets_out} ({len(clip_records)} clips, {assets_out.stat().st_size // 1024} KB)")
    if not scanner_only:
        mon_assets_out = OUT_MON_KT.parents[4] / "assets" / "avatar_clips.dat"
        mon_assets_out.parent.mkdir(parents=True, exist_ok=True)
        mon_assets_out.write_bytes(compressed)
        print(f"Copiado asset a MonCarPlay: {mon_assets_out}")

    body = '''import android.content.Context
import org.json.JSONArray
import java.util.zip.GZIPInputStream

/**
 * Cargador compacto de animaciones ASCII desde assets/avatar_clips.dat (autogenerado por tools/gifs_to_kotlin.py).
 */
data class AsciiGifClip(
    val name: String,
    val category: String,
    val cols: Int,
    val rows: Int,
    val frameDelayMs: Long,
    val frames: Array<String>
)

object AvatarGifData {
    @Volatile
    var clips: List<AsciiGifClip> = emptyList()
        private set

    fun init(context: Context) {
        if (clips.isNotEmpty()) return
        synchronized(this) {
            if (clips.isNotEmpty()) return
            runCatching {
                val jsonStr = context.assets.open("avatar_clips.dat").use { ins ->
                    GZIPInputStream(ins).bufferedReader(Charsets.UTF_8).use { it.readText() }
                }
                val arr = JSONArray(jsonStr)
                val out = ArrayList<AsciiGifClip>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val fArr = o.getJSONArray("f")
                    val frames = Array(fArr.length()) { idx -> fArr.getString(idx) }
                    out.add(
                        AsciiGifClip(
                            name = o.getString("n"),
                            category = o.optString("c", "dance"),
                            cols = o.optInt("w", 72),
                            rows = o.optInt("h", 52),
                            frameDelayMs = o.optLong("d", 100L),
                            frames = frames
                        )
                    )
                }
                clips = out
            }
        }
    }
}
'''
    targets = [("com.lilyxm7.vitara", OUT_KT)]
    if not scanner_only:
        targets.append(("com.lilyroksanne.mon", OUT_MON_KT))
    for pkg, out_file in targets:
        out_file.parent.mkdir(parents=True, exist_ok=True)
        out_file.write_text(f"package {pkg}\n\n{body}", encoding="utf-8")
        print(f"Generado: {out_file} ({len(clip_records)} clips)")


if __name__ == "__main__":
    convert_all(scanner_only="--scanner-only" in sys.argv)
