# syntax=docker/dockerfile:1
FROM node:22-alpine AS deps
WORKDIR /app
COPY package*.json ./
# Usa 'npm ci' cuando exista package-lock.json (recomendado: versionarlo tras el primer 'npm install')
RUN if [ -f package-lock.json ]; then npm ci; else npm install; fi

# Desarrollo: servidor Vite con recarga en caliente (código montado por Compose)
FROM deps AS dev
COPY . .
EXPOSE 5173
CMD ["npm", "run", "dev", "--", "--host", "0.0.0.0"]

FROM deps AS build
COPY . .
RUN npm run build

# Producción: estáticos servidos por nginx
FROM nginx:1.27-alpine AS prod
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 80
