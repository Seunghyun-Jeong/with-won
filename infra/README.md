# infra — WITH WON 보이스피싱 피해구제 심사 시스템 인프라 (dev)

Terraform 으로 AWS 서울 리전에 MVP 개발 환경을 만들고, `scripts/infra.sh` 로 매일 켜고 끈다.
설계 배경·자동/수동 구분·비용은 [`docs/infra-spec.md`](docs/infra-spec.md) 참고.

> **이 폴더는 인프라 작업 폴더(`~/finance-infra`)의 사본이다 (2026-12-08 부터 with-won 레포 `infra/`).**
> - 공인 IP 는 비워서 올렸다: `env.tfvars` 의 `admin_cidrs` · `employee_allowed_cidrs`, `20-security` 의 `gitlab_allowed_cidrs` → 실제 값은 인프라 담당 로컬에만
> - 그래서 **이 폴더에서 그대로 apply 하지 않는다.** 실제 작업·apply 는 `~/finance-infra` 에서, 크게 바뀌면 이 폴더를 갱신 (아래 "이 폴더 갱신하기")
> - 상태 파일(`*.tfstate`)·`.terraform/`·kubeconfig·`.env` 는 `.gitignore` 로 막혀 있다. 비밀값은 전부 Secrets Manager (코드·Git 에 없음)
> - 앱 배포는 `backend/` · `frontend/` 만 쓴다 (이미지 빌드 · SonarQube · Trivy 모두 `infra/` 를 보지 않음)

## 현재 상태 (2026-12-08)

| 구분 | 상태 |
|---|---|
| 서비스 | 채널 `volpino.site`(고객) · 업무 `withwon.site`(직원) · GitLab `gitlab.withwon.site` |
| 배포 | GitHub dev → `sync-withwon.sh` → GitLab CI → ECR → manifest-repo → ArgoCD → Argo Rollouts (backend 카나리 · 프론트 블루그린) |
| WAF | 채널 · 업무 ALB 둘 다 연결 (`a3-dev-channel-waf`, `a3-dev-work-waf`). **count 모드**(기록만) → 시연 흐름 오탐 확인 후 block |
| GuardDuty | 우리가 만든 탐지기(계정 전체) + RDS 로그인 · EKS 감사 · S3 보호, 심각도 4 이상 A3 리소스만 Slack. 12/08 동작 확인 |
| DB 직접 접속 | **닫음** (`db_dev_public = false`, `db_dev_cidrs = []`) → RDS 는 Data 서브넷, App 서브넷에서만 3306 |
| GitLab 입구 | 아카데미 IP 만 (레포 사본은 `[]`) → 발표 뒤 `[]` (SSM 전용) |
| 고가용성 | `ha = true` → RDS Multi-AZ · NAT 2개 |
| 남은 일 | 업무 ALB 허용 IP 정리 · GitLab 2FA 전원 강제 확인 · WAF block 여부 결정 · **발표 뒤 GuardDuty · WAF 끄기** (아래 "보안 마감") |

```
infra/
├── bootstrap/            state 저장용 S3 (최초 1회. state 도 같은 버킷 bootstrap/ 에 저장, A3 역할만 접근)
├── modules/
│   ├── network/          VPC·서브넷·AZ별 라우팅·NAT(power 토글)·S3 엔드포인트·사설 DNS
│   └── tools-server/     툴 EC2 + 데이터 EBS + 전원 상태(aws_ec2_instance_state)
├── envs/dev/
│   ├── env.tfvars        공통 값 (TODO 채우기. 레포 사본은 IP 비움)
│   ├── backend.hcl       state 버킷 (TODO 채우기)
│   ├── _shared/common.tf 레이어 공통 변수·provider 원본 (infra.sh 가 각 레이어 common.tf 로 복사. 수정은 여기서만)
│   ├── 10-network/       VPC          [NAT 만 매일 삭제]
│   ├── 20-security/      KMS·CloudTrail·보안그룹·ACM·비밀값·WAF·GuardDuty   [영구]
│   ├── 25-tools/         GitLab·Runner·SonarQube EC2 + GitLab ALB   [EC2 stop, ALB 삭제]
│   ├── 30-data/          RDS MySQL 8.4 · S3(증빙·샘플·SBOM, KMS)    [RDS stop, S3 영구]
│   ├── 40-eks/           EKS + 노드 + Pod Identity   [매일 삭제]
│   ├── 45-platform/      ns·LB Controller·ExternalDNS·ArgoCD·Istio·Rollouts·모니터링·로그·앱 Secret   [매일 삭제]
│   └── 50-cicd/          ECR   [영구]
├── scripts/
│   ├── infra.sh          up / down / status (+ 앱 DNS 고아 레코드 정리)
│   ├── healthcheck.sh    up 후 ✅/❌ 점검
│   ├── orphan-check.sh   과금 리소스 점검
│   ├── ui.sh             관리 화면 연결 (ArgoCD·Grafana·SonarQube·로그·Rollouts·Kiali)
│   ├── sync-withwon.sh   GitHub with-won dev → GitLab app-repo main (= 배포 시작)
│   ├── backend-keys.sh   백엔드 API 키(CLOVA·Claude) 입력 → Secrets Manager
│   ├── manifest-values.sh manifest-repo 빈칸(계정·인증서·SG·호스트) 채우기 (새로 만들 때)
│   ├── waf-attach.sh     채널·업무 ALB 에 WAF 연결/해제 (docs/waf/README.md)
│   ├── db-check.sh       RDS 접속 한도·접속자·로그인 실패 IP (조회만)
│   ├── gitlab-url.sh     GitLab 주소(external_url) 바꾸기
│   ├── sync-repo.sh      repos/ → 내 PC 의 GitLab 저장소로 옮기기
│   ├── fetch-charts.sh   Helm 차트 캐시 (GitHub 다운로드 실패 대비)
│   ├── bedrock-check.sh  보안 에이전트 Bedrock 권한 확인
│   └── lib.sh
├── repos/                GitLab 저장소별 원본 (sync-repo.sh 로 옮긴 뒤 push)
│   ├── agent-tools/      a3/agent-tools 전체 (보안 에이전트 · SBOM 툴킷 · CI)
│   └── manifest-repo/    a3/manifest-repo 매니페스트 (relief-app · secops, 없는 파일만 추가됨)
│                         앱 코드·.gitlab-ci.yml·Dockerfile 은 GitHub with-won 이 원본 (여기 없음)
└── docs/                 명세(infra-spec.md) · 아키텍처 · waf/ · guardduty/ · screenshots/(관리 화면 캡처)
                          architecture-summary · -detail · -portfolio · -cicd (.drawio + .png)
                          architecture.drawio = 요약·상세 통합본, architecture_*.py = 생성기 (render.py 로 PNG)
```

---

## 이 폴더 갱신하기 (`~/finance-infra` → with-won `infra/`)

인프라 담당이 크게 바꾼 뒤에만 한다. 브랜치 → PR(dev) 은 다른 작업과 같다.

