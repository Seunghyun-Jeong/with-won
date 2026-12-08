"""A3 WITH WON 아키텍처 — 포트폴리오용 (16:9 한 장, 흐름 3개)

① 서비스 요청  ② 배포 (GitOps · 카나리)  ③ AI 보안 에이전트 (공급망)
usage: python3 architecture_portfolio.py out.drawio
"""
import os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
g = {"__file__": os.path.join(HERE, "architecture_drawio.py")}
exec(open(os.path.join(HERE, "architecture_drawio_head.py"), encoding="utf-8").read(), g)
g["FS"] = 17
cont, box, icon, text, edge, logo, badge, cells = g["cont"], g["box"], g["icon"], g["text"], g["edge"], g["logo"], g["badge"], g["cells"]

INK, SUB = "#1B1F24", "#5A626E"
GREEN, BLUE, ORANGE, TEAL = "#1E9E5A", "#2F6DB5", "#C0562E", "#01A88D"

# ---------------- 제목
text("title", "WITH WON · 보이스피싱 피해구제 심사 플랫폼 인프라", 40, 24, 1300, 40, size=28, color=INK, bold=True)
text("subtitle", "AWS EKS 위에서 서비스 · GitOps 배포 · AI 보안 에이전트, 세 흐름으로 본 구조", 40, 62, 1300, 28, size=16, color=SUB)

def lane(cid, no, title, desc, y, h, color):
    cont(cid, "", 40, y, 1700, h, stroke="#D5DAE1", title=False)
    text(cid + "_no", no, 60, y + 14, 40, 40, size=26, color=color, bold=True)
    text(cid + "_t", title, 100, y + 14, 420, 26, size=18, color=INK, bold=True)
    text(cid + "_d", desc, 100, y + 40, 520, 22, size=13, color=SUB)

# ================= ① 서비스 요청
lane("l1", "①", "서비스 요청", "피해자는 채널계, 은행 직원은 업무 시스템으로 들어온다", 110, 270, BLUE)
icon("u", "users", "피해자 · 은행 직원", "HTTPS", 76, 210, size=52, label="bottom")
icon("waf", "waf", "WAF", "웹 방화벽", 164, 214, size=44, label="bottom")
icon("alb", "alb", "ALB", "채널 공개<br>업무 허용 IP만", 236, 210, size=52, label="bottom")
box("gw", "Istio Gateway", "mTLS STRICT<br>/actuator 차단", 370, 200, 200, 74, lg="istio", fill="none", stroke="#466BB0")
box("fe", "프론트엔드 ×2", "채널 · 업무", 620, 200, 180, 74, lg="k8s-pod", fill="none", stroke="#9DB8F2")
box("be", "backend ×2", "HPA 최대 4<br>노드 2~4대 자동", 850, 200, 200, 74, lg="k8s-pod", fill="none", stroke="#466BB0", sw=2)

icon("rds", "rds", "RDS MySQL", "Multi-AZ · SSL 필수", 1170, 140, size=44)
icon("s3e", "s3", "S3 증빙 서류", "KMS 암호화 · Pod Identity", 1170, 215, size=44)
icon("nat", "nat", "NAT", "나가는 길만", 1170, 290, size=44)
box("ai", "AI API", "CLOVA OCR · Claude<br>서류 인식 · 사건 분석", 1440, 276, 260, 72, fill="none", stroke=TEAL, sw=2)

edge("s1", "u", "waf", exit=(1, 0.5), entry=(0, 0.5))
edge("s1w", "waf", "alb", exit=(1, 0.5), entry=(0, 0.5))
edge("s2", "alb", "gw", exit=(1, 0.5), entry=(0, 0.5))
edge("s3", "gw", "fe", exit=(1, 0.5), entry=(0, 0.5))
edge("s4", "fe", "be", exit=(1, 0.5), entry=(0, 0.5), label="/api", lpos=0)
edge("d1", "be", "rds", kind="data", exit=(1, 0.5), entry=(0, 0.5), pts=[(1110, 237), (1110, 162)])
edge("d2", "be", "s3e", kind="data", exit=(1, 0.5), entry=(0, 0.5))
edge("d3", "be", "nat", kind="data", exit=(1, 0.5), entry=(0, 0.5), pts=[(1110, 237), (1110, 312)])
edge("d4", "nat", "ai", label="HTTPS", kind="data", exit=(1, 0.5), entry=(0, 0.5), lpos=0.25)

