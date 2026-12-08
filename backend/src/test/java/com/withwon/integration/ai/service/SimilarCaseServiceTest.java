package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FakeLlm.ev;
import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.CaseDecision;
import com.withwon.integration.ai.dto.CaseDecision.Kind;
import com.withwon.integration.ai.dto.CaseDecision.RejectKind;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.LlmFailure;
import com.withwon.integration.ai.dto.SimilarResult;
import com.withwon.integration.ai.service.SimilarCaseService.Subject;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// 비슷한 사례 AI 고르기. 근거는 두 사건의 요약 문장이고 점수와 비율은 LLM이 내지 않는다.
class SimilarCaseServiceTest {

    private static final CaseDecision APPROVED = new CaseDecision(Kind.APPROVED, new BigDecimal("30.00"), BigDecimal.TEN, null);
    private static final CaseDecision REJECTED = new CaseDecision(Kind.REJECTED, null, null, RejectKind.EXCLUDED);

    private static final Subject CURRENT = new Subject("가족·지인 사칭", List.of("신분증을 줌"), List.of("신분증을 줌"), null,
            List.of("[피해자]는 딸을 사칭한 문자를 받았다.", "[피해자]는 300만원을 [받은계좌1]로 이체했다."));

    private static Subject candidate(int no, CaseDecision decision) {
        return new Subject("스미싱", List.of("스미싱 링크를 누름"), List.of("출처 모를 앱 설치"), decision,
                List.of("[피해자]는 후보 " + no + "의 링크를 눌렀다.", "[피해자]는 후보 " + no + "에서 500만원을 이체했다."));
    }

    /** 후보 6건: 1~4는 지급, 5~6은 반려 */
    private static List<Subject> candidates(CaseDecision... decisions) {
        List<Subject> list = new ArrayList<>();
        for (int i = 0; i < decisions.length; i++) {
            list.add(candidate(i + 1, decisions[i]));
        }
        return list;
    }

    private static final List<Subject> MIXED = candidates(APPROVED, APPROVED, APPROVED, APPROVED, REJECTED, REJECTED);

    private static String item(String text, String... evidence) {
        return "{\"text\": \"" + text + "\", \"evidence\": [" + String.join(",", evidence) + "]}";
    }

    private static String pick(int caseNo, boolean contrast, String reason, String... differences) {
        return "{\"caseNo\": " + caseNo + ", \"contrast\": " + contrast + ", \"reason\": " + reason + ", \"differences\": ["
                + String.join(",", differences) + "]}";
    }

    private static String answer(String... picks) {
        return "{\"picks\": [" + String.join(",", picks) + "]}";
    }

    // fragment 번호: 현재 사건 1, 2, 후보 1이 3, 4, 후보 2가 5, 6 ...
    private static String reason(String text) {
        return item(text, ev(2, "300만원을 [받은계좌1]로 이체했다"), ev(4, "500만원을 이체했다"));
    }

    private static final String VALID = answer(
            pick(1, false, reason("둘 다 이체를 했다"), item("후보 1은 링크를 눌렀다", ev(3, "후보 1의 링크를 눌렀다"))),
            pick(2, false, reason("흐름이 비슷하다")),
            pick(5, true, reason("흐름은 비슷하지만 결정이 갈렸다"), item("후보 5는 링크를 눌렀다", ev(11, "후보 5의 링크를 눌렀다"))));

    private SimilarResult run(FakeLlm llm) {
        return new SimilarCaseService(llm).compare(CURRENT, MIXED);
    }

    @Test
    void 입력에_현재_사건과_후보의_수법_태그_해당_항목_결정_문장이_들어간다() {
        FakeLlm llm = new FakeLlm(VALID);

        run(llm);

        String input = llm.inputs.getFirst();
        assertThat(input).contains("## 현재 사건", "수법: 가족·지인 사칭", "태그: 신분증을 줌", "해당 항목: 신분증을 줌")
                .contains("## 후보 1", "## 후보 6", "수법: 스미싱", "해당 항목: 출처 모를 앱 설치")
                .contains("결정: 승인, 배상비율 30%", "결정: 반려(제외 사유)");
        assertThat(input).contains("#1 [피해자]는 딸을 사칭한", "#3 [피해자]는 후보 1의", "#11 [피해자]는 후보 5의");
    }

    @Test
    void 수법_결과가_없으면_모름이고_태그와_항목이_없으면_없음이다() {
        FakeLlm llm = new FakeLlm(answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(3, false, reason("c"))));

        new SimilarCaseService(llm).compare(new Subject(null, List.of(), List.of(), null, List.of("현재 문장")),
                candidates(APPROVED, APPROVED, APPROVED));