```bash
# 1) Git Bash
cd /c/withwon && git checkout dev && git pull && git checkout -b chore/infra/<이름>

# 2) WSL: 복사 (상태 파일·키·캐시 제외, 지운 파일도 맞춤)
rsync -a --delete --exclude='.git/' --exclude='.terraform/' --exclude='*.tfstate*' --exclude='*.tfplan' \
  --exclude='crash*.log' --exclude='.terraform.tfstate.lock.info' --exclude='kubeconfig*' \
  --exclude='*.pem' --exclude='.env' --exclude='*Zone.Identifier' \
  --exclude='__pycache__/' --exclude='.pytest_cache/' --exclude='.venv/' --exclude='.gitattributes' \
  ~/finance-infra/ /mnt/c/withwon/infra/

# 3) WSL: 사본에서만 공인 IP 비우기 → 확인 (1.2.3.4 예시만 나오면 정상)
cd /mnt/c/withwon/infra
sed -i 's|^admin_cidrs *=.*|admin_cidrs = []  # 실제 값은 로컬에만 (EKS API · 업무 ALB 허용 IP)|' envs/dev/env.tfvars
sed -i 's|^employee_allowed_cidrs *=.*|employee_allowed_cidrs = []|' envs/dev/env.tfvars
sed -i 's|^gitlab_allowed_cidrs *=.*|gitlab_allowed_cidrs = []  # 실제 값은 로컬에만|' envs/dev/20-security/terraform.tfvars
grep -rnE '([0-9]{1,3}\.){3}[0-9]{1,3}/32' . | grep -v '10\.10\.'

# 4) Git Bash: 커밋 (윈도우 git 은 실행 권한을 못 읽어 직접 표시)
cd /c/withwon
git add -n infra | grep -E 'tfstate|\.terraform/|kubeconfig|\.env|\.pem'   # 아무것도 안 나와야 정상
git add infra && git update-index --chmod=+x $(git ls-files -- 'infra/*.sh')
git commit -m "[Chore] 인프라 코드 갱신" && git push -u origin chore/infra/<이름>
```

- `infra/.gitattributes` 가 `.sh` · `.tf` · `.tfvars` · `.py` 를 LF 로 고정한다 (CRLF 면 bash 스크립트가 깨짐)
- **infra 만 바뀐 커밋을 sync 하면 앱 3개가 같은 코드로 다시 배포된다** (GitLab CI 에 경로 조건이 없음) → 앱 변경과 같이 sync 하거나, infra 만 바뀐 상태에선 sync 하지 않는다

## 저장소 코드 옮기기 (repos/ → GitLab)

`repos/` 가 GitLab 저장소별 원본이다. 바뀌면 저장소마다 한 줄로 옮기고, 확인 후 push 한다.

```bash
./scripts/sync-repo.sh agent-tools      # → ~/agent-tools   (zip 기준으로 전부 맞춤, 지운 파일도 반영)
./scripts/sync-repo.sh manifest-repo    # → ~/manifest-repo (없는 파일만 추가, 있는 파일은 그대로)
# 저장소 폴더가 다른 곳이면 두 번째 인자로: ./scripts/sync-repo.sh agent-tools ~/work/agent-tools
```

- 스크립트가 먼저 `git pull` 하고, commit 안 한 변경이 있으면 멈춘다 (내 작업을 덮어쓰지 않게)
- 끝나면 바뀐 파일 목록과 다음 명령(`git commit` → `git push`)을 보여 준다. push 는 직접
- 저장소 폴더가 아직 없으면: `git clone https://gitlab.withwon.site/a3/<이름>.git ~/<이름>`
- 12/06 이전에 받은 폴더는 옛 주소(`gitlab.zmfltmvl.co.kr`)라 `Could not resolve host` → `git -C ~/<이름> remote set-url origin https://gitlab.withwon.site/a3/<이름>.git`
- manifest-repo 는 이미지 태그를 CI 가 바꾸고 인증서 ARN 등 실제 값이 들어 있어서 덮어쓰지 않는다
- app-repo 는 GitHub with-won 이 원본 → 아래 "WITH WON 앱 배포" 참고

---

## WITH WON 앱 배포 (2026-12-06)

팀원은 GitHub `Seunghyun-Jeong/with-won` 에서만 작업한다 (브랜치 → dev). 인프라 담당이 **GitHub dev** 를 GitLab app-repo main 으로 옮겨 배포한다.

| 구성 | 값 |
|---|---|
| 앱 3개 | `relief-backend` (Spring Boot, 카나리) · `relief-customer` (고객 웹, 블루그린) · `relief-employee` (직원 웹, 블루그린) |
| 채널계 | `https://volpino.site` → 공개 ALB (`alb_app`) → 고객 웹 + 고객 API 만 |
| 업무계 | `https://withwon.site` → 허용 IP ALB (`alb_work`, env.tfvars `employee_allowed_cidrs`) → 직원 웹 + 직원 API |
| DB | RDS `withwon` DB, 계정 `withwon_app` (Secrets Manager `a3-dev/db/app`) |
| API 키 | Secrets Manager `a3-dev/relief/backend-api` (JWT 는 자동 생성, CLOVA·Claude 는 사람이 채움) |
| 서류 | S3 `a3-dev-relief-evidence-<계정>` (앱이 받은 증빙) · `a3-dev-relief-samples-<계정>` (시연·과거 사건 원본) |
| 이미지 | ECR `a3-dev-relief-backend` · `-customer` · `-employee` (태그 = 커밋 해시, 덮어쓰기 금지) |
| 증빙 저장 | 백엔드 `S3EvidenceStorage` (`WITHWON_EVIDENCE_STORAGE=s3`) → 파드 재시작·여러 개여도 파일 유지 |
| 상태 확인 | `/actuator/health/liveness`(앱만) · `/readiness`(DB 포함) → probe. 외부(두 도메인)에서 `/actuator` 는 403 |
| 품질 | CI `sonarqube` (경고만) · Trivy CRITICAL 이면 빌드 중단 |

**처음 1회 순서**

1. `./scripts/infra.sh up` (plan 확인 후 yes) → 인증서, 업무 ALB 보안그룹, API 키 금고, S3 2개, ECR, Pod Identity 생성
   → GitLab 도메인을 바꿨다면 이어서 `./scripts/gitlab-url.sh` (external_url 변경, 3~5분 멈춤. 2026-12-06 gitlab.withwon.site 로 이전 완료)
2. API 키 채우기 (JWT 는 이미 있음, 빈 칸만):
   ```bash
   ./scripts/backend-keys.sh          # 하나씩 물어보고 입력값은 화면에 안 보임
   ./scripts/infra.sh up --yes        # 쿠버네티스 Secret 에 반영
   ```
3. manifest-repo 교체: `./scripts/manifest-values.sh --switch` → 확인 후 commit · push
4. 배포 파일(`.gitlab-ci.yml`, Dockerfile 3개)은 with-won 레포에 이미 있음 → 바꿀 때만 with-won 에서 PR (base: dev)
5. GitLab 으로 옮기기: `./scripts/sync-withwon.sh --first` (GitLab main "Allowed to force push" 잠깐 켜고)
6. GitLab CI 변수: `ECR_REGISTRY`, `SONAR_HOST_URL`, `SONAR_TOKEN`, `SBOM_BUCKET`, `MANIFEST_TOKEN` → 파이프라인 재실행

**평소**: 팀이 dev 에 머지하면 `./scripts/sync-withwon.sh` 한 줄 → 파이프라인 → ArgoCD 배포.
- GitHub 머지만으로는 아무것도 안 바뀐다. **배포 시점 = sync 를 친 순간** → 시연 직전엔 sync 하지 않는다
- `./scripts/sync-withwon.sh --check` : 넘어갈 커밋만 보기
- 같은 커밋으로 Run pipeline 다시 돌리면 build 는 "이미 있는 태그 → 빌드 생략"으로 지나간다 (ECR 태그 덮어쓰기 금지)
- 배포 중 새 커밋이 또 들어오면 Rollouts 가 진행 중인 카나리를 멈추고 새 버전으로 처음부터 다시 한다 (정상)
- 진행 확인 (kubectl-argo 플러그인 없이):
  ```bash
  watch -n 5 'kubectl -n relief-app get rollouts; echo; kubectl -n relief-app get analysisrun --sort-by=.metadata.creationTimestamp | tail -3; echo; kubectl -n relief-app get pods -L rollouts-pod-template-hash; echo; kubectl -n argocd get applications'
  kubectl -n relief-app get rollout relief-backend -o jsonpath='{.status.phase}  step={.status.currentStepIndex}/7  canary={.status.canary.weights.canary.weight}%{"\n"}'
  kubectl -n relief-app get rollout relief-backend -o jsonpath='{.spec.template.spec.containers[0].image}{"\n"}'   # 태그 = 배포 중인 커밋
  ```
  `Paused` · ArgoCD `Suspended` 는 분석 · 전환 대기라 정상, `Healthy` 면 끝

