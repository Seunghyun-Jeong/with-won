package com.withwon.integration.ai.service;

import static com.withwon.integration.ai.service.FormLines.formPage;
import static com.withwon.integration.ai.service.FormLines.police;
import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.Found;
import com.withwon.integration.ai.dto.PoliceReportFields;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReliefFormFields;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import com.withwon.integration.ai.service.FormLines.Lines;
import org.junit.jupiter.api.Test;

// 손으로 만든 줄(가상 값)로 서식 값 뽑기 규칙을 확인한다. 실제 서류 값은 FormFieldExtractorSamplesTest가 본다.
class FormFieldExtractorTest {

    @Test
    void 신청서에서_이름_피해자_계좌와_은행_거래_한_건을_뽑는다() {
        Lines l = formPage(new Lines(0), 1, "박사기", "2026. 11. 18. 15:10", "3,000,000원");

        ReliefFormFields r = FormFieldExtractor.reliefForm(l.lines);

        assertThat(r.name()).isEqualTo(new Found<>("홍길순", 2));
        assertThat(r.victimBank()).isEqualTo(new Found<>("가나은행", 4));
        assertThat(r.victimAccount()).isEqualTo(new Found<>("1111-22-333333", 7));
        assertThat(r.transfers()).hasSize(1);
        var t = r.transfers().get(0);
        assertThat(t.page()).isEqualTo(1);
        assertThat(t.bank()).isEqualTo(new Found<>("다라은행", 12));
        assertThat(t.account()).isEqualTo(new Found<>("220-456-789012", 13));
        assertThat(t.holder()).isEqualTo(new Found<>("박사기", 15));
        assertThat(t.at()).isEqualTo(new Found<>(LocalDateTime.of(2026, 11, 18, 15, 10), 10));
        assertThat(t.amount()).isEqualTo(new Found<>(3_000_000L, 11));
    }

    @Test
    void 기울어진_촬영본도_같은_행으로_묶어_같은_값을_뽑는다() {
        // 오른쪽 줄이 왼쪽 줄보다 0.009 내려가 있다. 줄 높이(0.012)보다 작아 같은 행이지만 엄격하게 묶으면 갈라진다.
        Lines l = formPage(new Lines(0.02), 1, "박사기", "2026. 11. 18. 15:10", "3,000,000원");

        ReliefFormFields r = FormFieldExtractor.reliefForm(l.lines);

        assertThat(r.name().value()).isEqualTo("홍길순");
        assertThat(r.victimAccount().value()).isEqualTo("1111-22-333333");
        assertThat(r.victimBank().value()).isEqualTo("가나은행");
        var t = r.transfers().get(0);
        assertThat(t.account().value()).isEqualTo("220-456-789012");
        assertThat(t.holder().value()).isEqualTo("박사기");
        assertThat(t.at().value()).isEqualTo(LocalDateTime.of(2026, 11, 18, 15, 10));
        assertThat(t.amount().value()).isEqualTo(3_000_000L);
    }

    @Test
    void 두_줄로_나뉜_일시는_이어_붙여_읽고_근거는_첫_줄이다() {
        Lines l = formPage(new Lines(0), 1, "박사기", "2026.", "11. 18. 15:10", "3,000,000원");

        var t = FormFieldExtractor.reliefForm(l.lines).transfers().get(0);

        assertThat(t.at()).isEqualTo(new Found<>(LocalDateTime.of(2026, 11, 18, 15, 10), 10));
        assertThat(t.amount()).isEqualTo(new Found<>(3_000_000L, 12));
    }

    @Test
    void 합계_금액과_건수가_붙은_띠에서도_첫_일시와_합계_금액을_뽑는다() {
        Lines l = formPage(new Lines(0), 1, "박사기", "2026. 11. 18. 14:32", "합계 3,500,000원 (2건)");

        var t = FormFieldExtractor.reliefForm(l.lines).transfers().get(0);

        assertThat(t.at().value()).isEqualTo(LocalDateTime.of(2026, 11, 18, 14, 32));
        assertThat(t.amount().value()).isEqualTo(3_500_000L);
    }

    @Test
    void 쪽마다_거래_하나씩_뽑고_이름은_뒤쪽에_있어도_찾는다() {
        Lines l = new Lines(0);
        // 첫 쪽에는 성명이 없다(빈 칸). 둘째 쪽에서 찾는다.
        l.add(1, 0.15, 0.40, "다라은행");
        formPage(l, 2, "박사기", "2026. 11. 18. 15:10", "1,000원");
        formPage(l, 3, "이사기", "2026. 11. 19. 09:05", "2,000원");

        ReliefFormFields r = FormFieldExtractor.reliefForm(l.lines);

        assertThat(r.name().value()).isEqualTo("홍길순");
        assertThat(r.transfers()).extracting(t -> t.holder().value()).containsExactly("박사기", "이사기");
        assertThat(r.transfers()).extracting(t -> t.page()).containsExactly(2, 3);
        assertThat(r.transfers().get(1).at().value()).isEqualTo(LocalDateTime.of(2026, 11, 19, 9, 5));
    }

