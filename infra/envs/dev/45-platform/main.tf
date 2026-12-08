# ===========================================================================
# 45-platform — 클러스터 안에 들어가는 모든 것.
# 클러스터가 매일 지워지므로 여기 있는 설정은 전부 "선언형"이어야 한다.
# (ArgoCD 비번·저장소·Application, Grafana 비번, 앱 DB Secret 모두 코드로)
# ===========================================================================
#
# 파일 구성 (2026-11-26 main.tf 700줄 → 역할별 분리. 내용·동작은 그대로)
#   variables.tf    입력 변수
#   data.tf         다른 레이어 output(remote state), Secrets Manager 값, 공통 locals
#   providers.tf    kubernetes · helm provider (EKS 토큰은 매번 aws eks get-token)
#   namespaces.tf   네임스페이스 4개(PSA 라벨) + 기본 StorageClass gp3
#   ingress.tf      AWS Load Balancer Controller, ExternalDNS
#   argocd.tf       Argo CD + Application 등록
#   monitoring.tf   Prometheus · Grafana · Alertmanager, 알림 웹훅 Secret, A3 대시보드
#   app-secrets.tf  앱 DB 접속 Secret, LLM 키 Secret, Ingress 설정값
#   autoscaling.tf  metrics-server, Cluster Autoscaler (HPA 는 manifest-repo)
#   logging.tf      Fluent Bit → OpenSearch
#   istio.tf        Istio ambient (Gateway API CRD·istiod·cni·ztunnel) + a3-mesh(게이트웨이·waypoint·mTLS·정책) + Kiali
#   rollouts.tf     Argo Rollouts (카나리·블루그린) + 대시보드 + Gateway API 플러그인
#   llm.tf          로컬 LLM (NVIDIA 장치 플러그인 + vLLM) + SBOM 에이전트용 자산 목록 ConfigMap
#   charts/         로컬 차트: gateway-api-crds(원본 CRD), a3-mesh(메시 기본 설정), a3-llm(vLLM)
#   inventory/      자산 목록 템플릿 (SBOM 에이전트)
#   alerts/ dashboards/ logging/   위 파일들이 file()·templatefile() 로 읽는 설정 파일
