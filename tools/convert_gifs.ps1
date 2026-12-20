Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.IO.Compression.FileSystem

$GifsDir = "C:\Git\lilyxm7\app\gifs"
$OutLily = "C:\Git\lilyxm7\app\app\src\main\java\com\lilyxm7\vitara\AvatarGifData.kt"
$OutMon  = "C:\Git\moncarplay\app\src\main\java\com\lilyroksanne\mon\AvatarGifData.kt"

$Ramp = " .:-=+*#%@AYys"
$MaxCols = 72
$MaxRows = 52
$CharAspect = 0.54

function Detect-Bg([System.Drawing.Bitmap]$bmp) {
    $w = $bmp.Width; $h = $bmp.Height
    $pts = @(@(0,0), @(($w-1),0), @(0,($h-1)), @(($w-1),($h-1)))
    $trans = 0; $graySum = 0
    foreach ($p in $pts) {
        $c = $bmp.GetPixel($p[0], $p[1])
        if ($c.A -lt 60) { $trans++ }
        $graySum += [int](0.299*$c.R + 0.587*$c.G + 0.114*$c.B)
    }
    if ($trans -ge 2) { return @($false, -1) }
    $avg = [int]($graySum / 4)
    if ($avg -ge 230) { return @($true, 232) }
    if ($avg -le 22)  { return @($true, 24) }
    return @($false, -1)
}

