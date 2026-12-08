# GuardDuty — 위협 탐지 + A3 Alerts(Slack) 알림 (2026-12-08)

`envs/dev/20-security/guardduty.tf`. 20-security 는 down 때 지우지 않으므로 클러스터가 꺼진 밤에도 탐지 · 알림이 돈다.

## 무엇을 하나

| 기능 | 보는 것 | 잡는 예 |
|---|---|---|
| 기본 | CloudTrail · VPC 흐름 · DNS 로그 (AWS 가 밖에서 분석) | 악성 IP 와 통신, 자격 증명 오용, 크립토마이닝 |
| RDS 보호 | RDS 로그인 이벤트 | 무작위 대입 (12/07 에 손으로 찾은 77.90.185.21 514회 같은 것), 이상 로그인 |
| EKS 감사 | 쿠버네티스 감사 로그 | 익명 접근, 위험한 권한 생성 |
| S3 보호 | S3 데이터 이벤트 | 증빙 버킷 이상 접근 |

- DB · 서버 재시작 없음, 에이전트 설치 없음, 성능 영향 없음
- 알림: GuardDuty → EventBridge 규칙 → API 목적지 → Slack 웹훅 (**Lambda 없음**)
  - 웹훅은 Alertmanager 와 같은 Secrets Manager `a3-dev/alertmanager/webhook` → 같은 A3 Alerts 채널
  - 심각도 4 이상(중간 · 높음 · 치명)만, **A3 리소스만** (이름 `a3-` · 태그 `Team=A3` · 사용자 `A3_`)
  - 메시지: `🛡 GuardDuty [심각도 8] CredentialAccess:RDS/...` + 대상 종류 + 콘솔 링크

## ⚠ 적용 전에 꼭 (공유 계정)

GuardDuty 탐지기는 **계정 · 리전에 1개**다. 다른 팀이 이미 켰으면 새로 만들 수 없다.

```bash
aws guardduty list-detectors --region ap-northeast-2
```

- `DetectorIds` 가 **비어 있으면** → 그대로 `infra.sh up` (우리가 만들고 RDS · EKS · S3 보호까지 켬)
- **ID 가 나오면** → `envs/dev/20-security/terraform.tfvars` 에 아래 한 줄 추가 후 up (기존 탐지기를 쓰고 알림만 붙임, 남의 설정은 안 건드림)
  ```hcl
  guardduty_manage_detector = false
  ```
- 탐지 범위 · 비용은 계정 전체 기준. 처음 30일 무료 체험, 이후 분석한 로그 양만큼 (dev 규모는 작음)

## 적용

```bash
./scripts/infra.sh up
# 20-security plan 에 GuardDuty 탐지기 1 + 보호 기능 3 + EventBridge 규칙 · 연결 · API 목적지 · 대상 + IAM 역할 · 정책 = 10 개 추가
```

## 확인

```bash
DID=$(aws guardduty list-detectors --region ap-northeast-2 --query 'DetectorIds[0]' --output text)
aws guardduty get-detector --region ap-northeast-2 --detector-id $DID \
  --query 'Features[].[Name,Status]' --output table          # RDS_LOGIN_EVENTS · EKS_AUDIT_LOGS · S3_DATA_EVENTS = ENABLED
aws events describe-rule --region ap-northeast-2 --name a3-dev-guardduty-alert --query State   # "ENABLED"
```

### Slack 연결 시험 (샘플 탐지)

샘플 탐지는 리소스 이름이 `GeneratedFinding...` 이라 A3 거르기에 막힌다 → 시험할 때만 잠깐 끈다.

```bash
# 1) terraform.tfvars 에 guardduty_alert_all_resources = true → 20-security apply
# 2) 샘플 1건 만들기 (높음 심각도)
aws guardduty create-sample-findings --region ap-northeast-2 --detector-id $DID \
  --finding-types CredentialAccess:RDS/AnomalousBehavior.SuccessfulBruteForce
# 3) 1~2분 안에 A3 Alerts 에 메시지가 오면 정상
# 4) guardduty_alert_all_resources 줄 지우고 다시 apply (공유 계정이라 꼭 되돌리기)
```

메시지가 안 오면:
```bash
aws cloudwatch get-metric-statistics --region ap-northeast-2 --namespace AWS/Events \
  --metric-name FailedInvocations --dimensions Name=RuleName,Value=a3-dev-guardduty-alert \
  --start-time $(date -u -d '-30 min' +%FT%TZ) --end-time $(date -u +%FT%TZ) --period 300 --statistics Sum
# 0 보다 크면 웹훅 호출 실패 → Secrets Manager 웹훅 값 확인
```

## 끄기

`terraform.tfvars` 에 `enable_guardduty = false` → 20-security apply. 우리가 만든 탐지기면 같이 꺼진다 (탐지 기록도 삭제).
