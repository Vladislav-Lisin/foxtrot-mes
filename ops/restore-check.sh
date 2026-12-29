#!/usr/bin/env bash
set -euo pipefail
umask 077
: "${RESTIC_REPOSITORY:?Configure backup storage}"
: "${RESTIC_PASSWORD_FILE:?Set the restic password file}"
work=$(mktemp -d)
db="foxtrot_restore_$(openssl rand -hex 8)"
created=false
cleanup() {
  if [[ "$created" == true ]]; then
    docker exec foxtrot-postgres sh -ec 'dropdb -U "$POSTGRES_USER" "$1"' sh "$db"
  fi
  rm -rf -- "$work"
}
trap cleanup EXIT
restic restore "${1:-latest}" --tag foxtrot --target "$work" --verify
dump=$(find "$work" -name foxtrot.dump -type f -print -quit)
test -s "$dump"
test -s "$(dirname "$dump")/server.env"
docker exec foxtrot-postgres sh -ec 'createdb -U "$POSTGRES_USER" "$1"' sh "$db"
created=true
docker exec -i foxtrot-postgres sh -ec 'pg_restore --exit-on-error --no-owner --no-acl -U "$POSTGRES_USER" -d "$1"' sh "$db" < "$dump"
docker exec foxtrot-postgres sh -ec 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$1" -c "select count(*) from users; select count(*) from messages; select count(*) from private_identities;"' sh "$db"
