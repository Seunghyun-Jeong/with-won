# 빌드 위치: agent-tools/ (a3sbom 과 secops-agent 를 같이 담는다)
#   docker build -f secops-agent/Dockerfile -t a3-dev-secops-agent:<tag> .
# 마이너(3.12)까지 고정, 패치·OS 보안 업데이트는 CI 의 --pull 로 매번 최신을 받는다
FROM python:3.12-slim-bookworm

ENV PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1 PIP_NO_CACHE_DIR=1 PYTHONPATH=/app
WORKDIR /app

COPY secops-agent/requirements.txt /tmp/requirements.txt
RUN pip install --no-cache-dir -r /tmp/requirements.txt && rm /tmp/requirements.txt

COPY a3sbom/a3sbom /app/a3sbom
COPY secops-agent/secops /app/secops

# 루트 아님 + 읽기 전용 루트 파일시스템에서 동작 (/tmp 만 쓰기, 차트가 emptyDir 로 붙인다)
RUN useradd --uid 10001 --no-create-home --shell /usr/sbin/nologin secops
USER 10001
EXPOSE 9108
ENTRYPOINT ["python", "-m", "secops"]
