# One image for the whole web app: Spring Boot serves the API and the built dashboard.
FROM node:22-alpine AS frontend
WORKDIR /app
COPY Frontend/cloud-monitoring-frontend/package*.json ./
RUN npm ci
COPY Frontend/cloud-monitoring-frontend/ ./
# Empty = the dashboard calls the API on the same address it was loaded from.
ENV VITE_API_BASE_URL=""
RUN npm run build

FROM maven:3.9-eclipse-temurin-17 AS backend
WORKDIR /app
COPY Backend/pom.xml ./
RUN mvn -B -q dependency:go-offline
COPY Backend/src ./src
COPY --from=frontend /app/dist ./src/main/resources/static
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=backend /app/target/*.jar app.jar
# Some tables store times without a zone, so match the team's local time.
ENV TZ=Asia/Kolkata
USER nobody
EXPOSE 8080
CMD ["java", "-XX:+UseSerialGC", "-Xmx512m", "-jar", "app.jar"]