**GuardDuty (2026-12-08)**: 위협 탐지(기본 · RDS 로그인 · EKS 감사 · S3) + 심각도 4 이상 A3 리소스 탐지를 A3 Alerts(Slack)로. 20-security 가 만듦. 자세히는 `docs/guardduty/README.md`.
- 12/08 에 우리가 탐지기를 새로 만들었다 (`aws_guardduty_detector.main[0]`) → **탐지기는 계정 · 리전에 1개라 공유 계정 전체를 분석**하고, 비용도 계정 전체 로그 양 기준. 알림만 A3 리소스로 거른다
- EBS 악성코드 검사 · Lambda 네트워크 로그는 AWS 가 만들 때 기본으로 켠 것 (우리 코드는 RDS · EKS · S3 세 개만 관리)
- 처음 30일 무료 체험 → **프로젝트 끝나면 `enable_guardduty = false` 로 끈다** (체험 뒤 계정 전체 분량 과금)
- 다른 계정에서 다시 쓸 때: up 전에 `aws guardduty list-detectors` → 이미 있으면 `guardduty_manage_detector = false`
- Slack 시험: `guardduty_alert_all_resources = true` → apply → 샘플 생성(같은 종류를 다시 만들면 "업데이트"라 늦게 옴, 새 종류로) → 확인 즉시 줄 삭제 · apply

**WAF (2026-12-08)**: 채널·업무 ALB 앞단 웹 방화벽. 20-security 가 만들고(`up` 때 자동) `./scripts/waf-attach.sh` → manifest-repo commit · push 로 연결 (12/08 연결 완료, 이후 up 에서 새 ALB 에도 자동으로 붙음). 처음엔 count(기록만) → 로그 확인 후 block. 자세히는 `docs/waf/README.md`.
- 업무 ALB 는 허용 IP 가 있어도 WAF 를 둔다: 허용된 PC 안의 공격(악성코드 · 내부자) · 직원 로그인 무작위 대입 제한, 비용은 ACL 하나 월 약 $10
- `manifest-values.sh --switch` 를 다시 돌리면 ingress.yaml 이 원본으로 돌아가 WAF 줄이 빠진다 → `waf-attach.sh` 다시
- 연결 확인:
  ```bash
  export AWS_DEFAULT_REGION=ap-northeast-2
  for a in $(aws elbv2 describe-load-balancers --query "LoadBalancers[].LoadBalancerArn" --output text); do
    n=$(aws wafv2 get-web-acl-for-resource --resource-arn "$a" --query WebACL.Name --output text 2>/dev/null)
    [[ "$n" == a3-* ]] && echo "$n ← $a"
  done
  ```

**업무계 허용 IP 바꾸기**: env.tfvars `employee_allowed_cidrs = ["1.2.3.4/32", ...]` → `./scripts/infra.sh up --yes` (1~2분). 비우면 `admin_cidrs` 만.

**값이 어디 있나 (tfvars)**: `env.tfvars` 는 모든 레이어 공통(`-var-file=../env.tfvars`), 각 레이어 `terraform.tfvars` 는 그 레이어 전용(자동으로 읽힘). 이름이 겹치면 env.tfvars 가 이기지만 일부러 안 겹치게 나눴다.
- 한 레이어만 반영: `terraform -chdir=envs/dev/<레이어> apply -var-file=../env.tfvars` (45-platform 은 `infra.sh up` 으로 — 차트 캐시 경로 때문)

---

## 0. 준비물 (WSL)

- Terraform ≥ 1.11 (S3 네이티브 잠금 정식 지원 버전), AWS CLI v2, kubectl, (선택) helm
- 역할 자격증명 (매 터미널). `up` 이 40~50분 걸리므로 세션을 4시간으로 늘려 둔다.
  **순서 주의: IAM 역할 쪽을 먼저 바꾸고 config 를 바꾼다** (반대로 하면 `DurationSeconds exceeds` 에러)
  1. IAM 콘솔 → 역할 `A3_user01-terraform` → 최대 세션 지속 시간 → 4시간
  2. `~/.aws/config` 의 `[profile A3_user01]` 에 `duration_seconds = 14400`
  ```bash
  eval "$(aws configure export-credentials --profile A3_user01 --format env)"
  aws sts get-caller-identity   # assumed-role/A3_user01-terraform 확인
  ```

## 1. 최초 1회 — bootstrap

```bash
cd bootstrap
terraform init && terraform apply
terraform output tfstate_bucket     # → 아래 2단계에 사용
```
- 2026-11-26 부터 bootstrap state 도 S3(`bootstrap/terraform.tfstate`)에 둔다. 로컬 파일을 지켜야 할 필요 없음.
- 버킷이 이미 있으면 `bootstrap/import.tf` 가 기존 버킷을 다시 연결한다 (`terraform init && terraform apply` 그대로).
- state 에는 비밀값이 평문으로 들어가므로 버킷 정책이 **A3 역할(apply 한 역할) + 계정 root 외에는 state 객체 읽기·쓰기를 거부**한다.
  다른 역할이 필요하면 `-var 'extra_state_principal_arns=["arn:aws:iam::<계정>:role/<역할>"]'`.

## 2. 최초 1회 — TODO 채우기

`infra.sh` 는 TODO 가 남아 있으면 실행을 멈춘다.

| 파일 | 값 |
|---|---|
| `envs/dev/backend.hcl` | `bucket` = bootstrap 출력값 |
| `envs/dev/env.tfvars` | `state_bucket`, `domain`(Route 53 에서 구매한 도메인), `admin_cidrs`(내 IP/32) |
| `envs/dev/25-tools/terraform.tfvars` | `gitlab_version`, `runner_version`, `sonarqube_version` (Docker Hub 에서 정확한 태그 확인) |
| `envs/dev/40-eks/terraform.tfvars` | `kubernetes_version` (EKS **표준 지원** 중인 버전) |

## 3. 매일

```bash
eval "$(aws configure export-credentials --profile A3_user01 --format env)"
./scripts/infra.sh up --yes # 아침, 코드 변경 없는 날 (약 40~50분, 확인 없이 진행)
./scripts/infra.sh up       # 아침, 코드 바꾼 다음 날 (레이어마다 plan 확인 후 yes)
./scripts/infra.sh down     # 저녁 (자동 승인, 데이터 유지, 약 25분)
./scripts/infra.sh status   # 지금 과금 중인 리소스 (down 직후 꼭)
./scripts/healthcheck.sh    # 서비스 상태 (up 직후)
```

순서: up = RDS start → 10 → 20 → 25 → 30 → 50 → 40 → 45 → healthcheck
     down = 앱·Ingress·PVC 정리 → 45 destroy → 40 destroy → 25 power=false → 10 power=false → RDS stop → 과금 점검

> 툴 EC2 는 **콘솔이나 CLI 로 끄지 말 것.** `aws_ec2_instance_state` 로만 켜고 끈다.
> 7일 넘게 쉬면 RDS 가 자동으로 켜진다 → 중간에 `down` 한 번 더.

---

## 4. 최초 1회 수동 설정 (첫 `up` 이후)

### 4-1. GitLab (`https://gitlab.<domain>`)

