package com.withwon.integration.ai.client;

import com.withwon.integration.ai.dto.Bbox;
import com.withwon.integration.ai.dto.ReadLine;
import com.withwon.integration.ai.dto.ReadWord;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * CLOVA OCR General V2 응답을 줄(ReadLine)로 바꾼다.
 * V2는 단어 묶음(field)마다 lineBreak를 주고, true인 field에서 줄이 끝난다.
 * PDF는 쪽마다 images 원소가 하나씩 오고 convertedImageInfo에 쪽 번호(pageIndex)와 변환된 이미지 크기가 있다.
 * 이미지는 convertedImageInfo가 없고 좌표가 원본 픽셀이라 원본 크기를 받아 비율을 낸다.
 */
@Component
public class ClovaOcrParser {

    private static final String NO_TEXT_ERROR_CODE = "ENGN-001";
    private static final Pattern ERROR_CODE = Pattern.compile("ENGN-\\d+");

    private final JsonMapper json;

    public ClovaOcrParser(JsonMapper json) {
        this.json = json;
    }

    /** firstPage: 이 응답의 pageIndex 0이 원본 PDF의 몇 쪽인지(10쪽씩 나눠 보내므로 1, 11, 21 …). */
    public List<ReadLine> parsePdf(String response, int firstPage) {
        var lines = new ArrayList<ReadLine>();
        for (JsonNode image : successfulImages(response)) {
            JsonNode info = image.path("convertedImageInfo");
            lines.addAll(toLines(image, firstPage + info.path("pageIndex").intValue(),
                    info.path("width").doubleValue(), info.path("height").doubleValue()));
        }
        return lines;
    }

    public List<ReadLine> parseImage(String response, int width, int height) {
        var lines = new ArrayList<ReadLine>();
        for (JsonNode image : successfulImages(response)) {
            lines.addAll(toLines(image, 1, width, height));
        }
        return lines;
    }

    private List<JsonNode> successfulImages(String response) {
        List<JsonNode> images = json.readTree(response).path("images").valueStream().toList();
        var readable = new ArrayList<JsonNode>();
        for (JsonNode image : images) {
            String result = image.path("inferResult").asString();
            String message = image.path("message").asString();
            if ("SUCCESS".equals(result)) {
                readable.add(image);
            } else if (!NO_TEXT_ERROR_CODE.equals(errorCodeOf(message))) {
                throw new IllegalStateException("CLOVA OCR 인식 실패: " + result + " " + message);
            }
            // 글자가 없는 이미지는 CLOVA가 HTTP 200 안에 FAILURE + ENGN-001로 담아 보낸다(실제 호출로 확인).
            // 장애가 아니라 빈 글이므로 줄 0개로 넘겨, 작업 큐가 EMPTY_TEXT로 처리해 사전 점검이 UNREADABLE로 막게 한다.
        }
        return readable;
    }

    private String errorCodeOf(String message) {
        var matcher = ERROR_CODE.matcher(message);
        return matcher.find() ? matcher.group() : "";
    }

    private List<ReadLine> toLines(JsonNode image, int page, double pageWidth, double pageHeight) {
        var lines = new ArrayList<ReadLine>();
        var words = new ArrayList<JsonNode>();
        for (JsonNode field : image.path("fields")) {
            if (!words.isEmpty() && startsNewCell(words.getLast(), field)) {
                lines.add(toLine(words, page, pageWidth, pageHeight));
                words.clear();
            }
            words.add(field);
            if (field.path("lineBreak").asBoolean()) {
                lines.add(toLine(words, page, pageWidth, pageHeight));
                words.clear();
            }
        }
        if (!words.isEmpty()) {
            lines.add(toLine(words, page, pageWidth, pageHeight));
        }
        return lines;
    }

    private boolean startsNewCell(JsonNode previous, JsonNode current) {
        Bbox left = bounds(previous, 1, 1);
        Bbox right = bounds(current, 1, 1);
        double height = Math.max(left.h(), right.h());
        if (!Double.isFinite(height) || height <= 0) return false;
        return right.x() - left.x() - left.w() > 2 * height;
    }

    private ReadLine toLine(List<JsonNode> words, int page, double pageWidth, double pageHeight) {
        double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        var text = new StringBuilder();
        var readWords = new ArrayList<ReadWord>();
        for (JsonNode word : words) {
            if (!text.isEmpty()) {
                text.append(' ');
            }
            text.append(word.path("inferText").stringValue());
            readWords.add(new ReadWord(word.path("inferText").stringValue(), bounds(word, pageWidth, pageHeight)));
            var box = bounds(word, 1, 1);
            minX = Math.min(minX, box.x());
            minY = Math.min(minY, box.y());
            maxX = Math.max(maxX, box.x() + box.w());
            maxY = Math.max(maxY, box.y() + box.h());
        }
        return new ReadLine(page, Bbox.ofCorners(minX, minY, maxX, maxY, pageWidth, pageHeight), text.toString(), readWords);
    }

    private Bbox bounds(JsonNode word, double pageWidth, double pageHeight) {
        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (JsonNode vertex : word.path("boundingPoly").path("vertices")) {
            double x = vertex.path("x").doubleValue();
            double y = vertex.path("y").doubleValue();
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
        }
        return Bbox.ofCorners(minX, minY, maxX, maxY, pageWidth, pageHeight);
    }
}
