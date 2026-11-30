#!/usr/bin/env sh
set -eu
: "${Api__BaseUrl:?Configura Api__BaseUrl en el host}"
: "${AllowedHosts:?Configura AllowedHosts con el dominio de la web}"
case "$Api__BaseUrl" in https://*) ;; *) echo 'Api__BaseUrl debe utilizar HTTPS.' >&2; exit 1;; esac
export ASPNETCORE_ENVIRONMENT=Production DOTNET_ENVIRONMENT=Production
export ASPNETCORE_URLS="${ASPNETCORE_URLS:-http://127.0.0.1:5000}"
cd "$(dirname "$0")"
exec dotnet ZonaSegura.Panel.dll
