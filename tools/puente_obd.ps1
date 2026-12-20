[CmdletBinding()]
param(
    [Parameter(Mandatory, Position=0)]
    [ValidatePattern('^COM[1-9][0-9]*$')]
    [string]$Placa,
    [Parameter(Mandatory, Position=1)]
    [ValidatePattern('^COM[1-9][0-9]*$')]
    [string]$Adaptador,
    [Parameter(Position=2)]
    [ValidateRange(1200, 1000000)]
    [int]$Baudios = 38400
)

$ErrorActionPreference = 'Stop'
if ($Placa -eq $Adaptador) { throw 'Indica puertos COM diferentes para la placa y el ELM327.' }

$board = [IO.Ports.SerialPort]::new($Placa, 115200)
$elm = [IO.Ports.SerialPort]::new($Adaptador, $Baudios)
$board.ReadTimeout = 300
$board.WriteTimeout = 200
$elm.ReadTimeout = 3000
$elm.WriteTimeout = 200

function Invoke-Elm([string]$Command) {
    $elm.Write($Command + [char]13)
    return $elm.ReadTo('>')
}

try {
    $elm.Open()
    $elm.DiscardInBuffer()
    $identity = Invoke-Elm 'ATZ'
    if ($identity -notmatch 'ELM327|STN|OBDLink') {
        throw "Respuesta inesperada a ATZ en $Adaptador. Revisa el adaptador y los baudios."
    }

    # ISO 15765-4 CAN 11 bit, 500 kbit/s. ATST 32 = 200 ms.
    foreach ($command in @('ATE0','ATL0','ATS0','ATH0','ATSP6','ATAT0','ATST32')) {
        if ((Invoke-Elm $command).Trim() -ne 'OK') { throw "$command fue rechazado por $Adaptador." }
    }
    # Permite que el ELM inicialice el protocolo antes de atender a la placa.
    $null = Invoke-Elm '0100'
    $elm.ReadTimeout = 600

    $board.Open()
    Write-Host "OBD activo: placa $Placa, ELM327 $Adaptador a $Baudios baudios. Ctrl+C para salir."
    while ($true) {
        try {
            $request = $board.ReadLine().Trim()
        } catch [TimeoutException] {
            continue
        }
        if ($request -cnotmatch '^OBD\? ([A-F0-9]{8}) (0105|010C|010D|010F|0104)$') {
            continue
        }

        $sequence = $Matches[1]
        $command = $Matches[2]
        $prefix = '41' + $command.Substring(2)
        $valuePattern = if ($command -eq '010C') { '^[0-9A-F]{8}$' } else { '^[0-9A-F]{6}$' }
        $result = 'NA'
        $response = Invoke-Elm $command
        foreach ($row in ($response -split '[\r\n]+')) {
            $hex = ($row -replace '\s', '').ToUpperInvariant()
            if ($hex.StartsWith($prefix) -and $hex -cmatch $valuePattern) {
                $result = $hex
                break
            }
        }
        $board.WriteLine("OBD $sequence $result")
    }
} catch [TimeoutException] {
    throw "Se agoto el tiempo de comunicacion con $Adaptador o $Placa. Comprueba los puertos y vuelve a ejecutar el puente."
} finally {
    $board.Dispose()
    $elm.Dispose()
}
