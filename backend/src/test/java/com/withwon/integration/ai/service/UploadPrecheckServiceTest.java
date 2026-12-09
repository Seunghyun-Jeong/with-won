package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FakeLlm.ev;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.ai.PrecheckNotice;
import com.withwon.domain.ai.PrecheckReason;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.PrecheckAppInput;
import com.withwon.integration.ai.dto.PrecheckAppInput.SelectedTransfer;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.service.FormLines.Lines;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// 업로드 사전 점검의 판정 순서(다른 서류, 앱 입력과 비교). 값은 모두 가상이고 LLM은 FakeLlm이다.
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
        if (title) {
            // 제목은 서류 위쪽에 있다(제목 영역은 첫 쪽 위 42%)
            lines.set(0, new ReadLine(1, new Bbox(0.4, 0.02, 0.2, 0.02), "사건사고사실확인원"));
        }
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

    private static List<ReadLine> without(List<ReadLine> lines, String text) {
        return lines.stream().filter(l -> !l.text().equals(text)).toList();
    }

    private static UploadPrecheckService.Checked check(FakeLlm llm, DocumentType type, List<ReadLine> lines, PrecheckAppInput app) {
        return new UploadPrecheckService(new ClassifyService(llm), new TransferFindService(llm)).check(type, lines, FRAGMENTS, List.of(), app);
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
    void 제목_영역_밖의_같은_글은_제목으로_보지_않는다() {
        // 확인원 자리에 올린 신청서의 첨부서류 목록에도 "사건사고사실확인원" 줄이 있다(아래쪽이라 제목이 아니다)
        List<ReadLine> lines = reliefOk(false);
        lines.add(new ReadLine(1, new Bbox(0.1, 0.9, 0.1, 0.01), "사건 사고 사실확인원"));
        FakeLlm llm = new FakeLlm(classifyAnswer(DocumentType.RELIEF_APPLICATION));

        var checked = check(llm, DocumentType.INCIDENT_CONFIRMATION, lines, APP);

        assertThat(llm.inputs).hasSize(1);
        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.WRONG_DOCUMENT.name());
    }

    @Test
    void 제목이_다른_종류면_분류를_부르지_않고_바로_막는다() {
        FakeLlm llm = new FakeLlm();

        var checked = check(llm, DocumentType.INCIDENT_CONFIRMATION, reliefOk(true), APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.calls()).isEmpty();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.WRONG_DOCUMENT.name());
        assertThat(checked.verdict().reasons().getFirst().message()).contains("사건사고사실확인원").contains("피해구제신청서");
    }

    @Test
    void 다른_서식_제목이면_분류_없이_다른_서류로_막는다() {
        FakeLlm llm = new FakeLlm();
        List<ReadLine> lines = List.of(new ReadLine(1, new Bbox(0.3, 0.05, 0.2, 0.02), "거래내역서"));

        var checked = check(llm, DocumentType.RELIEF_APPLICATION, lines, APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.verdict().reasons().getFirst().message()).contains("다른 서류로 보입니다");
    }

    @Test
    void 김우리_신청서_확인원_줄로도_제목이_자기_종류로_읽히고_분류를_부르지_않는다() throws Exception {
        for (String[] c : new String[][] {{"01_피해구제신청서_전자.pdf.txt", "RELIEF_APPLICATION"}, {"01_피해구제신청서_스캔.pdf.txt", "RELIEF_APPLICATION"}, {"02_사건사고사실확인원.pdf.txt", "INCIDENT_CONFIRMATION"}}) {
            java.nio.file.Path file = java.nio.file.Path.of("build/ocr-kim-woori").resolve(c[0]);
            org.junit.jupiter.api.Assumptions.assumeTrue(java.nio.file.Files.exists(file), "김우리 OCR 결과가 없어 건너뜀: " + file);
            List<ReadLine> lines = new ArrayList<>();
            for (String l : java.nio.file.Files.readAllLines(file)) {
                if (!l.isBlank()) {
                    String[] p = l.split("\t", 3);
                    double[] b = java.util.stream.Stream.of(p[1].split(",")).mapToDouble(Double::parseDouble).toArray();
                    lines.add(new ReadLine(Integer.parseInt(p[0]), new Bbox(b[0], b[1], b[2], b[3]), p[2]));
                }
            }
            FakeLlm llm = new FakeLlm();

            check(llm, DocumentType.valueOf(c[1]), lines, APP);

            assertThat(llm.inputs).as(c[0]).isEmpty();
        }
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
    void 분류가_실패하면_막지_않고_통과로_본다() {
        var checked = check(new FakeLlm(FakeLlm.ERROR), DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.calls()).hasSize(1);
    }

    @Test
    void 마스킹된_줄이_하나도_없으면_분류를_부르지_않는다() {
        FakeLlm llm = new FakeLlm();
        var noText = List.of(new EvidenceFragment(1, ClassifyService.DOCUMENT, null, null, null));

        var checked = new UploadPrecheckService(new ClassifyService(llm), new TransferFindService(llm)).check(DocumentType.RELIEF_APPLICATION,
                reliefOk(false), noText, List.of(), APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
    }

    @Test
    void 필수_칸을_못_읽어도_막지_않고_통과한다() {
        // 성명 라벨, 거래 금액이 없는 신청서와 접수번호, 발급 기관이 없는 확인원. 빈 칸은 고객이 확인 화면에서 채운다.
        Lines l = new Lines(0).add(1, 0.15, 0.25, "가나은행").add(1, 0.30, 0.25, "1111-22-333333").add(1, 0.60, 0.25, "명의인")
                .add(1, 0.15, 0.40, "다라은행").add(1, 0.30, 0.40, "220-456-789012").add(1, 0.60, 0.40, "명의인")
                .add(1, 0.40, 0.02, "피해구제신청서");
        FakeLlm llm = new FakeLlm();

        var relief = check(llm, DocumentType.RELIEF_APPLICATION, l.lines, APP);
        var police = check(llm, DocumentType.INCIDENT_CONFIRMATION, police(true, false, "3,000,000", "220-456-789012"), APP);

        assertThat(relief.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(relief.verdict().reasons()).isEmpty();
        assertThat(police.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(police.verdict().reasons()).isEmpty();
        assertThat(llm.inputs).isEmpty();
    }

    @Test
    void 이체를_하나도_못_읽으면_거래_비교와_서류에_없음_안내를_하지_않는다() {
        Lines l = new Lines(0).add(1, 0.10, 0.10, "성명").add(1, 0.30, 0.10, "홍길순").add(1, 0.40, 0.02, "피해구제신청서");

        var checked = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, l.lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().notices()).isEmpty();
    }

    @Test
    void 이체_금액만_못_읽으면_금액은_비교하지_않고_계좌는_비교한다() {
        Lines l = FormLines.formPage(new Lines(0), 1, "박사기");
        l.add(1, 0.40, 0.02, "피해구제신청서");

        var checked = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, l.lines, APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().notices()).isEmpty();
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
    void 거래_불일치는_check가_아니라_조회할_때_비교하므로_check는_안내를_붙이지_않는다() {
        PrecheckAppInput app = new PrecheckAppInput("홍길순", List.of("1111-22-333333"),
                List.of(new SelectedTransfer("다라은행", "999-000-111111", 1_000L, AT)));

        var relief = check(new FakeLlm(), DocumentType.RELIEF_APPLICATION, reliefOk(true), app);
        var police = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION,
                police(true, true, "4,000,000", "220-456-789012"), app);

        assertThat(relief.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(relief.verdict().notices()).isEmpty();
        assertThat(police.verdict().notices()).isEmpty();
    }

    @Test
    void 이름_불일치_안내만_붙인다() {
        PrecheckAppInput app = new PrecheckAppInput("다른이름", List.of("1111-22-333333"),
                List.of(new SelectedTransfer("다라은행", "220-456-789012", 1_000L, AT)));

        var checked = check(new FakeLlm(), DocumentType.INCIDENT_CONFIRMATION, policeOk(), app);

        assertThat(codes(checked.verdict().notices())).containsExactly(PrecheckNotice.NAME_MISMATCH.name());
    }

    private static boolean mismatch(DocumentType type, List<ReadLine> lines, PrecheckAppInput app) {
        return mismatch(type, valuesOf(type, lines), app.selected());
    }

    private static boolean mismatch(DocumentType type, Map<String, String> values, List<SelectedTransfer> selected) {
        return UploadPrecheckService.transactionMismatches(type, List.of(values), selected).getFirst();
    }

    private static Map<String, String> transfer(String account, String amount) {
        Map<String, String> values = new HashMap<>();
        values.put("transfer1Account", account);
        values.put("transfer1Amount", amount);
        return values;
    }

    private static Map<String, String> valuesOf(DocumentType type, List<ReadLine> lines) {
        Map<String, String> values = new HashMap<>();
        ConfirmationFields.of(type, lines).forEach(f -> values.put(f.key(), f.value()));
        return values;
    }

    private static PrecheckAppInput appWith(SelectedTransfer... selected) {
        return new PrecheckAppInput("홍길순", List.of("1111-22-333333"), List.of(selected));
    }

    @Test
    void 서류와_고른_거래가_맞으면_불일치가_아니다() {
        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, reliefOk(true), APP)).isFalse();
        assertThat(mismatch(DocumentType.INCIDENT_CONFIRMATION, policeOk(), APP)).isFalse();
    }

    @Test
    void 은행_표기가_달라도_규칙으로_같으면_불일치가_아니다() {
        // 서류 "KB다라은행"과 원장 "다라은행"(영문 약칭과 은행 이름을 뗀 "다라"로 비교)
        assertThat(mismatch(DocumentType.INCIDENT_CONFIRMATION, policeOk(), APP)).isFalse();
    }

    @Test
    void 이체_금액이_다르면_불일치다() {
        var app = appWith(new SelectedTransfer("다라은행", "220-456-789012", 3_500_000L, AT));

        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, reliefOk(true), app)).isTrue();
    }

    @Test
    void 같은_계좌로_보낸_고른_거래들은_합계로_비교한다() {
        var app = appWith(new SelectedTransfer("다라은행", "220-456-789012", 1_000_000L, AT.plusMinutes(5)),
                new SelectedTransfer("다라은행", "220456789012", 2_000_000L, AT));

        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, reliefOk(true), app)).isFalse();
    }

    @Test
    void 신청서의_첫_거래_시각이_분까지_다르면_불일치다() {
        var app = appWith(new SelectedTransfer("다라은행", "220-456-789012", 3_000_000L, AT.plusMinutes(1)));

        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, reliefOk(true), app)).isTrue();
    }

    @Test
    void 서류의_받는_계좌가_고른_거래에_없으면_불일치다() {
        var app = appWith(new SelectedTransfer("다라은행", "999-000-111111", 3_000_000L, AT));

        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, reliefOk(true), app)).isTrue();
    }

    @Test
    void 고른_거래의_받는_계좌가_서류에_없으면_불일치다() {
        var app = appWith(new SelectedTransfer("다라은행", "220-456-789012", 2_000_000L, AT),
                new SelectedTransfer("다라은행", "999-000-111111", 1_000_000L, AT));

        assertThat(mismatch(DocumentType.INCIDENT_CONFIRMATION, policeOk(), app)).isTrue();
    }

    @Test
    void 서류의_계좌를_못_읽은_이체가_있으면_서류에_없음으로_보지_않는다() {
        var app = appWith(new SelectedTransfer("다라은행", "220-456-789012", 2_000_000L, AT),
                new SelectedTransfer("다라은행", "999-000-111111", 1_000_000L, AT));
        Map<String, String> values = new HashMap<>();
        values.put("transfer1Account", "220-456-789012");
        values.put("transfer1Amount", "2000000");
        values.put("transfer2Account", "");
        values.put("transfer2Amount", "1000000");

        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, values, app.selected())).isFalse();
    }

    private static final SelectedTransfer KB = new SelectedTransfer("국민은행", "941802-00-275816", 6_700_000L, AT);
    private static final SelectedTransfer HANA = new SelectedTransfer("하나은행", "620-308815-27507", 5_000_000L, AT.plusMinutes(13));
    private static final SelectedTransfer KAKAO = new SelectedTransfer("카카오뱅크", "3333-27-9014462", 3_000_000L, AT.plusHours(3));

    @Test
    void 신청서를_쪽마다_따로_올려도_고른_거래가_나눠_있으면_불일치가_아니다() {
        var docs = List.of(transfer("941802-00-275816", "6700000"), transfer("620-308815-27507", "5000000"),
                transfer("3333-27-9014462", "3000000"));

        assertThat(UploadPrecheckService.transactionMismatches(DocumentType.RELIEF_APPLICATION, docs, List.of(KB, HANA, KAKAO)))
                .containsExactly(false, false, false);
    }

    @Test
    void 신청서들을_합쳐도_고른_거래의_계좌가_빠졌으면_모두_불일치다() {
        var docs = List.of(transfer("941802-00-275816", "6700000"), transfer("620-308815-27507", "5000000"));

        assertThat(UploadPrecheckService.transactionMismatches(DocumentType.RELIEF_APPLICATION, docs, List.of(KB, HANA, KAKAO)))
                .containsExactly(true, true);
    }

    @Test
    void 신청서_중_한_장에_못_읽은_계좌가_있으면_빠진_계좌로_보지_않는다() {
        var docs = List.of(transfer("941802-00-275816", "6700000"), transfer("", "5000000"));

        assertThat(UploadPrecheckService.transactionMismatches(DocumentType.RELIEF_APPLICATION, docs, List.of(KB, HANA, KAKAO)))
                .containsExactly(false, false);
    }

    @Test
    void 신청서_중_한_장에서_이체를_하나도_못_읽으면_빠진_계좌로_보지_않는다() {
        var docs = List.of(transfer("941802-00-275816", "6700000"), new HashMap<String, String>());

        assertThat(UploadPrecheckService.transactionMismatches(DocumentType.RELIEF_APPLICATION, docs, List.of(KB, HANA)))
                .containsExactly(false, false);
    }

    @Test
    void 신청서_한_장의_금액이_틀리면_그_장만_불일치다() {
        var docs = List.of(transfer("941802-00-275816", "6700000"), transfer("620-308815-27507", "4000000"),
                transfer("3333-27-9014462", "3000000"));

        assertThat(UploadPrecheckService.transactionMismatches(DocumentType.RELIEF_APPLICATION, docs, List.of(KB, HANA, KAKAO)))
                .containsExactly(false, true, false);
    }

    @Test
    void 받는_은행이_다르면_불일치다() {
        var app = appWith(new SelectedTransfer("가나은행", "220-456-789012", 3_000_000L, AT));

        assertThat(mismatch(DocumentType.INCIDENT_CONFIRMATION, policeOk(), app)).isTrue();
    }

    @Test
    void 확인원_피해금액이_고른_거래_합계와_다르면_불일치다() {
        assertThat(mismatch(DocumentType.INCIDENT_CONFIRMATION, police(true, true, "4,000,000", "220-456-789012"), APP)).isTrue();
    }

    @Test
    void 고객이_입력한_금액의_쉼표를_빼고_읽고_못_읽는_값은_비교하지_않는다() {
        Map<String, String> values = new HashMap<>();
        values.put("transfer1Bank", "다라은행");
        values.put("transfer1Account", "220-456-789012");
        values.put("transfer1Amount", "3,000,000");
        values.put("transfer1At", "2026-11-18 15:10");
        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, values, APP.selected())).isFalse();

        values.put("transfer1Amount", "삼백만");
        values.put("transfer1At", "어제");
        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, values, APP.selected())).isFalse();
        values.put("transfer1Amount", "");
        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, values, APP.selected())).isFalse();

        values.put("transfer1Amount", "3,500,000");
        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, values, APP.selected())).isTrue();
    }

    @Test
    void 확인원_피해금액을_비우면_피해금액은_비교하지_않는다() {
        Map<String, String> values = new HashMap<>();
        values.put("damageAmount", " ");
        values.put("transfer1Account", "220-456-789012");
        values.put("transfer1Amount", "3,000,000");

        assertThat(mismatch(DocumentType.INCIDENT_CONFIRMATION, values, APP.selected())).isFalse();
    }

    @Test
    void 고른_거래가_없으면_이체와_피해금액_비교를_하지_않는다() {
        assertThat(mismatch(DocumentType.RELIEF_APPLICATION,
                relief(true, "박사기", "2026. 11. 19. 01:00", "9,000,000원"), APP_WITHOUT_TRANSACTIONS)).isFalse();
        assertThat(mismatch(DocumentType.INCIDENT_CONFIRMATION,
                police(true, true, "4,000,000", "999-000-111111"), APP_WITHOUT_TRANSACTIONS)).isFalse();
    }

    @Test
    void 이체를_하나도_못_읽으면_불일치가_아니다() {
        Lines l = new Lines(0).add(1, 0.10, 0.10, "성명").add(1, 0.30, 0.10, "홍길순").add(1, 0.40, 0.02, "피해구제신청서");

        assertThat(mismatch(DocumentType.RELIEF_APPLICATION, l.lines, APP)).isFalse();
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

    @Test
    void 분류가_일시적으로_실패하면_큐가_다시_돌리도록_실패를_돌려준다() {
        var temporary = check(new FakeLlm(FakeLlm.TEMPORARY), DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);
        var permanent = check(new FakeLlm(FakeLlm.ERROR), DocumentType.RELIEF_APPLICATION, reliefOk(false), APP);

        assertThat(temporary.transientFailure()).isNotNull();
        assertThat(temporary.verdict().status()).isEqualTo(PrecheckStatus.UNAVAILABLE);
        assertThat(permanent.transientFailure()).isNull();
    }

    @Test
    void 작업_fingerprint는_점검_규칙과_분류_이체_찾기_프롬프트_버전을_포함한다() {
        assertThat(UploadPrecheckService.inputVersion()).contains(UploadPrecheckService.RULES_VERSION)
                .contains(ClassifyService.PROMPT_VERSION).contains(TransferFindService.PROMPT_VERSION);
        assertThat(UploadPrecheckService.RULES_VERSION).isEqualTo("precheck-v5");
    }

    // ---- 코드가 놓친 이체를 LLM이 찾는 경우 ----

    private static final PrecheckAppInput APP_THREE = new PrecheckAppInput("한소윤", List.of("1002-829-146375"), List.of(KB, HANA, KAKAO));
    private static final List<MaskLabel> LABELS = List.of(
            new MaskLabel("[받은계좌1]", MaskLabel.Kind.ACCOUNT, "941802-00-275816"),
            new MaskLabel("[받은계좌2]", MaskLabel.Kind.ACCOUNT, "620-308815-27507"),
            new MaskLabel("[받은계좌3]", MaskLabel.Kind.ACCOUNT, "3333-27-9014462"));

    // 코드 정규식은 "계좌에서" 바로 뒤와 "원," 바로 뒤의 이체만 읽어 세 번째(카카오뱅크)를 놓친다.
    private static final List<String> NARRATIVE = List.of(
            "성명불상 피의자가 정부24 과태료 사전통지를 사칭한 문자로 악성 앱을 설치하게 한 뒤 피해자 명의 우리은",
            "행 계좌(1002-829-146375)에서 국민은행 941802-00-275816(예금주 변상철)로 6,700,000원, 하나은",
            "행 620-308815-27507(예금주 주예린)로 5,000,000원을 이체하고, 금융회사 직원을 사칭하여 대출 취소",
            "상환 명목으로 카카오뱅크 3333-27-9014462(예금주 석동훈)로 3,000,000원을 이체하게 하여 편취하였",
            "다는 신고임.");
    private static final List<String> NARRATIVE_MASKED = List.of(
            "성명불상 피의자가 정부24 과태료 사전통지를 사칭한 문자로 악성 앱을 설치하게 한 뒤 [피해자] 명의 우리은",
            "행 계좌([피해자계좌])에서 국민은행 [받은계좌1](예금주 [예금주1])로 6,700,000원, 하나은",
            "행 [받은계좌2](예금주 [예금주2])로 5,000,000원을 이체하고, 금융회사 직원을 사칭하여 대출 취소",
            "상환 명목으로 카카오뱅크 [받은계좌3](예금주 [예금주3])로 3,000,000원을 이체하게 하여 편취하였",
            "다는 신고임.");

    private static List<ReadLine> threeTransferPolice() {
        List<String> texts = new ArrayList<>(List.of("사건사고사실확인원", "접수번호 서울가나경찰서 2026-005678", "서울가나경찰서장", "사고개요", "(신고내용)"));
        texts.addAll(NARRATIVE);
        List<ReadLine> lines = new ArrayList<>(FormLines.police(texts.toArray(String[]::new)));
        lines.set(0, new ReadLine(1, new Bbox(0.4, 0.02, 0.2, 0.02), "사건사고사실확인원"));
        return lines;
    }

    // 줄 번호(fragment id)는 threeTransferPolice와 같다. 카카오뱅크 줄은 9번이다.
    private static List<EvidenceFragment> threeTransferFragments() {
        List<String> texts = new ArrayList<>(List.of("사건사고사실확인원", "접수번호 서울가나경찰서 2026-005678", "서울가나경찰서장", "사고개요", "(신고내용)"));
        texts.addAll(NARRATIVE_MASKED);
        List<EvidenceFragment> fragments = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            fragments.add(new EvidenceFragment(i + 1, ClassifyService.DOCUMENT, null, null, texts.get(i)));
        }
        return fragments;
    }

    private static final String KAKAO_ANSWER = "{\"transfers\": [{\"account\": \"[받은계좌3]\", \"amount\": \"3,000,000원\", \"evidence\": ["
            + ev(9, "카카오뱅크 [받은계좌3](예금주 [예금주3])로 3,000,000원") + "]}]}";

    private static UploadPrecheckService.Checked check(FakeLlm llm, DocumentType type, List<ReadLine> lines,
            List<EvidenceFragment> fragments, PrecheckAppInput app) {
        return new UploadPrecheckService(new ClassifyService(llm), new TransferFindService(llm)).check(type, lines, fragments, LABELS, app);
    }

    @Test
    void 고른_거래의_계좌가_글에_있는데_코드가_못_읽었으면_LLM이_찾아_검증된_이체를_담는다() {
        FakeLlm llm = new FakeLlm(KAKAO_ANSWER);

        var checked = check(llm, DocumentType.INCIDENT_CONFIRMATION, threeTransferPolice(), threeTransferFragments(), APP_THREE);

        assertThat(llm.inputs).hasSize(1);
        assertThat(checked.calls()).hasSize(1);
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().transfers()).containsExactly(new FoundTransfer("카카오뱅크", "3333-27-9014462", 3_000_000L, 9));
        // 칸으로는 코드가 읽은 둘 다음에 세 번째로 붙는다
        var fields = ConfirmationFields.of(DocumentType.INCIDENT_CONFIRMATION, threeTransferPolice(), checked.verdict().transfers());
        assertThat(fields).extracting(f -> f.key() + "=" + f.value()).contains("transfer2Account=620-308815-27507",
                "transfer3Account=3333-27-9014462", "transfer3Amount=3000000");
    }

    @Test
    void 신청서도_코드가_못_읽은_계좌가_글에_있으면_분류_호출과_합쳐_기록한다() {
        List<ReadLine> lines = reliefOk(false);
        lines.add(new ReadLine(1, new Bbox(0.1, 0.95, 0.5, 0.01), "메모 941802-00-275816"));
        List<EvidenceFragment> fragments = List.of(new EvidenceFragment(1, ClassifyService.DOCUMENT, null, null,
                "접수번호 서울가나경찰서 메모 [받은계좌1]로 6,700,000원 이체"));
        FakeLlm llm = new FakeLlm(classifyAnswer(DocumentType.RELIEF_APPLICATION),
                "{\"transfers\": [{\"account\": \"[받은계좌1]\", \"amount\": \"6,700,000원\", \"evidence\": ["
                        + ev(1, "[받은계좌1]로 6,700,000원") + "]}]}");

        var checked = check(llm, DocumentType.RELIEF_APPLICATION, lines, fragments, APP_THREE);

        assertThat(checked.calls()).hasSize(2);
        assertThat(checked.calls().get(0).promptVersion()).isEqualTo(ClassifyService.PROMPT_VERSION);
        assertThat(checked.calls().get(1).promptVersion()).isEqualTo(TransferFindService.PROMPT_VERSION);
        assertThat(checked.verdict().transfers()).containsExactly(new FoundTransfer("국민은행", "941802-00-275816", 6_700_000L, 1));
    }

    @Test
    void 고른_거래의_계좌가_글에_없는_서류는_LLM을_부르지_않는다() {
        // 쪽마다 따로 올린 신청서의 한 쪽: 이 쪽의 글에는 고른 거래 세 계좌가 없다
        FakeLlm llm = new FakeLlm();

        var checked = check(llm, DocumentType.RELIEF_APPLICATION, reliefOk(true), FRAGMENTS, APP_THREE);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.calls()).isEmpty();
        assertThat(checked.verdict().transfers()).isEmpty();
    }

    @Test
    void 코드가_고른_거래의_계좌를_모두_읽었으면_LLM을_부르지_않는다() {
        FakeLlm llm = new FakeLlm();

        var checked = check(llm, DocumentType.INCIDENT_CONFIRMATION, policeOk(), FRAGMENTS, APP);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().transfers()).isEmpty();
    }

    @Test
    void 고른_거래가_없으면_LLM을_부르지_않는다() {
        FakeLlm llm = new FakeLlm();

        var checked = check(llm, DocumentType.INCIDENT_CONFIRMATION, threeTransferPolice(), threeTransferFragments(), APP_WITHOUT_TRANSACTIONS);

        assertThat(llm.inputs).isEmpty();
        assertThat(checked.verdict().transfers()).isEmpty();
    }

    @Test
    void 이체_찾기가_일시적으로_실패하면_큐가_다시_돌리도록_실패를_돌려준다() {
        var checked = check(new FakeLlm(FakeLlm.TEMPORARY), DocumentType.INCIDENT_CONFIRMATION, threeTransferPolice(),
                threeTransferFragments(), APP_THREE);

        assertThat(checked.transientFailure()).isNotNull();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.UNAVAILABLE);
        assertThat(checked.calls()).hasSize(1);
    }

    @Test
    void 이체_찾기가_거절되면_찾은_이체_없이_통과한다() {
        var checked = check(new FakeLlm(FakeLlm.REFUSE), DocumentType.INCIDENT_CONFIRMATION, threeTransferPolice(),
                threeTransferFragments(), APP_THREE);

        assertThat(checked.transientFailure()).isNull();
        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.PASSED);
        assertThat(checked.verdict().transfers()).isEmpty();
        assertThat(checked.calls()).hasSize(1);
    }

    // ---- 신분증 ----

    private static List<ReadLine> idCard(String title) {
        return List.of(new ReadLine(1, new Bbox(0.17, 0.22, 0.18, 0.05), title),
                new ReadLine(1, new Bbox(0.17, 0.34, 0.10, 0.05), "김우리"),
                new ReadLine(1, new Bbox(0.17, 0.41, 0.24, 0.05), "900512-2123456"));
    }

    @Test
    void 신분증은_종류별_제목이_있으면_LLM을_부르지_않고_통과한다() {
        for (String title : List.of("주민등록증", "주민 등록증", "운전면허증", "자동차운전면허증", "여권", "외국인등록증")) {
            FakeLlm llm = new FakeLlm();

            var checked = check(llm, DocumentType.ID_CARD, idCard(title), APP);

            assertThat(checked.verdict().status()).as(title).isEqualTo(PrecheckStatus.PASSED);
            assertThat(llm.inputs).as(title).isEmpty();
        }
    }

    @Test
    void 신분증은_앱_입력과_비교하지_않아_안내가_없다() {
        PrecheckAppInput other = new PrecheckAppInput("다른이름", List.of("9999-88-777777"), APP.selected());

        var checked = check(new FakeLlm(), DocumentType.ID_CARD, idCard("주민등록증"), other);

        assertThat(checked.verdict().notices()).isEmpty();
    }

    @Test
    void 신분증_제목이_없고_분류가_다른_종류로_검증되면_막는다() {
        FakeLlm llm = new FakeLlm(classifyAnswer(DocumentType.INCIDENT_CONFIRMATION));

        var checked = check(llm, DocumentType.ID_CARD, idCard("신분 확인"), APP);

        assertThat(checked.verdict().status()).isEqualTo(PrecheckStatus.BLOCKED);
        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.WRONG_DOCUMENT.name());
        assertThat(checked.verdict().reasons().getFirst().message()).contains("신분증").contains("사건사고사실확인원");
    }

    @Test
    void 신분증_자리에_올린_신청서는_제목으로_바로_막는다() {
        FakeLlm llm = new FakeLlm(classifyAnswer(DocumentType.RELIEF_APPLICATION));

        var checked = check(llm, DocumentType.ID_CARD, reliefOk(true), APP);

        assertThat(codes(checked.verdict().reasons())).containsExactly(PrecheckReason.WRONG_DOCUMENT.name());
        assertThat(llm.inputs).isEmpty();
    }

    @Test
    void 점검_대상은_필수_서류_셋뿐이다() {
        List<DocumentType> targets = List.of(DocumentType.ID_CARD, DocumentType.RELIEF_APPLICATION, DocumentType.INCIDENT_CONFIRMATION);
        for (DocumentType type : DocumentType.values()) {
            assertThat(UploadPrecheckService.isTarget(type.name())).as(type.name()).isEqualTo(targets.contains(type));
        }
        assertThat(UploadPrecheckService.isTarget("APPLICATION")).isFalse();
    }

    @Test
    void 앱이_만들어_올린_신청서_PDF는_점검_대상이_아니다() {
        assertThat(UploadPrecheckService.isTarget(version("RELIEF_APPLICATION", "신청서 원본.pdf"))).isTrue();
        assertThat(UploadPrecheckService.isTarget(version("RELIEF_APPLICATION", "피해구제신청서-0123456789abcdef.pdf"))).isFalse();
        assertThat(UploadPrecheckService.isTarget(version("ID_CARD", "신분증.jpg"))).isTrue();
        assertThat(UploadPrecheckService.isTarget(version("EVIDENCE", "x.jpg"))).isFalse();
    }

    private static EvidenceVersion version(String documentType, String originalName) {
        EvidenceFile file = mock(EvidenceFile.class);
        when(file.getDocumentType()).thenReturn(documentType);
        EvidenceVersion version = mock(EvidenceVersion.class);
        when(version.getEvidenceFile()).thenReturn(file);
        when(version.getOriginalName()).thenReturn(originalName);
        return version;
    }
}
