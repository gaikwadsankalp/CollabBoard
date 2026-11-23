FROM node:24-bookworm-slim AS build
WORKDIR /app
COPY package*.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:stable-alpine
ENV BACKEND_URL=http://backend:8080 \
    NGINX_ENVSUBST_OUTPUT_DIR=/tmp/nginx-conf \
    NGINX_ENVSUBST_FILTER=^BACKEND_URL$
RUN mkdir -p /tmp/nginx-conf && chown -R nginx:nginx /tmp/nginx-conf /var/cache/nginx
COPY nginx/nginx.conf /etc/nginx/nginx.conf
COPY nginx/default.conf.template /etc/nginx/templates/default.conf.template
COPY --from=build /app/dist /usr/share/nginx/html
USER nginx:nginx
EXPOSE 8080
HEALTHCHECK --interval=5s --timeout=4s --start-period=10s --retries=12 CMD wget -q --spider http://127.0.0.1:8080/index.html || exit 1