    @Test
    void 빈_칸은_null이고_기본값으로_채우지_않는다() {
        Lines l = new Lines(0);
        // 성명, 피해자 은행 라벨 없음. 거래 띠는 비어 있고 예금주 칸도 비었다.
        l.add(1, 0.15, 0.25, "가나은행").add(1, 0.30, 0.25, "1111-22-333333").add(1, 0.60, 0.25, "명의인");
        l.add(1, 0.15, 0.40, "다라은행").add(1, 0.30, 0.40, "2204").add(1, 0.60, 0.40, "명의인");

        ReliefFormFields r = FormFieldExtractor.reliefForm(l.lines);

        assertThat(r.name()).isNull();
        assertThat(r.victimBank()).isNull();
        assertThat(r.victimAccount().value()).isEqualTo("1111-22-333333");
        var t = r.transfers().get(0);
        assertThat(t.account()).isNull();
        assertThat(t.holder()).isNull();
        assertThat(t.at()).isNull();
        assertThat(t.amount()).isNull();
        assertThat(t.bank().value()).isEqualTo("다라은행");
    }

    @Test
    void 성명_칸이_비고_오른쪽이_다른_라벨이면_이름을_못_찾는다() {
        Lines l = new Lines(0).add(1, 0.10, 0.10, "성명").add(1, 0.40, 0.10, "생년월일").add(1, 0.60, 0.10, "1990.01.01");

        assertThat(FormFieldExtractor.reliefForm(l.lines).name()).isNull();
    }

    @Test
    void 명의인_라벨이_없으면_피해자_계좌와_거래가_없다() {
        Lines l = new Lines(0).add(1, 0.10, 0.10, "성명").add(1, 0.30, 0.10, "홍길순");

        ReliefFormFields r = FormFieldExtractor.reliefForm(l.lines);

        assertThat(r.name().value()).isEqualTo("홍길순");
        assertThat(r.victimAccount()).isNull();
        assertThat(r.transfers()).isEmpty();
    }

    @Test
    void 확인원에서_번호와_사건번호와_피해금액을_뽑는다() {
        List<ReadLine> lines = police("제2026-01234호", "사건", "접수번호 서울가나경찰서 2026-005678", "피해금액 금 12,500,000원정",
                "서울가나경찰서장");

        PoliceReportFields r = FormFieldExtractor.policeReport(lines);

        assertThat(r.issueNumber()).isEqualTo(new Found<>("제2026-01234호", 1));
        assertThat(r.caseNumber()).isEqualTo(new Found<>("2026-005678", 3));
        assertThat(r.damageAmount()).isEqualTo(new Found<>(12_500_000L, 4));
        assertThat(r.issuer()).isEqualTo(new Found<>("서울가나경찰서장", 5));
    }

    @Test
    void 이름은_성명_라벨_오른쪽에서_뽑는다() {
        List<ReadLine> lines = new ArrayList<>(police("제2026-01234호"));
        lines.add(new ReadLine(1, new Bbox(0.10, 0.50, 0.05, 0.01), "성 명"));
        lines.add(new ReadLine(1, new Bbox(0.30, 0.50, 0.05, 0.01), "홍길순"));

        assertThat(FormFieldExtractor.policeReport(lines).name()).isEqualTo(new Found<>("홍길순", 3));
    }

    @Test
    void 낱말_가운데서_끊긴_사고개요에서_피해자_계좌와_이체_묶음을_뽑는다() {
        List<ReadLine> lines = police("(신고내용)",
                "성명불상 피의자가 피해자 명의 가나은행 계좌(1111-22-333333)에서 KB국",
                "민은행 4444-55-666666(예금주 가나다)로 2회 합계 3",
                ",500,000원, 신한은행 777-88-999000예금주 라마바)로 1,200,000원을 이체하게 하여 편취하였다는 신고임.",
                "이 줄은 신고임 뒤라 읽지 않는다 4444-55-666666(예금주 사아자)로 1원");

        PoliceReportFields r = FormFieldExtractor.policeReport(lines);

        assertThat(r.victimAccount()).isEqualTo(new Found<>("1111-22-333333", 2));
        assertThat(r.transfers()).hasSize(2);
        var first = r.transfers().get(0);
        assertThat(first.bank()).isEqualTo("KB국민은행");
        assertThat(first.account()).isEqualTo("4444-55-666666");
        assertThat(first.holder()).isEqualTo("가나다");
        assertThat(first.count()).isEqualTo(2);
        assertThat(first.amount()).isEqualTo(3_500_000L);
        assertThat(first.seq()).isEqualTo(2);
        var second = r.transfers().get(1);
        // 합계 앞 "(" 가 OCR에서 빠진 것도 읽고, 회수가 없으면 한 번이다.
        assertThat(second.bank()).isEqualTo("신한은행");
        assertThat(second.holder()).isEqualTo("라마바");
        assertThat(second.count()).isEqualTo(1);
        assertThat(second.amount()).isEqualTo(1_200_000L);
        assertThat(second.seq()).isEqualTo(4);
    }

    @Test
    void 확인원에서_못_찾은_값은_null이고_사고개요가_없으면_이체_묶음이_빈다() {
        PoliceReportFields r = FormFieldExtractor.policeReport(police("서울가나경찰서", "아무 글"));

        assertThat(r.issueNumber()).isNull();
        assertThat(r.issuer()).isNull();
        assertThat(r.name()).isNull();
        assertThat(r.caseNumber()).isNull();
        assertThat(r.damageAmount()).isNull();
        assertThat(r.victimAccount()).isNull();
        assertThat(r.transfers()).isEmpty();
    }
}
