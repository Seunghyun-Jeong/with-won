# 인프라 구축 명세 — 자동화 vs 수동 설정

> 작성일: 2026-11-23 · 대상: A3팀 보이스피싱 피해구제 심사 시스템 (dev 환경, MVP)
> 범위: 최소 기능 연동 (EKS + ArgoCD + GitLab CI + ECR + RDS). 제로트러스트·Multi-AZ·환경 분리는 변수와 구조만 열어둠.

---

## 0. 한눈에 보기

- **자동**: 다시 만들어도 똑같아야 하는 것. 서버, 네트워크, 보안그룹, 클러스터, 플랫폼 설치, **클러스터 안의 모든 설정**.
- **수동 (최초 1회)**: 사람만 할 수 있는 것. 도메인 구매, 계정·비밀번호·토큰 발급, MFA 등록. 결과는 **영구 디스크나 Secrets Manager에 저장**해서 다시 할 일이 없게 함.
- **매일 사람이 하는 일**: 명령어 2줄 (`infra.sh up` / `down`)과 결과 확인뿐.

### 가장 중요한 원칙

> **EKS는 매일 지워진다. 그래서 클러스터 안에서 손으로 한 설정은 다음 날 전부 사라진다.**
> ArgoCD·Grafana 비밀번호, 저장소 연결, Application 등록은 **반드시 코드(Helm values, 매니페스트)로 자동화**한다.
> 손으로 하는 설정은 **매일 꺼지지 않는 곳**(툴 EC2의 데이터 디스크, RDS, Secrets Manager)에만 둔다.

---

## 1. 전체 구성

| 구성 | 위치 | 매일 저녁 |
|---|---|---|
| 프론트엔드, 백엔드 API | EKS `relief-app` ns (파드) | 클러스터째 삭제 → 아침에 ArgoCD가 재배포 |
| AI 에이전트 | EKS `agent` ns (파드) | 위와 동일 |
| ArgoCD | EKS `argocd` ns | 위와 동일 |
| Prometheus · Grafana | EKS `monitoring` ns | 위와 동일 |
| GitLab CE · Runner · SonarQube | 툴 EC2 (private, Docker Compose) | **stop** (데이터 EBS 유지) |
| DB | RDS MySQL 8.4 (Data 서브넷) | **stop** (CLI) |
| 이미지 저장소 | ECR | 그대로 |
| 네트워크 | VPC 1개, public / app / data 서브넷 × 2 AZ | NAT·EIP만 삭제 |

요청 흐름: 사용자 → ALB(443) → 프론트엔드 → 백엔드 API → RDS
배포 흐름: push → GitLab CI(빌드·SonarQube) → ECR push + manifest 태그 수정 → ArgoCD Sync → 노드가 NAT 거쳐 ECR에서 pull

---

## 2. 레이어별 명세

