#!/bin/sh
exec /usr/bin/msmtp -C "${BELENIOS_RUNDIR:-/run/belenios}/msmtprc" -t -i "$@"
