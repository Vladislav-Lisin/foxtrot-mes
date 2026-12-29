#!/usr/bin/env bash
set -euo pipefail
umask 077
cd "${FOXTROT_DIR:-/srv/foxtrot/current}"
: "${RESTIC_REPOSITORY:?Configure offsite storage}"
: "${RESTIC_PASSWORD_FILE:?Set the restic password file}"
: "${UPLOADS_HOST_DIR:=/srv/foxtrot/uploads}"
[[ -d "$UPLOADS_HOST_DIR" && -f back/.env ]]
exec 9>/run/foxtrot-backup.lock
flock -n 9
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
docker exec foxtrot-postgres sh -ec 'exec pg_dump -Fc -U "$POSTGRES_USER" "$POSTGRES_DB"' > "$work/foxtrot.dump"
test -s "$work/foxtrot.dump"
docker exec -i foxtrot-postgres pg_restore --list < "$work/foxtrot.dump" > /dev/null
cp back/.env "$work/server.env"
git rev-parse HEAD > "$work/revision"
restic backup --tag foxtrot "$work" "$UPLOADS_HOST_DIR"
restic forget --tag foxtrot --group-by host,tags --keep-daily 7 --keep-weekly 4 --keep-monthly 6 --prune
