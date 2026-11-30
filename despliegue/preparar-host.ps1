param([Parameter(Mandatory=$true)][string]$Destino,[switch]$Offline)
$ErrorActionPreference='Stop'
$projectRoot=Split-Path -Parent $PSScriptRoot
$destinationRoot=[IO.Path]::GetFullPath($Destino)
$zipPath=$destinationRoot+'.zip'
if((Test-Path -LiteralPath $destinationRoot)-or(Test-Path -LiteralPath $zipPath)){throw 'Elige un destino nuevo para conservar las entregas existentes.'}
$buildRoot=Join-Path ([IO.Path]::GetTempPath()) ('ZonaSeguraHost-'+[Guid]::NewGuid().ToString('N'))
$bundle=Join-Path $buildRoot 'paquete'
$panelOut=Join-Path $bundle '01-panel-web'
$apiOut=Join-Path $bundle '02-api-spring'
$sqlOut=Join-Path $bundle '03-base-datos'
foreach($folder in @($panelOut,$apiOut,$sqlOut)){New-Item -ItemType Directory -Path $folder -Force | Out-Null}
$utf8=[Text.UTF8Encoding]::new($false)
Push-Location -LiteralPath $projectRoot
try{
    & dotnet publish 'ZonaSegura.Panel/ZonaSegura.Panel.csproj' -c Release --self-contained false -p:UseAppHost=false --artifacts-path (Join-Path $buildRoot 'dotnet') -o $panelOut -v minimal
    if($LASTEXITCODE -ne 0){throw 'Fallo la publicacion Release del panel.'}
    if(-not $env:JAVA_HOME -and ${env:ProgramFiles}){
        $studioJava=Join-Path ${env:ProgramFiles} 'Android/Android Studio/jbr'
        if(Test-Path -LiteralPath (Join-Path $studioJava 'bin/java.exe')){$env:JAVA_HOME=$studioJava}
    }
    Push-Location -LiteralPath (Join-Path $projectRoot 'backend-spring')
    try{
        $gradleArgs=@('bootJar')
        if($Offline){$gradleArgs+='--offline'}
        if($env:OS -eq 'Windows_NT'){& './gradlew.bat' @gradleArgs}else{& './gradlew' @gradleArgs}
        if($LASTEXITCODE -ne 0){throw 'Fallo la generacion del JAR de Spring.'}
        $jars=@(Get-ChildItem -LiteralPath 'build/libs' -Filter '*.jar' | Where-Object Name -NotLike '*-plain.jar')
        if($jars.Count -ne 1){throw 'Se esperaba un unico JAR ejecutable de Spring.'}
        Copy-Item -LiteralPath $jars[0].FullName -Destination (Join-Path $apiOut 'zona-segura-api.jar')
    }finally{Pop-Location}
    $panelConfig=Join-Path $panelOut 'appsettings.json'
    [IO.File]::WriteAllText($panelConfig,'{"Api":{"BaseUrl":"https://api.example.invalid/"},"AllowedHosts":"web.example.invalid","Logging":{"LogLevel":{"Default":"Information","Microsoft.AspNetCore":"Warning","System.Net.Http.HttpClient":"Warning"}}}',$utf8)
    $developmentConfig=Join-Path $panelOut 'appsettings.Development.json'
    if(Test-Path -LiteralPath $developmentConfig){Remove-Item -LiteralPath $developmentConfig}
    $springConfig=@'
spring.application.name=zona-segura-api
spring.datasource.url=${SPRING_DATASOURCE_URL}
spring.datasource.username=${SPRING_DATASOURCE_USERNAME}
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD}
spring.datasource.driver-class-name=com.microsoft.sqlserver.jdbc.SQLServerDriver
zona.jwt.secret=${ZONA_JWT_SECRET}
server.address=${SERVER_ADDRESS:127.0.0.1}
server.port=${SERVER_PORT:8080}
'@
    [IO.File]::WriteAllText((Join-Path $apiOut 'application.properties'),$springConfig,$utf8)
    foreach($extension in @('ps1','sh')){
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot "iniciar-panel.$extension") -Destination $panelOut
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot "iniciar-api.$extension") -Destination $apiOut
    }
    foreach($shellScript in @((Join-Path $panelOut 'iniciar-panel.sh'),(Join-Path $apiOut 'iniciar-api.sh'))){
        [IO.File]::WriteAllText($shellScript,[IO.File]::ReadAllText($shellScript).Replace("`r`n","`n"),$utf8)
    }
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'README.md') -Destination (Join-Path $bundle 'LEER-ANTES-DE-SUBIR.md')
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'configuracion') -Destination $bundle -Recurse
    Copy-Item -LiteralPath (Join-Path $projectRoot 'docs/PARIDAD-WEB-ANDROID-APIS-2026-11-30.md') -Destination $bundle
    Copy-Item -LiteralPath (Join-Path $projectRoot 'backend-spring/sql') -Destination (Join-Path $sqlOut 'migraciones') -Recurse
    $schema=[IO.File]::ReadAllText((Join-Path $projectRoot 'backend-spring/sql/zona_segura.sql'))
    $schema=[regex]::Replace($schema,'(?m)^CREATE DATABASE ZonaSegura;\r?$','-- La base vacia debe crearla el proveedor antes de ejecutar este archivo.')
    $schema=[regex]::Replace($schema,'(?m)^USE ZonaSegura;\r?$','-- Ejecutar sobre la base vacia seleccionada en la conexion SQL del hosting.')
    [IO.File]::WriteAllText((Join-Path $sqlOut '01-esquema-base-nueva.sql'),$schema,$utf8)
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'README-SQL.md') -Destination (Join-Path $sqlOut 'README.md')
    $info=[ordered]@{sourceCommit=(& git rev-parse HEAD);createdUtc=[DateTime]::UtcNow.ToString('o');components=@('Panel ASP.NET Core 10','API Spring Java 21','Scripts SQL Server');includesAlternativeDotNetApi=$false;includesDatabaseData=$false}
    [IO.File]::WriteAllText((Join-Path $bundle 'BUILD-INFO.json'),($info|ConvertTo-Json -Depth 4),$utf8)
    $forbidden=@(Get-ChildItem -LiteralPath $bundle -Recurse -File | Where-Object {$_.Extension -in @('.pfx','.p12','.key','.bak','.keystore','.jks') -or $_.Name -eq 'appsettings.Development.json'})
    if($forbidden.Count -gt 0){throw 'El paquete contiene un archivo privado o de desarrollo inesperado.'}
    $hashes=Get-ChildItem -LiteralPath $bundle -Recurse -File | Sort-Object FullName | ForEach-Object {
        $relative=$_.FullName.Substring($bundle.Length+1).Replace([IO.Path]::DirectorySeparatorChar,[char]'/')
        ((Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant())+'  '+$relative
    }
    [IO.File]::WriteAllLines((Join-Path $bundle 'SHA256SUMS.txt'),[string[]]$hashes,$utf8)
    New-Item -ItemType Directory -Path (Split-Path -Parent $destinationRoot) -Force | Out-Null
    Copy-Item -LiteralPath $bundle -Destination $destinationRoot -Recurse
    Compress-Archive -Path (Join-Path $destinationRoot '*') -DestinationPath $zipPath -CompressionLevel Optimal
    Write-Output "Carpeta del host: $destinationRoot"
    Write-Output "ZIP del host: $zipPath"
}finally{Pop-Location}
