package com.withwon.employee.evidence.service;

import com.withwon.domain.evidence.EvidenceVersion;
import com.withwon.employee.evidence.controller.EvidenceNotFoundException;
import com.withwon.integration.ai.dto.EvidenceLine;
import com.withwon.integration.ai.service.EvidenceLineService;
import com.withwon.integration.ai.service.PersonalInfoMask;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 근거 하이라이트: 서류 버전의 근거 줄 위치와 PDF 한 쪽 그림을 돌려준다. 담당자와 사건 소속 확인, 원본 읽기는
 * EmployeeEvidenceAccessService가 하고 줄 읽기는 EvidenceLineService가 한다.
 *
 * <p>쪽 그림은 PDFBox가 쪽의 cropBox를 회전까지 적용해 그린다. bbox를 만드는 PdfTextExtractor의 TextPosition 쪽 크기도
 * 같은 기준이라 비율 bbox를 그림에 그대로 곱하면 맞는다.
 *
 * <p>줄 조회와 쪽 그림은 audit_logs에 VIEW를 남기지 않는다(12-05 결정). 팝업에 마우스를 올릴 때마다 불려 로그가 불어나고,
 * 원본 열람 기록은 원본 받기(EMP-12)가 남긴다. 쪽 그림은 마스킹 사본에서만 그리므로 원본은 나가지 않는다.
 */
@Service
public class EmployeeEvidenceLineService {

    private static final String PDF = "application/pdf";
    // 팝업 미리보기는 폭 맞춤으로 줄여 그리지만 모바일에서 글자가 읽힐 만큼은 필요하다. A4 한 쪽 827x1169px, 실측 약 126KB(피해구제신청서 1쪽).
    private static final float RENDER_DPI = 100f;

    private final EmployeeEvidenceAccessService accessService;
    private final EvidenceLineService lineService;

    public EmployeeEvidenceLineService(EmployeeEvidenceAccessService accessService, EvidenceLineService lineService) {
        this.accessService = accessService;
        this.lineService = lineService;
    }

    public record Lines(Long evidenceFileId, String mimeType, List<EvidenceLine> lines) {
    }

    @Transactional(readOnly = true)
    public Lines lines(Long employeeId, Long incidentId, Long evidenceVersionId, List<Integer> seqs) {
        EvidenceVersion version = accessService.findVersion(employeeId, incidentId, evidenceVersionId);
        return new Lines(version.getEvidenceFile().getId(), version.getMimeType(),
                lineService.lines(version.getExtractedChunks(), seqs).stream()
                        .map(l -> new EvidenceLine(l.seq(), l.page(), l.bbox(), PersonalInfoMask.mask(l.text()))).toList());
    }

    /** 개인정보를 가린 사본에서 그린다(없으면 409). 사본이 PDF가 아니거나 쪽 번호(1부터)가 범위 밖이면 404. */
    @Transactional(readOnly = true)
    public byte[] pagePng(Long employeeId, Long incidentId, Long evidenceVersionId, int page) {
        EvidenceVersion version = accessService.findVersion(employeeId, incidentId, evidenceVersionId);
        Resource masked = accessService.openMaskedCopy(version);
        if (!PDF.equals(version.getMaskedMimeType())) {
            throw new EvidenceNotFoundException();
        }
        try (InputStream in = masked.getInputStream(); PDDocument doc = Loader.loadPDF(in.readAllBytes())) {
            if (page < 1 || page > doc.getNumberOfPages()) {
                throw new EvidenceNotFoundException();
            }
            BufferedImage image = new PDFRenderer(doc).renderImageWithDPI(page - 1, RENDER_DPI);
            var out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException("PDF 쪽을 그리지 못함", e);
        }
    }
}
