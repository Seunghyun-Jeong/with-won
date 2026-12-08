"""A3 최종 아키텍처 (draw.io) — 클러스터 내부 펼침 · CI/CD 초록 번호선 · 선 겹침 없는 통로 배치

통로(lane) 좌표 — 선은 이 길로만 다닌다
  세로: x=314 (피해자→채널 ALB→Gateway) · x=498 (직원→업무 ALB→Gateway) · x=788 (팀원→GitLab ALB→툴 EC2)
        x=70  (Fluent Bit → 로그 EC2) · x=110 (Rollouts → relief-app)
        x=1105 (backend → RDS) · x=1140 (툴 EC2 → ArgoCD) · x=1200 (에이전트 → GitLab MR)
        x=1600 (SQS → 에이전트) · x=1630 (에이전트 → Slack) · x=1670 (에이전트 → Bedrock 엔드포인트)
        x=1710 (툴 EC2 → ECR · S3)
  가로: y=247 (SQS 위) · y=414 (Public↔Tools 사이, Slack) · y=566/582/598 (Tools·Data↔EKS 사이)
        y=1186 (GitOps 아래) · y=1316 (모니터링 아래)
"""
import sys
exec(open(__file__.replace("architecture_drawio.py", "architecture_drawio_head.py")).read())

# ====================================================================== 제목
text("title", "Detail Architecture", 40, 20, 1600, 40, size=28, color="#1B1F24", bold=True)

# ====================================================================== 사용자
icon("r53", "route53", "Route 53 + ACM", "withwon.site · volpino.site<br>인증서, ExternalDNS 자동 등록", 1400, 100)
icon("u_victim", "users", "피해자", "채널계, 공개", 286, 100)
icon("u_staff", "users", "은행 직원", "업무 시스템", 470, 100)
icon("u_dev", "users", "팀원 (개발자)", "코드 push · MR", 760, 100)
icon("u_ops", "user", "운영자", "kubectl · SSM 포트포워딩", 1040, 100)
# WAF — 채널 · 업무 ALB 앞 (2026-12-08). 리전 서비스라 VPC 밖, AWS 제목줄 높이
icon("waf_ch", "waf", "", "", 299, 203, size=30)
icon("waf_emp", "waf", "AWS WAF", "", 483, 203, size=30)
text("waf_note", "관리형 규칙 4종 + 로그인 요청 제한", 600, 205, 180, 26, size=12, color="#4A5160")

# ====================================================================== AWS
cont("aws", "AWS Cloud 서울 리전", 40, 200, 2120, 1450, fill="#FFFFFF", stroke="#232F3E")
cont("vpc", "VPC 10.10.0.0/16 (AZ 2a, 2c)", 60, 260, 1640, 1370, parent="aws", fill="#F3FAF5", stroke="#5DAE7B", font="#1E5B36")

# Public
cont("pub", "Public 서브넷", 80, 304, 1600, 100, parent="vpc", fill="#F2F8EF", stroke="#7AA116", font="#3D5A0F", size=14, sw=1.5)
badge("bg_pub", "PUBLIC  인터넷 연결", 1110, 310, 150, "#7AA116", parent="pub")
icon("alb_ch", "alb", "채널 ALB", "volpino.site · 전체 공개", 286, 334, parent="pub", label="left")
icon("alb_emp", "alb", "업무 ALB", "withwon.site · 허용 IP만", 470, 334, parent="pub")
icon("alb_git", "alb", "GitLab ALB", "gitlab.withwon.site · 허용 IP만", 760, 334, parent="pub")
icon("nat", "nat", "NAT Gateway (AZ별 1개, 총 2)", "외부 API · 이미지 · 차트 · OSV", 1300, 334, parent="pub")

