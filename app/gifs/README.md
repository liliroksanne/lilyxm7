# Carpeta de GIFs del Avatar (`C:\Git\lilyxm7\app\gifs`)

Esta carpeta almacena los `.gif` fuente del avatar ASCII de **LilyXM7** fuera de los recursos Android (`res/drawable`) para no inflar el APK ni decodificar imágenes en tiempo de ejecución.

## Cómo funciona

1. Coloca tus archivos `.gif` o `.zip` (con imágenes de poses `.png`/`.jpg`) aquí (`C:\Git\lilyxm7\app\gifs\`).
   - Convención de nombres recomendada:
     - `idle1.gif`, `idle2.gif`, `idle3.gif` → poses en espera (rotan automáticamente)
     - `talk1.gif`, `talk2.gif` → hablando / presentadora (rotan automáticamente)
     - `dance1.gif`, `dance2.zip`, `dance_rock.gif`, `dance_edm.gif`, `dance_latino.gif`, `dance_urbano.gif` → bailes por género (rotan automáticamente)
2. Ejecuta cualquiera de los dos conversores desde `C:\Git\lilyxm7\`:
   - **Con Python + Pillow:**
     ```powershell
     python tools/gifs_to_kotlin.py
     ```
   - **Sin Python (PowerShell + .NET nativo de Windows):**
     ```powershell
     powershell -ExecutionPolicy Bypass -File tools/convert_gifs.ps1
     ```
3. El script lee cada `.gif`, extrae todos sus cuadros + delay promedio, detecta fondo transparente o sólido (blanco/negro), lo convierte al ramp ASCII (`" .:-=+*#%@AYys"`) en una matriz de `72x52`, y genera:
   - `C:\Git\lilyxm7\app\app\src\main\java\com\lilyxm7\vitara\AvatarGifData.kt`
4. Compila el APK normalmente con Gradle (`assembleDebug`).

---

## Contexto para Agentes de IA

Si retomas este proyecto en una nueva sesión, respeta estas decisiones de diseño del usuario:

1. **Cero imágenes pesadas en el APK para el avatar:** El avatar se renderiza exclusivamente desde las matrices precalculadas en `AvatarGifData.kt` dentro de `MatrixSkullView.kt`. No volver a meter JPGs/PNGs pesados ni decodificación de `Bitmap` para el avatar.
2. **Animación cuadro por cuadro tipo GIF real:** `MatrixSkullView.kt` reproduce `clip.frames` en secuencia usando `clip.frameDelayMs`, **totalmente centrado** y **sin** `canvas.rotate`, `canvas.translate`, `canvas.scale` ni desplazamientos artificiales de filas (`zoneShift`).
3. **Materialización y lluvia Matrix:** Al aparecer (`replayMaterialize()`), las filas del cuerpo se revelan progresivamente de arriba hacia abajo precedidas por lluvia de caracteres Matrix.
4. **Posición en UI (`MainActivity.kt`):** La tarjeta del Avatar (`invaderOverlay`) va **centrada y arriba del reproductor CarPlay (`carplayCard`)**, nunca como popup flotante que tape los controles.
5. **Visualizador de frecuencias (`MusicVisualizerView.kt`):** Barras fijas segmentadas en **magenta predominante** con picos superiores en **cyan** que caen poco a poco por gravedad (sin ondas sinusoidales).
