# smoke.ps1 - Verificacion de humo del servidor MCP (add-request-logging-smoke, D2).
#
# Ejecuta el fat JAR con una sesion minima (initialize, notifications/initialized,
# tools/list, tools/call echo + yaml parse/query/validate, ping) y comprueba las
# salidas esperadas: exit code 0, respuestas JSON-RPC correctas (33 herramientas
# con http, browser.wait_for, git add/commit y yaml en inputSchema, echo,
# yaml parse/query/validate sobre un fixture sintetico, ping), cierre limpio
# en stderr y la linea de log por peticion (D1).
#
# Sin red, sin dependencias, idempotente. PowerShell 5.1+ (Windows).
#
# Uso:  powershell -NoProfile -File scripts/smoke.ps1 [-Jar ruta\dev-tools-mcp.jar]

param(
    [string]$Jar = ""
)

$ErrorActionPreference = "Stop"

# Ruta del JAR: parametro opcional; defecto target/dev-tools-mcp.jar relativo a la raiz del repo.
if ([string]::IsNullOrEmpty($Jar)) {
    $Jar = Join-Path (Split-Path $PSScriptRoot -Parent) "target\dev-tools-mcp.jar"
}

$script:results = @()
function Add-Check {
    param([string]$Name, [bool]$Ok, [string]$Detail = "")
    $script:results += [pscustomobject]@{ Name = $Name; Ok = $Ok }
    $mark = if ($Ok) { "PASS" } else { "FAIL" }
    Write-Host "[$mark] $Name"
    if (-not $Ok -and $Detail) { Write-Host "       $Detail" }
}

# (1) El JAR existe
if (-not (Test-Path $Jar)) {
    Write-Host "[FAIL] JAR no encontrado: $Jar"
    Write-Host "       Construyelo primero con:  mvn -o package"
    exit 1
}
Add-Check "JAR existe (target/dev-tools-mcp.jar)" $true

# (2) Sesion minima en un req.jsonl temporal (UTF-8, 8 lineas)
$reqFile = Join-Path $env:TEMP "mcp-smoke-req.jsonl"
$req = @(
    '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"smoke","version":"1.0.0"}}}',
    '{"jsonrpc":"2.0","method":"notifications/initialized"}',
    '{"jsonrpc":"2.0","id":2,"method":"tools/list"}',
    '{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"echo","arguments":{"message":"smoke-ok"}}}',
    '{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"yaml","arguments":{"action":"parse","yaml":"servicio: mcp-smoke\nversion: 3\ndeps:\n  - java\n  - yaml"}}}',
    '{"jsonrpc":"2.0","id":5,"method":"tools/call","params":{"name":"yaml","arguments":{"action":"query","yaml":"deps:\n  - java\n  - yaml","route":"deps.1"}}}',
    '{"jsonrpc":"2.0","id":6,"method":"tools/call","params":{"name":"yaml","arguments":{"action":"validate","yaml":"servicio: mcp-smoke"}}}',
    '{"jsonrpc":"2.0","id":7,"method":"ping"}'
)
# UTF-8 sin BOM: un BOM (Set-Content -Encoding UTF8 de PS 5.1) invalidaria la
# primera linea JSON-RPC (parse error -32700).
[IO.File]::WriteAllLines($reqFile, $req, (New-Object System.Text.UTF8Encoding($false)))

try {
    # (3) Ejecucion del fat JAR: stdin desde el jsonl, stdout y stderr a ficheros
    #     temporales. Se usa redireccion de cmd /c (bytes crudos) en lugar del pipe de
    #     PowerShell 5.1, que corrompe la primera linea que llega a java.
    $outFile = Join-Path $env:TEMP "mcp-smoke-out.txt"
    $errFile = Join-Path $env:TEMP "mcp-smoke-err.txt"
    cmd /c ("java -jar ""{0}"" < ""{1}"" > ""{2}"" 2> ""{3}""" -f $Jar, $reqFile, $outFile, $errFile)
    $exitCode = $LASTEXITCODE
    $stdoutLines = @()
    if (Test-Path $outFile) { $stdoutLines = @(Get-Content $outFile -Encoding UTF8) }
    $stderrText = ""
    if (Test-Path $errFile) {
        $stderrText = [string](Get-Content $errFile -Raw -ErrorAction SilentlyContinue)
        if ($null -eq $stderrText) { $stderrText = "" }
    }
}
finally {
    Remove-Item $reqFile -Force -ErrorAction SilentlyContinue
    Remove-Item $outFile -Force -ErrorAction SilentlyContinue
    Remove-Item $errFile -Force -ErrorAction SilentlyContinue
}

$stdoutText = ($stdoutLines -join "`n")

# (4) Comprobaciones de salida
Add-Check "codigo de salida 0" ($exitCode -eq 0) "exit code: $exitCode"

Add-Check "initialize responde protocolVersion" $stdoutText.Contains('"protocolVersion"') ((($stdoutLines | Select-Object -First 2) -join " | "))

# Contar herramientas parseando el JSON: la respuesta de tools/list es la unica
# linea cuyo result.tools es un array (la respuesta de initialize contiene
# "capabilities":{"tools":...} y algunos schemas tienen una propiedad "name").
$toolCount = -1
$toolNames = @()
$httpEntry = $null
$browserEntry = $null
$gitEntry = $null
$yamlEntry = $null
foreach ($l in $stdoutLines) {
    try { $j = $l | ConvertFrom-Json } catch { continue }
    if ($j.result -and ($j.result.tools -is [Array])) {
        $toolCount = @($j.result.tools).Count
        $toolNames = @($j.result.tools | ForEach-Object { $_.name })
        $httpEntry = @($j.result.tools) | Where-Object { $_.name -eq "http" } | Select-Object -First 1
        $browserEntry = @($j.result.tools) | Where-Object { $_.name -eq "browser" } | Select-Object -First 1
        $gitEntry = @($j.result.tools) | Where-Object { $_.name -eq "git" } | Select-Object -First 1
        $yamlEntry = @($j.result.tools) | Where-Object { $_.name -eq "yaml" } | Select-Object -First 1
        break
    }
}
# change add-yaml-tool (delta protocolo-mcp, design D5): 33 herramientas.
Add-Check "tools/list expone las 33 herramientas" ($toolCount -eq 33) "contadas: $toolCount"

