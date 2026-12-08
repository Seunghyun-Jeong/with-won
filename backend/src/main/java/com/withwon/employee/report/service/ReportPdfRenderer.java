package com.withwon.employee.report.service;

import com.withwon.employee.report.controller.ReportSectionRequest;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;

/**
 * 보고서 섹션을 PDF로 그린다(EMP-35). PDFBox 내장 폰트는 한글 글리프가 없어 글자를 바로 그리지 못한다. 한글 폰트를 받아
 * PDF에 묶는 대신, AWT(Graphics2D)로 쪽 하나를 통째로 그려 이미지를 PDF 쪽에 그대로 붙인다 — 이러면 PDFBox가 아니라
 * JVM의 폰트 설정(fontconfig)이 한글을 그리므로, 서버에 한글 글꼴이 없으면 글자가 깨진 사각형(tofu)으로 나온다.
 * 실제 서비스에선 한글 글꼴을 서버에 설치하거나 PDType0Font로 묶는 쪽으로 바꿔야 한다.
 */
@Component
public class ReportPdfRenderer {

    private static final float PAGE_WIDTH = PDRectangle.A4.getWidth();
    private static final float PAGE_HEIGHT = PDRectangle.A4.getHeight();
    private static final int SCALE = 2; // 저해상도로 흐려지지 않게 2배 크기로 그려 축소한다.
    private static final int MARGIN = 50 * SCALE;
    private static final int HEADING_SIZE = 16 * SCALE;
    private static final int BODY_SIZE = 11 * SCALE;
    private static final int LINE_HEIGHT = 16 * SCALE;

    public byte[] render(List<ReportSectionRequest> sections) {
        try (PDDocument document = new PDDocument()) {
            PageCursor cursor = new PageCursor(document);
            for (ReportSectionRequest section : sections) {
                cursor.writeLine(section.heading(), HEADING_SIZE, true);
                for (String line : wrap(section.content(), new Font("SansSerif", Font.PLAIN, BODY_SIZE),
                        (int) (PAGE_WIDTH * SCALE) - MARGIN * 2)) {
                    cursor.writeLine(line, BODY_SIZE, false);
                }
                cursor.gap();
            }
            cursor.flush();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException exception) {
            throw new UncheckedIOException("보고서 PDF를 만들지 못했습니다.", exception);
        }
    }

    /** 긴 글을 폭에 맞춰 줄바꿈한다. 글자 단위로 자른다(한글은 띄어쓰기 기준 줄바꿈이 어색할 수 있어 공백도 그냥 한 글자로 본다). */
    private static List<String> wrap(String text, Font font, int maxWidthPx) {
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        FontMetrics metrics = probe.createGraphics().getFontMetrics(font);
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String paragraph : text.split("\n", -1)) {
            current.setLength(0);
            for (int i = 0; i < paragraph.length(); i++) {
                current.append(paragraph.charAt(i));
                if (metrics.stringWidth(current.toString()) > maxWidthPx) {
                    current.setLength(current.length() - 1);
                    lines.add(current.toString());
                    current.setLength(0);
                    current.append(paragraph.charAt(i));
                }
            }
            lines.add(current.toString());
        }
        return lines;
    }

    /** 쪽 하나를 그리다가 내용이 넘치면 지금 쪽을 PDF에 붙이고 새 쪽을 그린다. */
    private static final class PageCursor {
        private final PDDocument document;
        private BufferedImage image;
        private Graphics2D graphics;
        private int y;

        PageCursor(PDDocument document) {
            this.document = document;
            newPage();
        }

        private void newPage() {
            image = new BufferedImage((int) PAGE_WIDTH * SCALE, (int) PAGE_HEIGHT * SCALE, BufferedImage.TYPE_INT_RGB);
            graphics = image.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
            graphics.setColor(Color.BLACK);
            y = MARGIN;
        }

        void writeLine(String text, int fontSize, boolean bold) {
            if (y + LINE_HEIGHT > image.getHeight() - MARGIN) {
                flush();
                newPage();
            }
            graphics.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN, fontSize));
            graphics.drawString(text, MARGIN, y);
            y += LINE_HEIGHT;
        }

        void gap() {
            y += LINE_HEIGHT;
        }

        void flush() {
            try {
                graphics.dispose();
                PDPage page = new PDPage(PDRectangle.A4);
                document.addPage(page);
                PDImageXObject pdImage = LosslessFactory.createFromImage(document, image);
                try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                    content.drawImage(pdImage, 0, 0, PAGE_WIDTH, PAGE_HEIGHT);
                }
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }
    }
}
