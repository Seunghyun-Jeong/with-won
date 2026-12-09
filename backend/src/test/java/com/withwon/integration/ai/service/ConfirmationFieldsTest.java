package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.ConfirmationField;
import com.withwon.integration.ai.dto.FoundTransfer;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.service.FormLines.Lines;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// 서류에서 읽은 칸 값 계산. 칸 목록과 필수 여부는 ConfirmationFields가 주인이다. 값은 모두 가상이다.
class ConfirmationFieldsTest {

    private static List<ReadLine> idCard() {
        return List.of(
                new ReadLine(1, new Bbox(0.172, 0.223, 0.182, 0.059), "주민등록증"),
                new ReadLine(1, new Bbox(0.168, 0.338, 0.099, 0.054), "김우리"),
                new ReadLine(1, new Bbox(0.165, 0.414, 0.238, 0.048), "900512-2123456"),
                new ReadLine(1, new Bbox(0.162, 0.488, 0.299, 0.043), "서울특별시 성동구 왕십리로 123,"),
                new ReadLine(1, new Bbox(0.155, 0.674, 0.103, 0.034), "2015. 3. 2."),
                new ReadLine(1, new Bbox(0.338, 0.713, 0.247, 0.051), "서울특별시 성동구청장"));
    }

    private static ConfirmationField field(List<ConfirmationField> fields, String key) {
        return fields.stream().filter(f -> f.key().equals(key)).findFirst().orElseThrow(() -> new AssertionError("칸 없음: " + key));
    }

    private static List<ReadLine> reliefOk() {
        return FormLines.formPage(new Lines(0), 1, "박사기", "2026. 11. 18. 15:10", "3,000,000원").lines;
    }

