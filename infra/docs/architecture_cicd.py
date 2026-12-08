"""A3 WITH WON — CI/CD 배포 흐름도 (16:9 한 장)

근거: app-repo .gitlab-ci.yml (test → quality → build → deploy),
      manifest-repo apps/relief-app/rollout-*.yaml (backend 카나리, 프론트 블루그린)
usage: python3 architecture_cicd.py out.drawio
"""
import os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
g = {"__file__": os.path.join(HERE, "architecture_drawio.py")}
exec(open(os.path.join(HERE, "architecture_drawio_head.py"), encoding="utf-8").read(), g)
g["FS"] = 17
cont, box, icon, text, edge, badge, cells = g["cont"], g["box"], g["icon"], g["text"], g["edge"], g["badge"], g["cells"]

INK, SUB = "#1B1F24", "#5A626E"
GREEN, ORANGE, GRAY = "#1E9E5A", "#C0562E", "#B8C0CC"


def b(cid, title, sub, x, y, w, h, lg=None, stroke=GREEN, sw=1.5):
    box(cid, title, sub, x, y, w, h, lg=lg, fill="none", stroke=stroke, sw=sw)


# ---------------- 제목
text("title", "WITH WON · CI/CD 배포 흐름", 40, 24, 1300, 40, size=28, color=INK, bold=True)
text("subtitle", "개발자는 GitLab에 MR 머지만, 나머지는 GitLab CI와 ArgoCD가 자동으로 (이미지 태그 = 커밋 해시)", 40, 62, 1300, 28, size=16, color=SUB)

# ================= 소스
icon("dev", "users", "개발자", "브랜치 push · MR", 380, 119, size=52, label="left")
b("gl", "GitLab  app-repo", "MR 리뷰 → main 머지", 600, 110, 300, 70, lg="si-gitlab", stroke="#5A626E")
edge("e0", "dev", "gl", label="git push · MR", kind="cicd", exit=(1, 0.5), entry=(0, 0.5), lpos=0)
text("gl_note", "main에 들어오는 순간 파이프라인 자동 시작", 930, 130, 500, 30, size=14, color=SUB)

# ================= CI (GitLab Runner)
cont("ci", "GitLab CI  ·  툴 EC2 Runner", 40, 210, 1700, 400, stroke="#D5DAE1", size=16)
badge("st1", "① test", 60, 262, 120, GREEN)
badge("st2", "② quality", 400, 262, 120, GREEN)
badge("st3", "③ build  ×3 이미지", 680, 262, 180, GREEN)
badge("st4", "④ deploy", 1400, 262, 120, GREEN)

b("tb", "backend", "Gradle build · 임시 MySQL", 60, 310, 280, 60, lg="k8s-pod")
b("tc", "customer 프론트", "pnpm build", 60, 385, 280, 60, lg="k8s-pod")
b("te", "employee 프론트", "npm build", 60, 460, 280, 60, lg="k8s-pod")
text("t_note", "실제 RDS · 외부 AI는 붙지 않음", 60, 532, 300, 24, size=13, color=SUB)

b("sonar", "SonarQube", "품질 게이트 (경고만)", 400, 385, 240, 60, lg="si-sonarqubeserver", stroke="#126ED3")

b("dock", "docker build", "--pull, 베이스 이미지 최신", 680, 310, 220, 60, lg="si-docker", stroke="#2496ED")
b("trivy", "Trivy 스캔", "CRITICAL 있으면 중단", 940, 310, 200, 60, lg="si-trivy", stroke="#C0392B", sw=2)
icon("ecr", "ecr", "ECR", "태그 덮어쓰기 금지", 1192, 314, size=52, label="bottom")
b("sbom", "SBOM 생성", "CycloneDX", 940, 440, 200, 60, lg="si-trivy", stroke=ORANGE)
icon("s3", "s3", "S3", "SBOM 보관 (KMS)", 1192, 444, size=52, label="bottom")
text("b_note", "backend · customer · employee 세 이미지를 같은 태그로", 680, 532, 440, 24, size=13, color=SUB)

b("mani", "update-manifest", "manifest-repo 이미지 태그만 커밋", 1400, 385, 320, 60, lg="si-gitlab")
b("agent", "보안 에이전트로", "S3 → SQS → 취약점 감시", 1400, 500, 240, 56, lg="si-langchain", stroke=ORANGE)

edge("c0", "gl", "tb", kind="cicd", exit=(0.5, 1), entry=(0.85, 0), pts=[(750, 196), (298, 196)])
for i, s in enumerate(["tb", "tc", "te"]):
    edge(f"c1{i}", s, "sonar", kind="cicd", exit=(1, 0.5), entry=(0, 0.5), pts=[(370, [340, 415, 490][i]), (370, 415)])
