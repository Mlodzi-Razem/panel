<ocsigen>
  <server>
    <port>8001</port>
    <mimefile>/usr/share/belenios-server/mime.types</mimefile>
    <logdir>${BELENIOS_VARDIR}/log</logdir>
    <datadir>${BELENIOS_VARDIR}/lib</datadir>
    <uploaddir>${BELENIOS_VARDIR}/upload</uploaddir>
    <maxuploadfilesize>5120kB</maxuploadfilesize>
    <maxconnected>500</maxconnected>
    <commandpipe>${BELENIOS_RUNDIR}/ocsigenserver_command</commandpipe>
    <charset>utf-8</charset>
    <extension name="staticmod"/>
    <extension name="redirectmod"/>
    <extension name="ocsipersist">
      <database file="${BELENIOS_VARDIR}/lib/ocsidb"/>
    </extension>
    <extension name="eliom"/>
    <host charset="utf-8" hostfilter="*" defaulthostname="${X_HOST}">
      <site path="static" charset="utf-8">
        <static dir="/usr/share/belenios-server/static" cache="0"/>
      </site>
      <eliom name="belenios">
        <public-url prefix="${X_PUBLIC_URL}"/>
        <domain name="${X_MAIL_DOMAIN}"/>
        <maxrequestbodysizeinmemory value="1048576"/>
        <maxmailsatonce value="200"/>
        <tos uri="${X_TOS_URI}"/>
        <server mail="${X_SERVER_MAIL}" return-path="${X_RETURN_PATH}" encode-recipient="${X_ENCODE_RECIPIENT}" name="${X_SERVER_NAME}" senderid="${X_SENDER_ID}"/>
        <auth-export name="google" descr="Google Workspace"><oidc server="https://accounts.google.com" client_id="${X_OIDC_CLIENT_ID}" client_secret="${X_OIDC_CLIENT_SECRET}"/></auth-export>
        <auth name="panel"><password db="panel_passwords"/></auth>
        <source file="/usr/share/belenios-server/belenios.tar.gz"/>
        <default-group group="Ed25519"/>
        <nh-group group="Ed25519"/>
        <share dir="/usr/share/belenios-server"/>
        <storage backend="filesystem">
          <uuid length="14"/>
          <spool dir="${BELENIOS_VARDIR}/spool"/>
          <accounts dir="${BELENIOS_VARDIR}/accounts"/>
          <map from="panel_passwords" to="${BELENIOS_VARDIR}/password_db.csv"/>
        </storage>
        <grace-period/>
      </eliom>
    </host>
  </server>
</ocsigen>