1. `root` 로그인 — 비번:
   ```bash
   aws secretsmanager get-secret-value --secret-id a3-dev/gitlab/root-password --query SecretString --output text
   ```
2. Admin → Settings → General → **Sign-up restrictions**: 회원가입 끄기
3. Admin → Settings → General → **Sign-in restrictions**: 전원 2FA 강제
4. 팀원 계정, 그룹 `a3`, 프로젝트 `app-repo`, `manifest-repo` 생성
5. `./scripts/sync-repo.sh manifest-repo` → `manifest-repo` 에 push (처음 한 번)
   - 빈칸(`ACCOUNT_ID`, `CHANNEL_*`, `WORK_*`)은 `./scripts/manifest-values.sh` 가 terraform output 으로 채운다

### 4-2. GitLab Runner (GitLab 17.0+ 신규 방식)

1. Admin → CI/CD → Runners → **New instance runner** → `glrt-` 토큰 복사
2. 툴 EC2 접속 후 등록 (데이터 디스크에 저장돼 한 번만 하면 됨):
   ```bash
   aws ssm start-session --target "$(terraform -chdir=envs/dev/25-tools output -raw tools_instance_id)"
   sudo docker exec -it gitlab-runner gitlab-runner register --non-interactive \
     --url http://gitlab.a3.internal \
     --clone-url http://gitlab.a3.internal \
     --token glrt-XXXXXXXX \
     --executor docker \
     --docker-image alpine:3 \
     --docker-volumes /var/run/docker.sock:/var/run/docker.sock
   ```

### 4-3. SonarQube (SSM 포트 포워딩)

```bash
aws ssm start-session --target <tools_instance_id> \
  --document-name AWS-StartPortForwardingSession \
  --parameters portNumber=9000,localPortNumber=9000
# 브라우저 http://localhost:9000 → admin/admin → 비번 변경 → My Account → Security → 토큰 발급
```

### 4-4. ArgoCD 저장소 연결 (토큰만 넣으면 나머지는 자동)

1. GitLab `manifest-repo` → Settings → Repository → **Deploy tokens** (read_repository) 발급
2. Secrets Manager 에 저장:
   ```bash
   aws secretsmanager put-secret-value --secret-id a3-dev/argocd/repo \
     --secret-string '{"username":"<deploy-token-username>","password":"<token>"}'
   ```
3. `envs/dev/45-platform/terraform.tfvars` → `enable_argocd_repo = true`
4. 앱 이미지가 ECR 에 올라간 뒤 → `enable_argocd_apps = true`
5. `./scripts/infra.sh up` 다시 실행 (이미 켜진 레이어는 변경 없음으로 지나가고 45-platform 만 반영됨)

> ArgoCD·Grafana 는 **UI 에서 설정을 바꾸지 않는다.** 클러스터가 매일 지워져 사라진다.

### 4-5. CI (app-repo)

1. `.gitlab-ci.yml`·Dockerfile 은 GitHub with-won 에 있다 → `./scripts/sync-withwon.sh` 로 app-repo 에 들어옴
2. `manifest-repo` → Project access token (write_repository) 발급
3. app-repo → Settings → CI/CD → Variables

   | Key | 값 | 표시 |
   |---|---|---|
   | `ECR_REGISTRY` | `<계정>.dkr.ecr.ap-northeast-2.amazonaws.com` | Visible |
   | `MANIFEST_TOKEN` | 2번 토큰 | Masked · Protected |
   | `SONAR_HOST_URL` | `http://gitlab.a3.internal:9000` | Visible |
   | `SONAR_TOKEN` | SonarQube → My Account → Security → **Global Analysis Token** | Masked · Protected |
   | `SBOM_BUCKET` | `terraform -chdir=envs/dev/30-data output -raw sbom_bucket` | Visible |
4. SonarQube admin 비번을 잊으면: 툴 EC2 → `sudo docker exec -it sonarqube-db psql -U sonar -d sonar` → 공식 문서의 admin 초기화 SQL (→ admin/admin, 로그인 때 새 비번)

### 접속 정리

관리 화면은 한 번에 연다 (전부 내 PC localhost 로만 연결, 외부 공개 없음):

```bash
./scripts/ui.sh          # ArgoCD·Grafana·SonarQube·로그·알림·배포(Rollouts)·메시(Kiali) 연결 (백그라운드)
./scripts/ui.sh pw       # ArgoCD·Grafana·OpenSearch admin 비밀번호 (화면에만, 채팅·Git 에 붙이지 말 것)
./scripts/ui.sh stop     # 연결 닫기
```

| 대상 | 주소 | 비고 |
|---|---|---|
| 고객 웹 (채널계) | `https://volpino.site` | 공개 |
| 직원 웹 (업무계) | `https://withwon.site` | `employee_allowed_cidrs` (비면 admin_cidrs) 만 |
| GitLab | `https://gitlab.<domain>` | |
| ArgoCD | http://localhost:18080 | admin |
| Grafana | http://localhost:13000 | admin. 홈 = **A3 한눈에 보기** |
| SonarQube | http://localhost:19000 | 툴 EC2 를 SSM 으로 연결 |
| 로그 (OpenSearch Dashboards) | http://localhost:15601 | admin. 로그 EC2 를 SSM 으로 연결 |
| 알림 (Alertmanager) | http://localhost:19093 | 지금 울리는 알림, 묵음(Silence) |
| 배포 (Argo Rollouts) | http://localhost:13100 | 카나리·블루그린 진행, promote / abort |
| 메시 (Kiali) | http://localhost:20001/kiali | Istio 서비스 그래프·mTLS·트래픽. 로그인 없음, 읽기 전용 |
| 툴 서버 쉘 | `aws ssm start-session --target <tools_instance_id>` | |
| 로그 서버 쉘 | `aws ssm start-session --target <logs_instance_id>` | |

AWS 세션이 만료되면 연결이 끊긴다 → 세션 다시 받고 `./scripts/ui.sh` 한 번 더.

#### 실제 화면 (2026-12-07 캡처)

