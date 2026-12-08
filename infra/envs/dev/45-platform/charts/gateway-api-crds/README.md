# Gateway API CRD (로컬 차트)

- 원본: https://github.com/kubernetes-sigs/gateway-api/releases/download/v1.6.3/standard-install.yaml (수정 없이 그대로)
- Istio 1.31 이 요구하는 버전(go.mod 의 sigs.k8s.io/gateway-api v1.6.x)에 맞춤
- 공식 Helm 차트가 없어서 로컬 차트로 감싸 Terraform helm_release 로 설치한다 (kubectl apply 수동 작업 없이)
