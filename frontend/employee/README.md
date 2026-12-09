# 직원 심사 웹 (Next.js)

은행 담당 직원이 사건을 배정받아 증빙, AI 분석 결과, 거래를 검토하고 환급과 자율배상을 결정하는 화면입니다. 전체 소개는 저장소 루트 [README](../../README.md)에 있습니다.

## 실행

Node.js 22 기준입니다.

```bash
npm ci
npm run dev
```

접속: http://localhost:3000

## 직원 API 연동

`.env.local`에 아래 값을 넣고 개발 서버를 다시 띄웁니다. 아래 주소는 로컬 백엔드 예시입니다.

```dotenv
NEXT_PUBLIC_EMPLOYEE_API_ENABLED=true
EMPLOYEE_API_ORIGIN=http://localhost:8080
# 법령·판례 검색에 쓰는 국가법령정보 Open API 인증값(OC). 없으면 검색만 503으로 막힘
LAW_OPEN_API_OC=
```

- `/api/v1/*` 요청은 `next.config.ts`의 rewrites가 `EMPLOYEE_API_ORIGIN`으로 넘깁니다.
- `NEXT_PUBLIC_EMPLOYEE_API_ENABLED`가 `true`가 아니면 백엔드 없이 시연용 데모 데이터(사건 125)로 뜹니다.

직원 계정으로 로그인하면 사건 목록과 요약 건수가 직원 API에서 조회됩니다.

## 운영 법령·판례 검색

검색은 직원 웹의 `/support/legal-reference`에서 처리합니다. 직원 세션은 클러스터 내부 게이트웨이를 통해 확인합니다.
`infra/scripts/backend-keys.sh`에서 `LAW_OPEN_API_OC`를 입력하고 플랫폼 설정을 반영한 후,
배포용 manifest-repo의 직원 Deployment에 `employee.yaml`의 환경변수 설정을 적용합니다.

## 그 밖의 명령

```bash
npm run build
npm run lint
```
