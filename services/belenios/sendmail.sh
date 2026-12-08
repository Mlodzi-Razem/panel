#!/bin/sh
rc="${BELENIOS_RUNDIR:-/run/belenios}/msmtprc"
if [ -n "${BELENIOS_MAIL_REDIRECT_TO:-}" ]; then
  exec /usr/bin/msmtp -C "$rc" -i -f "${BELENIOS_RETURN_PATH:-$BELENIOS_SERVER_MAIL}" -- "$BELENIOS_MAIL_REDIRECT_TO"
fi
if [ "${BELENIOS_MAIL_REDIRECT_REQUIRED:-false}" = "true" ]; then
  cat >/dev/null
  echo "belenios-sendmail: redirect required but not configured, message dropped" >&2
  exit 75
fi
exec /usr/bin/msmtp -C "$rc" -t -i "$@"
