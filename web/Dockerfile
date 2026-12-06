# Сборка сайта и образ Caddy, который отдаёт его (см. backend/docker-compose.prod.yml и backend/deploy/Caddyfile).
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM caddy:2-alpine
COPY --from=build /app/dist /srv/web
