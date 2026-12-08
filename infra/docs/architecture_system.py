"""A3 WITH WON 시스템 아키텍처 (draw.io 1페이지) — 인프라가 아니라 앱 구조: 화면 → 보안 필터 → API → 도메인 · 저장소, 아래에 AI 심사 지원 파이프라인

근거: with-won dev (backend com.withwon.* 패키지, integration/ai, JobType, application.properties, frontend customer · employee)
통로(lane): 세로 x=720(고객 API → 작업 큐) · x=800(직원 API → 작업 큐) · x=1488(결과 → MySQL)
            가로 y=812(③ → ④ 줄바꿈) · y=762(READ → 외부 OCR) · y=912(LLM → 외부 LLM)
usage: python3 architecture_system.py out.drawio
"""
import os, sys

HERE = os.path.dirname(os.path.abspath(__file__))
g = {"__file__": os.path.join(HERE, "architecture_drawio.py")}
exec(open(os.path.join(HERE, "architecture_drawio_head.py"), encoding="utf-8").read(), g)
g["FS"] = 16
g["_SI_COLOR"].update({"si-react": "#149ECA", "si-vite": "#9135FF", "si-nextdotjs": "#000000", "si-springboot": "#6DB33F",
                       "si-mysql": "#4479A1", "si-anthropic": "#191919", "si-naver": "#03C75A"})
g["COLORS"].update({"ai": "#7B3FC4", "ext": "#01A88D"})
cont, box, icon, text, edge, logo, badge, cells = g["cont"], g["box"], g["icon"], g["text"], g["edge"], g["logo"], g["badge"], g["cells"]

INK, SUB = "#1B1F24", "#4A5160"
BLUE, GREEN, RED, PURPLE, TEAL, GRAY = "#466BB0", "#6DB33F", "#DD344C", "#7B3FC4", "#01A88D", "#8A94A6"

text("title", "System Architecture", 40, 30, 1400, 40, size=28, color=INK, bold=True)
text("subtitle", "고객 · 직원 화면이 하나의 Spring Boot API를 쓰고, AI 분석은 백엔드 안의 작업 큐에서 따로 돈다", 40, 70, 1400, 26, size=15, color=SUB)

# ---------------- 사용자
icon("u_cust", "users", "피해 고객", "", 70, 266, size=56, label="bottom")
icon("u_emp", "users", "은행 직원", "", 70, 507, size=56, label="bottom")

# ---------------- 프론트엔드
cont("fe_cust", "고객 웹", 210, 190, 280, 210, fill="#EEF4FF", stroke=BLUE, font="#26446E", size=16)
logo("si-react", 300, 197, 22, parent="fe_cust")
logo("si-vite", 328, 197, 22, parent="fe_cust")
text("fe_cust_t", "<b>React 19 · Vite · Redux Toolkit</b><br>• 신청 · 동의 · 임시저장<br>• 거래 선택 · 증빙 제출<br>• 보완 · 정정 · 철회<br>• 진행 상황 · 결과 · 알림",
     226, 232, 256, 156, size=14, color=SUB, parent="fe_cust")

cont("fe_emp", "직원 웹", 210, 430, 280, 210, fill="#EEF4FF", stroke=BLUE, font="#26446E", size=16)
logo("si-nextdotjs", 300, 437, 22, parent="fe_emp")
text("fe_emp_t", "<b>Next.js 16 · /api 프록시</b><br>• 사건 목록 · 담당자 배정<br>• 통합 검토 (신청서 · 증빙 · 거래)<br>• AI 분석 결과 · 재분석<br>• 환급 · 자율배상 심사<br>• 결정 · 보고서 PDF",
     226, 470, 256, 162, size=14, color=SUB, parent="fe_emp")

# ---------------- 백엔드
cont("be", "백엔드 · Spring Boot 4.1 (Java 21)", 560, 130, 850, 900, fill="#FFFFFF", stroke="#232F3E", size=17)
logo("si-springboot", 900, 136, 22, parent="be")

box("sec", "Spring Security", "JWT 필터<br>로그인 세션 (DB)<br>로그인 시도 제한<br>고객 · 직원<br>권한 분리", 580, 190, 120, 450, parent="be", fill="#FDECEC", stroke=RED, sw=1.5)

cont("api_cust", "고객 API  /api/v1/customer", 740, 190, 500, 210, parent="be", fill="#F3FAEE", stroke=GREEN, font="#3D6B1F", size=15)
cust = [("c_app", "신청 · 동의", "초안 저장 · 정식 제출"), ("c_tx", "거래 선택", "피해 거래 지정"),
        ("c_ev", "증빙 제출", "다건 업로드 · 원본 열람"), ("c_inc", "사건 조회", "진행 상황 · 결과"),
        ("c_sup", "보완 · 정정", "보완 제출 · 정정 · 철회"), ("c_noti", "알림", "상태 변경 알림")]
