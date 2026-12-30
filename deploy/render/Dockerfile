FROM golang:1.25-alpine AS go-build
WORKDIR /build
COPY services/notifications/go.mod services/notifications/go.sum ./
RUN go mod download
COPY services/notifications/internal ./internal
COPY services/notifications/cmd/server ./cmd/server
RUN CGO_ENABLED=0 go build -trimpath -o /notifications ./cmd/server

FROM maven:3.9-eclipse-temurin-21 AS spring-build
WORKDIR /build
COPY backend/pom.xml ./
COPY backend/src/main ./src/main
RUN mvn -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY --from=go-build /notifications ./notifications
COPY --from=spring-build /build/target/*.jar ./app.jar
COPY deploy/render/start.sh ./start.sh
ENV SPRING_PROFILES_ACTIVE=prod,supabase \
    NOTIFICATIONS_ENABLED=true \
    NOTIFICATIONS_DISPATCHER_ENABLED=true \
    NOTIFICATIONS_HOST=127.0.0.1 \
    NOTIFICATIONS_PORT=8090 \
    NOTIFICATIONS_URL=http://127.0.0.1:8090 \
    APP_BOOTSTRAPADMIN_ENABLED=false \
    GOMEMLIMIT=48MiB
USER 10001
ENTRYPOINT ["/bin/bash", "/app/start.sh"]
