package com.withwon.employee.report.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.withwon.employee.report.controller.ReportSectionRequest;
import java.io.IOException;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.Test;

class ReportPdfRendererTest {

    private final ReportPdfRenderer renderer = new ReportPdfRenderer();

    @Test
    void rendersOnePagePerSectionsThatFit() throws IOException {
        byte[] pdf = renderer.render(List.of(new ReportSectionRequest("요약", "짧은 내용입니다.")));

        assertTrue(pdf.length > 0);
        try (var document = Loader.loadPDF(pdf)) {
            assertEquals(1, document.getNumberOfPages());
        }
    }

    @Test
    void overflowsToANewPageWhenContentIsLong() throws IOException {
        String longContent = "문단 줄바꿈 확인용 긴 내용입니다. ".repeat(400);
        byte[] pdf = renderer.render(List.of(new ReportSectionRequest("상세", longContent)));

        try (var document = Loader.loadPDF(pdf)) {
            assertTrue(document.getNumberOfPages() > 1);
        }
    }
}
