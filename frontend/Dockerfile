# Frontend do Gestor Pessoal: build do Vite servido pelo nginx, que também repassa /api ao backend (docs/architecture.md §9).
FROM node:24-alpine AS build
WORKDIR /src
# A VPS é dividida com outros projetos: o build do Vite usa pouca memória.
ENV NODE_OPTIONS=--max-old-space-size=512
COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY . .
RUN npm run build

# nginx sem root, na porta 8080 (§10.10).
FROM nginxinc/nginx-unprivileged:1.29-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY security-headers.conf /etc/nginx/security-headers.conf
COPY --from=build /src/dist /usr/share/nginx/html
EXPOSE 8080
