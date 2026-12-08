package com.withwon.integration.ai.dto;

import static com.withwon.integration.ai.dto.CheckItem.JudgeBy.DATA;
import static com.withwon.integration.ai.dto.CheckItem.JudgeBy.DOC;
import static com.withwon.integration.ai.dto.CheckItem.JudgeBy.DOC_ONLY;
import static com.withwon.integration.ai.dto.CheckItem.JudgeBy.DOC_RECORD;
import static com.withwon.integration.ai.dto.CheckItem.JudgeBy.MANUAL;
import static com.withwon.integration.ai.dto.CheckItem.Kind.EXCLUSION;
import static com.withwon.integration.ai.dto.CheckItem.Kind.FAULT;
import static com.withwon.integration.ai.dto.CheckItem.Scope.INCIDENT;
import static com.withwon.integration.ai.dto.CheckItem.Scope.TX;

import java.util.List;
import java.util.Set;

/**
 * 점검 항목 목록. 주인은 시트 "1. 요구사항정의서_자율배상 점검 항목" 탭이고 이 파일은 그 사본이다(시트 순서, 쓰지 않는 EX_CORPORATE는 뺀 27개).
 * 팀원 check_items에는 시드도 판정 방식 칸도 없어 지금은 여기서 읽는다. 시드가 생기면 DB에서 읽고, 그때는 빈 목록이면 작업을 실패시킨다.
 */
public final class CheckItems {

    /** EMP-28 schemaVersion. 시트 "자율배상 점검 항목" 탭이 버전 없이 한 장이라 지금은 고정값이다. 탭을 바꾸면 올린다. */
    public static final String SCHEMA_VERSION = "1";

    private CheckItems() {
    }

    public static final List<CheckItem> ALL = List.of(
            item("EX_PRIOR_RELIEF", EXCLUSION, INCIDENT, DATA, "이번 사고 전에 우리 은행에서 피해구제(환급 포함)나 배상 신청을 받은 적 있음"),
            item("FT_ID_LOST_UNREPORTED", FAULT, INCIDENT, DOC_ONLY, "신분증을 잃어버리고 바로 분실신고를 하지 않음", "NO"),
            item("FT_ID_COPY_STORED", FAULT, INCIDENT, DOC_ONLY, "신분증 사본을 휴대폰, PC, 클라우드에 저장", "YES"),
            item("FT_PW_MEMO", FAULT, INCIDENT, DOC_ONLY, "계좌번호와 계좌 비밀번호를 저장(메모)", "YES"),
            item("FT_NO_LOCK", FAULT, INCIDENT, DOC_ONLY, "휴대폰 잠금 없음", "NO"),
            item("EX_FAMILY", EXCLUSION, INCIDENT, DOC, "가족이나 지인이 한 거래", "YES"),
            item("EX_GOODS", EXCLUSION, INCIDENT, DOC, "물건 거래를 가장한 사기(물품대금, 중고거래, 쇼핑몰)", "YES"),
            item("EX_SERVICE", EXCLUSION, INCIDENT, DOC, "용역을 가장한 사기(중개 수수료, 게임아이템, 취업)", "YES"),
            item("EX_ILLEGAL", EXCLUSION, INCIDENT, DOC, "불법, 비정상 거래(몸캠, 로맨스 스캠, 조건만남)", "YES"),
            item("FT_SMISHING_LINK", FAULT, INCIDENT, DOC, "스미싱 문자나 카톡의 링크를 누름", "YES"),
            item("FT_MALICIOUS_APP", FAULT, INCIDENT, DOC, "출처 모를 앱(원격조정 앱 포함)을 설치, 실행", "YES"),
            item("EX_MEDIUM_TRANSFER", EXCLUSION, INCIDENT, DOC, "접근매체를 양도, 양수하거나 질권 설정(전자금융거래법 제6조 제3항)", "YES"),
            item("FT_GAVE_ID", FAULT, INCIDENT, DOC, "신분증을 줌(사본 사진이나 파일 전송 포함)", "YES"),
            item("FT_GAVE_PERSONAL", FAULT, INCIDENT, DOC, "개인정보(이름, 주민번호, 휴대폰번호)를 줌", "YES"),
            item("FT_GAVE_DEVICE", FAULT, INCIDENT, DOC, "휴대폰 등 기기를 줌(빌려준 경우 포함)", "YES"),
            item("FT_GAVE_ACCOUNT_PW", FAULT, INCIDENT, DOC, "계좌번호와 계좌 비밀번호를 줌", "YES"),
            item("FT_GAVE_SECURITY", FAULT, INCIDENT, DOC, "보안매체(OTP, 보안카드, 인증서)나 그 비밀번호를 줌", "YES"),
            item("FT_GAVE_OTHER", FAULT, INCIDENT, DOC, "그 밖의 전자금융 정보를 줌", "YES"),
            item("EX_SELF_ORDER", EXCLUSION, TX, DOC_RECORD,
                    "피해자가 직접 이체를 지시함(가족 사칭, 협박, 대출사기처럼 제3자가 시킨 경우 포함)", "YES"),
            item("EX_WARNED", EXCLUSION, TX, DATA, "은행의 의심거래 안내에도 정상 거래라고 주장"),
            item("EX_FACE", EXCLUSION, TX, DATA, "창구 등 대면 거래(앱으로 한 ATM 출금은 대상)"),
            item("EX_CARD", EXCLUSION, TX, DATA, "신용카드, 체크카드 결제"),
            item("EX_EFIN", EXCLUSION, TX, DATA, "전자금융업자(OO페이 등)를 거친 거래"),
            item("EX_LAWSUIT", EXCLUSION, INCIDENT, MANUAL, "은행과 소송 중이거나 판결이 확정됨", "YES"),
            item("EX_SETTLED", EXCLUSION, INCIDENT, MANUAL, "은행과 화해(합의)가 성립함", "YES"),
            item("EX_POLICE_NOT_FRAUD", EXCLUSION, INCIDENT, MANUAL, "수사 결과 전자금융사고가 아님"),
            item("EX_NOT_FRAUD", EXCLUSION, INCIDENT, MANUAL, "사실관계상 전자금융사고로 보기 어려움"));

    /** 태깅 대상: 판정이 서류나 기록+서류인 항목. 데이터와 담당자가 판정하는 항목은 태깅하지 않는다(CheckItem 주석). */
    public static final List<CheckItem> TAG_TARGETS = ALL.stream()
            .filter(i -> i.judgeBy() == DOC || i.judgeBy() == DOC_ONLY || i.judgeBy() == DOC_RECORD).toList();

    /** 점검 항목 코드의 한국어 이름. 목록에 없는 코드는 저장된 결과와 목록이 어긋난 것이라 숨기지 않고 예외를 던진다. */
    public static String nameOf(String code) {
        return ALL.stream().filter(i -> i.code().equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("점검 항목 목록에 없는 코드: " + code)).name();
    }

    private static CheckItem item(String code, CheckItem.Kind kind, CheckItem.Scope scope, CheckItem.JudgeBy judgeBy,
            String name, String... hitAnswers) {
        return new CheckItem(code, kind, name, scope, judgeBy, Set.of(hitAnswers));
    }
}