| GitLab CI 파이프라인 | SonarQube 품질 게이트 |
|---|---|
| <img src="docs/screenshots/gitlab-pipeline.png" width="440"> | <img src="docs/screenshots/sonarqube-overview.png" width="440"> |
| test → quality → build → deploy 4단계, 8개 잡 통과 (#23) | 게이트 실패는 경고만 (`allow_failure`) → 배포는 계속 |
| **ArgoCD (relief-app)** | **Argo Rollouts** |
| <img src="docs/screenshots/argocd-relief-app.png" width="440"> | <img src="docs/screenshots/argo-rollouts.png" width="440"> |
| manifest-repo 커밋(이미지 태그) 기준 Synced · Healthy, 자동 동기화 | backend 카나리(가중치 100 완료) · customer · employee 블루그린 |
| **Kiali (서비스 메시)** | **Grafana "A3 한눈에 보기"** |
| <img src="docs/screenshots/kiali-graph.png" width="440"> | <img src="docs/screenshots/grafana-overview.png" width="440"> |
| 입구 게이트웨이 → 프론트 · backend(stable/canary) 트래픽, mTLS | 앱 파드 Ready · 문제 파드 · 노드 · CPU · 메모리 · ArgoCD 상태 |
| **Grafana AWS 줄 (CloudWatch)** | **Grafana 알림 · 오토스케일 · 로그 수집** |
| <img src="docs/screenshots/grafana-aws.png" width="440"> | <img src="docs/screenshots/grafana-alerts-autoscale.png" width="440"> |
| ALB 요청 · 5xx · 응답시간, RDS CPU · 연결 · 디스크, 툴 서버 CPU | 울리는 알림, Pending 파드, 노드 수, HPA 현재/최대, Fluent Bit 전송량 |

- 파란 점선 = ArgoCD 배포 시점 (Grafana 주석)
- 캡처는 개인정보 · 공인 IP 가 없는 화면만 골랐다 (OpenSearch 로그 화면은 접속자 공인 IP 가 보여 제외)

#### Grafana 메인 대시보드 "A3 한눈에 보기"

`envs/dev/45-platform/dashboards/a3-overview.json.tftpl` → ConfigMap → Grafana 사이드카가 자동 로드 (UI 에서 만든 대시보드는 매일 사라지므로 코드로 관리).

| 줄 | 내용 | 데이터 |
|---|---|---|
| 한눈에 보기 | 앱 파드 Ready, 문제 파드, 재시작, 노드, CPU·메모리 | Prometheus |
| 배포 · 앱 상태 | ArgoCD Sync/Health, 앱 파드 목록(Ready·재시작) | Prometheus (ArgoCD 메트릭) |
| AWS | 앱 요청 수·5xx·응답시간(ALB), RDS CPU·연결·디스크, 툴 서버 CPU | CloudWatch (Grafana Pod Identity, 읽기 전용) |
| 앱 리소스 · 클러스터 | 파드별·노드별·네임스페이스별 CPU·메모리 | Prometheus |
| 알림 · 오토스케일 · 로그 수집 | 울리는 알림, Pending 파드, 노드 수, HPA 현재/최대, Fluent Bit 전송량·실패 | Prometheus |

그래프 위 파란 세로선 = ArgoCD 배포 시점. 대시보드 상단 링크로 앱·GitLab·ArgoCD·SonarQube·로그 이동.

#### 로그 · 오토스케일 · 알림 (2026-11-25 추가)

```
앱 파드 ─┬─ 지표 ─▶ Prometheus ─▶ Grafana (모니터링)      ─▶ Alertmanager ─▶ Slack (A3 Alerts)
         └─ 로그 ─▶ Fluent Bit ─[개인정보 마스킹]─▶ 로그 EC2: OpenSearch ─▶ OpenSearch Dashboards (로그 전용)
```

- **로그**: Fluent Bit(노드마다 1개)이 relief-app·secops(·agent) 로그를 모아 **개인정보(주민번호·카드·휴대폰·계좌)를 가린 뒤** 로그 EC2 의 OpenSearch 로 보낸다.
  - 로그 EC2 는 매일 stop/start, 데이터 EBS 는 영구 → 클러스터를 지워도 로그는 30일 보관 (ISM 자동 삭제).
  - Dashboards → Discover → 저장된 검색 **"A3 에러 로그"**, **"A3 개인정보 마스킹된 로그"**.
  - 첫 부팅 설정이 실패하면: 로그 서버 SSM 접속 → `sudo /opt/logs/bootstrap.sh` (다시 돌려도 안전).
- **오토스케일**: metrics-server + HPA(manifest-repo `apps/relief-app/hpa.yaml`, CPU 70%, 파드 2~4) + Cluster Autoscaler(노드 2~4).
  - backend 는 늘릴 때 1분 지켜보고 1개씩 (JVM 기동 순간 CPU 에 속아 6개까지 늘던 문제, 2026-12-05)
- **알림**: `alerts/a3-rules.yaml` 25개 규칙. 채널 연결은 웹훅을 Secrets Manager 에 넣고 `enable_alert_webhook = true`:
  ```bash
  aws secretsmanager put-secret-value --secret-id a3-dev/alertmanager/webhook --secret-string '<Slack 웹훅 URL>'
  ```
  - 같은 웹훅을 GuardDuty 알림(EventBridge API 목적지)도 쓴다 → Slack A3 Alerts 한 채널로 모임 (클러스터가 꺼져도 GuardDuty 알림은 옴)

시연용 명령:

```bash
# HPA: 백엔드에 부하 → 1~2분 뒤 파드 수 증가 (kubectl get hpa -n relief-app -w)
#   Istio 접근 정책상 backend 는 입구 게이트웨이를 거친 요청만 받으므로 게이트웨이 주소로 보낸다
kubectl -n relief-app run load --rm -it --image=busybox:1.37 --restart=Never -- \
  sh -c 'while true; do wget -q -O- --header "Host: withwon.site" http://relief-gateway-istio/api/v1/auth/employee/login >/dev/null 2>&1; done'

# Cluster Autoscaler: 자리가 없는 파드를 만들어 노드를 늘림(최대 4) → 지우면 5분 뒤 2대로
kubectl -n relief-app create deployment ca-test --image=registry.k8s.io/pause:3.10 --replicas=3
kubectl -n relief-app set resources deployment ca-test --requests=cpu=1
kubectl get nodes -w            # 끝나면: kubectl -n relief-app delete deployment ca-test

# 개인정보 마스킹: 아래 로그를 찍고 Dashboards 에서 pii_masked:true 검색
kubectl -n relief-app run pii-test --rm -it --image=busybox:1.37 --restart=Never -- \
  sh -c 'echo "test rrn 900101-1234567 card 1234-5678-9012-3456 phone 010-1234-5678"; sleep 5'
```

#### 서비스 메시 · 점진 배포 (2026-11-26 추가)

```
volpino.site ─▶ 채널 ALB(TLS) ─┐                       ┌─ /api (고객·인증) ─▶ backend stable / canary
                               ├─▶ 입구 게이트웨이(Envoy)┤     가중치는 Argo Rollouts 가 10→30→60→100
withwon.site ─▶ 업무 ALB(TLS, ─┘   (호스트별 라우팅)     ├─ /api (직원)·Swagger ─▶ 업무 도메인만 (채널 도메인은 403)
               허용 IP 만)                              ├─ /  ─▶ customer 웹 (volpino) · employee 웹 (withwon), 블루그린
                                                        └─ /actuator ─▶ 403 (두 도메인 모두)
          ztunnel(노드마다 1개)이 모든 파드 간 통신을 자동 mTLS
```

- **Istio ambient** (사이드카 없음): 앱 파드는 그대로, 네임스페이스 라벨만으로 메시 편입 → PSA baseline 유지, 파드당 추가 리소스 없음.
  - `relief-app` mTLS **STRICT** (평문 거부), 접근 정책: customer·employee·backend ← 게이트웨이만.
  - 업무용 AI 에이전트(agent)는 2026-12-06 삭제 → AI 는 백엔드 안에서 외부 API(CLOVA·Claude) 호출.
    `agent` 네임스페이스는 로컬 LLM(vLLM, 지금 꺼짐) 용으로 남김. waypoint 는 `enable_llm` 일 때만 뜬다 (지금은 안 뜸)
  - 인프라 쪽 메시 설정(게이트웨이·waypoint·mTLS·정책)은 `45-platform/charts/a3-mesh`, 앱 쪽(Rollout·HTTPRoute)은 manifest-repo.
- **Argo Rollouts**: manifest-repo 의 `rollout-*.yaml` 이 기존 Deployment 를 참조(workloadRef) → **GitLab CI 는 변경 없음**. 이미지 태그가 바뀌면 자동으로:
  - backend 카나리, 매 1분 canary 5xx 비율 검사(Istio 지표) → 5% 넘으면 자동 롤백 + Slack(`A3RolloutDegraded`)
  - customer·employee 블루그린 (2분 미리보기 → 자동 전환)
  - 새 버전이 10분 안에 Ready 안 되면 자동 중단 (`progressDeadlineAbort`)
- Argo CD 는 Rollouts 가 배포 중 바꾸는 값(HTTPRoute 가중치·서비스 selector·Deployment replicas)을 무시하도록 설정됨 (`argocd.tf` ignoreDifferences).
- 끄기: `45-platform/terraform.tfvars` 의 `enable_istio` / `enable_argo_rollouts` / `enable_kiali`.
  **Istio 를 끄면 manifest-repo 의 ingress.yaml 도 게이트웨이 → 서비스 직접 연결로 되돌려야 한다.**

시연용 명령:

```bash
# (선택) CLI 플러그인: https://github.com/argoproj/argo-rollouts/releases 의 kubectl-argo-rollouts-linux-amd64 (v1.10.2)
kubectl argo rollouts get rollout relief-backend -n relief-app -w     # 단계·가중치 실시간 (또는 localhost:13100)

# 카나리 진행 보기: GitLab 에서 backend 커밋 → CI 가 이미지 태그 변경 → 대시보드에서 10% → 30% → 60% → 100%
# 수동 조작
kubectl argo rollouts promote relief-backend -n relief-app             # 다음 단계로 바로
kubectl argo rollouts abort   relief-backend -n relief-app             # 즉시 중단·이전 버전으로
kubectl argo rollouts undo    relief-customer -n relief-app            # 블루그린 직전 버전으로

# 블루그린 미리보기 (전환 전 2분 동안)
curl -s -H 'x-a3-preview: true' https://volpino.site/ | head

# 접근 정책: 게이트웨이가 아닌 파드(기본 서비스계정)에서 backend 직접 호출 → 거부(연결 끊김)
kubectl -n relief-app run authz-test --rm -it --image=busybox:1.37 --restart=Never -- \
  wget -qO- -T 3 http://relief-backend:8080/api/v1/auth/customer/login

# 호스트 분리: 채널 도메인으로 직원 API → 403, 업무 도메인 → 401(로그인 필요)
curl -s -o /dev/null -w "%{http_code}\n" https://volpino.site/api/v1/employee/incidents
curl -s -o /dev/null -w "%{http_code}\n" https://withwon.site/api/v1/employee/incidents

# mTLS 확인: Kiali → Graph → Namespace relief-app → Display: Security 체크 → 화살표에 자물쇠
```

#### 에이전트 LLM (Bedrock 서버리스) · SBOM 사전 작업 (2026-11-30 추가)

```
보안 에이전트 파드 (SA secops/sbom-agent, Pod Identity)
  └─ VPC 엔드포인트 bedrock-runtime (NAT 안 거침) → Bedrock 추론 프로필
       main = Nova 2 Lite (global 프로필, 수집·분류·요약) / sub = Nova Pro (apac 프로필, P1·P2 조치 가이드)
       Claude 승인 후 Haiku 5.5 / Sonnet 5.5 (global 추론 프로필)로 교체 예정
       모델 ID: 40-eks bedrock_models → ConfigMap secops/a3-llm-config (LLM_MAIN_MODEL, LLM_SUB_MODEL)
CI 빌드 → Trivy CycloneDX SBOM → S3(sbom 버킷, KMS) ─┐
45-platform 자산 목록 ConfigMap (a3-asset-inventory) ─┴→ repos/agent-tools/a3sbom (OSV·KEV·EPSS 대조) → 에이전트
```

- 왜 Bedrock: GPU 한도(G 인스턴스) 0 + 토큰당 과금이라 사용량 적은 개발 단계에 가장 쌈. 키·토큰 없이 IAM 으로만 호출
- 보내는 것: CVE 공개 정보 + 패키지 이름·버전만. SBOM 원본·내부 주소는 보내지 않는다
- 권한: 에이전트 역할은 `bedrock_models` 에 적은 추론 프로필로만 `InvokeModel` 가능 (`40-eks/bedrock.tf`)
- 모델 바꾸기: `40-eks/terraform.tfvars` 의 `bedrock_models` 수정 → 40-eks, 45-platform apply
  ```bash
  aws bedrock list-inference-profiles --region ap-northeast-2 \
    --query "inferenceProfileSummaries[].inferenceProfileId" --output text | tr '\t' '\n'
  aws bedrock get-foundation-model-availability --region ap-northeast-2 --model-id <모델ID>   # agree·entitle 둘 다 AVAILABLE 이어야 호출됨
  ```
- 확인: `./scripts/bedrock-check.sh` (허용 모델 응답 + 허용 안 한 모델 AccessDenied)
- 에이전트 Deployment 에 `envFrom: [{ configMapRef: { name: a3-llm-config } }]`
- 비용: 쓴 토큰만큼 + VPC 엔드포인트(AZ당 시간 과금, down 때 같이 삭제)
- Claude 사용 전제: 계정 1회 FTU 폼(Anthropic 사용 목적) 제출 + 모델별 첫 호출 시 약관 동의 → 매니저 승인 후 진행
  ```bash
  aws bedrock get-use-case-for-model-access --region ap-northeast-2          # 폼 제출 여부
  aws bedrock get-foundation-model-availability --region ap-northeast-2 \
    --model-id anthropic.claude-haiku-5-5 --query agreementAvailability.status  # AVAILABLE 이어야 함
  ```
- 승인되면 tfvars 주석의 Claude 두 줄로 바꾸고 40-eks, 45-platform apply

로컬 LLM(vLLM, GPU 노드) 코드는 남겨 둠 — 한도 받으면 `40-eks enable_gpu_node = true`, `45-platform enable_llm = true`
- 한도 확인: `aws service-quotas get-service-quota --region ap-northeast-2 --service-code ec2 --quota-code L-DB2E81BA --query 'Quota.Value'` (4 이상 필요)
- SBOM: CI 그룹 변수 `SBOM_BUCKET` = `terraform -chdir=envs/dev/30-data output -raw sbom_bucket` → 이후 빌드부터 업로드
- 대조 툴킷: `repos/agent-tools/a3sbom/README.md`

---

#### 보안 에이전트 (SBOM 취약점 → Slack 승인 → 자동 수정 MR) (2026-12-01 추가)

```
CI 빌드 → SBOM(S3) ──(S3 이벤트 → SQS)──┐        주기(60분) 검사: 새로 공개된 CVE
45-platform 자산 목록 ConfigMap ────────┴→ secops/sbom-agent (LangGraph)
   collect(a3sbom: OSV·KEV·EPSS) → diff(새 건·해결 건) → triage(LLM main 요약)
   → plan(자동수정/안내) → open_mrs(app-repo 에 수정 MR) → guide(LLM sub 조치 절차) → notify(Slack)
Slack [Accept] (CI 통과 후에만, 승인자만) → MR 머지 → CI → ArgoCD → Rollouts 카나리 → 새 SBOM → "해결 확인"
Grafana "A3 보안 (SBOM 취약점)" — 우선순위별 현황 · Accept 대기 · 해결 시간 · LLM 토큰
```

- 자동 수정 (MR): 앱 이미지의 라이브러리(pom.xml · build.gradle · package.json · requirements.txt), OS 패키지(Dockerfile 베이스 새로 받기)
- 안내만: 플랫폼(Istio·ArgoCD 등 Terraform), 툴 서버, 메이저 업데이트, 수정 버전 없음, lock 파일 있는 npm
- 네트워크: 들어오는 요청 없음 (Slack Socket Mode · SQS 롱 폴링) → 인그레스·메시 불필요, PSA restricted
- 권한: 40-eks `secops_pod_identity` (SBOM 읽기 · state/ 쓰기 · 큐 · 비밀 1개) + `bedrock.tf` (지정 모델만)
- LLM 에 보내는 것: CVE 공개 정보 + 패키지 이름·버전 + 자산 역할(backend 앱 등)만

**처음 한 번 설정**
1. Slack 앱 (api.slack.com/apps → Create New App → 워크스페이스 선택)
   - Socket Mode 켜기 → App-Level Token 발급 (`connections:write`) = `xapp-...`
   - Interactivity & Shortcuts 켜기 (Socket Mode 라 Request URL 불필요)
   - OAuth & Permissions → Bot Token Scopes: `chat:write` → Install to Workspace = `xoxb-...`
   - 알림 채널에 봇 초대 (`/invite @앱이름`), 채널 ID 복사 (채널 정보 맨 아래 `C0...`)
   - 내 Slack 멤버 ID 복사 (프로필 → ⋮ → 멤버 ID 복사 `U0...`) → 승인자
2. GitLab app-repo → Settings → Access tokens → 이름 `a3-secops`, 역할 Developer, 범위 `api` → `glpat-...`
   - 기본 브랜치 보호 설정에서 Developer 머지 허용이 필요 (안 되면 Maintainer 로 발급)
3. 비밀 저장 (값은 화면·히스토리에 안 남게 read -s)
   ```bash
   read -s -p "slack bot (xoxb): " BOT; echo; read -s -p "slack app (xapp): " APP; echo
   read -s -p "gitlab (glpat): " GLT; echo; read -p "채널 ID (C0..): " CH; read -p "승인자 ID (U0.., 쉼표): " APR
   aws secretsmanager create-secret --region ap-northeast-2 --name a3-dev/secops/agent \
     --tags Key=Team,Value=A3 \
     --secret-string "$(jq -n --arg b "$BOT" --arg a "$APP" --arg g "$GLT" --arg c "$CH" --arg u "$APR" \
        '{slack_bot_token:$b, slack_app_token:$a, gitlab_token:$g, slack_channel_id:$c, slack_approvers:$u}')"
   unset BOT APP GLT
   # 바꿀 때: put-secret-value --secret-id a3-dev/secops/agent --secret-string ... → kubectl -n secops rollout restart deploy/sbom-agent
   ```
4. `./scripts/sync-repo.sh manifest-repo` → `apps/secops/sbom-agent.yaml` 이 추가됨 → push
5. GitLab 에 `a3/agent-tools` 프로젝트 만들고 `./scripts/sync-repo.sh agent-tools` → push
   - **먼저** agent-tools → Settings → CI/CD → Variables 에 `MANIFEST_TOKEN` (Masked·Protected) 추가
     — manifest-repo → Settings → Access tokens 에서 만든 토큰 (write_repository). 없으면 update-manifest 단계가 아예 안 생긴다
   - CI: test → build(ECR `a3-dev-secops-agent:<SHA>`) → update-manifest(manifest-repo 태그 수정) → ArgoCD 가 배포
   - 이후 코드 수정은 push 만 하면 자동 배포 (tfvars 수정 불필요)
   - 같은 커밋으로 파이프라인을 다시 돌리면 build 가 실패한다 (ECR 태그 덮어쓰기 금지) → 작은 커밋을 새로 push
6. 처음엔 `45-platform/terraform.tfvars` 의 `secops_dry_run = true` (알림만) → 흐름 확인 후 false → apply → `kubectl -n secops rollout restart deploy/sbom-agent`

**확인**
```bash
kubectl -n secops logs deploy/sbom-agent -f          # 검사: 부품 N개 · 변화: 새 N · 해결 N
./scripts/bedrock-check.sh                            # 같은 권한으로 Bedrock 호출
aws s3 cp s3://$(terraform -chdir=envs/dev/30-data output -raw sbom_bucket)/state/secops.json - | jq '.groups | length'
```
- 대시보드: `./scripts/ui.sh` → http://localhost:13000/d/a3-security
- 기준선 다시 잡기(상태 초기화)는 **down 상태에서** `aws s3 rm .../state/secops.json` 후 up. 에이전트가 1분마다 상태를 저장하므로 떠 있는 동안 지우면 다시 생긴다
- 알림 규칙: A3SecopsAgentDown · A3SecopsScanFailing · A3SecopsScanStale · A3SecopsP1Unresolved
- 코드·테스트: `repos/agent-tools/secops-agent/README.md`

## 5. 처음 돌릴 때 확인할 것 (실제 실행으로만 검증 가능)

2026-11-23 첫 실행으로 전 레이어 up/down 검증 완료. 아래는 남은 확인 항목.

1. **레이어마다 `terraform init && terraform validate` 먼저.**
   - `40-eks`: `terraform-aws-modules/eks` **v21** 입력명(`name`, `kubernetes_version`, `addons`, `encryption_config` 등)과
     `eks-pod-identity` **v2** 입력명은 버전에 따라 다를 수 있다. 에러가 나면 Registry 의 해당 버전 예제에 맞춘다.
   - `45-platform`: helm provider **v3** 문법(`kubernetes = { ... }`). v2 를 쓰면 블록 문법으로 바꿔야 한다.
2. **GitLab 내부 clone**: ArgoCD·Runner 가 `http://gitlab.a3.internal/...` 로 clone 되는지.
   (GitLab 의 external_url 은 https 공개 주소라, 안 되면 Runner `clone_url`·ArgoCD 저장소 URL 을 조정)
3. **CloudTrail**: 아카데미 계정에 이미 트레일이 있으면 `enable_cloudtrail = false` (두 번째부터 유료).
4. **첫 주 비용**: 비용 탐색기에서 `Team=A3` 태그로 실제 청구액 확인.
5. **down 직후 `status`**: 과금 리소스가 0 인지 확인.

### 문제 해결 (2026-11-23 첫 실행에서 실제로 겪은 것)
- `Error locating chart ... github.com/.../releases/download/... : 618` (up·down 둘 다): GitHub 차트 다운로드가 잠깐 막힘. `infra.sh` 가 `scripts/fetch-charts.sh` 로 차트를 재시도하며 `~/.cache/a3-helm-charts` 에 받아 두고, 45-platform 은 캐시가 있으면 로컬 .tgz 를 쓴다(charts.tf). 캐시가 다 찰 때까지 `./scripts/fetch-charts.sh` 를 몇 번 돌린 뒤 다시 실행 (2026-12-01)
- `failed calling webhook "mservice.elbv2.k8s.aws" ... no endpoints available` (istiod·argo-rollouts): LB Controller 웹훅이 뜨기 전에 설치됨 → 그대로 `infra.sh up --yes` 다시 실행. 설치 순서 고정함 (2026-12-01)

| 증상 | 원인 | 해결 |
|---|---|---|
| `ExpiredToken` 로 중간에 멈춤 | MFA 세션 만료 | `eval ...` 다시 → `up`/`down` 다시 (만든 건 건너뜀). 세션 4시간 설정 권장 |
| `Error acquiring the state lock` | 만료로 S3 잠금 파일이 남음 | `aws s3 rm s3://<버킷>/dev/<레이어>/terraform.tfstate.tflock` (혼자 쓸 때만) |
| `errored.tfstate` 생성 | 결과를 S3 에 못 씀 | 해당 레이어에서 `terraform state push errored.tfstate` → 확인 후 파일 삭제 (비밀값 포함) |
| helm 릴리스 `pending-install` 로 남음 | 설치 도중 끊김 | `helm uninstall <이름> -n <ns> --wait` → 해당 레이어 apply |
| 모니터링 설치가 안 끝남 | node-exporter 가 PSA baseline 에 막힘 | monitoring 네임스페이스만 privileged (코드 반영됨) |
| `DurationSeconds exceeds the MaxSessionDuration` | config 를 역할보다 먼저 4시간으로 | IAM 역할 최대 세션을 먼저 4시간으로 |
| `invalid MFA one time pass code` | 같은 OTP 재사용 | 숫자가 바뀐 뒤 새 코드로 |
| up 후 앱 도메인 접속 안 됨 (구글 DNS 도 응답 없음) | 앱 A/AAAA 가 지워진 옛 ALB 를 가리킴 + ExternalDNS 소유권 TXT 없음 → ExternalDNS 가 안 고침 | `infra.sh` 가 down·up 때 자동 정리 (2026-12-06). 수동: 루트 A/AAAA 삭제 → 1분 뒤 ExternalDNS 가 새로 만듦. 내 PC 는 `ipconfig /flushdns` |
| 카나리가 100% 에서 멈춤 | HPA 가 JVM 기동 CPU 에 속아 파드를 늘림 → 노드 부족으로 Pending | HPA 증설 속도 제한 + 노드 최대 4 (2026-12-06) |
| CI build `no space left on device` | Runner(툴 EC2) 디스크에 이미지·빌드 캐시 누적 | 잡 after_script 정리 + SSM 6시간마다 Docker 정리 (25-tools) |
| CI build Trivy 에서 실패 | 런타임 이미지에 CRITICAL 취약점 (nginx 이미지·npm 동봉 패키지) | with-won Dockerfile: 고객 웹 Alpine nginx, 직원 웹 런타임에서 npm 제거 |
| CI build `tag ... is immutable` | 같은 커밋으로 파이프라인 재실행 | `.gitlab-ci.yml` 이 이미 있는 태그면 빌드 생략 (with-won PR) |
| 45-platform plan 에 helm 14개 변경 | `infra.sh` 없이 `tf_apply` 만 실행 → 차트 캐시 경로 빠짐 | `infra.sh up` 으로 실행하거나 `TF_VAR_chart_cache_dir=$HOME/.cache/a3-helm-charts` 붙이기 |
| `git pull` 에서 `Could not resolve host: gitlab.zmfltmvl.co.kr` | 12/06 GitLab 도메인 이전 전에 받은 폴더 | `git remote set-url origin https://gitlab.withwon.site/a3/<이름>.git` (2026-12-08) |
| 직접 친 aws 명령이 `NoRegion` | 셸에 리전 없음 (스크립트는 안에서 지정) | `export AWS_DEFAULT_REGION=ap-northeast-2` (`~/.bashrc` 에 넣어 두기) |
| GuardDuty 샘플 탐지가 Slack 에 안 옴 | 샘플 리소스 이름이 `GeneratedFinding...` 라 A3 거르기에 막힘 · 같은 종류 재생성은 "업데이트"(기본 6시간 뒤 전송) | 위 "GuardDuty" 의 시험 방법대로 거르기를 잠깐 끄고 새 종류로 |
| WAF apply 실패 (description) | WAF 설명 문자열에 괄호 사용 불가 | 괄호 없는 설명 (코드 반영됨, 2026-12-08) |

## DB 접속

- **2026-12-08 부터 PC 직접 접속은 닫혀 있다** (`30-data` `db_dev_public = false`, `20-security` `db_dev_cidrs = []`) → RDS 는 비공개 Data 서브넷, 앱(App 서브넷)만 3306
- 로컬 개발용 DB 는 각자 준비.
- 잠깐 다시 열어야 할 때 (개발 기간 방식, TLS 필수 · `withwon_app` 계정 · DB `withwon`):
  1. `20-security` `db_dev_cidrs = ["<내 IP>/32"]` → apply (전체 `0.0.0.0/0` 은 쓰지 않는다 — 12/07 무작위 대입 514회)
  2. `30-data` `db_dev_public = true` → apply (DB 가 공개 서브넷으로 옮겨지며 몇 분 modifying)
  3. 끝나면 둘 다 되돌리기. **30-data plan 에 `aws_db_instance` 가 `-/+ replace` 로 나오면 절대 yes 하지 않는다** (in-place 여야 정상)
- 조회 전용 점검: `./scripts/db-check.sh` (접속 가능한 위치에서만)

## 보안 마감 (발표 전 · 후)

| 항목 | 상태 | 할 일 |
|---|---|---|
| RDS 공개 | ✅ 12/08 닫음 | — |
| GitLab 입구 | 아카데미 IP 만 | 발표 뒤 `[]` → SSM 으로만 |
| 업무 ALB | `employee_allowed_cidrs` 확인 | 시연 때 넓혔다면 발표 뒤 `[]` |
| GitLab 2FA | 설정됨 (4-1) | 전원 적용됐는지 Admin → Users 에서 확인 |
| WAF | 두 ALB 연결, count | 시연 흐름 로그 확인 → block 여부 결정 (`docs/waf/README.md`) |
| GuardDuty | 동작 확인 | 프로젝트 종료 시 `enable_guardduty = false` |
| WAF 비용 | down 중에도 하루 약 $0.66 | 프로젝트 종료 시 `waf-attach.sh --detach` → push → 반영 뒤 `waf.tf` 삭제 → 20-security apply (docs/waf) |

## 6. 운영 전환 스위치 (코드 수정 없이 값만)

| 파일 | 변수 | dev | 운영 |
|---|---|---|---|
| env.tfvars | `ha` | **true (현재)** | true — 켜면 아래 두 줄을 덮어씀 |
| 30-data | `rds_multi_az` | false (ha=true 라 실제는 Multi-AZ) | true |
| 10-network | `nat_per_az` | false (ha=true 라 실제는 NAT 2개) | true |
| 20-security | `gitlab_allowed_cidrs` | 아카데미 IP (12/08, 레포 사본은 []) | [] (SSM 전용) |
| env.tfvars | `admin_cidrs` | 내 IP (레포 사본은 []) | 운영자 IP / VPN |
| 30-data | `db_dev_public` | **false (12/08 닫음)** | false |
| 20-security | `db_dev_cidrs` | **[] (12/08 닫음)** | [] |
| env.tfvars | `employee_allowed_cidrs` | [] (= admin_cidrs). 시연 때만 잠깐 넓힘 | 은행 업무망 IP |
| 20-security | `waf_mode` | count (기록만) | block |
| 20-security | `enable_guardduty` | true (체험 기간) | true (운영) / 프로젝트 종료 시 false |

prod 환경은 `envs/dev` 를 `envs/prod` 로 복사 → CIDR `10.20.0.0/16`, `env = "prod"`, backend key 를 `prod/...` 로.

## 고가용성 (Multi-AZ) 모드

**현재 설정: `ha = true` (envs/dev/env.tfvars)** → 아래 표의 오른쪽 칸이 지금 상태다 (NAT 2개, RDS Multi-AZ).

| 구분 | 개발 절약 모드 (`ha = false`) | 운영·발표 (`ha = true`, **현재**) |
|---|---|---|
| NAT | 1개 (2a) | AZ 마다 1개 |
| RDS | Single-AZ | Multi-AZ (2c 대기 DB, 동기 복제, 장애 시 1~2분 자동 전환) |
| 입구 게이트웨이 (LLM 켜면 waypoint 도) | 2개, 서로 다른 노드 | 동일 |
| backend·customer·employee | 최소 2개, 서로 다른 노드 + AZ 분산 | 동일 |
| EKS 노드 | 2a·2c 에 1대씩 (Cluster Autoscaler) | 동일 |

바꾸기: `envs/dev/env.tfvars` 의 `ha` 값 → `./scripts/infra.sh up`
(RDS 전환은 무중단, 10~30분. false 로 끄면 Single-AZ + NAT 1개로 돌아가고 비용이 줄어든다)

한 AZ 에만 있는 것 (서비스 경로 아님): 툴 EC2(GitLab·Runner), 로그 EC2(OpenSearch), Prometheus 디스크(EBS)
→ 해당 AZ 장애 시 CI/CD·로그·지표만 멈추고 사용자 서비스는 유지

파드 분산(topologySpreadConstraints)은 manifest-repo `apps/relief-app/*.yaml` 에 이미 들어 있다.