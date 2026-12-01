param(
    [ValidateSet('Spring','AspNet')][string]$Backend,
    [switch]$Actualizar,
    [switch]$SinNavegador
)

$ErrorActionPreference = 'Stop'
$panelRoot = $PSScriptRoot
$panelUrl = 'https://localhost:58874/'
$loginUrl = 'http://127.0.0.1:58875/Cuenta/Ingresar'
$knownRoots = @($panelRoot)
foreach ($candidate in @('../zona-segura/ZonaSegura.Panel','../../ZonaSegura.Panel')) {
    $candidateRoot = [IO.Path]::GetFullPath((Join-Path $panelRoot $candidate))
    if (Test-Path -LiteralPath (Join-Path $candidateRoot 'ZonaSegura.Panel.csproj')) { $knownRoots += $candidateRoot }
}
if ([string]::IsNullOrWhiteSpace($Backend)) {
    foreach ($knownRoot in $knownRoots) {
        $preference = Join-Path $knownRoot 'bin/arranque/backend.txt'
        if (Test-Path -LiteralPath $preference) {
            $saved = (Get-Content -LiteralPath $preference -Raw).Trim()
            if ($saved -in @('Spring','AspNet')) { $Backend = $saved; break }
        }
    }
    if ([string]::IsNullOrWhiteSpace($Backend)) { $Backend = 'Spring' }
}
$apiBaseUrl = if ($Backend -eq 'AspNet') { 'http://127.0.0.1:5080/' } else { 'http://127.0.0.1:8080/' }
$expectedDatabase = if ($Backend -eq 'AspNet') { 'ZonaSeguraEntregaApi' } else { 'ZonaSegura' }
$backendName = if ($Backend -eq 'AspNet') { 'ASP.NET Core' } else { 'Spring' }
try {
    $health = Invoke-RestMethod ($apiBaseUrl + 'api/conexion') -TimeoutSec 5
    if ($health.estado -ne 'conectado' -or $health.base -ne $expectedDatabase) {
        throw "La API no confirmo la base $expectedDatabase."
    }
} catch {
    throw "Inicia la API $backendName en $apiBaseUrl con la base $expectedDatabase antes de abrir el panel. $($_.Exception.Message)"
}

function Guardar-Backend {
    foreach ($knownRoot in $knownRoots) {
        $stateRoot = Join-Path $knownRoot 'bin/arranque'
        New-Item -ItemType Directory -Path $stateRoot -Force | Out-Null
        Set-Content -LiteralPath (Join-Path $stateRoot 'backend.txt') -Value $Backend -Encoding UTF8
    }
}

function Mostrar-Panel {
    Write-Host "Panel en esta PC: $panelUrl"
    Write-Host 'Acceso HTTP local: http://localhost:58875/'
    $config = Get-Content -LiteralPath (Join-Path $panelRoot 'appsettings.json') -Raw | ConvertFrom-Json
    foreach ($allowedHost in ($config.AllowedHosts -split ';')) {
        if ($allowedHost -and $allowedHost -notin @('localhost','127.0.0.1')) {
            Write-Host "Panel por Wi-Fi: http://${allowedHost}:58875/"
        }
    }
    Write-Host "API seleccionada: $backendName ($apiBaseUrl), base $expectedDatabase."
    if (-not $SinNavegador) { Start-Process $panelUrl }
}

$listeners = @(Get-NetTCPConnection -LocalPort 58874,58875 -State Listen -ErrorAction SilentlyContinue)
if ($listeners.Count -gt 0) {
    $owners = @($listeners | Select-Object -ExpandProperty OwningProcess -Unique)
    if ($owners.Count -ne 1) { throw 'Los puertos del panel pertenecen a procesos distintos. Revisa las ventanas abiertas.' }
    $running = Get-CimInstance Win32_Process -Filter "ProcessId=$($owners[0])"
    $owned = $false
    foreach ($knownRoot in $knownRoots) {
        if ($running -and $running.Name -in @('dotnet.exe','ZonaSegura.Panel.exe') -and
            -not [string]::IsNullOrWhiteSpace($running.CommandLine) -and
            $running.CommandLine.IndexOf((Join-Path $knownRoot 'bin'),[StringComparison]::OrdinalIgnoreCase) -ge 0) {
            $owned = $true
        }
    }
    if (-not $owned) { throw 'Un puerto del panel pertenece a otro programa. No se detuvo ningun proceso.' }
    if (-not $Actualizar) {
        if ($running.CommandLine.IndexOf($apiBaseUrl,[StringComparison]::OrdinalIgnoreCase) -lt 0) {
            throw "El panel existente no confirma la API seleccionada. Usa -Backend $Backend -Actualizar para cambiarla."
        }
        $response = Invoke-WebRequest $loginUrl -UseBasicParsing -TimeoutSec 5
        if ($response.StatusCode -ne 200) { throw 'El panel esta iniciado, pero su pagina de ingreso no responde correctamente.' }
        Guardar-Backend
        Write-Host 'El panel ya esta encendido con la API seleccionada. Se utiliza la instancia existente.'
        Mostrar-Panel
        exit 0
    }
}

Push-Location -LiteralPath $panelRoot
try {
    & dotnet build 'ZonaSegura.Panel.csproj' --nologo
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar el panel. Revisa el error anterior.' }
    if ($listeners.Count -gt 0) {
        $current = Get-CimInstance Win32_Process -Filter "ProcessId=$($owners[0])"
        if ($current -and $current.CommandLine -ne $running.CommandLine) { throw 'El proceso cambio durante la compilacion. No se detuvo ningun programa.' }
        if ($current) {
            Stop-Process -Id $owners[0] -ErrorAction Stop
            Wait-Process -Id $owners[0] -Timeout 15 -ErrorAction SilentlyContinue
        }
    }
    $env:ASPNETCORE_ENVIRONMENT = 'Development'
    $env:DOTNET_ENVIRONMENT = 'Development'
    $env:Api__BaseUrl = $apiBaseUrl
    $logRoot = Join-Path $panelRoot 'bin/arranque'
    New-Item -ItemType Directory -Path $logRoot -Force | Out-Null
    $panelDll = Join-Path $panelRoot 'bin/Debug/net10.0/ZonaSegura.Panel.dll'
    $panelProcess = Start-Process -FilePath 'dotnet' -ArgumentList @(('"'+$panelDll+'"'),'--urls','"https://localhost:58874;http://0.0.0.0:58875"','--Api:BaseUrl',('"'+$apiBaseUrl+'"')) `
        -WorkingDirectory $panelRoot -WindowStyle Hidden -PassThru `
        -RedirectStandardOutput (Join-Path $logRoot 'panel-stdout.log') -RedirectStandardError (Join-Path $logRoot 'panel-stderr.log')
    Write-Host 'Iniciando el panel en segundo plano...'
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        if ($panelProcess.HasExited) { throw "El panel se cerro. Revisa los registros en $logRoot." }
        $ready = $false
        try {
            $response = Invoke-WebRequest $loginUrl -UseBasicParsing -TimeoutSec 2
            $ready = $response.StatusCode -eq 200
        } catch { }
        if ($ready) {
            Guardar-Backend
            Mostrar-Panel
            exit 0
        }
        Start-Sleep -Seconds 1
    }
    throw "El panel no respondio a tiempo. Revisa los registros en $logRoot."
} finally { Pop-Location }
