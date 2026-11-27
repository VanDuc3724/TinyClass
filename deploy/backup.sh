#!/bin/sh
set -eu
umask 077

if [ "$#" -ne 1 ]; then
    echo "Usage: sh deploy/backup.sh DIRECTORY" >&2
    exit 2
fi

mkdir -p -- "$1"
destination=$(cd "$1" && pwd)
cd "$(dirname "$0")/.."

compose() {
    docker compose --env-file "${TINYCLASS_PRODUCTION_ENV:-deploy/.env.production}" \
        -f compose.production.yaml "$@"
}

dump=$(mktemp "$destination/.tinyclass.XXXXXX")
trap 'rm -f -- "$dump"' EXIT
trap 'exit 1' HUP INT TERM
compose exec -T postgres pg_dump -U tinyclass -d tinyclass --format=custom --no-owner --no-acl \
    --exclude-table-data=spring_session --exclude-table-data=spring_session_attributes \
    --exclude-table-data=auth_tokens --exclude-table-data=account_mail_outbox > "$dump"
compose exec -T postgres pg_restore --list < "$dump" > /dev/null

stamp=$(date -u +%Y%m%dT%H%M%SZ)
archive="$destination/tinyclass-$stamp-${dump##*.}.dump"
mv -- "$dump" "$archive"
printf '%s\n' "$archive"
