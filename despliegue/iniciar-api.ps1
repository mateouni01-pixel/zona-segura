$ErrorActionPreference='Stop'
foreach($name in @('SPRING_DATASOURCE_URL','SPRING_DATASOURCE_USERNAME','SPRING_DATASOURCE_PASSWORD','ZONA_JWT_SECRET')){
    $value=[Environment]::GetEnvironmentVariable($name)
    if([string]::IsNullOrWhiteSpace($value)-or $value -match 'REEMPLAZAR|TU-DOMINIO'){throw "Configura $name en el hosting antes de iniciar."}
}
if(-not $env:SERVER_ADDRESS){$env:SERVER_ADDRESS='127.0.0.1'}
$apiPort=if($env:PORT){$env:PORT}elseif($env:SERVER_PORT){$env:SERVER_PORT}else{'8080'}
Push-Location -LiteralPath $PSScriptRoot
try{& java -jar (Join-Path $PSScriptRoot 'zona-segura-api.jar') "--server.port=$apiPort"; exit $LASTEXITCODE}finally{Pop-Location}
