# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------
# WITH WON 고객(피해자) 웹 — 채널계 (React 19 · Vite · pnpm)
#   빌드: GitLab CI 가 frontend/customer/ 폴더를 컨텍스트로 빌드
#   실행: 정적 파일을 nginx 가 8080 포트로 서빙 (일반 사용자 nginx 이미지)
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
FROM nginxinc/nginx-unprivileged:1.30-alpine

COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /src/dist /usr/share/nginx/html

EXPOSE 8080