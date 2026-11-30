#!/usr/bin/env sh
set -eu
: "${SPRING_DATASOURCE_URL:?Configura SPRING_DATASOURCE_URL en el host}"
: "${SPRING_DATASOURCE_USERNAME:?Configura SPRING_DATASOURCE_USERNAME en el host}"
: "${SPRING_DATASOURCE_PASSWORD:?Configura SPRING_DATASOURCE_PASSWORD en el host}"
: "${ZONA_JWT_SECRET:?Configura ZONA_JWT_SECRET en el host}"
export SERVER_ADDRESS="${SERVER_ADDRESS:-127.0.0.1}"
cd "$(dirname "$0")"
exec java -jar zona-segura-api.jar --server.port="${PORT:-${SERVER_PORT:-8080}}"
