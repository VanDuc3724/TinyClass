#!/bin/sh
set -eu
umask 077

if [ "$#" -ne 1 ]; then
    echo 'Usage: sh deploy/export-file-deletions.sh JOURNAL.csv' >&2
    exit 2
fi

destination=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
cd "$(dirname "$0")/.."
temporary=$(mktemp "$destination.XXXXXX")
trap 'rm -f -- "$temporary"' EXIT
trap 'exit 1' HUP INT TERM

docker compose --env-file "${TINYCLASS_PRODUCTION_ENV:-deploy/.env.production}" \
    -f compose.production.yaml exec -T postgres psql -X -v ON_ERROR_STOP=1 -U tinyclass -d tinyclass -c \
    'COPY (SELECT file_id, storage_connection_id, storage_key, provider, deleted_at, remote_deleted_at
           FROM file_deletion_journal ORDER BY deleted_at, file_id) TO STDOUT WITH (FORMAT csv, HEADER true)' \
    > "$temporary"
mv -- "$temporary" "$destination"
