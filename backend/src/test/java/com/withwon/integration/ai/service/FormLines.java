package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.ReadLine;
import java.util.ArrayList;
import java.util.List;

/** 서식 값 뽑기 테스트가 같이 쓰는 가상 OCR 줄 만들기(FormFieldExtractorTest, UploadPrecheckServiceTest). */
final class FormLines {

    private FormLines() {
    }

    private static final double H = 0.012;

    /** 줄을 쌓는 테스트 헬퍼. tilt가 있으면 오른쪽 줄일수록 y가 내려가 기울어진 촬영본이 된다. */
    static final class Lines {
        final List<ReadLine> lines = new ArrayList<>();
        final double tilt;

        Lines(double tilt) {
            this.tilt = tilt;
        }

        Lines add(int page, double x, double y, String text) {
            lines.add(new ReadLine(page, new Bbox(x, y + x * tilt, 0.1, H), text));
            return this;
        }
    }

    /** 신청서 한 쪽: 성명, 피해자 계좌 행, 사기이용계좌 행, 그 사이 띠(일시와 금액), 환급계좌 행 */
    static Lines formPage(Lines l, int page, String holder, String... band) {
        l.add(page, 0.10, 0.10, "성 명").add(page, 0.30, 0.10, "홍길순");
        l.add(page, 0.10, 0.20, "금융회사등").add(page, 0.25, 0.20, "가나은행").add(page, 0.50, 0.20, "개설점포");
        l.add(page, 0.15, 0.25, "가나은행").add(page, 0.30, 0.25, "1111-22-333333")
                .add(page, 0.60, 0.25, "명의인").add(page, 0.75, 0.25, "홍길순");
        for (int i = 0; i < band.length; i++) {
            l.add(page, 0.30 + 0.15 * i, 0.32, band[i]);
        }
        l.add(page, 0.15, 0.40, "다라은행").add(page, 0.30, 0.40, "220-456-789012")
                .add(page, 0.60, 0.40, "명의인").add(page, 0.75, 0.40, holder);
        l.add(page, 0.15, 0.60, "마바은행").add(page, 0.30, 0.60, "333-444-555555")
                .add(page, 0.60, 0.60, "명의인").add(page, 0.75, 0.60, "홍길순");
        return l;
    }

    static List<ReadLine> police(String... texts) {
        List<ReadLine> lines = new ArrayList<>();
        for (int i = 0; i < texts.length; i++) {
            // 일부러 y를 읽는 순서와 거꾸로 둔다. 확인원은 원본 줄 순서로만 읽어야 한다.
            lines.add(new ReadLine(1, new Bbox(0.1, 0.9 - i * 0.01, 0.1, 0.01), texts[i]));
        }
        return lines;
    }
}
