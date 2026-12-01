# BE-1 ↔ BE-2 AI 배치 연동 계약 초안

상태: 초안

작성 범위: 고객 백엔드(BE-1)와 AI 작업 큐(BE-2)의 경계만 정의한다. BE-2의 Entity, Repository, Flyway 파일은 이 문서에서 수정하지 않는다.

## 확인된 현재 구조

- BE-2는 증빙 버전별 `READ` 작업을 만들고, 읽기 완료 후 사건 단위로 `TIMELINE`, `SUMMARY`, `DOC_CHECK`, `TAGGING` 작업을 만든다.
- 작업은 `ai_jobs`에 여러 행으로 저장되므로 고객 제출 한 건과 AI 작업 한 건은 1:1이 아니다.
- 직원용 작업 API는 `/api/v1/employee/incidents/{incidentId}/jobs`와 `/api/v1/employee/jobs/{jobId}` 형태다.
- BE-1의 CUS-17 응답 `analysisJobId`는 현재 `null`이며, AI 작업을 생성하지 않는다.

## 제안 계약

### 1. 고객 정식 제출(CUS-17)

BE-1은 사건·신청 제출을 완료한 뒤 AI 배치 생성 어댑터를 호출한다. 어댑터가 아직 연결되지 않은 환경에서는 기존처럼 `analysisJobId: null`을 반환한다.

```json
{
  "incidentNumber": "INC-2026-0001",
  "applicationIds": [101, 102],
  "submittedAt": "2026-12-01T10:00:00",
  "analysisJobs": [],
  "version": 4
}
```

기존 클라이언트 호환을 위해 `analysisJobId`는 당분간 유지할 수 있지만, 여러 작업 중 임의의 하나를 대표 ID로 반환하지 않는다.

### 2. 배치 생성 입력

```text
createCustomerSubmissionBatch(
  incidentId,
  applicationIds,
  evidenceVersionIds,
  incidentVersion,
  idempotencyKey
) -> analysisBatchId
```

- `incidentId`, `applicationIds`, `evidenceVersionIds`는 BE-1이 고객 소유권과 사건 소속을 검증한다.
- `incidentVersion`은 제출 시 검증한 사건 버전이다.
- `idempotencyKey`는 CUS-17 제출 키와 동일하게 사용해 중복 배치를 만들지 않는다.
- 배치 생성은 `READ`와 후속 분석 작업을 BE-2의 기존 큐 규칙에 맡긴다.

### 3. 고객 상태 조회(CUS-26·CUS-27) — 현재 요구사항에서 제외

AI 신청서 작성 보조 기능을 사용하지 않기로 결정했으므로 CUS-26·CUS-27은 현재 구현 대상이 아니다. 아래 내용은 향후 요구사항이 다시 살아날 경우의 참고 계약으로만 남긴다. 고객에게 직원용 작업 API를 직접 노출하지 않는다.

```json
{
  "analysisBatchId": "batch-...",
  "status": "RUNNING",
  "completed": 3,
  "total": 6,
  "resultsAvailable": false,
  "failureCode": null
}
```

개별 AI 프롬프트, 마스킹 원문, 내부 실패 상세, 직원 검수 정보는 고객 응답에 포함하지 않는다.

## 반드시 합의할 항목

1. `analysisBatchId`를 새 테이블로 저장할지, 기존 `ai_jobs`의 그룹 키로 표현할지
2. 배치의 작업 수와 완료 조건
3. CUS-17 제출 트랜잭션과 배치 생성 실패의 관계
4. 재제출·증빙 교체 시 새 배치를 만들지
5. 고객에게 허용할 상태값과 실패 코드
6. Flyway 기준 파일을 `V1__create_schema.sql`과 `V1__init.sql` 중 무엇으로 통일할지

## 현재 BE-1 결정

- BE-2 계약 전에는 AI 작업 Entity·Repository·상태 전이를 복제하지 않는다.
- CUS-17의 `analysisJobId`는 `null`을 유지한다.
- 단일 AI 작업 ID를 배치 대표값처럼 반환하지 않는다.
- 계약 확정 전 CUS-26·CUS-27 구현을 시작하지 않는다.
- AI 신청서 작성 보조 API(CUS-26·CUS-27)는 구현하지 않는다.
- CUS-17의 사건 분석 AI 연동이 필요할 때만 이 문서의 배치 계약을 재검토한다.
