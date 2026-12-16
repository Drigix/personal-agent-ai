# syntax=docker/dockerfile:1
# Build context: ../agent-ai-client (set in docker-compose.yml)

# ---- build ----
FROM node:22-alpine AS build
WORKDIR /workspace
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npx ng build --configuration production

# ---- runtime ----
FROM nginx:1.27-alpine
COPY --from=build /workspace/dist/agent-ai-client/browser /usr/share/nginx/html
COPY --from=nginxconf nginx.conf /etc/nginx/conf.d/default.conf
EXPOSE 80
