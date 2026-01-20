# syntax=docker/dockerfile:1.7

############################
# 1) Build (Gradle)
############################
FROM gradle:8.7-jdk21 AS builder
WORKDIR /app

COPY gradlew .
COPY gradle/ gradle/
COPY settings.gradle* build.gradle* gradle.properties* ./
RUN chmod +x gradlew && sed -i 's/\r$//' gradlew

RUN --mount=type=cache,target=/home/gradle/.gradle \
    ./gradlew --no-daemon dependencies || true

COPY src/ src/
RUN --mount=type=cache,target=/home/gradle/.gradle \
    ./gradlew --no-daemon clean jar -x test --stacktrace --info

############################
# 2) jlink (minimal runtime)
############################
FROM eclipse-temurin:21-jdk AS jre-builder
WORKDIR /work

COPY --from=builder /app/build/libs/*.jar /work/app.jar

RUN jdeps \
      --ignore-missing-deps \
      --multi-release 21 \
      --print-module-deps \
      /work/app.jar > /work/modules.txt \
 && MODULES=$(cat /work/modules.txt | tr -d '[:space:]') \
 && jlink \
      --add-modules "${MODULES},jdk.crypto.ec,jdk.httpserver" \
      --strip-debug \
      --no-man-pages \
      --no-header-files \
      --compress=2 \
      --output /opt/jre

# (진단용) 커스텀 JRE 사이즈를 로그로 확인하고 싶으면 아래 줄을 잠깐 켜세요.
# RUN du -sh /opt/jre && cat /work/modules.txt

############################
# 3) Runtime (small)
############################
FROM gcr.io/distroless/base-debian12
WORKDIR /app

COPY --from=jre-builder /opt/jre /opt/jre
COPY --from=jre-builder /work/app.jar /app/app.jar

# distroless에는 쉘이 없으므로 절대경로로 실행
USER 10001
EXPOSE 8080
ENTRYPOINT ["/opt/jre/bin/java","-XX:MaxRAMPercentage=75","-Dfile.encoding=UTF-8","-jar","/app/app.jar"]