| 레이어 | 자동 (Terraform·스크립트) | 수동 | 완료 확인 | 매일 저녁 |
|---|---|---|---|---|
| bootstrap | state용 S3 (버전관리·KMS·퍼블릭 차단·HTTPS 강제·옛 버전 90일 정리) | 없음 | `terraform output` | 그대로 |
| 10-network | VPC, 서브넷, **AZ별 라우팅 테이블**, EKS·ALB용 서브넷 태그, NAT+EIP(`power`), **Route 53 private zone** (`gitlab.a3.internal`) | 없음 | `plan` → No changes | NAT·EIP 삭제 |
| 20-security | KMS 키, CloudTrail, 보안그룹(ALB 443 / 노드 ← ALB / RDS 3306 ← 노드 / 툴 ← 노드·ALB), **ACM 인증서 + DNS 검증 레코드** | 없음 | 인증서 `ISSUED` | 그대로 |
| 25-tools | 툴 EC2 + 데이터 EBS(`prevent_destroy`), user_data(Docker, `vm.max_map_count`, compose `restart: always`, 이미지 **버전 고정**), GitLab root 초기 비번(Secrets Manager → `initial_root_password`), GitLab ALB + 공개 DNS(`power`), `aws_ec2_instance_state` | GitLab 회원가입 끄기·2FA 강제·팀원 계정·프로젝트, Runner 생성·등록, SonarQube 비번 변경·토큰 | 공개 주소와 `gitlab.a3.internal` 둘 다 접속 | EC2 stop, ALB 삭제 |
| 30-data | RDS (저장 암호화, 퍼블릭 차단, 비번 Secrets Manager 자동 관리, `rds_multi_az` 변수) | 없음 (스키마는 백엔드 마이그레이션) | 백엔드 헬스체크 DB OK | stop (CLI) |
| 40-eks | EKS (표준 지원 버전, API는 `admin_cidrs`만, Secret KMS 암호화), 노드 t3.large × 2, 애드온(EBS CSI, Pod Identity Agent, VPC CNI 네트워크 정책 옵션), Access Entry(팀원), **agent → Bedrock Pod Identity** | 없음 | `kubectl get nodes` 전부 Ready | 삭제 |
| 45-platform | ns 4개, LB Controller, **ExternalDNS**, ArgoCD(Helm, **admin 비번·저장소 Secret·Application 전부 선언형**), kube-prometheus-stack(Grafana 비번 Secret 참조), 앱 DB Secret(Secrets Manager → k8s Secret) | 없음 | ArgoCD 앱 Synced·Healthy, 앱 도메인 200 | 삭제 (Ingress·PVC 먼저) |
| 50-cicd | ECR(태그 불변, push 시 스캔, 수명주기 정책), Runner IAM 역할(ECR push) | `.gitlab-ci.yml` 작성, CI 변수 등록 | 파이프라인 초록불 | 그대로 |

---

## 3. 최초 1회 수동 설정

결과가 **영구 저장소에 남아서** 다시 할 필요가 없는 것만 수동으로 둔다.

### 3-1. 완료된 것

- [x] WSL에 Terraform, AWS CLI 설치
- [x] IAM 사용자 MFA, 액세스 키 → `a3-base`
- [x] 역할 `A3_user01-terraform` + 프로필 `A3_user01`, MFA 없으면 키 잠금 정책

### 3-2. Terraform 실행 전

- [ ] **도메인 구매** (Route 53, 연 1~2만 원대). ACM 인증서·GitLab·앱 주소 고정에 필요
- [ ] 백엔드·AI 서비스 포트 확인 (임시값 8080 / 8000 / 3306)
- [ ] 아카데미 운영진에게 월 예산(약 20만 원대)과 Budgets 알림 설정 가능 여부 확인
- [ ] 내 공인 IP 확인 → `admin_cidrs` 변수 (EKS API 접속용, 장소 바뀌면 갱신)

### 3-3. 25-tools 적용 직후 — GitLab

| 할 일 | 방법 | 남는 곳 |
|---|---|---|
| root 로그인 | 비번은 Terraform이 생성해 Secrets Manager에 저장. `gitlab_rails['initial_root_password']`로 주입 (최초 DB 생성 때 1회만 적용됨) | GitLab DB (데이터 EBS) |
| 회원가입 끄기, 전원 2FA 강제 | Admin → Settings → General → Sign-up restrictions / Sign-in restrictions | 동일 |
| 팀원 계정, 그룹, 프로젝트 | `app-repo`, `manifest-repo` 생성 | 동일 |
| Runner 생성·등록 | UI에서 Runner 생성 → `glrt-` 인증 토큰 발급 → `gitlab-runner register --token <토큰>` | Runner `config.toml` (데이터 EBS) |

