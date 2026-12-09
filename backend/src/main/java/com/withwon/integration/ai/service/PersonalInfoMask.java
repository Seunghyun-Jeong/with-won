package com.withwon.integration.ai.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * 번호형 개인정보를 찾는 규칙의 유일한 주인이다. 서류 사본 칠하기(DocumentMasker)와 직원 응답의 AI 글 가리기가 같은 규칙을 쓴다.
 * 놓치는 것보다 더 가리는 쪽을 택했다. 정상 값이 조금 더 가려지는 것은 원본을 열면 되지만, 새어 나간 개인정보는 되돌릴 수 없기 때문이다.
 * <ul>
 *   <li>주민등록번호, 외국인등록번호: 뒷자리 첫 숫자(성별)는 남기고 나머지 6자리. 뒷자리 첫 숫자가 1~8이 아니면
 *       주민번호로 보지 않고 계좌번호 규칙으로 넘긴다.</li>
 *   <li>계좌번호: 하이픈이나 공백이 섞인 숫자 10~16자리에서 마지막 4자리만 남기고 가린다.
 *       날짜, 시각, 쉼표 금액, "숫자+원", 일반 전화번호는 먼저 걸러 계좌로 오인하지 않는다.</li>
 *   <li>휴대전화 01X: 가운데 자리.</li>
 * </ul>
 *
 * <p>주소는 서류 줄 배치를 보는 규칙이라 DocumentMasker에만 있고, 글 가리기에는 없다(문장 속 주소는 가려지지 않는다).
 */
public final class PersonalInfoMask {

    /** 글 안의 [start, end) 글자 범위 */
    public record Range(int start, int end) {
    }

    // 주소 규칙(DocumentMasker)도 날짜 줄을 거르는 데 쓴다.
    static final Pattern DATE = Pattern.compile("(?<!\\d)\\d{4}\\s?[-./]\\s?\\d{1,2}\\s?[-./]\\s?\\d{1,2}(?!\\d)");
    private static final Pattern TIME = Pattern.compile("(?<!\\d)\\d{1,2}:\\d{2}(:\\d{2})?(?!\\d)");
    private static final Pattern AMOUNT = Pattern.compile("(?<![\\d,])\\d{1,3}(,\\d{3})+(?!\\d)|(?<!\\d)\\d+\\s*원");
    private static final Pattern LANDLINE = Pattern.compile("(?<!\\d)0(?:2|[3-6]\\d)-\\d{3,4}-\\d{4}(?!\\d)");
    private static final Pattern RESIDENT_NUMBER = Pattern.compile("(?<!\\d)\\d{6}\\s*-?\\s*[1-8](\\d{6})(?!\\d)");
    private static final Pattern MOBILE = Pattern.compile("(?<!\\d)01\\d[- ]?(\\d{3,4})[- ]?\\d{4}(?!\\d)");
    private static final Pattern ACCOUNT = Pattern.compile("(?<![\\d,.-])\\d(?:[ -]?\\d){9,15}(?![\\d-])");

    // 소수 숫자(금액)가 double로 읽혀 값이 바뀌지 않게 BigDecimal로 읽는다.
    private static final JsonMapper JSON = JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

    private PersonalInfoMask() {
    }

    /** 가릴 범위 안의 숫자를 '*'로 바꾼다. 하이픈과 공백은 그대로 둔다. */
    public static String mask(String text) {
        if (text == null) {
            return null;
        }
        char[] chars = text.toCharArray();
        for (Range range : ranges(text)) {
            for (int i = range.start(); i < range.end(); i++) {
                if (Character.isDigit(chars[i])) {
                    chars[i] = '*';
                }
            }
        }
        return new String(chars);
    }

    /** 저장된 JSON의 문자열 값 전부를 mask한다(키는 그대로). 필드가 늘어도 빠지지 않게 이름을 가리지 않는다. */
    public static String maskJson(String json) {
        if (json == null) {
            return null;
        }
        return JSON.writeValueAsString(maskNode(JSON.readTree(json)));
    }

    private static JsonNode maskNode(JsonNode node) {
        if (node.isString()) {
            return JSON.getNodeFactory().stringNode(mask(node.stringValue()));
        }
        if (node.isObject()) {
            ObjectNode copy = JSON.createObjectNode();
            node.properties().forEach(e -> copy.set(e.getKey(), maskNode(e.getValue())));
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = JSON.createArrayNode();
            node.forEach(child -> copy.add(maskNode(child)));
            return copy;
        }
        return node;
    }

    static List<Range> ranges(String text) {
        // 같은 글자를 두 규칙이 겹쳐 잡지 않게, 먼저 걸러낼 것과 잡은 것을 '#'로 지워 가며 규칙을 순서대로 적용한다.
        char[] scan = text.toCharArray();
        for (Pattern notPersonal : List.of(DATE, TIME, AMOUNT, LANDLINE)) {
            blank(notPersonal, scan);
        }
        List<Range> ranges = new ArrayList<>();
        for (Matcher m = RESIDENT_NUMBER.matcher(new String(scan)); m.find(); ) {
            ranges.add(new Range(m.start(1), m.end(1)));
            Arrays.fill(scan, m.start(), m.end(), '#');
        }
        for (Matcher m = MOBILE.matcher(new String(scan)); m.find(); ) {
            ranges.add(new Range(m.start(1), m.end(1)));
            Arrays.fill(scan, m.start(), m.end(), '#');
        }
        for (Matcher m = ACCOUNT.matcher(new String(scan)); m.find(); ) {
            accountPrefix(text, m.start(), m.end()).ifPresent(ranges::add);
        }
        return ranges;
    }

    // 마지막 4자리를 뺀 범위. 숫자가 10~16자리가 아니면 계좌로 보지 않는다.
    private static Optional<Range> accountPrefix(String text, int start, int end) {
        List<Integer> digits = new ArrayList<>();
        for (int i = start; i < end; i++) {
            if (Character.isDigit(text.charAt(i))) {
                digits.add(i);
            }
        }
        if (digits.size() < 10 || digits.size() > 16) {
            return Optional.empty();
        }
        return Optional.of(new Range(digits.getFirst(), digits.get(digits.size() - 5) + 1));
    }

    private static void blank(Pattern pattern, char[] scan) {
        for (Matcher m = pattern.matcher(new String(scan)); m.find(); ) {
            Arrays.fill(scan, m.start(), m.end(), '#');
        }
    }
}
