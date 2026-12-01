FROM maven:3.9-eclipse-temurin-25 AS builder

ARG GIT_TAG=unknown
ENV MAVEN_OPTS="-Xmx1024m"

RUN mkdir -p /mrpanel

COPY pom.xml /mrpanel/
COPY docs/pom.xml /mrpanel/docs/
COPY libraries/pom.xml /mrpanel/libraries/
COPY services/pom.xml /mrpanel/services/
COPY services/panel-api/pom.xml /mrpanel/services/panel-api/
COPY services/panel-web/pom.xml /mrpanel/services/panel-web/
COPY cloud/pom.xml /mrpanel/cloud/
COPY cloud/chart/pom.xml /mrpanel/cloud/chart/
COPY cloud/chart-schema/pom.xml /mrpanel/cloud/chart-schema/

WORKDIR /mrpanel
RUN mvn --batch-mode \
        -pl services/panel-api \
        -am \
        dependency:go-offline \
        -DskipTests

COPY . /mrpanel/

RUN mvn --batch-mode \
        -pl services/panel-api \
        -am \
        package \
        -DskipTests

RUN mkdir -p /mrpanel-out/extracted && \
    cd /mrpanel/services/panel-api && \
    mv target/panel-api-*.jar /mrpanel-out/application.jar && \
    cd /mrpanel-out && \
    java -Djarmode=tools \
         -jar application.jar \
          extract --layers \
          --launcher \
          --destination extracted

# 2. Runtime: JRE 25, non-root user, curl + jq for the healthcheck script.
FROM eclipse-temurin:25-jre-jammy

ARG GIT_TAG=unknown
LABEL org.opencontainers.image.vendor="Stowarzyszenie Młodzi Razem"
LABEL org.mlodzirazem.panel.service="panel-api"
LABEL org.mlodzirazem.panel.stage.release="${GIT_TAG}"

RUN apt-get update && \
    apt-get install -y --no-install-recommends \
        ca-certificates curl jq && \
    rm -rf /var/lib/apt/lists/* && \
    groupadd --system --gid 10001 mrpanel && \
    useradd --system --uid 10001 --gid mrpanel --no-create-home \
        --shell /usr/sbin/nologin mrpanel && \
    install -d -o 10001 -g 10001 -m 700 /var/lib/panel/declarations

WORKDIR /application

COPY --from=builder --chown=mrpanel:mrpanel /mrpanel-out/extracted/dependencies ./
COPY --from=builder --chown=mrpanel:mrpanel /mrpanel-out/extracted/snapshot-dependencies ./
COPY --from=builder --chown=mrpanel:mrpanel /mrpanel-out/extracted/spring-boot-loader ./
COPY --from=builder --chown=mrpanel:mrpanel /mrpanel-out/extracted/application ./

USER 10001:10001
COPY --chown=mrpanel:mrpanel services/panel-api/docker/launch.sh ./
COPY --chown=mrpanel:mrpanel services/panel-api/docker/healthcheck.sh ./

ENV JAVA_OPTS=""

EXPOSE 8080
EXPOSE 9080

ENTRYPOINT ["/bin/sh", "/application/launch.sh"]
HEALTHCHECK --interval=10s \
            --timeout=5s \
            --retries=10 \
            --start-period=5s \
    CMD ["sh", "/application/healthcheck.sh"]