참고:
- GitLab 17.0부터 기존 registration token 방식은 막혔다. 반드시 **UI(또는 `POST /user/runners` API)에서 Runner를 만들고 받은 인증 토큰**으로 등록한다.
- 초기 비번을 지정하지 않으면 `/etc/gitlab/initial_root_password`에 생성되고, **24시간 뒤 첫 재설정 때 자동 삭제**된다. 우리는 Secrets Manager 값을 쓰므로 해당 없음.

### 3-4. 25-tools 적용 직후 — SonarQube

| 할 일 | 방법 | 남는 곳 |
|---|---|---|
| `admin/admin` 비번 변경 | 최초 로그인 화면 또는 `api/users/change_password` | SonarQube DB (데이터 EBS) |
| 분석 토큰 발급 | My Account → Security → Generate | GitLab CI 변수 (masked) |

### 3-5. 45-platform 적용 전 — 토큰 발급 후 Secrets Manager에 저장

ArgoCD 관련 설정은 **클러스터가 매일 지워지므로 손으로 하지 않는다.** 사람은 토큰만 1회 발급해 Secrets Manager에 넣고, Terraform이 매일 아침 Kubernetes Secret으로 만들어 준다.

- [ ] GitLab `manifest-repo` → Deploy token (읽기 전용) 발급 → Secrets Manager `a3/dev/argocd/repo`
- [ ] ArgoCD·Grafana admin 비번 → Terraform `random_password`로 생성, Secrets Manager 저장 (수동 아님)

### 3-6. 50-cicd 적용 직후 — CI

- [ ] `.gitlab-ci.yml` 작성 (빌드 → SonarQube → ECR push → manifest 태그 수정)
- [ ] `manifest-repo` 쓰기용 Project access token (`write_repository`) 발급 → `app-repo` CI 변수
- [ ] CI 변수 등록: ECR 주소, SonarQube 토큰, manifest 쓰기 토큰 (전부 masked)

> **비밀번호·토큰은 코드나 Git에 절대 넣지 않는다.** Secrets Manager, GitLab CI 변수(masked)에만 둔다.

---

## 4. 매일 운영

### 사람이 하는 일

```bash
eval "$(aws configure export-credentials --profile A3_user01 --format env)"   # MFA 6자리
./scripts/infra.sh up      # 아침 (약 25~35분)
./scripts/infra.sh down    # 저녁
```

### 아침 `up` 자동 순서

1. RDS start (CLI) → available까지 대기 (정지 상태에선 설정 변경 불가하므로 먼저)
2. `10-network` `power=on` → NAT + EIP
3. `25-tools` `power=on` → 툴 EC2 running (compose가 자동 기동), GitLab ALB + 공개 DNS
4. `30-data`, `50-cicd` apply (변경 없으면 바로 넘어감) → `40-eks` apply → 클러스터 + 노드 (10~15분)
5. `45-platform` apply → LB Controller, ExternalDNS, ArgoCD(저장소·Application 선언 포함), 모니터링, 앱 Secret → ArgoCD가 앱 배포 → ExternalDNS가 앱 도메인을 새 ALB에 연결
6. `healthcheck.sh` → 노드 Ready, 파드 Running, ArgoCD Synced, 앱·GitLab 200

### 저녁 `down` 자동 순서

1. 앱 Ingress·PVC 삭제 (쿠버네티스가 만든 ALB·EBS 고아 방지)
2. `45-platform` destroy
3. `40-eks` destroy
4. `25-tools` `power=off` → GitLab ALB 삭제, 툴 EC2 stop
5. `10-network` `power=off` → NAT + EIP 삭제
6. RDS stop (CLI)
7. 과금 리소스 검사 → EKS·NAT·ALB·running EC2·미연결 EBS·idle EIP 남으면 경고

### 주말·연휴

- 주말은 `down` 상태 그대로.
- **7일 넘게 쉬면 RDS가 자동으로 켜진다.** 길게 쉬면 스냅샷 후 삭제하거나 중간에 다시 stop.

---

## 5. 최종 검토 결과

