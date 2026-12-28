# The recipe for the frontend image (Phase 9). Two stages: build with Node, serve with nginx.

# --- Stage 1: build. Turns React + TypeScript into plain HTML, JS and CSS files. ---
FROM node:24-alpine AS build
WORKDIR /app
# Copied first, so Docker reuses the installed packages until package.json changes
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

# --- Stage 2: run. nginx and the built files: no Node, no source code. ---
FROM nginx:stable-alpine
# A template: at start, nginx fills in these two values, so the same image runs in Docker and Kubernetes
COPY nginx.conf /etc/nginx/templates/default.conf.template
ENV BACKEND_URL=http://backend:8080 \
    NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1 \
    NGINX_ENVSUBST_FILTER="^(BACKEND_URL|NGINX_LOCAL_RESOLVERS)$"
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
