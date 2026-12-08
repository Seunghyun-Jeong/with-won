# a3sbom — SBOM 에이전트 사전 작업 (취약점 대조 툴킷)

우리 자산(SBOM·자산 목록)과 공개 취약점을 대조해 **우선순위가 매겨진 결과(JSON)** 를 만든다.
나중에 LangGraph 에이전트가 이 함수들을 도구(tool)로 감싸서 쓴다.

- 결정적인 일은 전부 코드: 파싱, 버전 비교, 매칭, 수정 버전 계산, 우선순위
- LLM(로컬 Qwen)은 이 결과를 받아 요약 · 영향 설명 · 업데이트 방법 안내만

## 흐름

```
자산
  ├─ 앱 이미지 SBOM  : CI 가 빌드마다 Trivy 로 CycloneDX 생성 → s3://<SBOM 버킷>/apps/<이미지>/latest.cdx.json
  └─ 플랫폼 자산 목록 : 45-platform ConfigMap a3-asset-inventory (Istio·Argo·GitLab·OpenSearch·vLLM … 버전)
        ↓
OSV.dev 일괄 조회 (부품 1000개씩)  → 걸린 취약점 상세
        ↓
수정 버전 계산 (현재보다 높은 수정 버전 중 최소) · 업데이트 종류 (patch/minor/major/os-package/none)
        ↓
CISA KEV (실제 공격 중) · FIRST EPSS (30일 내 공격 확률)
        ↓
우선순위 P1~P4 + 이유 · Accept 한 번으로 끝나는 건인지(auto_fix_candidate)
        ↓
상태 비교 → 새로 생긴 것만 (중복 알림 방지)
```

## 우선순위 규칙 (scan.py `prioritize`)

- **P1 즉시**: KEV 등재 / 인터넷 노출 + CVSS 9↑ / EPSS 0.5↑
- **P2 이번 주**: CVSS 7↑ / EPSS 0.1↑
- **P3 계획**: CVSS 4↑
- **P4 참고**: 그 밖

`auto_fix_candidate = true` → 앱 이미지의 patch·minor·OS 패키지 업데이트 (MR 하나로 끝남 → Accept 대상)
`false` → 플랫폼·메이저·수정 버전 없음 (에이전트가 업데이트 방법을 안내, 사람이 적용)

## 파일

- `a3sbom/sources.py` — CycloneDX·자산 목록 읽기 (purl → OSV 생태계, deb 는 소스 패키지명)
- `a3sbom/osv.py` — OSV 일괄 조회·상세·CVSS 점수
- `a3sbom/versions.py` — 생태계별 버전 비교 (Debian dpkg 규칙 포함)
- `a3sbom/enrich.py` — KEV·EPSS
- `a3sbom/scan.py` — 전체 흐름 + 우선순위
- `a3sbom/state.py` — 이미 알린 것 기억 (로컬 파일 / S3)
- `tests/` — 네트워크 없이 도는 테스트 (가짜 OSV)

## 실행 (WSL)

```bash
cd agent-tools/a3sbom
python3 -m venv .venv && . .venv/bin/activate
pip install -r requirements.txt
python -m pytest -q                      # 7 passed

# 1) 자산 목록만으로 (클러스터에서 ConfigMap 꺼내기)
kubectl -n agent get cm a3-asset-inventory -o jsonpath='{.data.platform-assets\.json}' > /tmp/assets.json
python -m a3sbom scan --inventory /tmp/assets.json --out /tmp/findings.json

# 2) 앱 SBOM 까지 (S3, AWS 자격증명 필요)
python -m a3sbom scan --inventory /tmp/assets.json \
  --s3-bucket "$(terraform -chdir=../../envs/dev/30-data output -raw sbom_bucket)" \
  --out /tmp/findings.json
```

## 아직 안 한 것 (에이전트 단계에서)

- `ecosystem` 이 없는 자산(GitLab·SonarQube·PostgreSQL·MySQL·Fluent Bit) → NVD(cpe) 대조
- 새 CVE 조기 감시 (CVE.org / GitHub Advisory 증분 피드)
- LangGraph: 결과 → LLM 요약·업데이트 안내 → MR 준비 → Slack Accept
- 클러스터 실행 이미지 (에이전트 이미지에 포함) + 주기 실행
