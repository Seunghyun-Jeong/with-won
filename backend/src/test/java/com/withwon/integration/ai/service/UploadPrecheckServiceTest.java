package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FakeLlm.ev;
import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.PrecheckNotice;
import com.withwon.domain.ai.PrecheckReason;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.PrecheckAppInput;
import com.withwon.integration.ai.dto.PrecheckAppInput.SelectedTransfer;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.service.FormLines.Lines;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// 업로드 사전 점검의 판정 순서(다른 서류, 필수 칸, 앱 입력과 비교). 값은 모두 가상이고 LLM은 FakeLlm이다.
class UploadPrecheckServiceTest {

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 18, 15, 10, 30);
    private static final PrecheckAppInput APP = new PrecheckAppInput("홍길순", List.of("1111-22-333333"),
            List.of(new SelectedTransfer("다라은행", "220-456-789012", 3_000_000L, AT)));
    private static final PrecheckAppInput APP_WITHOUT_TRANSACTIONS = new PrecheckAppInput("홍길순",
            List.of("1111-22-333333"), List.of());
    // 제목 줄이 없어 분류를 부르게 하는 서류의 마스킹된 글
    private static final List<EvidenceFragment> FRAGMENTS = List.of(
            new EvidenceFragment(1, ClassifyService.DOCUMENT, null, null, "접수번호 서울가나경찰서"));

    private static List<ReadLine> relief(boolean title, String holder, String... band) {
        Lines l = FormLines.formPage(new Lines(0), 1, holder, band);
        if (title) {
            l.add(1, 0.40, 0.02, "피해구제 신청서");
        }
        return l.lines;
    }

    private static List<ReadLine> reliefOk(boolean title) {
        return relief(title, "박사기", "2026. 11. 18. 15:10", "3,000,000원");
    }

    private static List<ReadLine> police(boolean title, boolean caseNumber, String damage, String account) {
        List<String> texts = new ArrayList<>();
        if (title) {
            texts.add("사건사고사실확인원");
        }
        if (caseNumber) {
            texts.add("접수번호 서울가나경찰서 2026-005678");
        }
        texts.add("피해금액 금 " + damage + "원정");
        texts.add("서울가나경찰서장");
        texts.add("(신고내용)");
        texts.add("피해자 명의 가나은행 계좌(1111-22-333333)에서 KB다라은행 " + account + "(예금주 박사기)로 3,000,000원을 이체하게 하여 편취하였다는 신고임.");
        List<ReadLine> lines = new ArrayList<>(FormLines.police(texts.toArray(String[]::new)));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.05, 0.01), "성 명"));
        lines.add(new ReadLine(1, new Bbox(0.30, 0.50, 0.05, 0.01), "홍길순"));
        return lines;
    }

    private static List<ReadLine> policeOk() {
        return police(true, true, "3,000,000", "220-456-789012");
    }

    private static String classifyAnswer(DocumentType type) {
        return "{\"documentType\": \"" + type + "\", \"reason\": \"서식이 다르다\", \"evidence\": [" + ev(1, "접수번호") + "]}";
    }

    /** 필수 칸 확인 응답. 칸마다 {이름, 채워짐, 근거} */
    private static String fieldsAnswer(String... fields) {
        return "{\"fields\": [" + String.join(", ", fields) + "]}";
    }

    private static String field(String name, boolean filled, String... evidence) {
        return "{\"name\": \"" + name + "\", \"filled\": " + filled + ", \"evidence\": [" + String.join(", ", evidence) + "]}";
    }

    private static List<ReadLine> without(List<ReadLine> lines, String text) {
        return lines.stream().filter(l -> !l.text().equals(text)).toList();
    }

    private static UploadPrecheckService.Checked check(FakeLlm llm, DocumentType type, List<ReadLine> lines, PrecheckAppInput app) {
        return new UploadPrecheckService(new ClassifyService(llm), new PrecheckFieldsService(llm)).check(type, lines, FRAGMENTS, List.of(), app);
    }

    private static List<String> codes(List<PrecheckMessage> messages) {
        return messages.stream().map(PrecheckMessage::code).toList();
    }

    @Test
    void 서식_제목이_있으면_LLM을_부르지_않고_다음_단계로_간다() {
        FakeLlm llm = new FakeLlm();

        var checked = check(llm, DocumentType.RELIEF_APPLICATION, reliefOk(true), APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.calls()).isEmpty();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().notices()).isEmpty();
    }

    @Test
    void 제목은_공백을_무시하고_한_줄이_제목뿐일_때만_인정한다() {
        // 확인원 자리에 올린 신청서의 첨부서류 목록에도 "사건사고사실확인원"이 있다
        List<ReadLine> lines = reliefOk(false);
        lines.add(new ReadLine(1, new Bbox(0.1, 0.9, 0.1, 0.01), "첨부서류 사건사고사실확인원 1부"));
        FakeLlm llm = new FakeLlm(classifyAnswer(DocumentType.RELIEF_APPLICATION));

        var checked = check(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(llm.inputs).hasSize(1);
        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.WRONG_DOCUMENT.name());
    }

    @Test
    void 제목이_없고_분류가_다른_종류로_검증되면_막고_무엇으로_보이는지_알린다() {
        FakeLlm llm = new FakeLlm(classifyAnswer(DocumentType.INCIDENT_CONFIRMATION));

        var checked = check(llm, DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(checked.verdict().reasons()).hasSize(1);
        PrecheckMessage reason = checked.verdict().reasons().getFirst();
        assertThat(reason.code()).isEqualTo(PrecheckReason.WRONG_DOCUMENT.name());
        assertThat(reason.message()).contains("피해구제신청서").contains("사건사고사실확인원");
        assertThat(checked.calls()).hasSize(1);
    }

    @Test
    void 제목이_없어도_분류가_같은_종류면_다음_단계로_간다() {
        var checked = check(new FakeLlm(classifyAnswer(DocumentType.RELIEF_APPLICATION)),
                DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 분류의_근거가_검증되지_않으면_막지_않는다() {
        String unverified = "{\"documentType\": \"INCIDENT_CONFIRMATION\", \"reason\": \"서식이 다르다\", \"evidence\": ["
                + ev(1, "없는 글") + "]}";

        var checked = check(new FakeLlm(unverified), DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 분류가_실패하면_통과로_보고_필수_칸_단계로_간다() {
        // 분류 호출 오류. 서류 값은 정상이라 통과하고, 값이 비면 이 단계 때문에가 아니라 필수 칸 때문에 막힌다.
        var passed = check(new FakeLlm(FakeLlm.ERROR), DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);
        var blocked = check(new FakeLlm(FakeLlm.ERROR, fieldsAnswer(field("사건번호", false))), DocumentType.INCIDENT_CONFIRMATION,
                police(false, false, "3,000,000", "220-456-789012"), APP);

        assertThat(passed.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(blocked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(codes(blocked.verdict().reasons())).containsExactly(PrecheckReason.MISSING_FIELDS.name());
        assertThat(blocked.calls()).hasSize(2);
    }

    @Test
    void 마스킹된_줄이_하나도_없으면_분류를_부르지_않는다() {
        FakeLlm llm = new FakeLlm();
        var noText = List.of(new EvidenceFragment(1, ClassifyService.DOCUMENT, null, null, null));

        var checked = new UploadPrecheckService(new ClassifyService(llm), new PrecheckFieldsService(llm)).check(DocumentType.RELIEF_APPLICATION,
                reliefOk(false), noText, List.of(), APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 신청서의_이름이_비면_막고_빠진_칸_이름을_알린다() {
        // 성명 라벨이 없고 거래 금액도 없는 신청서
        Lines l = new Lines(0).add(1, 0.15, 0.25, "가나은행").add(1, 0.30, 0.25, "1111-22-333333").add(1, 0.60, 0.25, "명의인")
                .add(1, 0.15, 0.40, "다라은행").add(1, 0.30, 0.40, "220-456-789012").add(1, 0.60, 0.40, "명의인")
                .add(1, 0.40, 0.02, "피해구제신청서");

        var checked = check(new FakeLlm(fieldsAnswer(field("이름", false), field("거래 금액", false))),
                DocumentType.RELIEF_APPLICATION, l.lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        PrecheckMessage reason = checked.verdict().reasons().getFirst();
        assertThat(reason.code()).isEqualTo(PrecheckReason.MISSING_FIELDS.name());
        assertThat(reason.message()).contains("피해구제신청서").contains("이름").contains("거래 금액").doesNotContain("피해자 계좌");
    }

    @Test
    void 신청서에_거래가_하나도_없으면_막는다() {
        Lines l = new Lines(0).add(1, 0.10, 0.10, "성명").add(1, 0.30, 0.10, "홍길순").add(1, 0.40, 0.02, "피해구제신청서");

        var checked = check(new FakeLlm(fieldsAnswer(field("피해자 계좌", false), field("거래 금액", false))),
                DocumentType.RELIEF_APPLICATION, l.lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(checked.verdict().reasons().getFirst().message()).contains("피해자 계좌").contains("이체 거래");
    }

    @Test
    void 확인원의_사건번호가_비면_막고_고객이_할_일을_알린다() {
        var checked = check(new FakeLlm(fieldsAnswer(field("사건번호", false))), DocumentType.INCIDENT_CONFIRMATION,
                police(true, false, "3,000,000", "220-456-789012"), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(checked.verdict().reasons().getFirst().message())
                .isEqualTo("사건사고사실확인원에서 다음 칸을 읽지 못했습니다: 사건번호. 사진이 흐리거나 잘렸다면 다시 올려 주세요.");
    }

    @Test
    void 확인원은_사건번호와_발급기관이_있으면_통과한다() {
        var checked = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION, policeOk(), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().notices()).isEmpty();
    }

    @Test
    void 은행_표기가_달라도_규칙으로_같으면_안내하지_않는다() {
        // 서류 "KB다라은행"과 원장 "다라은행"(영문 약칭과 은행 이름을 뗀 "다라"로 비교)
        var checked = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION, policeOk(), APP);

        assertThat(checked.verdict().notices()).isEmpty();
    }

    @Test
    void 금액이_다르면_통과하고_안내를_붙인다() {
        PrecheckAppInput app = new PrecheckAppInput("홍길순", List.of("1111-22-333333"),
                List.of(new SelectedTransfer("다라은행", "220-456-789012", 3_500_000L, AT)));

        var checked = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, reliefOk(true), app);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().reasons()).isEmpty();
        assertThat(codes(checked.verdict().notices())).containsExactly(PrecheckNotice.TRANSFER_AMOUNT_MISMATCH.name());
        assertThat(checked.verdict().notices().getFirst().message()).contains("3,000,000원").contains("3,500,000원");
    }

    @Test
    void 같은_계좌로_보낸_고른_거래들은_합계로_비교한다() {
        PrecheckAppInput app = new PrecheckAppInput("홍길순", List.of("1111-22-333333"), List.of(
                new SelectedTransfer("다라은행", "220-456-789012", 1_000_000L, AT.plusMinutes(5)),
                new SelectedTransfer("다라은행", "220456789012", 2_000_000L, AT)));

        var checked = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, reliefOk(true), app);

        assertThat(checked.verdict().notices()).isEmpty();
    }

    @Test
    void 신청서의_첫_거래_시각이_분까지_다르면_안내한다() {
        PrecheckAppInput app = new PrecheckAppInput("홍길순", List.of("1111-22-333333"),
                List.of(new SelectedTransfer("다라은행", "220-456-789012", 3_000_000L, AT.plusMinutes(1))));

        var checked = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, reliefOk(true), app);

        assertThat(codes(checked.verdict().notices())).containsExactly(PrecheckNotice.TRANSFER_TIME_MISMATCH.name());
    }

    @Test
    void 서류의_받는_계좌가_고른_거래에_없으면_양쪽을_안내한다() {
        PrecheckAppInput app = new PrecheckAppInput("홍길순", List.of("1111-22-333333"),
                List.of(new SelectedTransfer("다라은행", "999-000-111111", 3_000_000L, AT)));

        var checked = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, reliefOk(true), app);

        assertThat(codes(checked.verdict().notices())).containsExactly(
                PrecheckNotice.TRANSFER_ACCOUNT_MISMATCH.name(), PrecheckNotice.TRANSFER_NOT_IN_DOCUMENT.name());
    }

    @Test
    void 받는_은행이_다르면_안내한다() {
        PrecheckAppInput app = new PrecheckAppInput("홍길순", List.of("1111-22-333333"),
                List.of(new SelectedTransfer("가나은행", "220-456-789012", 3_000_000L, AT)));

        var checked = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION, policeOk(), app);

        assertThat(codes(checked.verdict().notices())).containsExactly(PrecheckNotice.TRANSFER_BANK_MISMATCH.name());
    }

    @Test
    void 확인원_피해금액이_고른_거래_합계와_다르면_안내한다() {
        var checked = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION,
                police(true, true, "4,000,000", "220-456-789012"), APP);

        assertThat(codes(checked.verdict().notices())).containsExactly(PrecheckNotice.DAMAGE_AMOUNT_MISMATCH.name());
    }

    @Test
    void 고른_거래가_없으면_이체와_피해금액_비교를_하지_않는다() {
        var relief = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION,
                relief(true, "박사기", "2026. 11. 19. 01:00", "9,000,000원"), APP_WITHOUT_TRANSACTIONS);
        var police = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION,
                police(true, true, "4,000,000", "999-000-111111"), APP_WITHOUT_TRANSACTIONS);

        assertThat(relief.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(relief.verdict().notices()).isEmpty();
        assertThat(police.verdict().notices()).isEmpty();
    }

    @Test
    void 이름과_피해자_계좌가_고객과_다르면_안내한다() {
        PrecheckAppInput app = new PrecheckAppInput("김우리", List.of("9999-88-777777"), APP.selected());

        var relief = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, reliefOk(true), app);
        var police = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION, policeOk(), app);

        assertThat(codes(relief.verdict().notices())).containsExactly(
                PrecheckNotice.NAME_MISMATCH.name(), PrecheckNotice.VICTIM_ACCOUNT_MISMATCH.name());
        // 확인원은 이름만 비교한다(피해자 계좌 비교는 신청서만)
        assertThat(codes(police.verdict().notices())).containsExactly(PrecheckNotice.NAME_MISMATCH.name());
        assertThat(relief.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 안내_문구에_프롬프트나_마스킹된_글을_담지_않는다() {
        var checked = check(new FakeLlm(classifyAnswer(DocumentType.INCIDENT_CONFIRMATION)),
                DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);

        assertThat(checked.verdict().reasons().getFirst().message()).doesNotContain("서식이 다르다").doesNotContain("접수번호");
    }

    // ---- 필수 칸을 정규식이 못 찾았을 때 LLM으로 확인 ----

    /** 정규식은 못 찾고(하이픈 앞뒤 공백) "접수번호" 라벨은 있는 줄 */
    private static final String SPLIT_CASE = "사건 접수번호 서울가나경찰서 2026 - 005678";

    private static List<ReadLine> policeWithSplitCase() {
        List<ReadLine> lines = new ArrayList<>(police(true, false, "3,000,000", "220-456-789012"));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.40, 0.01), SPLIT_CASE));
        return lines;
    }

    /** 마스킹된 글이 줄 글과 같고 fragment ID가 줄 번호인 입력(AiJobService.precheck와 같은 번호 체계) */
    private static List<EvidenceFragment> fragmentsOf(List<ReadLine> lines) {
        List<EvidenceFragment> fragments = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            fragments.add(new EvidenceFragment(i + 1, ClassifyService.DOCUMENT, null, null, lines.get(i).text()));
        }
        return fragments;
    }

    private static UploadPrecheckService.Checked checkLines(FakeLlm llm, DocumentType type, List<ReadLine> lines, PrecheckAppInput app) {
        return new UploadPrecheckService(new ClassifyService(llm), new PrecheckFieldsService(llm))
                .check(type, lines, fragmentsOf(lines), List.of(), app);
    }

    private static int seqOf(List<ReadLine> lines, String text) {
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).text().equals(text)) {
                return i + 1;
            }
        }
        throw new AssertionError("줄이 없음: " + text);
    }

    private static List<ReadLine> replaceText(List<ReadLine> lines, String from, String to) {
        return lines.stream().map(l -> l.text().equals(from) ? new ReadLine(l.page(), l.bbox(), to) : l).toList();
    }

    @Test
    void 정규식이_필수_칸을_다_찾으면_LLM을_부르지_않는다() {
        FakeLlm llm = new FakeLlm();

        var relief = check(llm, DocumentType.RELIEF_APPLICATION, reliefOk(true), APP);
        var police = check(llm, DocumentType.INCIDENT_CONFIRMATION, policeOk(), APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(relief.calls()).isEmpty();
        assertThat(police.calls()).isEmpty();
    }

    @Test
    void 못_찾은_칸만_묻는다() {
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("발급기관", false)));
        // 사건번호는 정규식이 찾고 발급기관 줄만 없다
        List<ReadLine> lines = without(policeOk(), "서울가나경찰서장");

        check(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(llm.inputs).hasSize(1);
        assertThat(llm.inputs.getFirst()).contains("- 발급기관").doesNotContain("- 사건번호");
    }

    @Test
    void 신청서는_이름만_못_찾았으면_이름만_묻는다() {
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("이름", false)));

        check(llm, DocumentType.RELIEF_APPLICATION, without(reliefOk(true), "성 명"), APP);

        assertThat(llm.inputs.getFirst()).contains("- 이름").doesNotContain("- 피해자 계좌").doesNotContain("- 거래 금액");
    }

    @Test
    void 라벨이_있는_줄을_근거로_들면_통과한다() {
        List<ReadLine> lines = policeWithSplitCase();
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", true, ev(seqOf(lines, SPLIT_CASE), "접수번호 서울가나경찰서"))));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().reasons()).isEmpty();
        assertThat(checked.calls()).hasSize(1);
        assertThat(checked.calls().getFirst().promptVersion()).isEqualTo(PrecheckFieldsService.PROMPT_VERSION);
    }

    @Test
    void 다른_번호_줄을_근거로_들면_검증된_인용문이어도_막는다() {
        // 진짜 Claude가 낸 응답: 마스킹이 번호를 모두 가려 발급번호 줄을 사건번호의 근거로 들었다
        List<ReadLine> lines = new ArrayList<>(police(true, false, "3,000,000", "220-456-789012"));
        lines.add(new ReadLine(1, new Bbox(0.075, 0.037, 0.113, 0.012), "제2026-04817호"));
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", true, ev(seqOf(lines, "제2026-04817호"), "제2026-04817호"))));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.MISSING_FIELDS.name());
        assertThat(checked.verdict().reasons().getFirst().message()).contains("사건번호");
    }

    @Test
    void 라벨은_있어도_번호_값이_없으면_막는다() {
        // 진짜 Claude가 낸 응답: 번호 없는 "접수번호 경찰서 (날짜)" 줄을 채워진 칸의 근거로 들었다
        String noValue = "사건 접수번호 서울한빛경찰서 (2026.11.18)";
        List<ReadLine> lines = new ArrayList<>(police(true, false, "3,000,000", "220-456-789012"));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.40, 0.01), noValue));
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", true, ev(seqOf(lines, noValue), "사건 접수번호 서울한빛경찰서"))));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
    }

    @Test
    void 번호_값이_있는_근거는_통과한다() {
        String withValue = "사건 접수번호 서울한빛경찰서 2026-012874";
        List<ReadLine> lines = new ArrayList<>(police(true, false, "3,000,000", "220-456-789012"));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.40, 0.01), withValue));
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", true, ev(seqOf(lines, withValue), "2026-012874"))));

        assertThat(checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP).verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 이름_칸_오른쪽이_다른_라벨뿐이면_막는다() {
        List<ReadLine> lines = replaceText(reliefOk(true), "성 명", "성명");
        lines = new ArrayList<>(without(lines, "홍길순"));
        lines.add(new ReadLine(1, new Bbox(0.30, 0.10, 0.10, 0.012), "생년월일"));
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("이름", true, ev(seqOf(lines, "성명"), "성명"))));

        assertThat(checkLines(llm, DocumentType.RELIEF_APPLICATION, lines, APP).verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
    }

    @Test
    void 라벨은_다른_줄이어도_같은_행의_줄을_근거로_들면_통과한다() {
        List<ReadLine> lines = new ArrayList<>(police(true, false, "3,000,000", "220-456-789012"));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.10, 0.01), "사건 접수번호"));
        lines.add(new ReadLine(1, new Bbox(0.40, 0.50, 0.30, 0.01), "서울가나경찰서 2026 - 005678"));
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", true, ev(seqOf(lines, "서울가나경찰서 2026 - 005678"), "2026 - 005678"))));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 라벨과_같은_행이_아닌_줄이면_막는다() {
        List<ReadLine> lines = new ArrayList<>(police(true, false, "3,000,000", "220-456-789012"));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.10, 0.01), "사건 접수번호"));
        lines.add(new ReadLine(1, new Bbox(0.40, 0.60, 0.30, 0.01), "서울가나경찰서 2026 - 005678"));
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", true, ev(seqOf(lines, "서울가나경찰서 2026 - 005678"), "2026 - 005678"))));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
    }

    @Test
    void 신청서_표_칸은_라벨과_값이_다른_줄이어도_같은_행이면_통과한다() {
        // "성 명 :"은 정규식이 라벨로 못 읽는다. 값 줄(홍길순)이 라벨 줄과 같은 행이다.
        List<ReadLine> lines = replaceText(reliefOk(true), "성 명", "성 명 :");
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("이름", true, ev(seqOf(lines, "홍길순"), "홍길순"))));

        var checked = checkLines(llm, DocumentType.RELIEF_APPLICATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void LLM이_채워졌다고_한_칸은_앱_입력과_비교하지_않는다() {
        // 이름 칸을 LLM이 확인했다. 값이 없으니 앱의 다른 이름과도 비교하지 않는다.
        PrecheckAppInput app = new PrecheckAppInput("김우리", List.of("1111-22-333333"), APP.selected());
        List<ReadLine> lines = replaceText(reliefOk(true), "성 명", "성 명 :");
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("이름", true, ev(seqOf(lines, "성 명 :"), "성 명"))));

        var checked = checkLines(llm, DocumentType.RELIEF_APPLICATION, lines, app);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(codes(checked.verdict().notices())).doesNotContain(PrecheckNotice.NAME_MISMATCH.name());
    }

    @Test
    void 채워졌다고_했어도_인용문이_원문에_없으면_막는다() {
        List<ReadLine> lines = policeWithSplitCase();
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", true, ev(seqOf(lines, SPLIT_CASE), "원문에 없는 글"))));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.MISSING_FIELDS.name());
        assertThat(checked.verdict().reasons().getFirst().message()).contains("사건번호");
    }

    @Test
    void 채워지지_않았다고_하면_막는다() {
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("사건번호", false)));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, policeWithSplitCase(), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.MISSING_FIELDS.name());
    }

    @Test
    void 일부만_확인되면_확인되지_않은_칸만_막는다() {
        List<ReadLine> lines = without(policeWithSplitCase(), "서울가나경찰서장");
        FakeLlm llm = new FakeLlm(fieldsAnswer(
                field("사건번호", true, ev(seqOf(lines, SPLIT_CASE), "접수번호 서울가나경찰서")), field("발급기관", false)));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(checked.verdict().reasons().getFirst().message()).contains("발급기관").doesNotContain("사건번호");
    }

    @Test
    void 필수_칸_확인_호출이_실패하면_막지_않고_점검_불가로_넘긴다() {
        List<ReadLine> lines = police(true, false, "3,000,000", "220-456-789012");
        String broken = "JSON이 아님";

        var refused = check(new FakeLlm(FakeLlm.REFUSE), DocumentType.INCIDENT_CONFIRMATION, lines, APP);
        var error = check(new FakeLlm(FakeLlm.ERROR), DocumentType.INCIDENT_CONFIRMATION, lines, APP);
        var format = check(new FakeLlm(broken, broken, broken), DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        for (var checked : List.of(refused, error, format)) {
            assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.UNAVAILABLE);
            assertThat(checked.verdict().reasons()).isEmpty();
            assertThat(codes(checked.verdict().notices())).containsExactly(PrecheckNotice.AUTO_CHECK_UNAVAILABLE.name());
            assertThat(checked.calls()).isNotEmpty();
        }
        assertThat(format.calls()).hasSize(1 + LlmTask.FORMAT_RETRIES);
    }

    @Test
    void 칸_이름이_목록에_없으면_형식_오류로_다시_요청한다() {
        List<ReadLine> lines = policeWithSplitCase();
        String quoted = ev(seqOf(lines, SPLIT_CASE), "접수번호 서울가나경찰서");
        FakeLlm llm = new FakeLlm(fieldsAnswer(field("없는 칸", true, quoted)), fieldsAnswer(field("사건번호", true, quoted)));

        var checked = checkLines(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(llm.inputs).hasSize(2);
        assertThat(llm.inputs.get(1)).contains("지난 답의 형식 오류");
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 다른_서류로_막혔으면_필수_칸을_묻지_않는다() {
        // 이름 칸도 비어 있지만 분류가 먼저 막는다
        FakeLlm llm = new FakeLlm(classifyAnswer(DocumentType.INCIDENT_CONFIRMATION));

        var checked = check(llm, DocumentType.RELIEF_APPLICATION, without(reliefOk(false), "성 명"), APP);

        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.WRONG_DOCUMENT.name());
        assertThat(llm.inputs).hasSize(1);
        assertThat(checked.calls()).hasSize(1);
    }

    @Test
    void 마스킹된_줄이_하나도_없으면_필수_칸도_묻지_않고_점검_불가로_넘긴다() {
        FakeLlm llm = new FakeLlm();
        var noText = List.of(new EvidenceFragment(1, ClassifyService.DOCUMENT, null, null, null));

        var checked = new UploadPrecheckService(new ClassifyService(llm), new PrecheckFieldsService(llm)).check(
                DocumentType.INCIDENT_CONFIRMATION, police(true, false, "3,000,000", "220-456-789012"), noText, List.of(), APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.UNAVAILABLE);
    }

    @Test
    void 분류와_필수_칸_확인이_일시적으로_실패하면_큐가_다시_돌리도록_실패를_돌려준다() {
        var classify = check(new FakeLlm(FakeLlm.TEMPORARY), DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);
        var fields = check(new FakeLlm(FakeLlm.TEMPORARY), DocumentType.INCIDENT_CONFIRMATION,
                police(true, false, "3,000,000", "220-456-789012"), APP);
        var permanent = check(new FakeLlm(FakeLlm.ERROR), DocumentType.INCIDENT_CONFIRMATION,
                police(true, false, "3,000,000", "220-456-789012"), APP);

        for (var checked : List.of(classify, fields)) {
            assertThat(checked.transientFailure()).isNotNull();
            assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.UNAVAILABLE);
        }
        assertThat(permanent.transientFailure()).isNull();
    }

    @Test
    void 작업_fingerprint는_필수_칸_프롬프트_버전을_포함한다() {
        assertThat(UploadPrecheckService.inputVersion()).contains(PrecheckFieldsService.PROMPT_VERSION);
    }

    @Test
    void 점검_대상은_신청서와_확인원뿐이다() {
        assertThat(UploadPrecheckService.isTarget("RELIEF_APPLICATION")).isTrue();
        assertThat(UploadPrecheckService.isTarget("INCIDENT_CONFIRMATION")).isTrue();
        for (DocumentType type : DocumentType.values()) {
            if (type != DocumentType.RELIEF_APPLICATION && type != DocumentType.INCIDENT_CONFIRMATION) {
                assertThat(UploadPrecheckService.isTarget(type.name())).as(type.name()).isFalse();
            }
        }
        assertThat(UploadPrecheckService.isTarget("APPLICATION")).isFalse();
    }
}