for i, (cid, t, s) in enumerate(cust):
    box(cid, t, s, 755 + (i % 2) * 240, 234 + (i // 2) * 54, 230, 48, parent="api_cust", fill="#FFFFFF", stroke="#B9DCA0")

cont("api_emp", "직원 API  /api/v1/employee", 740, 430, 500, 210, parent="be", fill="#F3FAEE", stroke=GREEN, font="#3D6B1F", size=15)
emp = [("e_inc", "사건 · 배정", "목록 · 담당자 배정"), ("e_rev", "통합 검토", "신청서 · 증빙 · 거래"),
       ("e_ai", "AI 분석", "조회 · 재분석 · 재시도"), ("e_sup", "보완 · 정정 심사", "요청 발송 · 승인 / 반려"),
       ("e_ref", "환급 · 자율배상", "점검 · 배상액 계산"), ("e_rep", "결정 · 보고서", "최종 결정 · PDF")]
for i, (cid, t, s) in enumerate(emp):
    box(cid, t, s, 755 + (i % 2) * 240, 474 + (i // 2) * 54, 230, 48, parent="api_emp", fill="#FFFFFF", stroke="#B9DCA0")

box("store", "증빙 저장소", "local / S3<br>설정으로 전환", 1280, 190, 110, 110, parent="be", fill="#EEF4FF", stroke="#9DB8F2")
box("dom", "도메인 · JPA", "사건 · 신청<br>증빙 · 거래<br>심사 · 결정<br>감사 로그<br>상태 이력", 1280, 320, 110, 320, parent="be", fill="#EEF4FF", stroke="#9DB8F2")

# ---- AI 심사 지원 (작업 큐)
cont("ai", "AI 심사 지원", 580, 680, 810, 330, parent="be", fill="#F6F1FD", stroke=PURPLE, font="#4B2385", size=15)
steps1 = [("q", "① 작업 큐", "ai_jobs 테이블 · 증빙 버전별"), ("poll", "② 폴러", "1초 간격 · 재시도 2s / 10s / 30s"), ("read", "③ 읽기 READ", "OCR · PDF 텍스트 · 녹음 STT")]
steps2 = [("mask", "④ 마스킹 · 가명화", "주민번호 · 인증번호 가림<br>사람 · 계좌는 역할 라벨로"), ("llm", "⑤ LLM 분석", "요약 · 타임라인 · 서류 점검<br>근거 태깅 · 수법 분류"), ("verify", "⑥ 근거 검증 · 저장", "인용문 · 금액 · 날짜 대조<br>분석 버전으로 저장")]
for i, (cid, t, s) in enumerate(steps1):
    box(cid, t, s, 595 + i * 265, 726, 250, 64, parent="ai", fill="#FFFFFF", stroke="#C4A8EC")
for i, (cid, t, s) in enumerate(steps2):
    box(cid, t, s, 595 + i * 265, 830, 250, 66, parent="ai", fill="#FFFFFF", stroke="#C4A8EC")
text("ai_jobs", "<b>작업 종류</b>　PRECHECK 고객 서류 사전 점검 · CLASSIFY 서류 종류 제안 · TIMELINE · SUMMARY · DOC_CHECK · TAGGING · FRAUD_TYPE (사건 분석 5종) · SIMILAR 유사 사건 (요청 시)<br>"
     "<b><font color='#4B2385'>AI는 근거를 정리할 뿐, 판단과 결정은 담당 직원이 한다</font></b>",
     595, 926, 785, 76, size=13, color=SUB, parent="ai")

# ---------------- 데이터 (AWS)
cont("data", "데이터 (AWS)", 1430, 130, 230, 520, fill="#FFFFFF", stroke="#00A4A6", font="#00676A", size=16)
icon("s3", "s3", "S3", "증빙 원본<br>KMS 암호화", 1460, 217, parent="data", size=56)
icon("rds", "rds", "RDS MySQL 8.4", "Multi-AZ<br>Flyway V1~V13", 1460, 452, parent="data", size=56)

# ---------------- 외부 AI API
cont("ext", "외부 AI API", 1680, 680, 170, 330, fill="#FFFFFF", stroke="#B8C0CC", dashed=True, size=16)
box("ext_ocr", "문서 인식", "OCR · 음성 STT", 1692, 726, 146, 64, parent="ext", fill="#EAF6F3", stroke=TEAL, sw=1.5)
box("ext_llm", "LLM", "요약 · 분석", 1692, 880, 146, 64, parent="ext", fill="#EAF6F3", stroke=TEAL, sw=1.5)

# ---------------- 선
edge("u1", "u_cust", "fe_cust", label="HTTPS", exit=(1, 0.5), entry=(0, 0.5), loff=(0, -12))
edge("u2", "u_emp", "fe_emp", label="HTTPS", exit=(1, 0.5), entry=(0, 0.5), loff=(0, -12))
edge("r1", "fe_cust", "sec", label="REST · JWT", exit=(1, 0.5), entry=(0, 0.2333), loff=(0, -12))
edge("r2", "fe_emp", "sec", label="REST · JWT", exit=(1, 0.5), entry=(0, 0.7667), loff=(0, -12))
edge("r3", "sec", "api_cust", exit=(1, 0.2333), entry=(0, 0.5))
edge("r4", "sec", "api_emp", exit=(1, 0.7667), entry=(0, 0.5))
edge("d1", "api_cust", "store", exit=(1, 0.262), entry=(0, 0.5))
edge("d2", "api_cust", "dom", exit=(1, 0.8333), entry=(0, 0.1406))
edge("d3", "api_emp", "dom", exit=(1, 0.5), entry=(0, 0.6719))
edge("d4", "store", "s3", kind="data", exit=(1, 0.5), entry=(0, 0.5))
edge("d5", "dom", "rds", kind="data", label="JPA", exit=(1, 0.5), entry=(0, 0.5), loff=(0, -12))
# 작업 등록
edge("q1", "api_cust", "q", kind="ai", exit=(0, 0.92), entry=(0.5, 0), pts=[(720, 383)])
text("q1_lb", "증빙 올리면<br>READ · PRECHECK", 590, 646, 126, 32, size=12, color=PURPLE, bold=True, align="right")
edge("q2", "api_emp", "q", kind="ai", exit=(0.12, 1), entry=(0.82, 0))
text("q2_lb", "재분석 · 유사 사건 요청", 808, 648, 180, 26, size=12, color=PURPLE, bold=True)
# 파이프라인
edge("p1", "q", "poll", kind="ai", exit=(1, 0.5), entry=(0, 0.5))
edge("p2", "poll", "read", kind="ai", exit=(1, 0.5), entry=(0, 0.5))
edge("p3", "read", "mask", kind="ai", label="추출 텍스트", exit=(0.5, 1), entry=(0.5, 0), pts=[(1250, 812), (720, 812)], lpos=0.0)
edge("p4", "mask", "llm", kind="ai", exit=(1, 0.5), entry=(0, 0.5))
edge("p5", "llm", "verify", kind="ai", exit=(1, 0.5), entry=(0, 0.5))
# 외부 호출 · 결과 저장
edge("x1", "read", "ext_ocr", kind="ext", label="원본 이미지 · 음성", exit=(1, 0.5), entry=(0, 0.5), lpos=0.42, loff=(0, -12))
edge("x2", "llm", "ext_llm", kind="ext", label="마스킹 · 가명 텍스트만", exit=(0.5, 1), entry=(0, 0.5), pts=[(985, 912)], lpos=0.42, loff=(0, -12))
edge("x3", "verify", "rds", kind="data", label="분석 결과", exit=(1, 0.5), entry=(0.5, 1), pts=[(1488, 863)], lpos=0.55)

# ---------------- 범례
LY = 1050
cont("legend", "범례", 40, LY, 1810, 60, fill="#FFFFFF", stroke="#D5DAE1", size=14, title=False)
leg = [("#3F4652", "요청 (REST)"), ("#2F6DB5", "데이터 저장"), (PURPLE, "AI 작업 흐름"), (TEAL, "외부 AI 호출")]
for i, (c, t) in enumerate(leg):
    x = 70 + i * 230
    cells.append(f'<mxCell id="lg{i}" value="" style="endArrow=block;endFill=1;html=1;strokeColor={c};strokeWidth=2;" edge="1" parent="legend"><mxGeometry relative="1" as="geometry"><mxPoint x="{x - 40}" y="30" as="sourcePoint"/><mxPoint x="{x + 20}" y="30" as="targetPoint"/></mxGeometry></mxCell>')
    text(f"lgt{i}", t, x + 68, LY + 16, 150, 28, size=14, color=INK, bold=True, parent="legend")
text("leg_note", "외부 기관 제출 · 실제 지급은 범위 밖 (자율배상 입금은 모의 처리) · 인프라 구성은 Summary / Detail Architecture 참고", 960, LY + 16, 870, 28, size=13, color=SUB, parent="legend", align="right")

xml = '<mxGraphModel adaptiveColors="auto" pageWidth="1880" pageHeight="1130"><root><mxCell id="0"/><mxCell id="1" parent="0"/>' + "".join(cells) + "</root></mxGraphModel>"
open(sys.argv[1], "w").write('<mxfile host="drawio" type="device"><diagram id="a3-system" name="시스템">' + xml + "</diagram></mxfile>")
print("ok", len(cells))