function Frame-ToAscii([System.Drawing.Bitmap]$bmp, [bool]$hasBg, [int]$bgThresh) {
    $w = $bmp.Width; $h = $bmp.Height
    $scale = [Math]::Min($MaxCols * $CharAspect / $w, $MaxRows / $h)
    $sw = [Math]::Max(1, [Math]::Min($MaxCols, [int][Math]::Round($w * $scale / $CharAspect)))
    $sh = [Math]::Max(1, [Math]::Min($MaxRows, [int][Math]::Round($h * $scale)))

    $resized = New-Object System.Drawing.Bitmap($sw, $sh)
    $g = [System.Drawing.Graphics]::FromImage($resized)
    $g.InterpolationMode = [System.Drawing.Drawing2D.InterpolationMode]::Bilinear
    $g.DrawImage($bmp, 0, 0, $sw, $sh)
    $g.Dispose()

    $ox = [int](($MaxCols - $sw) / 2)
    $oy = [int](($MaxRows - $sh) / 2)
    $isWhite = $hasBg -and ($bgThresh -ge 200)
    $isBlack = $hasBg -and ($bgThresh -le 30)
    $rampLen = $Ramp.Length

    $lines = New-Object string[] $MaxRows
    for ($r = 0; $r -lt $MaxRows; $r++) { $lines[$r] = " " * $MaxCols }
    $grid = @()
    for ($r = 0; $r -lt $MaxRows; $r++) {
        $row = New-Object char[] $MaxCols
        for ($c = 0; $c -lt $MaxCols; $c++) { $row[$c] = ' ' }
        $grid += ,$row
    }

    for ($y = 0; $y -lt $sh; $y++) {
        for ($x = 0; $x -lt $sw; $x++) {
            $px = $resized.GetPixel($x, $y)
            if ($px.A -lt 60) { continue }
            $gray = ([int]$px.R * 77 + [int]$px.G * 150 + [int]$px.B * 29) -shr 8
            if ($isWhite -and $gray -ge $bgThresh) { continue }
            if ($isBlack -and $gray -le $bgThresh) { continue }
            if ($isBlack) { $gray = 255 - $gray }
            $idx = [int](($gray * ($rampLen - 1)) / 255)
            $ch = $Ramp[$idx]
            if ($ch -ne ' ') { $grid[$oy + $y][$ox + $x] = $ch }
        }
    }
    $resized.Dispose()

    $sb = New-Object System.Text.StringBuilder
    for ($r = 0; $r -lt $MaxRows; $r++) {
        if ($r -gt 0) { [void]$sb.Append("\n") }
        $s = (-join $grid[$r]).TrimEnd()
        $s = $s.Replace("\", "\\").Replace('"', '\"').Replace("$", "\$")
        [void]$sb.Append($s)
    }
    return $sb.ToString()
}

$clips = New-Object System.Collections.Generic.List[string]

Get-ChildItem -Path $GifsDir -Filter "*.gif" | Sort-Object Name | ForEach-Object {
    $name = $_.BaseName.ToLower()
    $img = [System.Drawing.Image]::FromFile($_.FullName)
    $dim = New-Object System.Drawing.Imaging.FrameDimension($img.FrameDimensionsList[0])
    $count = $img.GetFrameCount($dim)
    $bg = $null
    $frames = New-Object System.Collections.Generic.List[string]
    for ($i = 0; $i -lt $count; $i++) {
        [void]$img.SelectActiveFrame($dim, $i)
        $bmp = New-Object System.Drawing.Bitmap($img)
        if ($null -eq $bg) { $bg = Detect-Bg $bmp }
        $frames.Add('"' + (Frame-ToAscii $bmp $bg[0] $bg[1]) + '"')
        $bmp.Dispose()
    }
    $img.Dispose()
    if ($frames.Count -gt 0) {
        $fLit = $frames -join ",`n                "
        $clips.Add(@"
        AsciiGifClip(
            name = "$name",
            cols = $MaxCols,
            rows = $MaxRows,
            frameDelayMs = 85L,
            frames = arrayOf(
                $fLit
            )
        )
"@)
        Write-Host "[OK] $($_.Name): $($frames.Count) cuadros"
    }
}

Get-ChildItem -Path $GifsDir -Filter "*.zip" | Sort-Object Name | ForEach-Object {
    $name = $_.BaseName.ToLower()
    $zip = [IO.Compression.ZipFile]::OpenRead($_.FullName)
    $entries = $zip.Entries | Where-Object { $_.Name -match '\.(png|jpg|jpeg|webp)$' } | Sort-Object Name
    $bg = $null
    $frames = New-Object System.Collections.Generic.List[string]
    foreach ($e in $entries) {
        $stream = $e.Open()
        $ms = New-Object System.IO.MemoryStream
        $stream.CopyTo($ms)
        $stream.Dispose()
        $ms.Position = 0
        $img = [System.Drawing.Image]::FromStream($ms)
        $bmp = New-Object System.Drawing.Bitmap($img)
        if ($null -eq $bg) { $bg = Detect-Bg $bmp }
        $frames.Add('"' + (Frame-ToAscii $bmp $bg[0] $bg[1]) + '"')
        $bmp.Dispose()
        $img.Dispose()
        $ms.Dispose()
    }
    $zip.Dispose()
    if ($frames.Count -gt 0) {
        $fLit = $frames -join ",`n                "
        $clips.Add(@"
        AsciiGifClip(
            name = "$name",
            cols = $MaxCols,
            rows = $MaxRows,
            frameDelayMs = 140L,
            frames = arrayOf(
                $fLit
            )
        )
"@)
        Write-Host "[OK] $($_.Name): $($frames.Count) cuadros"
    }
}

$clipsBlock = $clips -join ",`n"
$body = @"
/**
 * Archivo autogenerado por tools/convert_gifs.ps1
 * a partir de los .gif y .zip en C:\Git\lilyxm7\app\gifs\
 */
data class AsciiGifClip(
    val name: String,
    val cols: Int,
    val rows: Int,
    val frameDelayMs: Long,
    val frames: Array<String>
)

object AvatarGifData {
    val clips: List<AsciiGifClip> = listOf(
$clipsBlock
    )
}
"@

[IO.File]::WriteAllText($OutLily, "package com.lilyxm7.vitara`n`n$body", [Text.UTF8Encoding]::new($false))
[IO.File]::WriteAllText($OutMon, "package com.lilyroksanne.mon`n`n$body", [Text.UTF8Encoding]::new($false))
Write-Host "Generados: $OutLily y $OutMon ($($clips.Count) clips)"
