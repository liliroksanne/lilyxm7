[CmdletBinding()]
param(
    [string]$Puerto,
    [int]$Baudios = 0
)

$ErrorActionPreference = 'Stop'

function Invoke-Elm([IO.Ports.SerialPort]$Port, [string]$Cmd, [int]$TimeoutMs = 1500) {
    $Port.ReadTimeout = $TimeoutMs
    $Port.DiscardInBuffer()
    $Port.Write($Cmd + "`r")
    $sb = [Text.StringBuilder]::new()
    $deadline = (Get-Date).AddMilliseconds($TimeoutMs)
    while ((Get-Date) -lt $deadline) {
        try {
            $ch = [char]$Port.ReadChar()
            if ($ch -eq '>') { break }
            [void]$sb.Append($ch)
        } catch [TimeoutException] {
            break
        }
    }
    return ($sb.ToString() -replace "`r", "`n").Trim()
}

function Parse-HexByte([string]$Hex, [int]$Index) {
    return [Convert]::ToInt32($Hex.Substring($Index, 2), 16)
}

$ports = @([IO.Ports.SerialPort]::GetPortNames() | Sort-Object)
if ($ports.Count -eq 0) {
    Write-Host "No hay puertos COM conectados. Enchufa el ELM327 USB a tu laptop." -ForegroundColor Red
    exit 1
}

Write-Host "Puertos COM detectados: $($ports -join ', ')" -ForegroundColor Cyan

if (-not $Puerto) {
    $candidates = @($ports | Where-Object { $_ -ne 'COM3' })
    if ($candidates.Count -eq 1) {
        $Puerto = $candidates[0]
        Write-Host "Usando puerto del ELM327: $Puerto" -ForegroundColor Green
    } elseif ($ports.Count -eq 1) {
        $Puerto = $ports[0]
    } else {
        Write-Host "Elige el puerto del ELM327 (ejemplo: COM4):" -ForegroundColor Yellow
        $Puerto = (Read-Host "Puerto").Trim().ToUpperInvariant()
    }
}

$baudRates = if ($Baudios -gt 0) { @($Baudios) } else { @(38400, 115200, 9600) }
$elm = $null
$usedBaud = 0

foreach ($b in $baudRates) {
    Write-Host "Probando $Puerto a $b baudios..." -ForegroundColor DarkGray
    $sp = [IO.Ports.SerialPort]::new($Puerto, $b, [IO.Ports.Parity]::None, 8, [IO.Ports.StopBits]::One)
    $sp.WriteTimeout = 500
    try {
        $sp.Open()
        Start-Sleep -Milliseconds 150
        $resp = Invoke-Elm $sp 'ATZ' 1800
        if ($resp -match 'ELM|OBD|STN|OK') {
            $elm = $sp
            $usedBaud = $b
            Write-Host "ELM327 detectado en $Puerto a $b bps -> $resp" -ForegroundColor Green
            break
        }
        $sp.Close()
        $sp.Dispose()
    } catch {
        if ($sp.IsOpen) { $sp.Close() }
        $sp.Dispose()
    }
}

if (-not $elm) {
    Write-Host "No respondio ningun ELM327 en $Puerto. Verifica que este bien conectado y que el puerto no este ocupado." -ForegroundColor Red
    exit 1
}

try {
    foreach ($cmd in @('ATE0', 'ATL0', 'ATS0', 'ATH0', 'ATSP6', 'ATAT0', 'ATST32')) {
        $r = Invoke-Elm $elm $cmd 1200
        Write-Host "  $cmd -> $r" -ForegroundColor DarkCyan
    }

    Write-Host "Despertando ECU de la Vitara (0100)..." -ForegroundColor Yellow
    $init0100 = Invoke-Elm $elm '0100' 3000
    Write-Host "  0100 -> $init0100" -ForegroundColor Cyan

    if ($init0100 -notmatch '4100') {
        Write-Host "ATSP6 no dio 4100, intentando deteccion automatica (ATSP0)..." -ForegroundColor Yellow
        $null = Invoke-Elm $elm 'ATSP0' 1200
        $init0100 = Invoke-Elm $elm '0100' 4000
        Write-Host "  0100 (ATSP0) -> $init0100" -ForegroundColor Cyan
    }

    Write-Host "`nLeyendo datos en vivo (Ctrl+C para salir)...`n" -ForegroundColor Green
    while ($true) {
        $ts = Get-Date -Format 'HH:mm:ss'
        $temp = '--'
        $rpm = '--'
        $vel = '--'
        $iat = '--'
        $load = '--'

        $r05 = (Invoke-Elm $elm '0105' 1000) -replace '\s', ''
        if ($r05 -match '4105([0-9A-F]{2})') {
            $temp = "$([Convert]::ToInt32($Matches[1], 16) - 40) C"
        }

        $r0C = (Invoke-Elm $elm '010C' 1000) -replace '\s', ''
        if ($r0C -match '410C([0-9A-F]{4})') {
            $a = Parse-HexByte $Matches[1] 0
            $b = Parse-HexByte $Matches[1] 2
            $rpm = "$([int](($a * 256 + $b) / 4)) rpm"
        }

        $r0D = (Invoke-Elm $elm '010D' 1000) -replace '\s', ''
        if ($r0D -match '410D([0-9A-F]{2})') {
            $vel = "$([Convert]::ToInt32($Matches[1], 16)) km/h"
        }

        $r0F = (Invoke-Elm $elm '010F' 1000) -replace '\s', ''
        if ($r0F -match '410F([0-9A-F]{2})') {
            $iat = "$([Convert]::ToInt32($Matches[1], 16) - 40) C"
        }

        $r04 = (Invoke-Elm $elm '0104' 1000) -replace '\s', ''
        if ($r04 -match '4104([0-9A-F]{2})') {
            $load = "$([int]([Convert]::ToInt32($Matches[1], 16) * 100 / 255)) %"
        }

        Write-Host "[$ts] Refrig: $temp | RPM: $rpm | Vel: $vel | Adm: $iat | Carga: $load"
        if ($temp -eq '--' -and $rpm -eq '--') {
            Write-Host "   (raw 0105='$r05' 010C='$r0C' - asegurate de tener la llave en ON o motor encendido)" -ForegroundColor DarkYellow
        }
        Start-Sleep -Milliseconds 350
    }
} finally {
    if ($elm.IsOpen) { $elm.Close() }
    $elm.Dispose()
}