# Tools / Data
cont("tools", "App 서브넷 2a", 80, 424, 1080, 130, parent="vpc", fill="#EEF7FA", stroke="#00A4A6", font="#00676A", size=14, sw=1.5)
badge("bg_app", "PRIVATE", 210, 430, 80, "#00A4A6", parent="tools")
icon("ec2_logs", "ec2", "로그 EC2", "OpenSearch, 30일", 150, 462, parent="tools", size=52, label="bottom")
icon("ec2_tools", "ec2", "툴 EC2 (GitLab CE, Runner, SonarQube)", "② CI: 테스트 · SonarQube · Trivy 게이트<br>⑤ 이미지 태그 커밋", 760, 460, parent="tools", size=56)
logo("si-gitlab", 600, 474, 30, parent="tools")
logo("si-sonarqubeserver", 642, 474, 30, parent="tools")
logo("si-trivy", 684, 474, 30, parent="tools")
logo("si-opensearch", 212, 474, 26, parent="tools")
cont("data", "Data 서브넷", 1180, 424, 400, 106, parent="vpc", fill="#E3F2F7", stroke="#00A4A6", font="#00676A", size=14, sw=3)
badge("bg_data", "PRIVATE  인터넷 경로 없음", 1290, 430, 190, "#00676A", parent="data")
icon("rds", "rds", "RDS MySQL 8.4 (Multi-AZ)", "<b><font color='#00676A'>인터넷에서 직접 접속 불가</font></b><br>2a·2c 동기 복제, 장애 시 1~2분 자동 전환<br>SSL 필수, 3306 은 App 서브넷에서만 (보안그룹)", 1220, 462, parent="data", size=52)

# ====================================================================== EKS
cont("eks", "Amazon EKS 1.36", 80, 610, 1600, 870, parent="vpc", fill="#FFFFFF", stroke="#E7A04F", font="#7A4A0E")

logo("kubernetes", 244, 616, 22, parent="eks")
# ---- Istio 메시
cont("mesh", "Istio 메시", 100, 656, 1020, 390, parent="eks", fill="#F3F7FF", stroke="#466BB0", font="#26446E", dashed=True)
logo("istio", 206, 662, 22, parent="mesh")
text("mesh_note", "ambient 모드 (사이드카 없음) · mTLS STRICT · AuthorizationPolicy 기본 거부", 470, 658, 600, 30, size=13, color="#26446E", parent="mesh", align="right")

cont("ns_app", "", 120, 702, 970, 100, parent="mesh", fill="#FFFFFF", stroke="#C9D6EE", title=False)
tag("t_app", "ns relief-app", "Rollouts · 접근 정책", 132, 718, 150, 64, "ns_app", "#26446E")
box("gw", "Ingress Gateway ×2", "도메인별 분배<br>채널은 허용 API만 · /actuator 차단", 290, 712, 240, 80, parent="ns_app", fill="#E4ECFB", stroke="#466BB0", lg="istio")
box("fe_ch", "채널 프론트 ×2", "블루그린", 570, 717, 230, 38, parent="ns_app", lg="k8s-pod")
box("fe_emp", "업무 프론트 ×2", "블루그린", 570, 757, 230, 38, parent="ns_app", lg="k8s-pod")
box("be", "backend ×2", "카나리 10 → 30 → 60 → 100%<br>단계마다 2분 · HPA 최대 4", 840, 720, 230, 64, parent="ns_app", lg="k8s-pod")

cont("ns_agent", "", 120, 816, 970, 96, parent="mesh", fill="#FFFFFF", stroke="#C9D6EE", title=False)
tag("t_agent", "ns agent", "로컬 LLM 자리 (기본 꺼짐)", 132, 832, 190, 64, "ns_agent", "#26446E")
text("agent_note", "llm.enabled=true 일 때만 로컬 LLM 파드와 waypoint(L7, backend만 허용)가 생긴다. 지금 서류 OCR · 사건 분석은 외부 AI API(CLOVA OCR · Claude)를 쓴다", 340, 832, 730, 60, size=13, color="#5A6B8C", parent="ns_agent")

