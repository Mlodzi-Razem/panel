FROM node:24-alpine AS builder

ARG GIT_TAG=unknown
ENV NEXT_TELEMETRY_DISABLED=1

RUN apk add --no-cache libc6-compat

WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY . .

RUN npm run build

FROM node:24-alpine

ARG GIT_TAG=unknown
LABEL org.opencontainers.image.vendor="Stowarzyszenie Młodzi Razem"
LABEL org.mlodzirazem.panel.service="panel-web"
LABEL org.mlodzirazem.panel.stage.release="${GIT_TAG}"

RUN apk add --no-cache libc6-compat && \
    addgroup -S -g 10001 mrpanel && \
    adduser -S -u 10001 -G mrpanel -D -H mrpanel

WORKDIR /application

COPY --from=builder --chown=mrpanel:mrpanel /app/.next/standalone ./
COPY --from=builder --chown=mrpanel:mrpanel /app/.next/static ./.next/static
COPY --from=builder --chown=mrpanel:mrpanel /app/public ./public

ENV NODE_ENV=production \
    PORT=3000 \
    HOSTNAME=0.0.0.0 \
    NEXT_TELEMETRY_DISABLED=1

USER 10001:10001

EXPOSE 3000

HEALTHCHECK --interval=10s \
            --timeout=5s \
            --retries=10 \
            --start-period=5s \
    CMD wget -q -O - http://localhost:3000/api/health | grep -q '"ok"' || exit 1

CMD ["node", "server.js"]
