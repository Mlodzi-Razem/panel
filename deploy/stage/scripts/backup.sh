#!/bin/sh
set -eu

STAGE_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$STAGE_DIR"

COMPOSE="docker compose -f docker-compose.stage.yaml --env-file .env.stage"
STAMP="$(date +%Y%m%d-%H%M%S)"
FILE="backups/panel-stage-${STAMP}.sql.gz"

mkdir -p backups

echo "== backup: start $(date -Is) =="

$COMPOSE exec -T postgres \
    sh -c 'exec pg_dump -U "$POSTGRES_USER" "$POSTGRES_DB"' \
    | gzip -9 > "$FILE"

gzip -t "$FILE"

find backups -type f -name 'panel-stage-*.sql.gz' -mtime +7 -delete

echo "== backup: OK $(date -Is) — $(du -h "$FILE" | cut -f1) $FILE =="
