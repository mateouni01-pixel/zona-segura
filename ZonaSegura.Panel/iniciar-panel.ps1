param([switch]$SinNavegador)

$ErrorActionPreference = 'Stop'
$panelRoot = $PSScriptRoot
$panelUrl = 'https://localhost:58874/'
$loginUrl = 'http://127.0.0.1:58875/Cuenta/Ingresar'

function Mostrar-Panel {
    Write-Host "Panel en esta PC: $panelUrl"
    Write-Host 'Acceso HTTP local: http://localhost:58875/'
    $config = Get-Content -LiteralPath (Join-Path $panelRoot 'appsettings.json') -Raw | ConvertFrom-Json
    foreach ($allowedHost in ($config.AllowedHosts -split ';')) {
        if ($allowedHost -and $allowedHost -notin @('localhost','127.0.0.1')) {
            Write-Host "Panel por Wi-Fi: http://${allowedHost}:58875/"
        }
    }
    try {
        $health = Invoke-RestMethod 'http://127.0.0.1:8080/api/conexion' -TimeoutSec 5
        if ($health.estado -ne 'conectado' -or $health.base -ne 'ZonaSegura') {
            throw 'La API no confirmo la base ZonaSegura.'
        }
        Write-Host 'Spring esta conectado a ZonaSegura en el puerto 8080.'
    } catch {
        Write-Warning 'No se pudo confirmar Spring en el puerto 8080. Inicia backend-spring/iniciar-wifi.cmd para poder ingresar.'
    }
    if (-not $SinNavegador) { Start-Process $panelUrl }
}

$listeners = @(Get-NetTCPConnection -LocalPort 58874,58875 -State Listen -ErrorAction SilentlyContinue)
if ($listeners.Count -gt 0) {
    $owners = @($listeners | Select-Object -ExpandProperty OwningProcess -Unique)
    if ($owners.Count -ne 1) { throw 'Los puertos del panel pertenecen a procesos distintos. Revisa las ventanas abiertas.' }
    $running = Get-CimInstance Win32_Process -Filter "ProcessId=$($owners[0])"
    $knownRoots = @($panelRoot)
    foreach ($candidate in @('../zona-segura/ZonaSegura.Panel','../../ZonaSegura.Panel')) {
        $candidateRoot = [IO.Path]::GetFullPath((Join-Path $panelRoot $candidate))
        if (Test-Path -LiteralPath (Join-Path $candidateRoot 'ZonaSegura.Panel.csproj')) { $knownRoots += $candidateRoot }
    }
    $owned = $false
    foreach ($knownRoot in $knownRoots) {
        if ($running -and $running.Name -in @('dotnet.exe','ZonaSegura.Panel.exe') -and
            -not [string]::IsNullOrWhiteSpace($running.CommandLine) -and
            $running.CommandLine.IndexOf((Join-Path $knownRoot 'bin'),[StringComparison]::OrdinalIgnoreCase) -ge 0) {
            $owned = $true
        }
    }
    if (-not $owned) { throw 'Un puerto del panel pertenece a otro programa. No se detuvo ningun proceso.' }
    $response = Invoke-WebRequest $loginUrl -UseBasicParsing -TimeoutSec 5
    if ($response.StatusCode -ne 200) { throw 'El panel esta iniciado, pero su pagina de ingreso no responde correctamente.' }
    Write-Host 'El panel ya esta encendido. Se utiliza la instancia existente.'
    Mostrar-Panel
    exit 0
}

Push-Location -LiteralPath $panelRoot
try {
    & dotnet build 'ZonaSegura.Panel.csproj' --nologo
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar el panel. Revisa el error anterior.' }
    $env:ASPNETCORE_ENVIRONMENT = 'Development'
    $env:DOTNET_ENVIRONMENT = 'Development'
    $env:Api__BaseUrl = 'http://127.0.0.1:8080/'
    $logRoot = Join-Path $panelRoot 'bin/arranque'
    New-Item -ItemType Directory -Path $logRoot -Force | Out-Null
    $panelDll = Join-Path $panelRoot 'bin/Debug/net10.0/ZonaSegura.Panel.dll'
    $panelProcess = Start-Process -FilePath 'dotnet' -ArgumentList @(('"'+$panelDll+'"'),'--urls','"https://localhost:58874;http://0.0.0.0:58875"') `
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
            Mostrar-Panel
            exit 0
        }
        Start-Sleep -Seconds 1
    }
    throw "El panel no respondio a tiempo. Revisa los registros en $logRoot."
} finally { Pop-Location }
