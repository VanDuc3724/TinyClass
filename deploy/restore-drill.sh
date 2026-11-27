#!/bin/sh
set -eu

if [ "$#" -ne 1 ] || [ ! -s "$1" ]; then
    echo "Usage: sh deploy/restore-drill.sh BACKUP.dump" >&2
    exit 2
fi

dump=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
cd "$(dirname "$0")"
project=${TINYCLASS_RESTORE_PROJECT:-tinyclass-restore-drill}
case "$project" in
    tinyclass-restore-drill | tinyclass-restore-drill-*) ;;
    *) echo "Use a tinyclass-restore-drill project name." >&2; exit 2 ;;
esac

compose() {
    docker compose -p "$project" -f restore-drill.yaml "$@"
}

compose up -d --wait postgres
psql() {
    compose exec -T postgres psql -X -U tinyclass_restore -d tinyclass_restore -v ON_ERROR_STOP=1 "$@"
}

if [ "$(psql -Atc "SELECT current_database() = 'tinyclass_restore' AND current_user = 'tinyclass_restore' AND NOT EXISTS (SELECT FROM pg_class WHERE relnamespace = 'public'::regnamespace)")" != t ]; then
    echo "Restore drill requires an empty tinyclass_restore database." >&2
    exit 1
fi

compose exec -T postgres pg_restore -U tinyclass_restore -d tinyclass_restore \
    --exit-on-error --single-transaction --no-owner --no-acl < "$dump"
psql -c 'SELECT version, description FROM flyway_schema_history WHERE success ORDER BY installed_rank DESC LIMIT 1;'