        assertThat(llm.inputs.getFirst()).contains("수법: 모름", "태그: 없음", "해당 항목: 없음");
    }

    @Test
    void 요약_문장을_번호_마스킹한_글만_들어가고_마스킹에_실패한_문장은_빠진다() {
        List<String> masked = new MaskService().maskSummary(List.of("[피해자]는 주민번호 900512-1234567을 불러 줬다.", "[피해자]는 300만원을 이체했다."));
        FakeLlm llm = new FakeLlm(answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(3, false, reason("c"))));

        new SimilarCaseService(llm).compare(new Subject(null, List.of(), List.of(), null, masked), candidates(APPROVED, APPROVED, APPROVED));

        assertThat(llm.inputs.getFirst()).doesNotContain("1234567").contains("300만원을 이체했다");
    }

    @Test
    void 마스킹에_실패한_문장은_보내지_않는다() {
        FakeLlm llm = new FakeLlm(answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(3, false, reason("c"))));

        new SimilarCaseService(llm).compare(new Subject(null, List.of(), List.of(), null, java.util.Arrays.asList("보낼 문장", null)),
                candidates(APPROVED, APPROVED, APPROVED));

        assertThat(llm.inputs.getFirst()).contains("보낼 문장").doesNotContain("null");
    }

    @Test
    void 정상_응답은_사례마다_이유와_차이점에_근거_검증_상태가_붙는다() {
        SimilarResult result = run(new FakeLlm(VALID));

        assertThat(result.failure()).isNull();
        assertThat(result.picks()).extracting(SimilarResult.Pick::caseNo).containsExactly(1, 2, 5);
        assertThat(result.picks()).extracting(SimilarResult.Pick::contrast).containsExactly(false, false, true);
        var first = result.picks().getFirst();
        assertThat(first.reason().status()).isEqualTo(EvidenceStatus.VERIFIED);
        assertThat(first.differences().getFirst().status()).isEqualTo(EvidenceStatus.VERIFIED);
        assertThat(result.picks().get(1).differences()).isEmpty();
    }

    @Test
    void 근거_인용문이_보낸_문장에_없으면_근거_없음이다() {
        String bad = answer(
                pick(1, false, item("지어낸 이유", ev(2, "문장에 없는 말"))), pick(2, false, reason("b")), pick(5, true, reason("c")));

        SimilarResult result = run(new FakeLlm(bad));

        assertThat(result.picks().getFirst().reason().status()).isEqualTo(EvidenceStatus.NO_EVIDENCE);
    }

    @Test
    void 근거에_없는_금액이_문장에_있으면_근거_확인_필요다() {
        String sum = answer(pick(1, false, item("둘이 합쳐 800만원을 이체했다", ev(2, "300만원을 [받은계좌1]로 이체했다"))),
                pick(2, false, reason("b")), pick(5, true, reason("c")));

        var reason = run(new FakeLlm(sum)).picks().getFirst().reason();

        assertThat(reason.status()).isEqualTo(EvidenceStatus.NEEDS_CHECK);
        assertThat(reason.unverifiedAmounts()).containsExactly("800만원");
    }

    @Test
    void 근거를_사건과_문장_번호로_되돌릴_수_있다() {
        SimilarResult result = run(new FakeLlm(VALID));

        assertThat(result.sentences()).hasSize(14);
        assertThat(result.sentences().subList(0, 5)).containsExactly(
                new SimilarResult.SentenceRef(0, 1), new SimilarResult.SentenceRef(0, 2),
                new SimilarResult.SentenceRef(1, 1), new SimilarResult.SentenceRef(1, 2),
                new SimilarResult.SentenceRef(2, 1));
    }

    @Test
    void 후보_번호는_스키마_enum으로_묶는다() {
        FakeLlm llm = new FakeLlm(VALID);

        run(llm);

        assertThat(llm.schemas.getFirst()).contains("\"enum\": [1, 2, 3, 4, 5, 6]");
    }

    // ---- 형식 오류: 틀린 응답 뒤 올바른 응답으로 다시 요청한다 ----

    private void assertRetried(String wrong, String... messages) {
        FakeLlm llm = new FakeLlm(wrong, VALID);

        SimilarResult result = run(llm);

        assertThat(result.failure()).isNull();
        assertThat(llm.inputs).hasSize(2);
        assertThat(llm.inputs.get(1)).contains("지난 답의 형식 오류").contains(messages);
    }

    @Test
    void 후보_밖_번호는_형식_오류로_다시_요청한다() {
        assertRetried(answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(7, true, reason("c"))), "caseNo 7");
    }

    @Test
    void 같은_후보를_두_번_고르면_형식_오류로_다시_요청한다() {
        assertRetried(answer(pick(1, false, reason("a")), pick(1, false, reason("b")), pick(5, true, reason("c"))), "caseNo 1가 두 번 나옴");
    }

    @Test
    void 고른_수가_3건_미만이거나_5건_초과면_형식_오류로_다시_요청한다() {
        assertRetried(answer(pick(1, false, reason("a")), pick(5, true, reason("c"))), "고른 사례는 3~5건");
        assertRetried(answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(3, false, reason("c")),
                pick(4, false, reason("d")), pick(5, true, reason("e")), pick(6, false, reason("f"))), "고른 사례는 3~5건");
    }

    @Test
    void 차이점이_4개_이상이면_형식_오류로_다시_요청한다() {
        String d = item("차이", ev(3, "후보 1의 링크를 눌렀다"));
        assertRetried(answer(pick(1, false, reason("a"), d, d, d, d), pick(2, false, reason("b")), pick(5, true, reason("c"))),
                "differences는 3개 이하");
    }

    @Test
    void 지급과_반려가_둘_다_있는데_contrast가_1건이_아니면_형식_오류로_다시_요청한다() {
        assertRetried(answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(5, false, reason("c"))),
                "contrast가 true인 사례는 정확히 1건");
        assertRetried(answer(pick(1, true, reason("a")), pick(2, false, reason("b")), pick(5, true, reason("c"))),
                "contrast가 true인 사례는 정확히 1건");
    }

    @Test
    void 지급과_반려가_둘_다_있는데_고른_결정이_모두_같으면_형식_오류로_다시_요청한다() {
        assertRetried(answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(3, true, reason("c"))),
                "고른 사례의 결정이 모두 같음");
    }

    @Test
    void 후보의_결정이_한_종류뿐이면_contrast는_모두_false여야_한다() {
        List<Subject> same = candidates(APPROVED, APPROVED, APPROVED, APPROVED);
        String valid = answer(pick(1, false, reason("a")), pick(2, false, reason("b")), pick(3, false, reason("c")));
        String wrong = answer(pick(1, true, reason("a")), pick(2, false, reason("b")), pick(3, false, reason("c")));
        FakeLlm llm = new FakeLlm(wrong, valid);

        SimilarResult result = new SimilarCaseService(llm).compare(CURRENT, same);

        assertThat(result.failure()).isNull();
        assertThat(llm.inputs.get(1)).contains("후보의 결정이 한 종류뿐이므로 contrast는 모두 false");
        assertThat(result.picks()).noneMatch(SimilarResult.Pick::contrast);
    }

    @Test
    void 후보가_3건_미만이면_후보_전부를_골라야_한다() {
        List<Subject> two = candidates(APPROVED, REJECTED);
        String valid = answer(pick(1, false, reason("a")), pick(2, true, reason("b")));
        FakeLlm llm = new FakeLlm(answer(pick(1, true, reason("a"))), valid);

        SimilarResult result = new SimilarCaseService(llm).compare(CURRENT, two);

        assertThat(result.failure()).isNull();
        assertThat(llm.inputs.get(1)).contains("고른 사례는 2건");
        assertThat(result.picks()).hasSize(2);
    }

    @Test
    void 형식_오류가_계속되면_FORMAT_실패로_끝난다() {
        String bad = answer(pick(1, false, reason("a")));

        SimilarResult result = run(new FakeLlm(bad, bad, bad));

        assertThat(result.failure().kind()).isEqualTo(LlmFailure.Kind.FORMAT);
        assertThat(result.picks()).isNull();
        assertThat(result.calls()).hasSize(3);
    }

    @Test
    void 거절과_호출_오류는_실패로_반환한다() {
        assertThat(run(new FakeLlm(FakeLlm.REFUSE)).failure().kind()).isEqualTo(LlmFailure.Kind.REFUSED);
        assertThat(run(new FakeLlm(FakeLlm.ERROR)).failure().kind()).isEqualTo(LlmFailure.Kind.CALL_ERROR);
        assertThat(run(new FakeLlm(FakeLlm.TEMPORARY)).failure().retryable()).isTrue();
    }

    @Test
    void 결정_문장은_승인_비율_또는_반려_종류다() {
        assertThat(SimilarCaseService.decisionText(APPROVED)).isEqualTo("승인, 배상비율 30%");
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.APPROVED, new BigDecimal("37.50"), BigDecimal.TEN, null)))
                .isEqualTo("승인, 배상비율 37.5%");
        assertThat(SimilarCaseService.decisionText(REJECTED)).isEqualTo("반려(제외 사유)");
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.REJECTED, null, null, RejectKind.GROSS_NEGLIGENCE)))
                .isEqualTo("반려(중과실)");
        assertThat(SimilarCaseService.decisionText(new CaseDecision(Kind.REJECTED, null, null, null))).isEqualTo("반려");
    }
}