### 5-1. 검토에서 고친 것

| # | 문제 | 왜 문제인가 | 수정 |
|---|---|---|---|
| 1 | ArgoCD·Grafana를 손으로 설정 | 클러스터가 매일 지워져 **설정이 매일 사라짐** | 전부 Helm values·매니페스트로 선언, 토큰은 Secrets Manager에서 주입 |
| 2 | ArgoCD가 GitLab 공개 주소로 접속 | 나중에 GitLab 허용 IP를 좁히면 **ArgoCD가 막힘** (NAT IP가 매일 바뀜) | Route 53 private zone `gitlab.a3.internal` → 툴 EC2 사설 IP, 노드 SG → 툴 SG 허용 |
| 3 | 앱 ALB 주소가 매일 바뀜 | 앱 접속 주소가 매일 달라짐 | ExternalDNS가 앱 도메인을 새 ALB에 자동 연결, ACM 인증서는 20-security에 영구 보관 |
| 4 | 툴 EC2 재시작 시 서비스 기동 | user_data는 **첫 부팅 때만** 실행됨 | compose `restart: always`, 데이터는 EBS에 |
| 5 | 앱이 DB 비번을 받는 방법 없음 | 백엔드가 DB에 못 붙음 | Secrets Manager → 45-platform이 `relief-app` ns에 k8s Secret 생성 |
| 6 | AI 에이전트의 Bedrock 권한 | 파드에 AWS 권한 없음 | EKS Pod Identity로 `agent` 서비스계정에만 Bedrock 호출 권한 |
| 7 | Runner 등록 방식 | 구 방식(registration token)은 GitLab 17.0부터 막힘 | UI에서 Runner 생성 → `glrt-` 토큰으로 등록 |

### 5-2. 이대로 작동하는가

| 확인 항목 | 판정 |
|---|---|
| 매일 EKS 삭제 후 재생성 시 앱 복구 | ✅ ArgoCD가 Git 기준으로 재배포, 설정은 선언형이라 유지 |
| 매일 툴 EC2 stop/start 시 GitLab·Runner·SonarQube 유지 | ✅ 데이터 EBS + `aws_ec2_instance_state` + compose 자동 기동 |
| 매일 RDS stop/start 시 데이터 유지 | ✅ 정지 중 스토리지 유지, 7일 제한만 주의 |
| 주소 고정 (GitLab, 앱) | ✅ Route 53 레코드 자동 갱신 (Terraform, ExternalDNS) |
| CI → ECR → ArgoCD → 노드 pull 경로 | ✅ Runner IAM 역할 push, 노드 IAM 역할 pull, NAT 경유 |
| 클러스터 밖에서 Terraform이 클러스터 설정 | ✅ EKS API public + `admin_cidrs` 제한 |
| down 후 과금 리소스 0 | ⚠️ 고아 리소스 검사로 확인 필요 (첫 주에 실제 검증) |
| 실제 단가 | ⚠️ 첫 주 비용 탐색기로 확인 |

### 5-3. 알고 가는 한계 (MVP라서 수용)

- RDS Single-AZ, NAT 1개 → AZ 장애 시 서비스·외부 통신 중단
- dev 클러스터 하나만 존재
- 개발 기간 GitLab이 인터넷에 열림 (회원가입 차단, 2FA, 낮 시간만, 모니터링으로 보완)
- 이미지 pull이 NAT 경유 (VPC 엔드포인트 미적용)

---

## 6. 기본 보안 항목과 확장 설계

### 처음부터 넣는 것 (나중에 바꾸기 어려움)

| 항목 | 레이어 |
|---|---|
| KMS 키 (환경당 1개, RDS·EKS Secret·로그 공용) | 20-security |
| CloudTrail (관리 이벤트) | 20-security |
| RDS 저장 암호화 (생성 시에만 설정 가능) + 퍼블릭 차단 | 30-data |
| EKS Secret KMS 암호화 | 40-eks |