cont("ns_istio", "", 120, 926, 970, 106, parent="mesh", fill="#EAF0FC", stroke="#466BB0", title=False)
tag("t_istio", "istio-system", "제어 평면", 132, 946, 150, 64, "ns_istio", "#26446E")
box("istiod", "istiod", "설정 · 인증서 발급", 348, 944, 170, 70, parent="ns_istio", fill="#FFFFFF", stroke="#466BB0", lg="istio")
box("ztunnel", "ztunnel", "노드마다, L4 mTLS", 532, 944, 170, 70, parent="ns_istio", fill="#FFFFFF", stroke="#466BB0", lg="istio")
box("authz", "istio-cni", "노드마다, 트래픽 연결", 716, 944, 170, 70, parent="ns_istio", fill="#FFFFFF", stroke="#466BB0", lg="istio")
box("kiali", "Kiali", "메시 그래프 · 읽기 전용", 900, 944, 170, 70, parent="ns_istio", fill="#FFFFFF", stroke="#466BB0")

# ---- GitOps
cont("ns_gitops", "", 100, 1066, 1020, 110, parent="eks", fill="#EEF8F1", stroke="#1E9E5A", title=False)
tag("t_gitops", "argocd<br>argo-rollouts", "GitOps 배포", 112, 1088, 170, 64, "ns_gitops", "#16703F")
box("rollouts", "Argo Rollouts", "카나리 · 블루그린 · 5xx 자동 롤백", 300, 1092, 260, 62, parent="ns_gitops", fill="#FFFFFF", stroke="#1E9E5A", lg="argo")
box("argocd", "ArgoCD", "manifest-repo 감시 · 앱 3개", 860, 1092, 220, 62, parent="ns_gitops", fill="#FFFFFF", stroke="#1E9E5A", lg="argo")

# ---- 모니터링
cont("ns_mon", "", 100, 1196, 1020, 110, parent="eks", fill="#F7F8FA", stroke="#B8C0CC", title=False)
tag("t_mon", "monitoring", "관측 · 알림", 112, 1218, 150, 64, "ns_mon", "#3F4652")
mon = [("prom", "Prometheus", "지표 1일 · node-exporter"), ("graf", "Grafana", "대시보드 2개 · CloudWatch"), ("am", "Alertmanager", "규칙 25개 → Slack"), ("fb", "Fluent Bit", "개인정보 마스킹 후 전송")]
for i, (cid, t, sd) in enumerate(mon):
    box(cid, t, sd, 290 + i * 200, 1220, 188, 62, parent="ns_mon", fill="#FFFFFF", stroke="#B8C0CC", lg={"prom": "prometheus", "graf": "si-grafana", "am": "prometheus", "fb": "si-fluentbit"}[cid])

# ---- kube-system
cont("ns_sys", "", 100, 1326, 1020, 110, parent="eks", fill="#F7F8FA", stroke="#B8C0CC", title=False)
tag("t_sys", "kube-system", "클러스터 운영", 112, 1348, 150, 64, "ns_sys", "#3F4652")
sysb = [("lbc", "LB Controller", "ALB 자동 생성"), ("edns", "ExternalDNS", "Route 53 등록"), ("ca", "Cluster Autoscaler", "노드 2 ~ 4대"), ("ms", "metrics-server", "HPA 기준"), ("csi", "EBS CSI", "gp3 볼륨")]
for i, (cid, t, sd) in enumerate(sysb):
    box(cid, t, sd, 290 + i * 162, 1350, 150, 62, parent="ns_sys", fill="#FFFFFF", stroke="#B8C0CC", lg="kubernetes")