    private static List<ReadLine> police() {
        List<ReadLine> lines = new ArrayList<>(FormLines.police("사건사고사실확인원", "접수번호 서울가나경찰서 2026-005678",
                "피해금액 금 3,000,000원정", "서울가나경찰서장", "(신고내용)",
                "피해자 명의 가나은행 계좌(1111-22-333333)에서 KB다라은행 220-456-789012(예금주 박사기)로 3,000,000원을 이체하게 하여 편취하였다는 신고임."));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.05, 0.01), "성 명"));
        lines.add(new ReadLine(1, new Bbox(0.30, 0.50, 0.05, 0.01), "홍길순"));
        return lines;
    }

    @Test
    void 신분증은_성명_생년월일_발급일을_읽고_주민번호_뒷자리는_담지_않는다() {
        var fields = ConfirmationFields.of(DocumentType.ID_CARD, idCard());

        assertThat(fields).extracting(ConfirmationField::key).containsExactly("name", "birthDate", "issueDate");
        assertThat(field(fields, "name")).isEqualTo(new ConfirmationField("name", "성명", "김우리", true, 2));
        assertThat(field(fields, "birthDate")).isEqualTo(new ConfirmationField("birthDate", "생년월일", "1990-05-12", true, 3));
        assertThat(field(fields, "issueDate")).isEqualTo(new ConfirmationField("issueDate", "발급일", "2015-03-02", false, 5));
        assertThat(fields).extracting(ConfirmationField::value).noneMatch(v -> v != null && v.contains("2123456"));
    }

    @Test
    void 읽지_못한_칸은_값과_근거_줄이_null이고_필수_여부는_그대로다() {
        var fields = ConfirmationFields.of(DocumentType.ID_CARD, List.of());

        assertThat(fields).extracting(ConfirmationField::key).containsExactly("name", "birthDate", "issueDate");
        assertThat(fields).allSatisfy(f -> {
            assertThat(f.value()).isNull();
            assertThat(f.seq()).isNull();
        });
        assertThat(fields).extracting(ConfirmationField::required).containsExactly(true, true, false);
    }

    @Test
    void 신청서는_신청인_피해자_계좌_이체별_칸을_펼친다() {
        var fields = ConfirmationFields.of(DocumentType.RELIEF_APPLICATION, reliefOk());

        assertThat(fields).extracting(ConfirmationField::key).containsExactly("name", "victimBank", "victimAccount",
                "transfer1Bank", "transfer1Account", "transfer1Amount", "transfer1At");
        assertThat(field(fields, "name").value()).isEqualTo("홍길순");
        assertThat(field(fields, "victimBank").value()).isEqualTo("가나은행");
        assertThat(field(fields, "victimAccount").value()).isEqualTo("1111-22-333333");
        assertThat(field(fields, "transfer1Bank").value()).isEqualTo("다라은행");
        assertThat(field(fields, "transfer1Account").value()).isEqualTo("220-456-789012");
        assertThat(field(fields, "transfer1Amount").value()).isEqualTo("3000000");
        assertThat(field(fields, "transfer1At").value()).isEqualTo("2026-11-18 15:10");
        assertThat(field(fields, "transfer1Amount").label()).isEqualTo("이체 1 금액");
        assertThat(fields).filteredOn(ConfirmationField::required).extracting(ConfirmationField::key)
                .containsExactly("name", "victimAccount", "transfer1Amount");
    }

    @Test
    void 신청서에서_이체를_하나도_못_읽어도_첫_이체의_금액_칸은_빈_필수_칸으로_둔다() {
        var fields = ConfirmationFields.of(DocumentType.RELIEF_APPLICATION, List.of());

        assertThat(field(fields, "transfer1Amount").value()).isNull();
        assertThat(field(fields, "transfer1Amount").required()).isTrue();
        assertThat(field(fields, "name").value()).isNull();
    }

    @Test
    void 신청서는_쪽마다_이체_칸을_더한다() {
        Lines l = new Lines(0);
        FormLines.formPage(l, 1, "박사기", "2026. 11. 18. 15:10", "3,000,000원");
        FormLines.formPage(l, 2, "박사기", "2026. 11. 19. 09:30", "1,000,000원");

        var fields = ConfirmationFields.of(DocumentType.RELIEF_APPLICATION, l.lines);

        assertThat(field(fields, "transfer1Amount").value()).isEqualTo("3000000");
        assertThat(field(fields, "transfer2Amount").value()).isEqualTo("1000000");
        assertThat(field(fields, "transfer2Amount").label()).isEqualTo("이체 2 금액");
        assertThat(field(fields, "transfer2Amount").required()).isTrue();
    }

    @Test
    void 확인원은_접수번호_발급_기관_성명_피해금액_이체별_칸을_읽는다() {
        var fields = ConfirmationFields.of(DocumentType.INCIDENT_CONFIRMATION, police());

        assertThat(fields).extracting(ConfirmationField::key).containsExactly("caseNumber", "issuer", "name", "damageAmount",
                "transfer1Bank", "transfer1Account", "transfer1Amount");
        assertThat(field(fields, "caseNumber").value()).isEqualTo("2026-005678");
        assertThat(field(fields, "issuer").value()).isEqualTo("서울가나경찰서장");
        assertThat(field(fields, "name").value()).isEqualTo("홍길순");
        assertThat(field(fields, "damageAmount").value()).isEqualTo("3000000");
        assertThat(field(fields, "transfer1Bank").value()).isEqualTo("KB다라은행");
        assertThat(field(fields, "transfer1Account").value()).isEqualTo("220-456-789012");
        assertThat(field(fields, "transfer1Amount").value()).isEqualTo("3000000");
        assertThat(fields).filteredOn(ConfirmationField::required).extracting(ConfirmationField::key)
                .containsExactly("caseNumber", "issuer");
    }

    @Test
    void 확인원은_이체를_못_읽으면_이체_칸이_없다() {
        var fields = ConfirmationFields.of(DocumentType.INCIDENT_CONFIRMATION, List.of());

        assertThat(fields).extracting(ConfirmationField::key).containsExactly("caseNumber", "issuer", "name", "damageAmount");
    }

    @Test
    void 확인_대상이_아닌_종류는_거절한다() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> ConfirmationFields.of(DocumentType.EVIDENCE, List.of()));
    }

    @Test
    void 추출한_줄_JSON이_없으면_줄이_없는_것으로_읽는다() {
        assertThat(ConfirmationFields.of(DocumentType.ID_CARD, (String) null, List.of())).extracting(ConfirmationField::value).containsOnlyNulls();
    }

    private static final FoundTransfer HANA = new FoundTransfer("하나은행", "62030881527507", 5_000_000L, 5);

    @Test
    void 확인원은_LLM이_찾은_이체를_코드가_읽은_이체_다음_번호_칸으로_붙인다() {
        var fields = ConfirmationFields.of(DocumentType.INCIDENT_CONFIRMATION, police(), List.of(HANA));

        assertThat(fields).extracting(ConfirmationField::key).containsExactly("caseNumber", "issuer", "name", "damageAmount",
                "transfer1Bank", "transfer1Account", "transfer1Amount", "transfer2Bank", "transfer2Account", "transfer2Amount");
        assertThat(field(fields, "transfer2Bank")).isEqualTo(new ConfirmationField("transfer2Bank", "이체 2 받는 은행", "하나은행", false, 5));
        assertThat(field(fields, "transfer2Account").value()).isEqualTo("62030881527507");
        assertThat(field(fields, "transfer2Amount")).isEqualTo(new ConfirmationField("transfer2Amount", "이체 2 금액", "5000000", false, 5));
    }

    @Test
    void 코드가_읽은_계좌와_같은_계좌나_LLM이_두_번_찾은_계좌는_붙이지_않는다() {
        var sameAsRead = new FoundTransfer("다라은행", "220456789012", 3_000_000L, 6);

        var fields = ConfirmationFields.of(DocumentType.INCIDENT_CONFIRMATION, police(), List.of(sameAsRead, HANA, HANA));

        assertThat(fields).extracting(ConfirmationField::key).contains("transfer2Account").doesNotContain("transfer3Account");
        assertThat(field(fields, "transfer1Account").value()).isEqualTo("220-456-789012");
        assertThat(field(fields, "transfer2Account").value()).isEqualTo("62030881527507");
    }

    @Test
    void 신청서는_LLM_이체를_이체_시각_칸_포함해_다음_번호로_붙이고_시각은_값이_없다() {
        var fields = ConfirmationFields.of(DocumentType.RELIEF_APPLICATION, reliefOk(), List.of(HANA));

        assertThat(fields).extracting(ConfirmationField::key).containsSubsequence("transfer1At", "transfer2Bank", "transfer2Account",
                "transfer2Amount", "transfer2At");
        assertThat(field(fields, "transfer2Amount")).isEqualTo(new ConfirmationField("transfer2Amount", "이체 2 금액", "5000000", true, 5));
        assertThat(field(fields, "transfer2At")).isEqualTo(new ConfirmationField("transfer2At", "이체 2 이체 시각", null, false, null));
    }

    @Test
    void 신청서에서_코드가_이체를_하나도_못_읽으면_빈_첫_칸_대신_LLM_이체를_쓴다() {
        var fields = ConfirmationFields.of(DocumentType.RELIEF_APPLICATION, List.of(), List.of(HANA));

        assertThat(field(fields, "transfer1Account").value()).isEqualTo("62030881527507");
        assertThat(field(fields, "transfer1Amount").value()).isEqualTo("5000000");
        assertThat(fields).extracting(ConfirmationField::key).doesNotContain("transfer2Account");
    }
}