Add-Check "tools/list incluye http con inputSchema" (($toolNames -contains "http") -and ($null -ne $httpEntry) -and ($httpEntry.inputSchema -is [PSCustomObject])) $toolNames

# wait_for en el inputSchema de browser (change add-browser-wait-for): la accion
# figura en el enum de 'action' y existen las propiedades target/value/negate.
$waitForInBrowser = $false
if ($null -ne $browserEntry) {
    $props = $browserEntry.inputSchema.properties
    $actions = @()
    if ($null -ne $props.action -and ($props.action.enum -is [Array])) { $actions = @($props.action.enum) }
    $waitForInBrowser = (@($actions) -contains "wait_for") -and
        ($null -ne $props.target) -and ($null -ne $props.value) -and ($null -ne $props.negate)
}
Add-Check "inputSchema de browser incluye wait_for (target/value/negate)" $waitForInBrowser "acciones: $($actions -join ',')"

# inputSchema de git (change add-git-write-operations): add/commit en el enum de
# 'action' y propiedades paths/all/message.
$gitWriteOk = $false
$gitActions = @()
if ($null -ne $gitEntry) {
    $gprops = $gitEntry.inputSchema.properties
    if ($null -ne $gprops.action -and ($gprops.action.enum -is [Array])) { $gitActions = @($gprops.action.enum) }
    $gitWriteOk = (@($gitActions) -contains "add") -and
        (@($gitActions) -contains "commit") -and
        ($null -ne $gprops.paths) -and ($null -ne $gprops.all) -and ($null -ne $gprops.message)
}
Add-Check "inputSchema de git incluye add/commit (paths/all/message)" $gitWriteOk "acciones: $($gitActions -join ',')"

# inputSchema de yaml (change add-yaml-tool): parse/format/query/validate en el
# enum de 'action' y propiedades yaml/file/route.
$yamlWriteOk = $false
$yamlActions = @()
if ($null -ne $yamlEntry) {
    $yprops = $yamlEntry.inputSchema.properties
    if ($null -ne $yprops.action -and ($yprops.action.enum -is [Array])) { $yamlActions = @($yprops.action.enum) }
    $yamlWriteOk = (@($yamlActions) -contains "parse") -and
        (@($yamlActions) -contains "format") -and
        (@($yamlActions) -contains "query") -and
        (@($yamlActions) -contains "validate") -and
        ($null -ne $yprops.yaml) -and ($null -ne $yprops.file) -and ($null -ne $yprops.route)
}
Add-Check "inputSchema de yaml incluye parse/format/query/validate (yaml/file/route)" $yamlWriteOk "acciones: $($yamlActions -join ',')"

Add-Check "tools/call echo devuelve 'smoke-ok'" $stdoutText.Contains("smoke-ok") $stdoutText

# Resultados de los tools/call yaml (ids 4/5/6) sobre el fixture sintetico.
# Sin acentos en los patrones: PS 5.1 lee este script (UTF-8 sin BOM) como ANSI
# y un patron acentuado no encajaria con la salida UTF-8 real.
$yamlParseText = ""; $yamlQueryText = ""; $yamlValidateText = ""
foreach ($l in $stdoutLines) {
    try { $j = $l | ConvertFrom-Json } catch { continue }
    if ($null -eq $j.result -or $null -eq $j.result.content) { continue }
    $txt = [string](@($j.result.content) | Select-Object -First 1).text
    if ($j.id -eq 4) { $yamlParseText = $txt }
    elseif ($j.id -eq 5) { $yamlQueryText = $txt }
    elseif ($j.id -eq 6) { $yamlValidateText = $txt }
}
Add-Check "yaml parse devuelve JSON con 'servicio': 'mcp-smoke'" $yamlParseText.Contains('"servicio": "mcp-smoke"') $yamlParseText
Add-Check "yaml query deps.1 devuelve un array con 'yaml'" (([string]$yamlQueryText).Trim().StartsWith("[") -and $yamlQueryText.Contains('"yaml"')) $yamlQueryText
Add-Check "yaml validate informa 'el documento YAML es parseable'" $yamlValidateText.Contains("el documento YAML es parseable") $yamlValidateText

$pingLine = ($stdoutLines | Where-Object { $_ -match '"id"\s*:\s*7' } | Select-Object -First 1)
$pingOk = ($null -ne $pingLine) -and ($pingLine -match '"result"\s*:\s*\{\s*\}')
Add-Check "ping responde {}" $pingOk ([string]$pingLine)

Add-Check "stderr: cierre limpio ('Servidor finalizado')" $stderrText.Contains("Servidor finalizado") $stderrText

$logLineOk = $stderrText -match 'tools/call echo\s.*ok en \d+ ms'
Add-Check "stderr: log por peticion de echo (D1)" $logLineOk $stderrText

# Resumen
$pass = @($script:results | Where-Object { $_.Ok }).Count
$total = $script:results.Count
Write-Host ""
Write-Host ("Resumen: {0}/{1} comprobaciones PASS" -f $pass, $total)
if ($pass -lt $total) { exit 1 }
exit 0