# ---- secops (오른쪽 위)
cont("ns_sec", "ns secops (메시 밖, PSA restricted)", 1160, 656, 500, 390, parent="eks", fill="#FFF7F2", stroke="#F0B48A", font="#7A3410", dashed=True)
box("sa", "보안 에이전트 (LangGraph)", "SBOM 대조 → LLM 요약 → 수정 MR → Slack 승인", 1180, 700, 460, 70, parent="ns_sec", fill="#FFE9DA", stroke="#E07A3F", sw=2, lg="si-langchain")
nodes = ["collect", "diff", "triage", "plan", "open_mrs", "guide", "notify", "close"]
for i, n in enumerate(nodes):
    box(f"n_{n}", n, "", 1188 + (i % 4) * 113, 800 + (i // 4) * 60, 102, 36, parent="ns_sec", fill="#FFFFFF", stroke="#F0B48A")
for i in range(3):
    edge(f"nn{i}", f"n_{nodes[i]}", f"n_{nodes[i + 1]}", kind="sec", exit=(1, 0.5), entry=(0, 0.5))
    edge(f"nm{i}", f"n_{nodes[i + 4]}", f"n_{nodes[i + 5]}", kind="sec", exit=(1, 0.5), entry=(0, 0.5))
edge("nwrap", "n_plan", "n_open_mrs", kind="sec", exit=(0.5, 1), entry=(0.5, 0), pts=[(1578, 848), (1239, 848)])
text("sa_note", "• 트리거: SBOM 업로드 이벤트(SQS) · 60분 주기 · 비루트 · 읽기 전용 루트<br>• 들어오는 연결 없음 (Slack Socket Mode · SQS 롱 폴링)<br>• Pod Identity: 모델 2개 · 버킷 · 큐 · 비밀 1개만<br>• LLM 에는 공개 CVE + 패키지 이름·버전만<br>• 배포: manifest-repo apps/secops → ArgoCD",
     1184, 912, 470, 124, size=13, color="#7A3410", parent="ns_sec")

# ---- 노드그룹 (오른쪽 아래)
cont("nodes", "관리형 노드그룹 t3.large (App 서브넷 2a, 2c)", 1160, 1066, 500, 370, parent="eks", fill="#FFFBF5", stroke="#E7A04F", font="#7A4A0E", size=14)
badge("bg_nodes", "PRIVATE", 1560, 1072, 80, "#00A4A6", parent="nodes")
icon("node1", "ec2", "노드 1", "AZ 2a", 1190, 1116, parent="nodes", size=48)
icon("node2", "ec2", "노드 2", "AZ 2c", 1420, 1116, parent="nodes", size=48)
text("nodes_note", "• 앱·게이트웨이 2개씩, 노드(AZ)마다 1개씩 분산<br>• 헬스체크: actuator (DB 연결까지 확인)<br>• Cluster Autoscaler: 2 ~ 4대 (Pending 파드 생기면 증설)<br>• HPA: CPU 70% 넘으면 1분에 1개씩, 최대 4개<br>• 노드마다: ztunnel · istio-cni · Fluent Bit · node-exporter<br>• Pod Identity Agent → 파드별 IAM 최소 권한<br>• 이미지는 ECR 에서 pull (태그 덮어쓰기 금지)",
     1184, 1190, 470, 150, size=13, color="#5A4A2E", parent="nodes")
icon("iam", "iam", "IAM · Pod Identity", "파드별 역할", 1190, 1356, parent="nodes", size=44)

# ====================================================================== VPC 엔드포인트
cont("vpce", "VPC 엔드포인트 (사설 연결)", 80, 1500, 1600, 110, parent="vpc", fill="#FFFFFF", stroke="#B8C0CC", size=14)
icon("ep_s3", "s3", "S3 게이트웨이", "S3 사설 경로", 1180, 1536, parent="vpce", label="right", size=44)
text("vpce_note", "NAT(인터넷)를 거치지 않고 VPC 안에서 바로 AWS 서비스로 가는 사설 경로", 100, 1540, 1000, 50, size=13, parent="vpce")
icon("ep_bed", "vpce", "bedrock-runtime", "사설 DNS · 계정 제한", 1600, 1530, parent="vpce", label="left", size=52)

# ====================================================================== 관리형 서비스
cont("mgd", "AWS 관리형 서비스", 1720, 260, 420, 1370, parent="aws", fill="#F7F8FA", stroke="#D5DAE1")
icon("s3", "s3", "S3", "증빙 서류 · SBOM · 에이전트 상태<br>KMS 암호화 · 버전 관리", 1770, 450, parent="mgd", label="bottom")
icon("sqs", "sqs", "SQS", "SBOM 업로드 이벤트", 2010, 450, parent="mgd", label="bottom")
icon("ecr", "ecr", "ECR", "이미지 · 태그 덮어쓰기 금지", 1770, 610, parent="mgd", label="bottom")
icon("sm", "sm", "Secrets Manager", "Slack · GitLab · DB 비밀", 2010, 610, parent="mgd", label="bottom")
icon("kms", "kms", "KMS", "S3 · EBS · ECR 암호화", 1770, 770, parent="mgd", label="bottom")
icon("cw", "cw", "CloudWatch", "ALB · RDS · Bedrock → Grafana", 2010, 770, parent="mgd", label="bottom")
icon("ct", "ct", "CloudTrail", "API 감사 로그", 1770, 930, parent="mgd", label="bottom")
icon("gd", "guardduty", "GuardDuty", "위협 탐지 (RDS 로그인 · EKS · S3)<br>→ EventBridge → Slack", 2010, 930, parent="mgd", label="bottom")
text("mgd_note", "Bedrock: 서버리스 · 토큰당 과금<br>입력을 저장·학습에 쓰지 않음<br>Nova 2 Lite (요약 · global 교차 리전 추론)<br>Nova Pro (조치 · apac 교차 리전 추론)",
     1740, 1100, 380, 120, size=13, parent="mgd")
icon("bedrock", "bedrock", "Amazon Bedrock", "LLM 호출 (사설 연결)", 1770, 1528, parent="mgd", label="right")

# ====================================================================== 외부
cont("ext", "외부 서비스", 2190, 260, 330, 700, fill="#FFFFFF", stroke="#B8C0CC", dashed=True)
box("slack", "Slack", "취약점 알림 · Accept / Reject<br>Alertmanager · GuardDuty 알림", 2206, 374, 298, 80, parent="ext", fill="#FFE9DA", stroke="#E07A3F")
box("osv", "OSV · CISA KEV · EPSS", "공개 취약점 DB · NAT 경유<br>패키지 이름·버전만 조회", 2206, 520, 298, 80, parent="ext")
box("ai", "AI API (CLOVA OCR · Claude)", "서류 OCR · 사건 분석<br>backend → NAT → HTTPS", 2206, 800, 298, 80, parent="ext", fill="#EAF6F3", stroke="#01A88D", sw=2)
box("hub", "GitHub · Docker Hub", "Helm 차트, 베이스 이미지<br>버전 고정", 2206, 660, 298, 80, parent="ext", fill="#F2F4F7", stroke="#B8C0CC", lg="si-github")

# ====================================================================== 연결선
# --- 서비스 트래픽 (진회색)
edge("t1", "u_victim", "waf_ch", label="HTTPS", exit=(0.5, 1), entry=(0.5, 0), lpos=-0.6)
edge("t1w", "waf_ch", "alb_ch", exit=(0.5, 1), entry=(0.5, 0))
edge("t1b", "u_staff", "waf_emp", label="HTTPS", exit=(0.5, 1), entry=(0.5, 0), lpos=-0.6)
edge("t1bw", "waf_emp", "alb_emp", exit=(0.5, 1), entry=(0.5, 0))
edge("t2", "alb_ch", "gw", exit=(0.5, 1), entry=(0.1, 0))
edge("t2b", "alb_emp", "gw", exit=(0.5, 1), entry=(0.8667, 0))
edge("t3", "gw", "fe_ch", exit=(1, 0.3), entry=(0, 0.5))
edge("t3b", "gw", "fe_emp", exit=(1, 0.8), entry=(0, 0.5))
edge("t4", "fe_ch", "be", label="/api", exit=(1, 0.5), entry=(0, 0.25), loff=(0, -12))
edge("t4b", "fe_emp", "be", exit=(1, 0.5), entry=(0, 0.875))
edge("t7", "istiod", "ztunnel", kind="mesh", exit=(1, 0.5), entry=(0, 0.5))
edge("t9", "be", "rds", kind="data", exit=(1, 0.5), entry=(0.5, 1), pts=[(1105, 752), (1105, 598), (1246, 598)])
text("t9_lb", "SQL (SSL)", 1208, 546, 76, 16, size=13, color="#2F6DB5", bold=True, align="center", bg="#FFFFFF")


# --- backend → S3 증빙 (데이터) · backend → NAT → 외부 AI
edge("t10", "be", "s3", label="증빙 원본 (Pod Identity)", kind="data", exit=(1, 0.5), entry=(0, 0.75), pts=[(1105, 752), (1105, 598), (1690, 598), (1690, 492)], lpos=0.06)
edge("t11", "be", "nat", label="AI 호출", kind="main", exit=(1, 0.5), entry=(0.5, 1), pts=[(1105, 752), (1105, 598), (1170, 598), (1170, 414), (1328, 414)], lpos=0.86)
edge("t12", "nat", "ai", label="HTTPS", kind="main", exit=(0.5, 0), entry=(0, 0.5), pts=[(1328, 180), (2172, 180), (2172, 840)], lpos=0.0)

# --- CI/CD (초록 · 번호)
edge("c1", "u_dev", "alb_git", label="① git push", kind="cicd", exit=(0.5, 1), entry=(0.5, 0), lpos=-0.82)
edge("c1b", "alb_git", "ec2_tools", kind="cicd", exit=(0.5, 1), entry=(0.5, 0))
edge("c3", "ec2_tools", "ecr", kind="cicd", exit=(0.5, 1), entry=(0, 0.5), pts=[(788, 566), (1710, 566), (1710, 638)])
edge("c4", "ec2_tools", "s3", kind="cicd", exit=(0.5, 1), entry=(0, 0.5), pts=[(788, 566), (1710, 566), (1710, 478)], lpos=0.8)
edge("c6", "ec2_tools", "argocd", label="⑥ manifest-repo 변경 감지 · pull", kind="cicd", exit=(0.2, 1), entry=(1, 0.5), pts=[(771.2, 582), (1140, 582), (1140, 1123)], lpos=-0.5)
edge("c7", "argocd", "rollouts", label="⑦ Rollout 적용", kind="cicd", exit=(0, 0.5), entry=(1, 0.5))
edge("c8", "rollouts", "ns_app", label="⑧ 단계별 트래픽 전환", kind="cicd", exit=(0.3, 1), entry=(0, 0.88), pts=[(378, 1190), (110, 1190), (110, 790)], lpos=-0.62)

# --- 보안 에이전트 (주황 점선)
edge("s1", "s3", "sqs", label="업로드 이벤트", kind="sec", exit=(1, 0.5), entry=(0, 0.5))
edge("s2", "sqs", "sa", label="롱 폴링", kind="sec", exit=(0.5, 0), entry=(0.913, 0), pts=[(2038, 247), (1600, 247)], lpos=-0.25)
edge("s3e", "sa", "slack", label="알림 · Accept 버튼", kind="sec", exit=(0.978, 0), entry=(0, 0.5), pts=[(1630, 414)], lpos=0.25)
edge("s4", "sa", "ec2_tools", label="수정 MR · 머지", kind="sec", exit=(0.826, 0), entry=(0.9, 1), pts=[(1560, 542), (810.4, 542)], lpos=-0.3)
edge("s5", "sa", "ep_bed", label="LLM 호출", kind="sec", exit=(1, 0.5), entry=(0.5, 0), pts=[(1670, 735), (1670, 1512), (1626, 1512)], lpos=0.2)
edge("s6", "ep_bed", "bedrock", kind="sec", exit=(1, 0.5), entry=(0, 0.5))

# --- 운영 · 관측 (회색 점선)
edge("o1", "fb", "ec2_logs", label="로그 (개인정보 마스킹)", kind="ops", exit=(0.5, 1), entry=(0, 0.5), pts=[(984, 1316), (70, 1316), (70, 488)], lpos=-0.55)

# ====================================================================== 범례 · CI/CD 단계
LY = 1680
cont("legend", "범례와 흐름", 40, LY, 2480, 190, fill="#FFFFFF", stroke="#D5DAE1", size=16)
leg = [("#3F4652", "", "서비스 요청"), ("#466BB0", "", "메시 내부 (mTLS)"), ("#2F6DB5", "", "데이터 (DB)"), ("#1E9E5A", "", "CI/CD (번호 순서)"), ("#C0562E", "7 4", "보안 에이전트"), ("#8A94A6", "7 4", "운영 · 로그")]
for i, (c, d, t) in enumerate(leg):
    x = 120 + i * 210
    sw = 3 if c == "#1E9E5A" else 2
    cells.append(f'<mxCell id="lg{i}" value="" style="endArrow=block;endFill=1;html=1;strokeColor={c};strokeWidth={sw};{"dashed=1;dashPattern=" + d + ";" if d else ""}" edge="1" parent="legend"><mxGeometry relative="1" as="geometry"><mxPoint x="{x - 84}" y="58" as="sourcePoint"/><mxPoint x="{x - 22}" y="58" as="targetPoint"/></mxGeometry></mxCell>')
    text(f"lgt{i}", t, x + 28, LY + 44, 160, 28, size=13, color="#1B1F24", bold=True, parent="legend")
text("cicd_steps",
     "<b><font color='#1E9E5A'>CI/CD</font></b>　① 팀원 push (app-repo · agent-tools, MR 필수) → ② GitLab Runner: 테스트 · SonarQube · Trivy CRITICAL 차단 → ③ ECR 이미지 push → ④ SBOM(CycloneDX) S3 업로드 → "
     "⑤ manifest-repo 이미지 태그만 자동 커밋 → ⑥ ArgoCD 가 변경 감지 · pull → ⑦ Rollout 리소스 적용 → ⑧ 노드가 ECR 에서 새 이미지 pull · 카나리/블루그린으로 트래픽 전환 (5xx 5% 넘으면 자동 롤백)",
     70, LY + 82, 2420, 44, size=14, color="#1B1F24", parent="legend")
text("sec_steps",
     "<b><font color='#C0562E'>보안</font></b>　④ SBOM 업로드 → S3 이벤트 → SQS → 에이전트 대조(OSV·KEV·EPSS) · 60분 주기 재검사 → Bedrock 요약 · 조치안 → 수정 MR → Slack Accept → 머지되면 CI/CD ①~⑧ 그대로 → 새 SBOM 으로 해결 확인",
     70, LY + 128, 2420, 44, size=14, color="#1B1F24", parent="legend")

text("c3_lb", "③ 이미지 → ECR · ④ SBOM → S3", 1290, 556, 220, 20, size=13, color="#1E9E5A", bold=True, align="center", bg="#FFFFFF")
text("subnet_leg", "<b><font color='#7AA116'>PUBLIC</font></b> 인터넷과 직접 연결 (ALB 3개, NAT)　<b><font color='#00A4A6'>PRIVATE</font></b> 인터넷에서 직접 들어올 수 없음 (EC2, EKS 노드, RDS)", 1300, LY + 8, 1180, 28, size=13, color="#1B1F24", parent="legend", align="right")
text("icon_src", "아이콘: AWS 공식 아키텍처 아이콘, CNCF 공식 로고(Kubernetes, Istio, Argo, Prometheus), Simple Icons(CC0)", 1400, LY + 44, 1080, 28, size=12, color="#7B8595", parent="legend", align="right")

xml = '<mxGraphModel adaptiveColors="auto" pageWidth="2560" pageHeight="1900"><root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>"
open(sys.argv[1], "w").write(xml)
if len(sys.argv) > 2:
    # 1페이지 요약 + 2페이지 상세 (draw.io 아래 탭으로 오간다)
    import importlib.util, os as _os
    _sp = importlib.util.spec_from_file_location("a3_summary", _os.path.join(_os.path.dirname(_os.path.abspath(__file__)), "architecture_summary.py"))
    _sm = importlib.util.module_from_spec(_sp); _sp.loader.exec_module(_sm)
    sxml = '<mxGraphModel adaptiveColors="auto" pageWidth="1860" pageHeight="1010"><root><mxCell id="0"/><mxCell id="1" parent="0"/>' + _sm.build() + "</root></mxGraphModel>"
    open(sys.argv[2], "w").write('<mxfile host="drawio" type="device">'
                                 '<diagram id="a3-summary" name="요약">' + sxml + "</diagram>"
                                 '<diagram id="a3-arch" name="상세">' + xml + "</diagram></mxfile>")
    if len(sys.argv) > 3:   # 요약판만 따로 (미리보기용)
        open(sys.argv[3], "w").write('<mxfile host="drawio" type="device"><diagram id="a3-summary" name="요약">' + sxml + "</diagram></mxfile>")
print(len(xml), len(cells))
