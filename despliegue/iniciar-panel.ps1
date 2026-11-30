$ErrorActionPreference='Stop'
foreach($name in @('Api__BaseUrl','AllowedHosts')){
    $value=[Environment]::GetEnvironmentVariable($name)
    if([string]::IsNullOrWhiteSpace($value)-or $value -match 'TU-DOMINIO|example.invalid'){throw "Configura $name en el hosting antes de iniciar."}
}
if(([Uri]$env:Api__BaseUrl).Scheme -ne 'https'){throw 'Api__BaseUrl debe utilizar HTTPS.'}
$env:ASPNETCORE_ENVIRONMENT='Production'; $env:DOTNET_ENVIRONMENT='Production'
if(-not $env:ASPNETCORE_URLS){$env:ASPNETCORE_URLS='http://127.0.0.1:5000'}
Push-Location -LiteralPath $PSScriptRoot
try{& dotnet (Join-Path $PSScriptRoot 'ZonaSegura.Panel.dll'); exit $LASTEXITCODE}finally{Pop-Location}
