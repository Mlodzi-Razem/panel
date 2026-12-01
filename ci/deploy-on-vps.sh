#!/bin/sh
set -eu

STAGE_DIR="/opt/panel-stage"
API_IMAGE=""
WEB_IMAGE=""
SKIP_PULL="0"
WAIT="1"

while [ "$#" -gt 0 ]; do
    case "$1" in
        --api-image) API_IMAGE="$2"; shift 2 ;;
        --web-image) WEB_IMAGE="$2"; shift 2 ;;
        --stage-dir) STAGE_DIR="$2"; shift 2 ;;
        --skip-pull) SKIP_PULL="1"; shift ;;
        --no-wait) WAIT="0"; shift ;;
        *) echo "Unknown option: $1" >&2; exit 64 ;;
    esac
done

if [ -z "$API_IMAGE" ] || [ -z "$WEB_IMAGE" ]; then
    echo "deploy-on-vps: --api-image and --web-image are required." >&2
    exit 64
fi

cd "$STAGE_DIR"

if [ ! -f .env.stage ]; then
    echo "deploy-on-vps: brak .env.stage w $STAGE_DIR (RUNBOOK §2)." >&2
    exit 66
fi

STAMP="$(date -u +%Y-%m-%dT%H:%M:%SZ)"

echo "== deploy-on-vps: sanity compose config =="
docker compose -f docker-compose.stage.yaml \
    --env-file .env.stage config -q

cat > release.env <<EOF
# Written by ci/deploy-on-vps.sh at ${STAMP}; do not edit by hand.
PANEL_API_IMAGE=${API_IMAGE}
PANEL_WEB_IMAGE=${WEB_IMAGE}
EOF

export PANEL_API_IMAGE="$API_IMAGE"
export PANEL_WEB_IMAGE="$WEB_IMAGE"

COMPOSE="docker compose -f docker-compose.stage.yaml --env-file .env.stage"

if [ "$SKIP_PULL" != "1" ]; then
    echo "== deploy-on-vps: pull ${API_IMAGE} + ${WEB_IMAGE} =="
    # shellcheck disable=SC2086
    $COMPOSE pull panel-api panel-web
fi

echo "== deploy-on-vps: up -d --wait =="
if [ "$WAIT" = "1" ]; then
    # shellcheck disable=SC2086
    $COMPOSE up -d --wait --wait-timeout 420
else
    # shellcheck disable=SC2086
    $COMPOSE up -d
fi

echo "== deploy-on-vps: healthcheck =="
if ./scripts/healthcheck.sh; then
    echo "== deploy-on-vps: OK — odnotowuję last-stable =="
    cat > last-stable.txt <<EOF
# Written by ci/deploy-on-vps.sh at ${STAMP}.
PANEL_API_IMAGE=${API_IMAGE}
PANEL_WEB_IMAGE=${WEB_IMAGE}
RELEASED=${STAMP}
EOF
    echo "${STAMP} OK api=${API_IMAGE} web=${WEB_IMAGE}" >> releases.txt
    echo "== deploy-on-vps: SUKCES =="
    exit 0
else
    echo ""                                          >&2
    echo "deploy-on-vps: HEALTHCHECK NIE PRZESZEDŁ."   >&2
    echo "Stack wstał z ${API_IMAGE}, ale nie jest zdrowy."          >&2
    echo "Rollback:  ./scripts/rollback.sh   (wraca do last-stable)" >&2
    echo "Logi:      docker compose -f docker-compose.stage.yaml --env-file .env.stage logs --tail 200" >&2
    exit 10
fi
