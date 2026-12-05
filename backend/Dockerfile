# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------
# WITH WON 백엔드 (Spring Boot 4 · Java 21 · Gradle Wrapper)
#   빌드: GitLab CI 가 backend/ 폴더를 컨텍스트로 빌드 (docker build backend)
#   실행: 8080 포트, 일반 사용자(10001)로 실행
#   설정값(DB·JWT·AI 키)은 이미지에 넣지 않는다 → 쿠버네티스가 환경변수로 넣는다
# ---------------------------------------------------------------------------

# ---- 1단계: 빌드 ----------------------------------------------------------
FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /src

# 의존성만 먼저 받아 둔다 (소스만 바뀌면 이 단계는 캐시 재사용 → 빌드 빨라짐)
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN chmod +x gradlew && ./gradlew --no-daemon -q dependencies > /dev/null

COPY src src
# 테스트는 CI 의 test-backend 잡에서 MySQL 과 함께 돌린다 → 이미지 빌드에서는 생략
RUN ./gradlew --no-daemon -q bootJar -x test \
 && cp "$(ls build/libs/*.jar | grep -v -- '-plain.jar' | head -n1)" /app.jar

# ---- 2단계: 실행 ----------------------------------------------------------
FROM eclipse-temurin:21-jre-noble
WORKDIR /app

RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home app \
 && mkdir -p /app/storage/evidence \
 && chown -R app:app /app

COPY --from=build --chown=app:app /app.jar /app/app.jar

# 컨테이너 메모리 한도에 맞춰 힙 크기 자동 조절
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError" \
    TZ=Asia/Seoul \
    WITHWON_EVIDENCE_STORAGE_ROOT=/app/storage/evidence

USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]