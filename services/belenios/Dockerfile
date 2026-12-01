# syntax=docker/dockerfile:1

FROM debian:13 AS build
ARG BELENIOS_TAG=3.4.0
ARG BELENIOS_COMMIT=a7751e09e41ae70e5b60fbdf527c7312d3e7164a
RUN apt-get update -qq \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq --no-install-recommends \
      bubblewrap build-essential libgmp-dev libsodium-dev pkg-config m4 libssl-dev libsqlite3-dev wget ca-certificates \
      zip unzip libncurses-dev zlib1g-dev libgd-securityimage-perl cracklib-runtime git jq npm rsync binaryen libzstd-dev \
 && rm -rf /var/lib/apt/lists/*
RUN useradd --create-home --uid 1000 belenios
USER belenios
WORKDIR /home/belenios
RUN git clone --quiet --depth 1 --branch "${BELENIOS_TAG}" https://gitlab.inria.fr/belenios/belenios.git belenios \
 && test "$(git -C belenios rev-parse HEAD)" = "${BELENIOS_COMMIT}"
WORKDIR /home/belenios/belenios
RUN BELENIOS_OPAM_INIT_ARGS=--disable-sandboxing ./opam-bootstrap.sh
RUN . /home/belenios/.belenios/env.sh && make build-release-server
RUN test -x _run/usr/bin/belenios-server && test -x _run/usr/bin/belenios-tool \
 && test -f _run/usr/share/belenios-server/belenios.tar.gz \
 && sha256sum _run/usr/share/belenios-server/belenios.tar.gz

FROM debian:13-slim AS runtime
RUN apt-get update -qq \
 && DEBIAN_FRONTEND=noninteractive apt-get install -y -qq --no-install-recommends \
      netbase ca-certificates zip libgd-securityimage-perl cracklib-runtime \
      libgmp10 libsodium23 libsqlite3-0 libssl3t64 libzstd1 zlib1g libncurses6 \
      msmtp gettext-base curl \
 && rm -rf /var/lib/apt/lists/* \
 && mkdir -p /usr/lib \
 && ln -sf /usr/local/bin/belenios-sendmail /usr/lib/sendmail
COPY --from=build /home/belenios/belenios/_run/usr/ /usr/
COPY --from=build /home/belenios/.belenios/opam/5.5.2/lib /home/belenios/.belenios/opam/5.5.2/lib
COPY --from=build /home/belenios/.belenios/opam/5.5.2/share /home/belenios/.belenios/opam/5.5.2/share
COPY ocsigenserver.conf.tpl /etc/belenios/ocsigenserver.conf.tpl
COPY entrypoint.sh /usr/local/bin/belenios-entrypoint
COPY sendmail.sh /usr/local/bin/belenios-sendmail
RUN chmod 0755 /usr/local/bin/belenios-entrypoint /usr/local/bin/belenios-sendmail \
 && ! ldd /usr/bin/belenios-server | grep -q 'not found' \
 && ! ldd /usr/bin/belenios-tool | grep -q 'not found' \
 && mkdir -p /var/belenios /run/belenios \
 && chown 10002:10002 /var/belenios /run/belenios \
 && chmod 0700 /var/belenios /run/belenios
ENV BELENIOS_VARDIR=/var/belenios \
    BELENIOS_RUNDIR=/run/belenios \
    BELENIOS_SENDMAIL=/usr/local/bin/belenios-sendmail \
    CAML_LD_LIBRARY_PATH=/home/belenios/.belenios/opam/5.5.2/lib/stublibs:/home/belenios/.belenios/opam/5.5.2/lib/ocaml/stublibs:/home/belenios/.belenios/opam/5.5.2/lib/ocaml \
    OCAMLPATH=/home/belenios/.belenios/opam/5.5.2/lib \
    HOME=/tmp
USER 10002:10002
WORKDIR /var/belenios
VOLUME /var/belenios
EXPOSE 8001
ENTRYPOINT ["/usr/local/bin/belenios-entrypoint"]
