FROM ghcr.io/jqlang/jq:latest AS jq-stage

FROM eclipse-temurin:25-jdk AS build
COPY --from=jq-stage /jq /usr/bin/jq
# Test that jq works after copying
RUN jq --version

# Build from the repository root (docker build -f web/Dockerfile .): the app compiles SystaPi's
# S-Touch core straight from SystaRESTServer/src
ENV HOME=/app
WORKDIR $HOME/web
COPY SystaRESTServer/src $HOME/SystaRESTServer/src
COPY web $HOME/web

# If you have a Vaadin Pro key, pass it as a secret with id "proKey":
#
#   $ docker build --secret id=proKey,src=$HOME/.vaadin/proKey .
#
# If you have a Vaadin Offline key, pass it as a secret with id "offlineKey":
#
#   $ docker build --secret id=offlineKey,src=$HOME/.vaadin/offlineKey .

RUN --mount=type=cache,target=/app/.gradle \
    --mount=type=secret,id=proKey \
    --mount=type=secret,id=offlineKey \
    sh -c 'PRO_KEY=$(jq -r ".proKey // empty" /run/secrets/proKey 2>/dev/null || echo "") && \
    OFFLINE_KEY=$(cat /run/secrets/offlineKey 2>/dev/null || echo "") && \
    ./gradlew --no-daemon clean bootJar -Dvaadin.proKey=${PRO_KEY} -Dvaadin.offlineKey=${OFFLINE_KEY}'

# Split the JAR into layers, so that the dependencies get their own image layer
RUN cp build/libs/*.jar application.jar && \
    java -Djarmode=tools -jar application.jar extract --layers --destination extracted

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
USER app
WORKDIR /application
COPY --from=build /app/web/extracted/dependencies/ ./
COPY --from=build /app/web/extracted/spring-boot-loader/ ./
COPY --from=build /app/web/extracted/snapshot-dependencies/ ./
COPY --from=build /app/web/extracted/application/ ./
EXPOSE 8080
# Let the heap use 75% of the container's memory limit, instead of the default 25%
# Run: docker run --network host -e STOUCH_TARGET_IP=192.168.10.101 -e SERVER_ADDRESS=0.0.0.0 <image>
# (unicast target, since broadcasts don't reach the controller; bind beyond localhost only behind the auth proxy)
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "application.jar", "--spring.profiles.active=prod"]
