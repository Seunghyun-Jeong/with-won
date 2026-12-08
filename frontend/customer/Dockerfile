# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------
# WITH WON 고객(피해자) 웹 — 채널계 (React 19 · Vite · pnpm)
#   빌드: GitLab CI 가 frontend/customer/ 폴더를 컨텍스트로 빌드
#   실행: 정적 파일을 nginx 가 8080 포트로 서빙 (일반 사용자)
#   API(/api/v1)는 nginx 를 거치지 않는다 → 클러스터 입구(Istio Gateway)가 백엔드로 바로 보낸다
# ---------------------------------------------------------------------------

# ---- 1단계: 빌드 ----------------------------------------------------------
FROM node:22-alpine AS build
WORKDIR /src

# package.json 의 packageManager(pnpm@10.34.3) 버전 그대로 사용
ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0
RUN corepack enable

COPY package.json pnpm-lock.yaml ./
RUN pnpm install --frozen-lockfile

COPY . .
RUN pnpm build

# ---- 2단계: 실행 ----------------------------------------------------------
# nginx 는 Alpine 공식 패키지로 직접 설치 (2026-12-06)
#   nginxinc/nginx-unprivileged 이미지가 nginx·brotli CRITICAL 패치를 아직 안 내놔서 Trivy 게이트에 막힘
#   → Alpine 저장소의 패치된 nginx 를 쓰고, apk upgrade 로 OS 패키지도 최신으로
#   일반 사용자(101)로 8080 에서 실행 (pid·임시 파일은 /tmp) — 기존 이미지와 동작 동일
FROM alpine:3.24

RUN apk upgrade --no-cache \
 && apk add --no-cache nginx \
 && rm -f /etc/nginx/http.d/default.conf

COPY nginx-main.conf /etc/nginx/nginx.conf
COPY nginx.conf /etc/nginx/http.d/default.conf
COPY --from=build /src/dist /usr/share/nginx/html

USER 101:101
EXPOSE 8080
CMD ["nginx", "-e", "/dev/stderr", "-g", "daemon off;"]