# ================= ② 배포 (GitOps)
lane("l2", "②", "배포 · GitOps", "사람은 git push만, 배포는 Git 상태를 ArgoCD가 맞춘다", 400, 250, GREEN)
icon("dev", "users", "개발자", "git push · MR", 76, 500, size=52, label="bottom")
box("ci", "GitLab CI", "테스트 · SonarQube<br>Trivy CRITICAL 차단", 200, 490, 220, 74, lg="si-gitlab", fill="none", stroke=GREEN)
icon("ecr", "ecr", "ECR", "태그 덮어쓰기 금지", 486, 503, size=48, label="bottom")
box("mani", "manifest-repo", "이미지 태그 자동 커밋", 620, 490, 190, 74, lg="si-gitlab", fill="none", stroke=GREEN)
box("argo", "ArgoCD", "Git 기준 자동 동기화", 860, 490, 190, 74, lg="argo", fill="none", stroke=GREEN)
box("ro", "Argo Rollouts", "카나리 10→30→60→100%<br>5xx 5% 넘으면 자동 롤백", 1100, 490, 270, 74, lg="argo", fill="none", stroke=GREEN, sw=2)
box("obs", "관측", "Prometheus · Grafana<br>OpenSearch (개인정보 마스킹)", 1440, 490, 260, 74, lg="prometheus", fill="none", stroke="#B8C0CC")

edge("c1", "dev", "ci", kind="cicd", exit=(1, 0.5), entry=(0, 0.5))
edge("c2", "ci", "ecr", kind="cicd", exit=(1, 0.5), entry=(0, 0.5))
edge("c3", "ecr", "mani", kind="cicd", exit=(1, 0.5), entry=(0, 0.5))
edge("c4", "mani", "argo", kind="cicd", exit=(1, 0.5), entry=(0, 0.5), label="pull", lpos=0)
edge("c5", "argo", "ro", kind="cicd", exit=(1, 0.5), entry=(0, 0.5))
edge("c6", "ro", "be", label="단계별 트래픽 전환", kind="cicd", exit=(0.3, 0), entry=(0.5, 1), pts=[(1181, 350), (950, 350)], lpos=0.2)
edge("o1", "obs", "ro", kind="ops", exit=(0, 0.5), entry=(1, 0.5), label="지표", lpos=0)

# ================= ③ AI 보안 에이전트
lane("l3", "③", "AI 보안 에이전트 (공급망)", "새 취약점이 나오면 영향 패키지를 찾아 수정 MR까지, 승인은 사람이", 670, 250, ORANGE)
icon("s3s", "s3", "S3", "SBOM (CycloneDX)", 486, 772, size=48, label="bottom")
icon("sqs", "sqs", "SQS", "업로드 이벤트", 640, 772, size=48, label="bottom")
box("agent", "보안 에이전트", "LangGraph · OSV · KEV · EPSS<br>60분마다 재검사", 780, 760, 270, 74, lg="si-langchain", fill="none", stroke=ORANGE, sw=2)
icon("bed", "bedrock", "Bedrock", "요약 · 조치안 (사설 연결)", 1112, 772, size=48, label="bottom")
box("slack", "Slack 승인", "Accept / Reject", 1250, 760, 150, 74, fill="none", stroke=ORANGE)
box("mr", "수정 MR", "승인되면 ②로 재배포", 1440, 760, 260, 74, lg="si-gitlab", fill="none", stroke=ORANGE)

edge("a0", "ci", "s3s", label="SBOM", kind="sec", exit=(0.5, 1), entry=(0.5, 0), pts=[(310, 622), (510, 622)], lpos=0)
edge("a1", "s3s", "sqs", kind="sec", exit=(1, 0.5), entry=(0, 0.5))
edge("a2", "sqs", "agent", kind="sec", exit=(1, 0.5), entry=(0, 0.5))
edge("a3", "agent", "bed", kind="sec", exit=(1, 0.5), entry=(0, 0.5))
edge("a4", "bed", "slack", kind="sec", exit=(1, 0.5), entry=(0, 0.5))
edge("a5", "slack", "mr", kind="sec", exit=(1, 0.5), entry=(0, 0.5))

# ================= 하단: 기반
text("base", "<b>기반</b>　Terraform IaC · EKS 1.36 (2 AZ) · AWS WAF · GuardDuty · Istio ambient mTLS · Private 서브넷 · Secrets Manager / KMS · Pod Identity 최소 권한 · VPC 엔드포인트 사설 경로",
     40, 936, 1700, 28, size=14, color=INK)

xml = '<mxGraphModel adaptiveColors="auto" pageWidth="1780" pageHeight="1000"><root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>"
open(sys.argv[1], "w").write('<mxfile host="drawio" type="device"><diagram id="a3-portfolio" name="포트폴리오">' + xml + "</diagram></mxfile>")
print("ok", len(cells))