### 변수로 열어두는 것

| 변수 | dev (현재) | prod (운영) |
|---|---|---|
| `power` | on / off (매일) | 항상 on |
| `rds_multi_az` | false | true |
| `nat_per_az` | false | true |
| `gitlab_allowed_cidrs` | 0.0.0.0/0 | 아카데미 IP → 빈 목록(SSM 전용) |
| `admin_cidrs` | 내 IP | 운영자 IP / VPN |

### 환경 분리 준비

- 코드는 `modules/` 공통, 값은 `envs/dev`, `envs/prod`
- CIDR: dev `10.10.0.0/16`, prod `10.20.0.0/16`, tools `10.30.0.0/16`
- 이름 `a3-<env>-*`, 태그 `Team=A3`, `Project=finance`, `ManagedBy=terraform`
- VPC CNI 네트워크 정책 기능은 미리 켜둠 (나중에 NetworkPolicy만 추가)

---

## 7. 비용

평일 10시간 가동 기준, 서울 단가 대략치 (±20%).

| 상태 | 하루 | 주요 항목 |
|---|---|---|
| 켜둔 상태 (10시간) | 약 $4.5~5 (한도 5 프로필) / $6.5~7 (한도 16 프로필) | 지금: 노드 t3.large × 1, 툴 t3.large. 한도 상향 후: 노드 × 2, 툴 t3.xlarge. 공통: EKS $0.10/h, NAT, ALB × 2, RDS, 공인 IPv4 |
| 꺼둔 상태 | 약 $0.5 | 툴 EC2·RDS 디스크, ECR, Route 53, 도메인, KMS, Secrets Manager |
| **월 합계** | **약 $165 (22~23만 원)** | |

주의:
- EKS는 **표준 지원 버전만** (연장 지원 구간은 컨트롤 플레인 6배)
- 콘솔에서 직접 만든 리소스는 `down`으로 안 지워짐 → 콘솔 수동 생성 금지
- 툴 EC2는 `aws_ec2_instance_state`로만 켜고 끔 (콘솔 정지 시 Terraform이 재생성 시도 가능)
- GitLab·SonarQube 이미지는 버전 고정. 치명적 취약점 공지 시 업데이트 대신 `gitlab_allowed_cidrs`를 좁힘

---

## 8. 열린 질문

- [ ] 도메인 이름
- [ ] 프론트 배포 방식 (별도 파드 vs ALB 경로 분리 `/`·`/api`)
- [ ] AI 에이전트가 쓸 Bedrock 모델의 서울 리전 제공 여부, 리전 밖 추론 여부
- [ ] 아카데미 계정 예산·Budgets 알림 허용 여부

---

## 출처

- [GitLab — new runner registration workflow](https://docs.gitlab.com/ee/ci/runners/new_creation_workflow)
- [GitLab — Install in Docker (initial root password)](https://docs.gitlab.com/ee/install/docker/installation.html)
- [GitLab — Linux package install (initial_root_password 설정)](https://archives.docs.gitlab.com/16.11/omnibus/installation)
- [Argo CD — Declarative Setup](https://argo-cd.readthedocs.io/en/stable/operator-manual/declarative-setup/)
- [SonarQube — Changing user password](https://docs.sonarsource.com/sonarqube-community-build/instance-administration/user-management/changing-user-password)
- [Amazon EKS pricing](https://aws.amazon.com/eks/pricing/)
- [Amazon RDS — Stopping a DB instance](https://docs.amazonaws.cn/en_us/AmazonRDS/latest/UserGuide/USER_StopInstance.html)
- [Amazon VPC pricing (NAT)](https://aws.amazon.com/en/vpc/pricing/)
- [AWS public IPv4 address charge](https://aws.amazon.com/es/blogs/aws/new-aws-public-ipv4-address-charge-public-ip-insights/)
