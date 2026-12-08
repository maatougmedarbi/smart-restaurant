# Nginx is the API Gateway (REST reverse proxy + gRPC proxy). Nothing to compile, so a single stage is enough.
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/nginx.conf
EXPOSE 8080
