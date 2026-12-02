export const refundLaw = "https://www.law.go.kr/법령/통신사기피해환급법";
export const refundDecree = "https://www.law.go.kr/lsInfoP.do?lsiSeq=290281";

export const relatedSites = [
  {
    title: "지급정지·환급 공시",
    description: "은행 공시를 대조하고 고객에게 본인계좌 보호 절차를 안내합니다.",
    links: [
      { title: "우리은행 지급정지 공시", description: "대상 계좌의 지급정지 사실과 조치 정보를 확인합니다.", url: "https://spot.wooribank.com/pot/Dream?withyou=CQCCS0088" },
      { title: "우리은행 채권소멸 공시", description: "채권소멸 공시와 피해환급 절차 안내를 확인합니다.", url: "https://spot.wooribank.com/pot/Dream?withyou=CQCCS0089" },
      { title: "금융결제원 본인계좌 일괄지급정지", description: "고객 본인 명의 계좌의 일괄지급정지 서비스를 안내합니다.", url: "https://payinfo.or.kr/guide/useguidePayStop.do?menu=20" },
    ],
  },
  {
    title: "피싱 신고·보안",
    description: "신고 채널과 의심 문자 확인 방법을 안내합니다.",
    links: [
      { title: "경찰청 피싱안심SOS", description: "보이스피싱·스미싱·발신번호 변작 통합신고를 안내합니다.", url: "https://www.counterscam112.go.kr/" },
      { title: "경찰청 사이버범죄 신고시스템", description: "사이버범죄 신고·상담 및 처리 절차를 확인합니다.", url: "https://ecrm.police.go.kr/minwon/main" },
      { title: "KISA 보호나라 스미싱 확인", description: "의심 문자나 메신저 메시지의 악성 여부 확인 방법을 안내합니다.", url: "https://www.krcert.or.kr/kr/subPage.do?menuNo=205116" },
    ],
  },
  {
    title: "법령·판례",
    description: "적용 법령과 판결 자료의 출처를 확인합니다.",
    links: [
      { title: "국가법령정보센터", description: "법령 원문과 시행 연혁을 확인합니다.", url: "https://www.law.go.kr/" },
      { title: "대법원 주요판결", description: "공개된 주요판결과 판결 요지를 확인합니다.", url: "https://www.scourt.go.kr/supreme/news/NewsListAction2.work?gubun=4&type=5" },
    ],
  },
  {
    title: "금융 정책·민원 및 분쟁조정",
    description: "금융당국의 발표와 민원·분쟁조정 접수 경로를 확인합니다.",
    links: [
      { title: "금융위원회 보이스피싱 정책 자료", description: "보이스피싱 대응 정책과 관계기관 발표를 확인합니다.", url: "https://www.fsc.go.kr/no010101/85187" },
      { title: "금융위원회 금융민원 안내", description: "금융민원·분쟁조정 신청 경로를 확인합니다.", url: "https://www.fsc.go.kr/pa010000" },
    ],
  },
];

const refundLawName = "전기통신금융사기 피해 방지 및 피해자산 환급에 관한 특별법";
export const lawArticles = [
  { tab: "제3조 피해구제", title: "제3조(피해구제의 신청 등)", source: refundLawName,
    excerpt: "피해자는 사기이용계좌의 지급정지 등 피해구제를 신청할 수 있습니다.",
    summary: "피해자산을 보낸 계좌나 사기에 이용된 계좌를 관리하는 금융회사 등에 신청할 수 있습니다.",
    keywords: "피해구제 신청 제출 환급 보이스피싱",
    url: "https://www.law.go.kr/lsLinkCommonInfo.do?chrClsCd=010202&lsJoLnkSeq=1025193777" },
  { tab: "제4조 지급정지", title: "제4조(지급정지)", source: refundLawName,
    excerpt: "금융회사 등은 법에서 정한 사유에 해당하면 사기이용계좌를 지급정지합니다.",
    summary: "피해구제 신청이나 지급정지 요청을 받은 경우의 조치 요건과 통지 대상을 확인할 수 있습니다.",
    keywords: "지급정지 사기이용계좌 환급 보이스피싱",
    url: "https://www.law.go.kr/LSW/lsLawLinkInfo.do?chrClsCd=010202&lsJoLnkSeq=1000070160" },
  { tab: "제7조 이의제기", title: "제7조(지급정지 등에 대한 이의제기)", source: refundLawName,
    excerpt: "계좌 명의인은 법에서 정한 사유와 기간에 따라 이의를 제기할 수 있습니다.",
    summary: "계좌가 피해자산 편취에 이용되지 않았다는 객관적 자료 등 이의제기에 필요한 근거를 확인할 수 있습니다.",
    keywords: "이의제기 소명 채권소멸 명의인 보이스피싱",
    url: "https://www.law.go.kr/LSW/lsLawLinkInfo.do?chrClsCd=010202&lsJoLnkSeq=1000070259" },
  { tab: "제9조 금융회사 책임", title: "제9조(금융회사 또는 전자금융업자의 책임)", source: "전자금융거래법",
    excerpt: "법에서 정한 전자금융거래 사고로 이용자에게 손해가 발생하면 배상 책임을 검토합니다.",
    summary: "접근매체의 위조·변조나 거래지시 처리 과정의 사고 등 법에서 정한 배상 책임의 범위를 확인할 수 있습니다.",
    keywords: "전자금융 금융회사 책임 손해배상 자율배상 보이스피싱",
    url: "https://www.law.go.kr/lsLinkCommonInfo.do?lsJoLnkSeq=1026221739" },
];

export const precedents = [
  { title: "지급정지 계좌 명의인의 소명과 증명책임", source: "서울중앙지방법원 · 2026.05.08. · 2024가합101778 · 확정",
    keywords: "보이스피싱 지급정지 이의제기 계좌 채무 증명", url: "https://www.law.go.kr/precInfoP.do?precSeq=622901" },
  { title: "소멸채권의 환급청구와 거래 과정의 중대한 과실", source: "서울행정법원 · 2026.06.24. · 2025구합56092 · 확정",
    keywords: "보이스피싱 환급 이의제기 채권소멸 과실", url: "https://www.law.go.kr/LSW/precInfoP.do?precSeq=623961" },
];

export const publicGuides = [
  { title: "비대면 금융사고 책임분담기준 개선", description: "기준 정비, 표준처리기한, 배상 절차를 확인합니다.", source: "금융감독원 · 2025.05.30 · KDI 정책자료",
    url: "https://eiec.kdi.re.kr/policy/materialView.do?num=267169" },
  { title: "은행권 자율배상 제도 안내", description: "자율배상 제도의 취지와 적용 사례를 확인합니다.", source: "국무조정실 공개자료",
    url: "https://www.opm.go.kr/opm/news/press-release.do?articleNo=156117&attachNo=140907&mode=download#page=12" },
];

export const officialForms = [
  { title: "피해구제신청서", description: "별지 제1호 · 피해자 신청용", detail: "2026.09.29 개정", label: "공식 PDF 열기",
    url: "https://www.law.go.kr/LSW/flDownload.do?bylClsCd=110202&flSeq=170198407#page=1" },
  { title: "지급정지요청서", description: "별지 제2호 · 금융회사등용", detail: "시행령의 별표·서식 탭에서 확인", label: "시행령·서식 열기", url: refundDecree },
];