edge("c2", "sonar", "dock", kind="cicd", exit=(1, 0.5), entry=(0, 0.5), pts=[(660, 415), (660, 340)])
edge("c3", "dock", "trivy", kind="cicd", exit=(1, 0.5), entry=(0, 0.5))
edge("c4", "trivy", "ecr", label="push", kind="cicd", exit=(1, 0.5), entry=(0, 0.5), lpos=0)
edge("c5", "trivy", "sbom", label="통과하면", kind="cicd", exit=(0.5, 1), entry=(0.5, 0), lpos=0)
edge("c6", "sbom", "s3", kind="cicd", exit=(1, 0.5), entry=(0, 0.5))
edge("c7", "ecr", "mani", kind="cicd", exit=(1, 0.5), entry=(0, 0.5), pts=[(1320, 340), (1320, 415)])
edge("c8", "s3", "agent", kind="sec", exit=(1, 0.5), entry=(0, 0.5), pts=[(1300, 470), (1300, 528)])

# ================= CD (EKS · GitOps)
cont("cd", "EKS  ·  GitOps 배포", 40, 640, 1700, 280, stroke="#D5DAE1", size=16)
badge("st5", "⑤ sync", 1400, 692, 120, GREEN)
badge("st6", "⑥ rollout", 1040, 692, 120, GREEN)
b("argo", "ArgoCD", "manifest-repo 감시 → 동기화", 1400, 740, 320, 70, lg="argo", sw=2)
b("ro", "Argo Rollouts", "Rollout 리소스 적용", 1040, 740, 280, 70, lg="argo", sw=2)
b("can", "backend · 카나리", "10 → 30 → 60 → 100%, 단계마다 2분<br>5xx 5% 넘으면 자동 롤백", 560, 690, 400, 74, lg="k8s-pod", sw=2)
b("bg", "프론트 2개 · 블루그린", "preview로 새 버전 → 120초 뒤 전환", 560, 800, 400, 74, lg="k8s-pod")
b("prom", "Prometheus", "Istio 지표, 5xx 비율 1분마다", 60, 690, 300, 74, lg="prometheus", stroke=GRAY)
b("slack", "Slack 알림", "롤백 · 배포 실패 (A3RolloutDegraded)", 60, 800, 300, 74, stroke=GRAY)

edge("d1", "mani", "argo", label="git pull", kind="cicd", exit=(0.85, 1), entry=(0.85, 0), lpos=0.2)
edge("d2", "argo", "ro", kind="cicd", exit=(0, 0.5), entry=(1, 0.5))
edge("d3", "ro", "can", kind="cicd", exit=(0, 0.5), entry=(1, 0.5), pts=[(1000, 775), (1000, 727)])
edge("d4", "ro", "bg", kind="cicd", exit=(0, 0.5), entry=(1, 0.5), pts=[(1000, 775), (1000, 837)])
edge("o1", "prom", "can", label="분석", kind="ops", exit=(1, 0.5), entry=(0, 0.5), lpos=0)
edge("o2", "prom", "slack", label="Alertmanager", kind="ops", exit=(0.5, 1), entry=(0.5, 0), lpos=0)
text("pull_note", "파드는 ECR에서 새 태그 이미지를 받아 뜬다", 1040, 830, 320, 24, size=13, color=SUB)

# ================= 범례 · 실패 시
text("fail", "<b>실패하면</b>　test · Trivy 실패 → 파이프라인 중단, 배포 안 됨 · SonarQube는 경고만 · 카나리 분석 실패 → 자동 롤백, 이전 버전 유지",
     40, 936, 1300, 28, size=14, color=INK)
leg = [("#1E9E5A", "", 3, "배포 흐름"), ("#8A94A6", "7 4", 2, "관측 · 알림"), ("#C0562E", "7 4", 2, "보안 (SBOM)")]
for i, (c, d, w, t) in enumerate(leg):
    x = 1370 + i * 130
    cells.append(f'<mxCell id="lg{i}" value="" style="endArrow=block;endFill=1;html=1;strokeColor={c};strokeWidth={w};{"dashed=1;dashPattern=" + d + ";" if d else ""}" edge="1" parent="1"><mxGeometry relative="1" as="geometry"><mxPoint x="{x}" y="950" as="sourcePoint"/><mxPoint x="{x + 30}" y="950" as="targetPoint"/></mxGeometry></mxCell>')
    text(f"lgt{i}", t, x + 36, 938, 92, 24, size=13, color=INK, bold=True)

xml = '<mxGraphModel adaptiveColors="auto" pageWidth="1780" pageHeight="990"><root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>"
open(sys.argv[1], "w").write('<mxfile host="drawio" type="device"><diagram id="a3-cicd" name="CI/CD">' + xml + "</diagram></mxfile>")
print("ok", len(cells))
