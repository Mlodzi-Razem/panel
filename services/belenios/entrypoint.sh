#!/bin/sh
set -eu
umask 077

: "${BELENIOS_VARDIR:=/var/belenios}"
: "${BELENIOS_RUNDIR:=/run/belenios}"

require() {
    eval "value=\${$1:-}"
    if [ -z "$value" ]; then
        echo "belenios-entrypoint: missing $1" >&2
        exit 64
    fi
}

xml_escape() {
    printf '%s' "$1" | sed -e 's/&/\&amp;/g' -e 's/</\&lt;/g' -e 's/>/\&gt;/g' -e 's/"/\&quot;/g'
}

safe_token() {
    case "$2" in
        '' | *[!A-Za-z0-9._@+-]*)
            echo "belenios-entrypoint: $1 has unsupported characters" >&2
            exit 64
            ;;
    esac
}

require BELENIOS_PUBLIC_URL
require BELENIOS_HOST
require BELENIOS_ADMIN_USERNAME
require BELENIOS_ADMIN_EMAIL
require BELENIOS_ADMIN_PASSWORD
require BELENIOS_OIDC_CLIENT_ID
require BELENIOS_OIDC_CLIENT_SECRET
require BELENIOS_SERVER_MAIL

safe_token BELENIOS_ADMIN_USERNAME "$BELENIOS_ADMIN_USERNAME"
safe_token BELENIOS_ADMIN_EMAIL "$BELENIOS_ADMIN_EMAIL"
safe_token BELENIOS_SERVER_MAIL "$BELENIOS_SERVER_MAIL"
safe_token BELENIOS_HOST "$BELENIOS_HOST"

: "${BELENIOS_RETURN_PATH:=$BELENIOS_SERVER_MAIL}"
: "${BELENIOS_SERVER_NAME:=Belenios}"
: "${BELENIOS_SENDER_ID:=belenios}"
: "${BELENIOS_ENCODE_RECIPIENT:=false}"
: "${BELENIOS_TOS_URI:=$BELENIOS_PUBLIC_URL/}"
: "${BELENIOS_SMTP_HOST:=localhost}"
: "${BELENIOS_SMTP_PORT:=587}"
: "${BELENIOS_SMTP_USER:=}"
: "${BELENIOS_VOTERS_LIMIT:=2000}"

safe_token BELENIOS_RETURN_PATH "$BELENIOS_RETURN_PATH"
safe_token BELENIOS_SENDER_ID "$BELENIOS_SENDER_ID"
safe_token BELENIOS_SMTP_HOST "$BELENIOS_SMTP_HOST"
safe_token BELENIOS_SMTP_PORT "$BELENIOS_SMTP_PORT"
case "$BELENIOS_ENCODE_RECIPIENT" in true | false) ;; *) echo "belenios-entrypoint: BELENIOS_ENCODE_RECIPIENT must be true or false" >&2; exit 64 ;; esac
case "$BELENIOS_VOTERS_LIMIT" in "" | *[!0-9]*) echo "belenios-entrypoint: BELENIOS_VOTERS_LIMIT must be a number" >&2; exit 64 ;; esac

mkdir -p "$BELENIOS_VARDIR/etc" "$BELENIOS_VARDIR/log" "$BELENIOS_VARDIR/lib" "$BELENIOS_VARDIR/upload" "$BELENIOS_VARDIR/accounts" "$BELENIOS_RUNDIR"

for account in "$BELENIOS_VARDIR"/accounts/*.json; do
    [ -f "$account" ] || continue
    if grep -q '"voters_limit":' "$account"; then
        sed -i -E "s/\"voters_limit\":[0-9]+/\"voters_limit\":$BELENIOS_VOTERS_LIMIT/" "$account"
    else
        sed -i "s/^{/{\"voters_limit\":$BELENIOS_VOTERS_LIMIT,/" "$account"
    fi
done

if ! [ -d "$BELENIOS_VARDIR/spool" ]; then
    mkdir "$BELENIOS_VARDIR/spool"
    echo 1 > "$BELENIOS_VARDIR/spool/version"
fi

hashed=$(printf '%s' "$BELENIOS_ADMIN_PASSWORD" | /usr/bin/belenios-tool hash-password)
printf '%s,%s,%s\n' "$BELENIOS_ADMIN_USERNAME" "$hashed" "$BELENIOS_ADMIN_EMAIL" > "$BELENIOS_VARDIR/password_db.csv"

{
    echo "defaults"
    echo "tls on"
    echo "tls_starttls on"
    echo "tls_trust_file /etc/ssl/certs/ca-certificates.crt"
    echo "logfile -"
    echo "account default"
    echo "host $BELENIOS_SMTP_HOST"
    echo "port $BELENIOS_SMTP_PORT"
    echo "domain ${BELENIOS_SERVER_MAIL#*@}"
    if [ -n "$BELENIOS_SMTP_USER" ]; then
        safe_token BELENIOS_SMTP_USER "$BELENIOS_SMTP_USER"
        echo "auth on"
        echo "user $BELENIOS_SMTP_USER"
        echo "passwordeval printenv BELENIOS_SMTP_PASSWORD"
    else
        echo "auth off"
    fi
} > "$BELENIOS_RUNDIR/msmtprc"

X_HOST=$(xml_escape "$BELENIOS_HOST")
X_PUBLIC_URL=$(xml_escape "$BELENIOS_PUBLIC_URL")
X_MAIL_DOMAIN=$(xml_escape "$BELENIOS_HOST")
X_TOS_URI=$(xml_escape "$BELENIOS_TOS_URI")
X_SERVER_MAIL=$(xml_escape "$BELENIOS_SERVER_MAIL")
X_RETURN_PATH=$(xml_escape "$BELENIOS_RETURN_PATH")
X_ENCODE_RECIPIENT=$(xml_escape "$BELENIOS_ENCODE_RECIPIENT")
X_SERVER_NAME=$(xml_escape "$BELENIOS_SERVER_NAME")
X_SENDER_ID=$(xml_escape "$BELENIOS_SENDER_ID")
X_OIDC_CLIENT_ID=$(xml_escape "$BELENIOS_OIDC_CLIENT_ID")
X_OIDC_CLIENT_SECRET=$(xml_escape "$BELENIOS_OIDC_CLIENT_SECRET")
export X_HOST X_PUBLIC_URL X_MAIL_DOMAIN X_TOS_URI X_SERVER_MAIL X_RETURN_PATH X_ENCODE_RECIPIENT X_SERVER_NAME X_SENDER_ID X_OIDC_CLIENT_ID X_OIDC_CLIENT_SECRET BELENIOS_VARDIR BELENIOS_RUNDIR

envsubst '${BELENIOS_VARDIR} ${BELENIOS_RUNDIR} ${X_HOST} ${X_PUBLIC_URL} ${X_MAIL_DOMAIN} ${X_TOS_URI} ${X_SERVER_MAIL} ${X_RETURN_PATH} ${X_ENCODE_RECIPIENT} ${X_SERVER_NAME} ${X_SENDER_ID} ${X_OIDC_CLIENT_ID} ${X_OIDC_CLIENT_SECRET}' \
    < /etc/belenios/ocsigenserver.conf.tpl > "$BELENIOS_VARDIR/etc/ocsigenserver.conf"

unset BELENIOS_ADMIN_PASSWORD BELENIOS_OIDC_CLIENT_SECRET X_OIDC_CLIENT_SECRET

PATH="/usr/bin:$PATH:/usr/sbin"
exec belenios-server -c "$BELENIOS_VARDIR/etc/ocsigenserver.conf" "$@"
