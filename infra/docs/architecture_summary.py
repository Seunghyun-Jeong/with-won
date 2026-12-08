"""A3 아키텍처 요약판 (draw.io 1페이지) — 발표용: 박스 최소, 글자 크게, 흐름 3개(서비스 · CI/CD · 보안)

architecture_drawio.py 가 이 파일의 build() 를 불러 상세판과 함께 한 파일(2페이지)로 저장한다.
통로(lane): 세로 x=440(피해자→WAF→채널 ALB) · x=508(직원→업무 ALB) · x=700(팀원→GitLab) · x=835(backend→RDS) · x=965(툴→ArgoCD)
            x=1290/1310(VPC 오른쪽) · x=1530(S3→SQS) · x=1575(에이전트→Slack)
            가로 y=352(Public↔App) · y=480(툴→ECR·S3) · y=521(Rollouts→frontend) · y=635(SQS→에이전트) · y=702(에이전트→Bedrock·Slack)
"""
import os


def build():
    ns = {"__file__": os.path.join(os.path.dirname(os.path.abspath(__file__)), "architecture_drawio.py")}
    exec(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "architecture_drawio_head.py"), encoding="utf-8").read(), ns)
    g = ns
    FS = 17
    g["FS"] = FS
    cont, box, icon, text, edge, logo, badge, cells = g["cont"], g["box"], g["icon"], g["text"], g["edge"], g["logo"], g["badge"], g["cells"]

    text("title", "Summary Architecture", 40, 30, 1400, 40, size=28, color="#1B1F24", bold=True)

    # 사용자
    icon("u_victim", "users", "피해자", "채널계", 414, 82, size=52, label="left")
    icon("u_staff", "users", "은행 직원", "업무 시스템", 482, 82, size=52)
    icon("u_dev", "users", "팀원 (개발자)", "코드 push", 674, 82, size=52)
    # WAF — 채널 · 업무 ALB 앞 (2026-12-08). VPC 밖(리전 서비스)이라 AWS 제목줄 높이에 둔다
    icon("waf_ch", "waf", "", "", 426, 156, size=28)
    icon("waf_emp", "waf", "AWS WAF", "", 494, 156, size=28)

    # AWS · VPC
    cont("aws", "AWS Cloud 서울 리전", 230, 150, 1590, 770, fill="#FFFFFF", stroke="#232F3E")
    cont("vpc", "VPC (AZ 2a, 2c)", 250, 196, 1052, 704, parent="aws", fill="#F7FBF8", stroke="#5DAE7B", font="#1E5B36")

    cont("pub", "Public 서브넷", 270, 236, 1005, 104, parent="vpc", fill="#F2F8EF", stroke="#7AA116", font="#3D5A0F", size=14, sw=1.5)
    badge("bg_pub", "PUBLIC  인터넷 연결", 1110, 242, 150, "#7AA116", parent="pub")
    icon("alb_ch", "alb", "채널 ALB", "volpino.site<br>전체 공개", 412, 270, parent="pub", size=56, label="left")
    icon("alb_emp", "alb", "업무 ALB", "withwon.site<br>허용 IP만", 480, 270, parent="pub", size=56)
    icon("alb_git", "alb", "GitLab ALB", "허용 IP만", 672, 270, parent="pub", size=56)
    icon("nat", "nat", "NAT ×2", "AZ별, 외부로 나가는 길만", 1060, 270, parent="pub", size=56)

    cont("app", "App 서브넷", 270, 360, 1005, 370, parent="vpc", fill="#EEF7FA", stroke="#00A4A6", font="#00676A", size=14, sw=1.5)
    badge("bg_app", "PRIVATE", 1180, 366, 80, "#00A4A6", parent="app")

    cont("eks", "Amazon EKS", 290, 404, 660, 320, parent="app", fill="#FFFFFF", stroke="#E7A04F", font="#7A4A0E", size=14)
    logo("kubernetes", 392, 410, 20, parent="eks")
    text("eks_note", "Istio mTLS · 노드 2~4대 자동 증설", 540, 407, 250, 26, size=13, color="#7A4A0E", parent="eks", align="right")
    # 1줄: 서비스
    box("gw", "Istio Gateway", "도메인별 분배", 360, 450, 160, 56, parent="eks", fill="#E4ECFB", stroke="#466BB0", lg="istio")
    box("fe_ch", "채널 프론트", "", 550, 444, 160, 30, parent="eks", lg="k8s-pod")
    box("fe_emp", "업무 프론트", "", 550, 478, 160, 30, parent="eks", lg="k8s-pod")
    box("be", "backend", "카나리 · 최대 4", 740, 450, 190, 56, parent="eks", lg="k8s-pod")
    # 2줄: 배포
    box("ro", "Argo Rollouts", "단계 배포 · 자동 롤백", 300, 540, 220, 56, parent="eks", fill="#EEF8F1", stroke="#1E9E5A", lg="argo")
    box("argo", "ArgoCD", "Git 기준 자동 배포", 550, 540, 160, 56, parent="eks", fill="#EEF8F1", stroke="#1E9E5A", lg="argo")
    # 3줄: 운영 · 보안
    box("obs", "관측", "Prometheus · Grafana · 로그", 300, 610, 220, 50, parent="eks", fill="#F7F8FA", stroke="#B8C0CC", lg="prometheus")
    box("sa", "보안 에이전트", "SBOM 감시 · 수정 MR", 550, 610, 200, 50, parent="eks", fill="#FFE9DA", stroke="#E07A3F", sw=2, lg="si-langchain")

    icon("tools", "ec2", "툴 EC2", "GitLab · Runner · SonarQube · Trivy", 990, 410, parent="app", size=48)
    icon("logs", "ec2", "로그 EC2", "OpenSearch (개인정보 마스킹)", 990, 524, parent="app", size=48)

    cont("data", "Data 서브넷", 270, 744, 1005, 140, parent="vpc", fill="#E3F2F7", stroke="#00A4A6", font="#00676A", size=14, sw=3)
    badge("bg_data", "PRIVATE  인터넷 경로 없음", 1070, 750, 190, "#00676A", parent="data")
    icon("rds", "rds", "RDS MySQL (Multi-AZ)", "<b><font color='#00676A'>인터넷에서 직접 접속 불가</font></b><br>2a·2c 자동 전환 · SSL 필수", 809, 800, parent="data", size=52)

    # 관리형 서비스
    cont("mgd", "AWS 관리형", 1320, 196, 230, 704, parent="aws", fill="#F7F8FA", stroke="#D5DAE1", size=15)
    icon("ecr", "ecr", "ECR", "이미지", 1410, 250, parent="mgd", label="bottom", size=48)
    icon("s3", "s3", "S3", "증빙 서류 · SBOM", 1410, 370, parent="mgd", label="bottom", size=48)
    icon("sqs", "sqs", "SQS", "업로드 이벤트", 1410, 480, parent="mgd", label="bottom", size=48)
    icon("bedrock", "bedrock", "Bedrock", "LLM (사설 연결)", 1410, 580, parent="mgd", label="bottom", size=48)
    icon("sm", "sm", "Secrets · KMS", "비밀 · 암호화", 1345, 770, parent="mgd", label="bottom", size=44)
    icon("gd", "guardduty", "GuardDuty", "위협 탐지 → Slack", 1452, 770, parent="mgd", label="bottom", size=44)

    # 외부
    cont("ext", "외부", 1600, 196, 200, 340, parent="aws", fill="#FFFFFF", stroke="#B8C0CC", dashed=True, size=15)
    box("ai", "AI API", "CLOVA OCR · Claude", 1615, 240, 170, 64, parent="ext", fill="#EAF6F3", stroke="#01A88D", sw=2)
    box("slack", "Slack", "알림 · Accept 승인", 1615, 335, 170, 64, parent="ext", fill="#FFE9DA", stroke="#E07A3F")
    box("osv", "공개 취약점 DB", "OSV · KEV · EPSS", 1615, 430, 170, 64, parent="ext")

    # ---------------- 선
    # 서비스 (진회색 / 데이터 파랑)
    edge("t1", "u_victim", "waf_ch", exit=(0.5, 1), entry=(0.5, 0))
    edge("t1w", "waf_ch", "alb_ch", exit=(0.5, 1), entry=(0.5, 0))
    edge("t1b", "u_staff", "waf_emp", exit=(0.5, 1), entry=(0.5, 0))
    edge("t1bw", "waf_emp", "alb_emp", exit=(0.5, 1), entry=(0.5, 0))
    edge("t2", "alb_ch", "gw", exit=(0.5, 1), entry=(0.5, 0))
    edge("t2b", "alb_emp", "gw", exit=(0.5, 1), entry=(0.925, 0))
    edge("t3", "gw", "fe_ch", exit=(1, 0.16), entry=(0, 0.5))
    edge("t3b", "gw", "fe_emp", exit=(1, 0.768), entry=(0, 0.5))
    edge("t4", "fe_ch", "be", exit=(1, 0.5), entry=(0, 0.16))
    edge("t4b", "fe_emp", "be", exit=(1, 0.5), entry=(0, 0.768))
    edge("t5", "be", "rds", kind="data", exit=(0.5, 1), entry=(0.5, 0))
    text("t5_lb", "SQL (SSL)", 793, 527, 84, 20, size=13, color="#2F6DB5", bold=True, align="center", bg="#FFFFFF")
    # 외부 AI 호출 (backend → NAT → AI API)
    edge("t6", "be", "nat", label="AI 호출", kind="main", exit=(0.842, 0), entry=(0, 0.5), pts=[(900, 298)], lpos=0.5)
    edge("t7", "nat", "ai", kind="main", exit=(0.5, 0), entry=(0, 0.5), pts=[(1088, 120), (1592, 120), (1592, 272)])
    # CI/CD (초록 · 번호)
    edge("c1", "u_dev", "alb_git", label="① git push", kind="cicd", exit=(0.5, 1), entry=(0.5, 0), lpos=-0.5)
    edge("c1b", "alb_git", "tools", kind="cicd", exit=(0.5, 1), entry=(0.5, 0), pts=[(700, 352), (1014, 352)])
    edge("c2", "tools", "ecr", kind="cicd", exit=(0.5, 1), entry=(0, 0.5), pts=[(1014, 480), (1310, 480), (1310, 274)])
    text("c2_lb", "② 빌드, 검사", 1322, 248, 86, 20, size=13, color="#1E9E5A", bold=True, align="center")
    edge("c2b", "tools", "s3", kind="cicd", exit=(0.5, 1), entry=(0, 0.5), pts=[(1014, 480), (1310, 480), (1310, 394)])
    edge("c3", "tools", "argo", label="③ 태그 변경<br>→ pull", kind="cicd", exit=(0, 0.5), entry=(1, 0.5), pts=[(965, 434), (965, 568)], lpos=0.70)
    edge("c4", "argo", "ro", kind="cicd", exit=(0, 0.5), entry=(1, 0.5))
    edge("c5", "ro", "fe_emp", label="④ 카나리 배포", kind="cicd", exit=(0.6, 0), entry=(0.5, 1), pts=[(432, 521), (630, 521)], lpos=0.1)
    # 보안 (주황 점선)
    edge("es1", "s3", "sqs", kind="sec", exit=(1, 0.5), entry=(1, 0.5), pts=[(1530, 394), (1530, 504)])
    edge("es2", "sqs", "sa", label="SBOM 이벤트", kind="sec", exit=(0, 0.5), entry=(1, 0.5), pts=[(1290, 504), (1290, 635)], lpos=0.32)
    edge("es3", "sa", "bedrock", kind="sec", exit=(0.75, 1), entry=(1, 0.5), pts=[(700, 702), (1575, 702), (1575, 604)])
    text("es3_lb", "요약, 조치안", 1462, 580, 86, 20, size=12, color="#C0562E", bold=True, align="center")
    edge("es4", "sa", "slack", kind="sec", exit=(0.75, 1), entry=(0, 0.5), pts=[(700, 702), (1575, 702), (1575, 367)])

    # 범례
    LY = 936
    cont("legend", "범례", 40, LY, 1780, 60, fill="#FFFFFF", stroke="#D5DAE1", size=14, title=False)
    leg = [("#3F4652", "", 2, "서비스 요청"), ("#2F6DB5", "", 2, "DB 접근"), ("#1E9E5A", "", 3, "CI/CD ①→④"), ("#C0562E", "7 4", 2, "보안 에이전트")]
    for i, (c, d, w, t) in enumerate(leg):
        x = 70 + i * 230
        cells.append(f'<mxCell id="lg{i}" value="" style="endArrow=block;endFill=1;html=1;strokeColor={c};strokeWidth={w};{"dashed=1;dashPattern=" + d + ";" if d else ""}" edge="1" parent="legend"><mxGeometry relative="1" as="geometry"><mxPoint x="{x - 40}" y="30" as="sourcePoint"/><mxPoint x="{x + 20}" y="30" as="targetPoint"/></mxGeometry></mxCell>')
        text(f"lgt{i}", t, x + 68, LY + 16, 150, 28, size=14, color="#1B1F24", bold=True, parent="legend")
    text("leg_net", "<b><font color='#7AA116'>PUBLIC</font></b> 인터넷과 직접 연결　<b><font color='#00A4A6'>PRIVATE</font></b> 인터넷에서 직접 들어올 수 없음", 1000, LY + 16, 790, 28, size=14, color="#1B1F24", parent="legend", align="right")

    return "".join(cells)
