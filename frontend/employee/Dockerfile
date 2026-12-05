# syntax=docker/dockerfile:1
# ---------------------------------------------------------------------------
# WITH WON 직원 심사 웹 — 업무 시스템 (Next.js 16 · npm)
#   빌드: GitLab CI 가 frontend/employee/ 폴더를 컨텍스트로 빌드
#   실행: next start, 3000 포트, 일반 사용자(node)로 실행
#   API(/api/v1)는 브라우저가 같은 도메인으로 호출 → 클러스터 입구(Istio Gateway)가 백엔드로 보낸다
#   (EMPLOYEE_API_ORIGIN 은 넣지 않는다 = next.config 의 rewrites 를 쓰지 않음)
# ---------------------------------------------------------------------------

# ---- 1단계: 의존성 + 빌드 -------------------------------------------------
FROM node:22-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci

COPY . .
# NEXT_PUBLIC_* 는 빌드할 때 코드에 박힌다 → 여기서 넣어야 실제 API 모드로 빌드됨 (없으면 데모 데이터 모드)
ENV NEXT_PUBLIC_EMPLOYEE_API_ENABLED=true \
    NEXT_TELEMETRY_DISABLED=1
RUN npm run build

# ---- 2단계: 실행 ----------------------------------------------------------
FROM node:22-alpine
WORKDIR /app

ENV NODE_ENV=production \
    NEXT_TELEMETRY_DISABLED=1 \
    PORT=3000 \
    HOSTNAME=0.0.0.0

COPY --from=build --chown=node:node /app/package.json /app/next.config.ts ./
COPY --from=build --chown=node:node /app/node_modules ./node_modules
COPY --from=build --chown=node:node /app/public ./public
COPY --from=build --chown=node:node /app/.next ./.next

USER node
EXPOSE 3000
CMD ["node_modules/.bin/next", "start", "-p", "3000"]