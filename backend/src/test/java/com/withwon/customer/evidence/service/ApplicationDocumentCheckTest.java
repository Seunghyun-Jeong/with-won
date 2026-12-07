package com.withwon.customer.evidence.service;

import com.withwon.domain.evidence.DocumentType;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.integration.ai.client.ClovaOcrClient;
import com.withwon.integration.ai.client.ClovaOcrParser;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.service.PdfTextExtractor;
import com.withwon.integration.ai.service.ReadService;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class ApplicationDocumentCheckTest {
    @Test
    void detectsEmptyPdfWithoutCallingOcr() throws IOException {
        var ocr = mock(ClovaOcrClient.class);
        var reader = new ReadService(new PdfTextExtractor(), ocr, mock(ClovaOcrParser.class));
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage());
            pdf.save(output);
            var parsed = reader.readLines(mock(EvidenceVersion.class), new ByteArrayResource(output.toByteArray()));
            assertEquals("EMPTY_DOCUMENT", ApplicationDocumentCheck.check(DocumentType.RELIEF_APPLICATION, parsed).code());
        }
        verifyNoInteractions(ocr);
    }

    @Test
    void detectsSwappedDocumentsWithoutTrustingTheUploadSlot() {
        assertEquals("WRONG_DOCUMENT", ApplicationDocumentCheck.check(DocumentType.ID_CARD,
                lines("피해구제신청서", "첨부서류: 신분증 사본")).code());
        assertEquals("WRONG_DOCUMENT", ApplicationDocumentCheck.check(DocumentType.RELIEF_APPLICATION,
                lines("사건·사고 사실확인원", "접수번호 예시경찰서 2026-12345")).code());
        assertEquals("WRONG_DOCUMENT", ApplicationDocumentCheck.check(DocumentType.INCIDENT_CONFIRMATION,
                lines("자동차 운전면허증", "2026. 11. 18.")).code());
    }

    @Test
    void rejectsBlankTemplatesAndUnrelatedDocuments() {
        assertEquals("MISSING_FIELDS", ApplicationDocumentCheck.check(DocumentType.RELIEF_APPLICATION,
                lines("피해구제신청서", "성명", "피해구제 신청사유")).code());
        assertEquals("MISSING_FIELDS", ApplicationDocumentCheck.check(DocumentType.INCIDENT_CONFIRMATION,
                lines("사건사고 사실확인원", "접수번호", "예시경찰서장")).code());
        assertEquals("MISSING_FIELDS", ApplicationDocumentCheck.check(DocumentType.ID_CARD, lines("주민등록증")).code());
        assertEquals("WRONG_DOCUMENT", ApplicationDocumentCheck.check(DocumentType.ID_CARD,
                lines("거래 확인증", "2026. 11. 18.", "테스트 예금주")).code());
    }

    @Test
    void acceptsRecognizedPoliceReportAndIdentification() {
        var police = ApplicationDocumentCheck.check(DocumentType.INCIDENT_CONFIRMATION,
                lines("사건사고 사실확인원", "접수번호 예시경찰서 2026-12345", "예시경찰서장"));
        assertNull(police.code());
        assertEquals("2026-12345", police.police().reportNumber());
        assertNull(ApplicationDocumentCheck.check(DocumentType.ID_CARD, lines("주민등록증", "900101-*******")).code());
        assertNull(ApplicationDocumentCheck.check(DocumentType.ID_CARD, lines("P<KORTEST<<EXAMPLE")).code());
    }

    @Test
    void acceptsRecognizedOriginalWhenOnlySomeFieldsAreExtracted() {
        assertNull(ApplicationDocumentCheck.check(DocumentType.RELIEF_APPLICATION,
                lines("피해구제신청서", "성명 홍길순")).code());
        assertNull(ApplicationDocumentCheck.check(DocumentType.INCIDENT_CONFIRMATION,
                lines("사건사고 사실확인원", "접수일자 2026. 11. 19.")).code());
    }

    @Test
    void acceptsPhotoWithJoinedCellsAndInlinePoliceNarrative() {
        var relief = ApplicationDocumentCheck.check(DocumentType.RELIEF_APPLICATION, List.of(
                row(0.05, "피해구제 신청서"), row(0.10, "성 명 홍길순"),
                row(0.25, "가나은행 1111 - 22 - 333333 명의인 홍길순"),
                row(0.32, "2026. 11. 18. 15 : 10 이체 금액 3,000,000원"),
                row(0.40, "다라은행 220 - 456 - 789012 명의인 연습용"),
                row(0.63, "피해구제 신청 사유: 신고인 모르게 300만원이 이체됐어요.")));
        assertNull(relief.code());
        assertEquals("홍길순", relief.relief().name());
        assertEquals("2026-11-18T15:10", relief.relief().transfers().getFirst().at());
        assertEquals(3_000_000, relief.relief().transfers().getFirst().amount());
        assertEquals("신고인 모르게 300만원이 이체됐어요.", relief.relief().narrative());

        var police = ApplicationDocumentCheck.check(DocumentType.INCIDENT_CONFIRMATION,
                lines("사건 사고", "사실 확인원", "접 수 번 호： 2026-12345", "접수일자 2026. 11. 19.",
                        "(신 고 내 용) 신고인 모르게 이체됐어요.", "예시경찰서장"));
        assertNull(police.code());
        assertEquals("2026-12345", police.police().reportNumber());
        assertEquals("2026-11-19", police.police().reportDate());
        assertEquals("신고인 모르게 이체됐어요.", police.police().narrative());
    }

    @Test
    void doesNotTreatAttachmentListAsTheDocumentTitle() {
        var form = List.of(row(0.06, "계좌이체 확인증"), row(0.55, "첨부서류"), row(0.58, "주민등록증"), row(0.65, "2026. 11. 18."));
        assertEquals("WRONG_DOCUMENT", ApplicationDocumentCheck.check(DocumentType.ID_CARD, form).code());
    }

    private static List<ReadLine> lines(String... texts) {
        return Arrays.stream(texts).map(text -> new ReadLine(1, new Bbox(0.1, 0.1, 0.1, 0.01), text)).toList();
    }

    private static ReadLine row(double y, String text) {
        return new ReadLine(1, new Bbox(0.1, y, 0.7, 0.015), text);
    }
}
