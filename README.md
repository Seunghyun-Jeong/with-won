# WITH WON

**AI 기반 보이스피싱 피해구제 및 자율배상 심사 지원 시스템**

피해자의 신청부터 은행 직원의 심사까지, 복잡한 금융 피해구제 절차를 하나의 사건으로 연결합니다.

![Java](https://img.shields.io/badge/Java-21-ED8B00) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.3-6DB33F) ![React](https://img.shields.io/badge/React-19-61DAFB) ![Next.js](https://img.shields.io/badge/Next.js-16-000000) ![MySQL](https://img.shields.io/badge/MySQL-8.4-4479A1) ![AWS EKS](https://img.shields.io/badge/AWS%20EKS-1.36-FF9900) ![Terraform](https://img.shields.io/badge/Terraform-IaC-844FBA) ![Istio](https://img.shields.io/badge/Istio-ambient%201.31-466BB0) ![Argo](https://img.shields.io/badge/ArgoCD%20%2B%20Rollouts-GitOps-EF7B4D)

> 우리WON 청년 IT 아카데미 풀스택 개발자 코스 A반 3팀 · 파이널 프로젝트<br>
> 개발 기간: 2026.11 ~ 2026.12 · 6인 팀 프로젝트 · 최종 발표 예정: 2026.12.10<br>
> 본 프로젝트는 모의 금융 데이터를 사용하는 교육용 프로토타입이며 실제 우리은행 서비스가 아닙니다.

## 1. 프로젝트 소개

### 기획 배경

보이스피싱 피해자는 피해구제 신청에 필요한 서류와 거래 내역을 준비하고, 보완 요청 및 처리 결과를 확인해야 합니다. 은행 직원은 여러 형태의 증빙과 고객 진술, 거래 기록을 대조하며 환급 및 자율배상 절차를 검토해야 합니다.

WITH WON은 이러한 업무를 디지털화하고 AI를 활용해 증빙 검토를 지원합니다. AI가 금융 의사결정을 대신하는 것이 아니라, 담당 직원이 근거를 확인하고 최종 판단할 수 있도록 설계했습니다.

### 핵심 가치

| 피해 고객 | 은행 담당 직원 |
| --- | --- |
| 비대면 신청 및 임시저장 | 사건 배정 및 통합 검토 |
| 거래 선택과 증빙 제출 | AI 요약·타임라인·근거 확인 |
| 보완 요청 대응 및 정정 신청 | 보완 요청 발송 및 처리 이력 관리 |
| 진행 상황과 결과 조회 | 환급 결과 등록 및 자율배상 심사 |

## 2. 주요 기능

아래 기능은 `dev` 브랜치의 고객·직원 화면과 백엔드 API를 기준으로 정리했습니다.

### 고객 서비스

- 고객 로그인, 세션 확인, 로그아웃
- 피해구제·자율배상 신청 초안 생성, 저장 및 제출
- 개인정보·외부 AI 활용 동의, 거래 내역 선택
- 증빙 단일·다건 업로드, 목록 조회, 원본 열람 및 미제출 파일 삭제
- 신청서·사건사고사실확인원 업로드 사전 점검과 읽은 내용 확인·수정
- 자율배상(책임분담) 신청서 PDF 작성
- 보완자료 제출, 사건 정정·거래 추가·파일 교체·철회 요청
- 사건 상세, 진행 상황, 결과 및 알림 조회, 프로필 수정

### 직원 심사 시스템

- 직원 로그인, 사건 목록 및 담당자 배정
- 고객 신청서·증빙·거래 내역 통합 검토, 담당자 메모
- 증빙은 개인정보를 가린 사본으로 열람하고, AI 근거가 된 원본 줄을 강조 표시
- AI 분석 결과 조회와 승인, 재분석 및 실패 작업 재시도
- 보완 요청 발송, 피해 거래 확정
- 모의 환급 결과 등록, 지점 통지, 자율배상 점검 및 배상액 계산, 모의 지급
- 유사 사례 비교와 배상률 참고
- 법령·판례 검색(국가법령정보 Open API)
- 환급·자율배상 최종 결정, 결과 통지 및 종결

정정 요청 심사, 결정 정정, 심사 보고서는 백엔드 API(정정 결정, 결정 정정, 보고서 조회·수정·PDF)만 있습니다. 직원 웹에는 정정 요청 심사와 결정 정정 화면이 없고, 보고서를 만드는 기능이 없어 보고서 화면은 비어 있습니다.

### AI 심사 지원

| 작업 | 역할 |
| --- | --- |
| READ | PDF 텍스트 추출 또는 CLOVA OCR(PDF·PNG·JPG), LLM용 마스킹, 직원 열람용 마스킹 사본 |
| CLASSIFY | 기타 증빙의 문서 종류 제안 |
| PRECHECK | 신청서·사건사고사실확인원 사전 점검 |
| TIMELINE | 사건 경위의 시간순 정리 |
| SUMMARY | 핵심 요약 및 확인 필요 항목 도출 |
| DOC_CHECK | 증빙별 보완 필요 사유 점검 |
| TAGGING | 자율배상 점검 항목과 관련된 근거 태깅 |
| FRAUD_TYPE | 사건 수법 분류(수단은 태깅 결과로 정함) |
| SIMILAR | 코드가 추린 과거 결정 사건 후보 중 비슷한 3~5건을 골라 이유와 차이점 작성(직원 요청 시) |

READ·CLASSIFY·PRECHECK는 제출 전 임시저장 단계에서도 돌고, TIMELINE·SUMMARY·DOC_CHECK·TAGGING·FRAUD_TYPE은 정식 신청 뒤에 사건 단위로 돕니다. 녹음 STT(CLOVA Speech) 코드는 있지만 작업 큐에 연결하지 않았습니다.

## 3. 서비스 흐름

```mermaid
flowchart TD
    A[고객 로그인] --> B[신청 초안 및 동의]
    B --> C[거래 선택 및 증빙 제출]
    C --> D[정식 신청]
    D --> E[직원 배정 및 검토]
    C -. 읽기 · 분류 · 사전 점검 .-> AI[AI 작업 큐 및 분석]
    D -. 사건 단위 분석 .-> AI
    AI -. 분석 결과 .-> E
    E --> F{보완 필요 여부}
    F -->|필요| G[보완 요청 및 고객 재제출]
    G --> E
    F -->|검토 완료| H[피해환급 절차]
    F -->|검토 완료| I[자율배상 절차]
    H --> J[결과 안내]
    I --> J
```

환급과 자율배상은 선택한 신청 유형에 따라 별도 트랙으로 관리합니다. 실제 외부기관 제출과 실제 지급은 구현 범위가 아니며, 금감원 환급 결정 응답과 자율배상 입금은 모의 처리 범위입니다. 업무 흐름 그림은 [`backend/docs/process/with-won-business-process.png`](backend/docs/process/with-won-business-process.png)에 있습니다.

## 4. 시스템 아키텍처

```mermaid
flowchart LR
    C[고객 웹 / React · Vite] -->|REST API| B[Spring Boot]
    E[직원 웹 / Next.js] -->|REST API| B
    subgraph Backend[공통 백엔드]
        B --> AUTH[인증 및 권한]
        B --> DOMAIN[고객 · 직원 업무 서비스]
        B --> AI[AI 작업 큐 · 폴러]
        AI --> MASK[추출 · 마스킹 · 검증]
    end
    DOMAIN --> DB[(MySQL)]
    AUTH --> DB
    AI --> DB
    DOMAIN --> FS[증빙 파일 저장소]
    MASK --> OCR[CLOVA OCR / Speech]
    MASK -->|마스킹 텍스트| LLM[Claude LLM]
```

- 고객과 직원 프론트엔드는 분리하고 공통 Spring Boot REST API를 사용합니다.
- AI 분석은 Spring Boot 백엔드 내부 모듈에서 처리합니다.
- `ai_jobs` 기반으로 증빙 버전별 읽기 작업과 사건 단위 후속 분석 작업을 관리합니다.
- 증빙 원본과 개인정보를 가린 사본은 로컬 실행 시 백엔드의 `./storage/evidence`, 배포 환경에서는 S3(KMS 암호화)에 저장합니다 (`WITHWON_EVIDENCE_STORAGE=s3`).

![System Architecture](infra/docs/architecture-system.png)

## 5. 인프라 및 배포

AWS 서울 리전에 Terraform으로 구성한 EKS 환경입니다. 매일 코드로 다시 만들고 내리는 방식으로 운영했으며(약 40~50분), 운영 절차와 스크립트는 [`infra/README.md`](infra/README.md)에 정리했습니다.

![Summary Architecture](infra/docs/architecture-summary.png)

| 구분 | 구성 |
| --- | --- |
| 진입 | 채널 ALB(고객, 전체 공개) · 업무 ALB(직원, 허용 IP) · GitLab ALB(허용 IP), 앞단 AWS WAF |
| 네트워크 | VPC 2 AZ (2a·2c), Public · App(Private) · Data(Private, 인터넷 경로 없음) 서브넷, NAT ×2, S3 · Bedrock VPC 엔드포인트 |
| 실행 환경 | Amazon EKS 1.36, 관리형 노드 t3.large 2~4대 (Cluster Autoscaler), HPA 파드 2~4개 |
| 서비스 메시 | Istio ambient (사이드카 없음), mTLS STRICT, Gateway API로 도메인·경로 분리, `/actuator` 외부 차단 |
| 데이터 | RDS MySQL 8.4 Multi-AZ (SSL 필수, App 서브넷에서만 3306) · S3 증빙 원본 · SBOM (KMS) |
| 배포 | GitLab CI → ECR → manifest-repo → ArgoCD → Argo Rollouts (backend 카나리, 프론트 블루그린) |
| 관측 | Prometheus · Grafana · Alertmanager(경보 규칙 25개) · Fluent Bit → OpenSearch(개인정보 마스킹, 30일) |
| 보안 탐지 | CloudTrail · GuardDuty → EventBridge → Slack, SBOM 기반 AI 보안 에이전트 |
| IaC | Terraform 8개 레이어 (bootstrap · 10-network · 20-security · 25-tools · 30-data · 40-eks · 45-platform · 50-cicd), Helm 차트 버전 고정 |

### CI/CD

팀원은 GitHub `dev`에 머지하고, 인프라 담당이 `infra/scripts/sync-withwon.sh`로 사내 GitLab(app-repo)에 옮기는 순간 배포가 시작됩니다. 이후 과정은 자동입니다.

![CI/CD](infra/docs/architecture-cicd.png)

1. **test**: backend(Gradle, 임시 MySQL) · customer(pnpm build) · employee(npm build)
2. **quality**: SonarQube 품질 게이트 (경고만)
3. **build**: 이미지 3개 빌드 → Trivy 스캔(고칠 수 있는 CRITICAL이면 중단) → ECR push(태그 = 커밋 해시, 덮어쓰기 금지) → CycloneDX SBOM을 S3로
4. **deploy**: manifest-repo의 이미지 태그만 커밋 → ArgoCD 동기화 → Argo Rollouts
   - backend 카나리 10 → 30 → 60 → 100%, 단계마다 2분, Istio 지표로 5xx 5% 넘으면 자동 롤백
   - customer · employee 블루그린, preview 확인 후 120초 뒤 전환

GitHub 머지만으로는 배포되지 않습니다. 배포 시점을 인프라 담당이 정해 시연 직전 변경을 막고, 사내 GitLab을 외부에 열지 않기 위한 구조입니다.

### 인프라 보안

| 층 | 적용 |
| --- | --- |
| Edge | AWS WAF (관리형 규칙 4종 + 로그인 요청 횟수 제한, 현재 탐지·기록 모드), ALB TLS 1.2 이상, 업무·GitLab 허용 IP |
| Network | App · Data 서브넷 Private, RDS 인터넷 직접 접근 불가, 관리 화면은 공개하지 않고 kubectl · SSM 터널로만 |
| Mesh | Istio mTLS STRICT, AuthorizationPolicy로 게이트웨이를 거친 요청만 허용 |
| Workload | Pod Security Admission (앱 baseline, 보안 에이전트 restricted), Pod Identity로 파드별 최소 IAM |
| Data | KMS 저장 암호화, 비밀값은 Secrets Manager (코드 · Git에 없음), 로그 수집 단계 개인정보 마스킹 |
| Supply chain | Trivy 배포 차단, SBOM → AI 보안 에이전트(OSV · CISA KEV · EPSS 대조) → Slack 승인 후 수정 MR |
| Detect · Audit | CloudTrail, GuardDuty(RDS 로그인 · EKS 감사 · S3) → Slack |

<details>
<summary>Detail Architecture (네임스페이스 · 관리형 서비스 · 보안 에이전트 흐름)</summary>

![Detail Architecture](infra/docs/architecture-detail.png)

</details>

## 6. 기술 스택

| 영역 | 기술 |
| --- | --- |
| Customer Frontend | React 19, TypeScript, Vite, Redux Toolkit, Axios, Tailwind CSS |
| Employee Frontend | Next.js 16, React 19, TypeScript |
| Backend | Java 21, Spring Boot 4.1.3, Spring MVC, Spring Data JPA, Spring Security |
| Database | MySQL, Flyway |
| AI / Document | CLOVA OCR, CLOVA Speech, Anthropic Claude SDK, Apache PDFBox |
| Build / Test | Gradle Wrapper 9.9.2, JUnit Platform, Spring Boot Test |
| API / Collaboration | Swagger/OpenAPI, Git, GitHub |
| Cloud / IaC | AWS (EKS 1.36, RDS, S3, ECR, ALB, Route 53, ACM, KMS, Secrets Manager), Terraform ≥ 1.11, Helm |
| Mesh / Deploy | Istio ambient 1.31, ArgoCD, Argo Rollouts, GitLab CE · Runner (사내), Docker |
| Quality / Security | SonarQube, Trivy 0.73, CycloneDX SBOM, AWS WAF, GuardDuty, CloudTrail |
| Observability | Prometheus, Grafana, Alertmanager, Fluent Bit, OpenSearch, Kiali |
| Security Agent | LangGraph, Amazon Bedrock (VPC 엔드포인트), Slack Socket Mode |

버전은 저장소의 빌드 및 패키지 설정 기준입니다.

## 7. 금융 데이터 보안 및 정합성

- **인증·인가:** JWT와 서버 세션을 결합하고 BCrypt 비밀번호 검증, 토큰 SHA-256 해시 저장, 역할 및 고객 소유권 검증을 적용합니다.
- **로그인 제한:** 같은 아이디로 15분 안에 5번 실패하면 15분 동안 로그인을 막습니다.
- **세션:** JWT 만료 및 유휴 시간 기본 설정은 각각 3,600초입니다. 토큰 재발급(refresh)은 없고 만료되면 다시 로그인합니다.
- **동의:** 개인정보 및 외부 AI 활용 동의와 정책 버전·문구를 기록합니다.
- **정합성:** 신청 제출 및 보완 처리에 트랜잭션, 멱등성 키, 사건 버전 검증을 적용하는 구조입니다.
- **이력 관리:** 신청서 제출본과 증빙 버전을 구분하고 기존 제출 이력을 보존합니다.
- **AI 안전:** 외부 AI 활용 동의가 있는 증빙만 읽습니다. 외부 LLM 호출 전에 고유식별정보는 마스킹하고 이름·전화번호·계좌는 사건별 가명 라벨로 바꾸며, 마스킹에 실패하면 보내지 않습니다. 신분증은 LLM에 보내지 않습니다. 직원 화면은 주민번호 뒷자리, 계좌, 휴대전화, 주소를 가린 사본을 기본으로 보여 줍니다.
- **최종 판단:** AI 결과는 참고 자료이며 직원이 최종 검토와 결정을 수행합니다.
- **인프라 보안:** 네트워크 · 메시 · 데이터 · 공급망 단의 통제는 [5. 인프라 및 배포](#5-인프라-및-배포)의 인프라 보안 표를 참고합니다.

## 8. 데이터베이스 설계

Flyway V15까지 적용한 스키마는 **31개 테이블, 325개 컬럼, 67개 외래키**로 구성됩니다(`flyway_schema_history` 제외).

| 영역 | 대표 테이블 |
| --- | --- |
| 사용자·인증 | customers, employees, auth_sessions, auth_login_attempts, customer_saved_drafts |
| 모의 금융 기록 | accounts, transactions, bank_security_events |
| 사건·신청 | incidents, incident_number_lock, incident_transactions, applications, application_form_versions, application_consents |
| 증빙·AI | evidence_files, evidence_versions, ai_jobs, ai_analysis_versions, timeline_events |
| 심사·보완·정정 | application_reviews, supplement_requests, supplement_responses, amendment_requests, amendment_request_applications, check_items |
| 결과·이력 | refund_result_records, compensation_calculations, decisions, notifications, status_history, audit_logs |

### 주요 테이블 관계

```mermaid
flowchart LR
    I[incidents] --> C[customers]
    I --> E[employees]
    A[applications] --> I
    F[evidence_files] --> I
    V[evidence_versions] --> F
    S[supplement_requests] --> I
    M[amendment_request_applications] --> R[amendment_requests]
    M --> A
```

화살표는 외래키를 가진 테이블에서 참조 대상 테이블로 향합니다. 주요 테이블 ERD 그림은 [`backend/docs/erd/00-major-tables.png`](backend/docs/erd/00-major-tables.png)에 있고, 전체 컬럼과 제약 조건은 Flyway 마이그레이션에서 확인할 수 있습니다.

| 버전 | 내용 |
| --- | --- |
| [V1](backend/src/main/resources/db/migration/V1__init.sql) | 초기 스키마(27개 테이블) |
| [V2](backend/src/main/resources/db/migration/V2__support_multiple_amendment_applications.sql) | 정정 요청에 복수 신청 연결(`amendment_request_applications`) |
| [V3](backend/src/main/resources/db/migration/V3__seed_customer_application_questions.sql) | 고객 신청 질문 초기 데이터 |
| [V4](backend/src/main/resources/db/migration/V4__customer_contact_details.sql), [V5](backend/src/main/resources/db/migration/V5__customer_birth_date.sql) | 고객 연락처, 생년월일 컬럼 |
| [V6](backend/src/main/resources/db/migration/V6__keep_fss_refunds_open.sql) ~ [V10](backend/src/main/resources/db/migration/V10__require_manual_refund_completion.sql) | 환급·신청 상태 값 정리(데이터만 바꿈) |
| [V11](backend/src/main/resources/db/migration/V11__login_attempt_limits.sql) | 로그인 실패 횟수(`auth_login_attempts`) |
| [V12](backend/src/main/resources/db/migration/V12__customer_saved_drafts.sql) | 고객별 임시저장 사건(`customer_saved_drafts`) |
| [V13](backend/src/main/resources/db/migration/V13__evidence_customer_confirmation.sql) | 고객이 확인한 서류 내용 |
| [V14](backend/src/main/resources/db/migration/V14__assign_incident_number_on_submit.sql) | 사건번호를 제출 때 매김(`incident_number_lock`) |
| [V15](backend/src/main/resources/db/migration/V15__evidence_masked_copy.sql) | 개인정보를 가린 증빙 사본 위치 |


## 9. 저장소 구조

```text
with-won/
├── README.md
├── .gitlab-ci.yml          # GitLab CI (test → quality → build → deploy)
├── backend/
│   ├── Dockerfile
│   ├── build.gradle
│   ├── .env.example
│   ├── docs/           # codex(연동 계약), erd, process(업무 흐름) 그림
│   └── src/
│       ├── main/
│       │   ├── java/com/withwon/
│       │   │   ├── auth/
│       │   │   ├── customer/
│       │   │   ├── employee/
│       │   │   ├── domain/
│       │   │   ├── global/          # 설정(DB, Swagger), 공용 유틸
│       │   │   └── integration/ai/
│       │   └── resources/
│       │       └── db/migration/
│       └── test/
├── frontend/
│   ├── customer/       # React + Vite (Dockerfile, nginx)
│   └── employee/       # Next.js (Dockerfile)
└── infra/              # 인프라 코드 (운영 방법은 infra/README.md)
    ├── bootstrap/      # Terraform 상태 저장소
    ├── envs/dev/       # Terraform 레이어 10-network ~ 50-cicd
    ├── modules/
    ├── scripts/        # infra.sh up/down, sync-withwon.sh, ui.sh 등
    ├── repos/          # GitLab 저장소 원본 (manifest-repo, agent-tools)
    └── docs/           # 아키텍처 그림, WAF · GuardDuty 문서
```

`infra/`는 앱 빌드 · 테스트 · 이미지에 포함되지 않습니다. 공인 IP 등 환경 값은 비워 두었으며 실제 값은 인프라 담당 로컬에서만 관리합니다.

## 10. 실행 방법

### 사전 준비

Java 21, Node.js 22(Dockerfile과 CI 기준), pnpm, npm, 접근 가능한 MySQL 8.4 데이터베이스가 필요합니다. MySQL과 애플리케이션이 사용할 데이터베이스를 먼저 준비합니다. 백엔드가 뜰 때 Flyway 마이그레이션을 바로 적용합니다.

### Backend

```bash
cd backend
cp .env.example .env
```

Windows PowerShell에서는 `Copy-Item .env.example .env`를 사용합니다. `.env`에 실제 개발용 DB 접속 정보와 최소 32바이트의 JWT 서명 키를 설정합니다.

```dotenv
DB_HOST=localhost
DB_PORT=3306
DB_NAME=withwon
DB_USERNAME=your_db_user
DB_PASSWORD=your_db_password
WITHWON_JWT_SECRET=replace_with_a_random_secret_at_least_32_bytes
```

DB 접속은 `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` 다섯 값으로만 정하며 기본값이 없어 모두 넣어야 합니다(`global/config/DataSourceConfig`). JDBC URL은 `sslMode=REQUIRED`로 고정이라 SSL을 켠 MySQL이 필요합니다(MySQL 8.4 기본 설치는 SSL이 켜져 있습니다). 공유 DB에는 임의로 마이그레이션을 적용하지 말고 팀의 스키마 버전을 먼저 확인합니다.

| 변수 | 기본값 | 설명 |
| --- | --- | --- |
| `WITHWON_EVIDENCE_STORAGE` | `local` | 증빙 저장소. `s3`이면 `WITHWON_EVIDENCE_S3_BUCKET`, `AWS_REGION`도 필요 |
| `WITHWON_CUSTOMER_PRECHECK_ENABLED` | `false` | AI 작업 큐를 끈 상태에서도 임시저장 사건의 업로드 사전 점검만 돌림(OCR·Claude 사용) |

```bash
./gradlew bootRun
```

Windows: `.\gradlew.bat bootRun`

- Backend: http://localhost:8080
- Swagger UI: http://localhost:8080/swagger-ui.html
- OpenAPI JSON: http://localhost:8080/v3/api-docs

### Customer Frontend

별도 터미널에서 실행합니다.

```bash
cd frontend/customer
cp .env.example .env
```

`.env`에 `CUSTOMER_API_ORIGIN=http://localhost:8080`을 지정합니다. 백엔드 API를 사용할 때는 `WITHWON_LOCAL_AUTH_PASSWORD`를 비워 둡니다.

```bash
pnpm install --frozen-lockfile
pnpm dev
```

접속: http://localhost:8443

### Employee Frontend

```bash
cd frontend/employee
```

`.env.local`을 생성합니다.

```dotenv
NEXT_PUBLIC_EMPLOYEE_API_ENABLED=true
EMPLOYEE_API_ORIGIN=http://localhost:8080
# 법령·판례 검색에 쓰는 국가법령정보 Open API 인증값(OC). 없으면 검색만 503으로 막힘
LAW_OPEN_API_OC=
```

`NEXT_PUBLIC_EMPLOYEE_API_ENABLED`가 `true`가 아니면 백엔드 없이 시연용 데모 데이터(사건 125)로 뜹니다.

```bash
npm ci
npm run dev
```

접속: http://localhost:3000

로그인에는 팀에서 준비한 모의 고객·직원 계정이 필요합니다. 실제 계정이나 비밀번호는 README에 기록하지 않습니다.

### AI 연동 설정

`backend/.env`에 필요한 경우 다음 키를 설정합니다.

```dotenv
OCR_API_URL=
OCR_API_KEY=
SPEECH_API_URL=
SPEECH_API_KEY=
ANTHROPIC_API_KEY=
```

외부 호출에는 비용이 발생할 수 있습니다. AI 작업 폴러(`withwon.ai.job-queue.enabled`)는 기본으로 켜져 있어, 키를 넣고 띄우면 동의한 증빙을 바로 CLOVA와 Claude로 보냅니다. 로컬에서 끄려면 `./gradlew bootRun --args='--withwon.ai.job-queue.enabled=false'`로 띄웁니다. 키가 없으면 앱은 뜨고 해당 작업만 실패합니다. 일시적 실패(시간 초과, 429, 5xx)는 `2s,10s,30s` 간격으로 3번까지 다시 시도합니다.

## 11. 대표 API

| 영역 | Method | Endpoint |
| --- | --- | --- |
| 고객 로그인 | POST | `/api/v1/auth/customer/login` |
| 직원 로그인 | POST | `/api/v1/auth/employee/login` |
| 세션 확인 | GET | `/api/v1/auth/session` |
| 사건 상세 | GET | `/api/v1/customer/incidents/{incidentId}` |
| 증빙 다건 업로드 | POST | `/api/v1/customer/incidents/{incidentId}/evidences/batch` |
| 보완자료 제출 | POST | `/api/v1/customer/supplement-requests/{supplementRequestId}/submissions` |
| 정정 요청 | POST | `/api/v1/customer/incidents/{incidentId}/amendment-requests` |
| 직원 사건 배정 | POST | `/api/v1/employee/incidents/{incidentId}/assign` |
| AI 분석 조회 | GET | `/api/v1/employee/incidents/{incidentId}/analysis` |
| AI 작업 재시도 | POST | `/api/v1/employee/jobs/{jobId}/retry` |
| 자율배상 계산 | POST | `/api/v1/employee/applications/{applicationId}/compensation/calculation` |

전체 요청·응답 및 오류 계약은 Swagger와 팀 API 명세서를 참조합니다. 기존 요구사항 및 API ID는 유지합니다.

## 12. 테스트

```bash
cd backend
./gradlew test
```

애플리케이션 컨텍스트 테스트가 Flyway 마이그레이션까지 돌리므로 실행 방법의 Backend와 같은 MySQL 접속 값(DB_*)과 `WITHWON_JWT_SECRET`이 필요합니다. 값이 없으면 3개가 실패합니다. CI도 `mysql:8.4` 서비스 컨테이너를 띄워 같은 값으로 돌립니다. 2026-12-09 `dev` 기준 빈 MySQL 8.4에서 945개가 모두 통과했습니다.

일반 테스트는 실제 CLOVA·LLM 호출 태그를 제외합니다. 아래 테스트는 실제 키와 가상 피해자 서류(`backend/src/test/resources/ai/samples/`, 저장소에 올리지 않음)가 있어야 돕니다.

```bash
./gradlew clovaTest
./gradlew llmTest
```

고객 앱은 라우트 테스트가 있습니다.

```bash
cd frontend/customer
pnpm test
```

검증 대상: 인증·인가, 고객 소유권, 증빙 처리, 신청 및 보완, 상태 전이, AI 추출·마스킹·분석, 직원 심사, DB 스키마 및 애플리케이션 컨텍스트.

## 13. 팀 프로젝트

우리WON 청년 IT 아카데미 풀스택 개발자 코스 A반 3팀의 6인 팀 프로젝트입니다. 금융 업무 분석, 서비스 기획, 시스템 설계, 기능 개발 및 통합 검증을 팀 단위로 진행합니다.

<!-- 팀원 이름 및 GitHub 프로필은 팀 확인 후 추가 -->

## 14. 프로젝트 일정 및 범위

| 기간 | 주요 단계 |
| --- | --- |
| 11.10 ~ 11.22 | 주제 선정, 기획 발표, 멘토링 |
| 11.23 ~ 11.29 | 요구사항·API·DB 설계 및 핵심 기능 개발 |
| 11.30 ~ 12.06 | 기능 개발 및 통합 연동 |
| 12.07 ~ 12.09 | 통합 테스트, 안정화, 시연 준비 |
| 12.10 | 최종 발표 예정 |

MVP 제외 범위: 실제 은행·외부기관 연동 및 실제 지급, 연관사건 분석, 사후관리, 사건에 맞는 법령·판례 자동 추천(직원이 직접 찾는 법령·판례 검색은 있음). 고객 AI 신청서 작성 보조(CUS-26·CUS-27)는 현재 코드의 연동 계약 문서에서 구현 대상 제외로 기록되어 있습니다.

## 15. 개발 문서 및 협업

- [AI 배치 연동 계약 초안](backend/docs/codex/BE1_BE2_AI_BATCH_CONTRACT.md) (작업 종류의 최신 목록은 `domain/ai/JobType`)
- [직원 프론트엔드 실행 안내](frontend/employee/README.md)
- [인프라 운영 안내](infra/README.md) · [인프라 명세](infra/docs/infra-spec.md) · [WAF](infra/docs/waf/README.md) · [GuardDuty](infra/docs/guardduty/README.md)
- 아키텍처 원본(draw.io): `infra/docs/architecture-system` · `-summary` · `-detail` · `-cicd`
- 팀 관리 산출물: 프로젝트 개요, 고객·직원·공통 요구사항, API 명세, DB 명세 및 ERD, WBS, 테스트 명세

기존 요구사항 번호와 API ID를 유지하고, 변경 사항은 팀 협의 후 명세와 코드에 함께 반영합니다. 환경 변수, API 키, 실제 개인정보 및 금융정보는 저장소에 커밋하지 않습니다.

<!-- 최종 발표 전 추가: 고객/직원 화면 캡처, 시연 영상, 배포 주소, 팀원 정보, 실제 테스트 결과 및 성과. -->