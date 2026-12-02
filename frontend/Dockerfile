FROM node:24-alpine AS build
WORKDIR /app
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ .
COPY config/admin-api.properties /config/admin-api.properties
ARG APP_PUBLIC_URL=http://localhost:3000
ENV APP_PUBLIC_URL=$APP_PUBLIC_URL
RUN npm run build

FROM alpine:3.21 AS admin-artifacts
COPY --from=build /app/dist-admin /admin-ui
CMD ["sh", "-c", "cp -a /admin-ui/. /output/"]

FROM nginx:stable-alpine
COPY frontend/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
