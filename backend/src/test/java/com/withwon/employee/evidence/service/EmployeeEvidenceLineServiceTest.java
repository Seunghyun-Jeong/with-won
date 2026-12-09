package com.withwon.employee.evidence.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.withwon.domain.evidence.EvidenceFile;
import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.domain.incident.IncidentNotAssignedException;
import com.withwon.employee.evidence.controller.EvidenceNotFoundException;
import com.withwon.domain.evidence.MaskedCopyNotReadyException;
import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.service.EvidenceLineService;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;

class EmployeeEvidenceLineServiceTest {

    private final EmployeeEvidenceAccessService access = mock(EmployeeEvidenceAccessService.class);
    private final EmployeeEvidenceLineService service = new EmployeeEvidenceLineService(access, new EvidenceLineService());

    private static String chunks() {
        return """
                {"kind":"LINE","reader":"PDF_TEXT","fragments":[
                {"seq":1,"page":1,"bbox":{"x":0.1,"y":0.2,"w":0.3,"h":0.04},"text":"송금 1,000,000원"},
                {"seq":2,"page":2,"bbox":{"x":0,"y":0,"w":1,"h":1},"text":"둘째 쪽"}]}""";
    }

    private EvidenceVersion version(String mime, String extracted) {
        var file = mock(EvidenceFile.class);
        when(file.getId()).thenReturn(3L);
        var version = mock(EvidenceVersion.class);
        when(version.getEvidenceFile()).thenReturn(file);
        when(version.getMimeType()).thenReturn(mime);
        when(version.getMaskedMimeType()).thenReturn(mime);
        when(version.getExtractedChunks()).thenReturn(extracted);
        when(access.findVersion(7L, 1L, 5L)).thenReturn(version);
        return version;
    }

    private void pdfWithPages(EvidenceVersion version, int pages) throws Exception {
        try (var doc = new PDDocument(); var out = new ByteArrayOutputStream()) {
            for (int i = 0; i < pages; i++) {
                doc.addPage(new PDPage(PDRectangle.A4));
            }
            doc.save(out);
            when(access.openMaskedCopy(version)).thenReturn(new ByteArrayResource(out.toByteArray()));
        }
    }

    @Test
    void 있는_seq는_쪽_bbox_글을_주고_없는_seq는_뺀다() throws Exception {
        version("application/pdf", chunks());

        var result = service.lines(7L, 1L, 5L, List.of(1, 99));

        assertThat(result.evidenceFileId()).isEqualTo(3L);
        assertThat(result.mimeType()).isEqualTo("application/pdf");
        assertThat(result.lines()).hasSize(1);
        assertThat(result.lines().get(0).page()).isEqualTo(1);
        assertThat(result.lines().get(0).bbox()).isEqualTo(new Bbox(0.1, 0.2, 0.3, 0.04));
        assertThat(result.lines().get(0).text()).isEqualTo("송금 1,000,000원");
    }

    @Test
    void 아직_추출하지_않은_서류는_줄이_빈_배열() {
        version("application/pdf", null);

        assertThat(service.lines(7L, 1L, 5L, List.of(1)).lines()).isEmpty();
    }

    @Test
    void 담당자_확인이나_사건_소속_확인에_걸리면_그_예외가_그대로_나간다() {
        when(access.findVersion(7L, 1L, 5L)).thenThrow(new IncidentNotAssignedException());
        assertThatThrownBy(() -> service.lines(7L, 1L, 5L, List.of(1))).isInstanceOf(IncidentNotAssignedException.class);

        doThrow(new EvidenceNotFoundException()).when(access).findVersion(7L, 1L, 5L);
        assertThatThrownBy(() -> service.pagePng(7L, 1L, 5L, 1)).isInstanceOf(EvidenceNotFoundException.class);
    }

    @Test
    void PDF_쪽은_PNG로_그린다() throws Exception {
        pdfWithPages(version("application/pdf", null), 2);

        byte[] png = service.pagePng(7L, 1L, 5L, 2);

        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        // A4 비율(가로:세로 = 1:1.414)
        assertThat((double) image.getHeight() / image.getWidth()).isBetween(1.40, 1.43);
    }

    @Test
    void 마스킹_사본이_없으면_원본으로_그리지_않고_409() {
        var version = version("application/pdf", null);
        when(access.openMaskedCopy(version)).thenThrow(new MaskedCopyNotReadyException(MaskedCopyNotReadyException.Reason.READING));

        assertThatThrownBy(() -> service.pagePng(7L, 1L, 5L, 1)).isInstanceOf(MaskedCopyNotReadyException.class);
        verify(access, never()).open(any());
    }

    @Test
    void PDF가_아니면_404() {
        version("image/png", null);

        assertThatThrownBy(() -> service.pagePng(7L, 1L, 5L, 1)).isInstanceOf(EvidenceNotFoundException.class);
    }

    @Test
    void 쪽_번호가_범위_밖이면_404() throws Exception {
        pdfWithPages(version("application/pdf", null), 2);

        assertThatThrownBy(() -> service.pagePng(7L, 1L, 5L, 0)).isInstanceOf(EvidenceNotFoundException.class);
        assertThatThrownBy(() -> service.pagePng(7L, 1L, 5L, 3)).isInstanceOf(EvidenceNotFoundException.class);
    }
}
