package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.MaskLabel;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * LLM 응답의 가명 라벨을 매핑 테이블(mask_label)로 실제 값에 연결한다(직원-7). 응답 원문은 바꾸지 않고 담당자용 텍스트를 따로 만든다.
 *
 * <p>대괄호 단어는 이번에 보낸 마스킹된 텍스트에 그대로 있어야 믿는다. 매핑 테이블에 있어도 보낸 텍스트에 없던 가명 라벨은
 * LLM이 번호 규칙을 보고 지어낸 것일 수 있어(예: 텍스트에는 [받은계좌2]만 있는데 [받은계좌1]) 연결하지 않는다.
 * 보낸 텍스트에 있는데 매핑 테이블에 없는 것은 원문의 대괄호([Web발신], [서울중앙지검])나 되돌리지 않는 마스킹 라벨([가린 번호])이라 그대로 둔다.
 *
 * <p>LLM은 라벨 뒤에 "[피해자]가"처럼 받침 없는 쪽 조사를 붙이므로, 실제 값으로 바꿀 때 값의 받침에 맞게 조사도 고친다.
 * 조사 보정은 이 클래스의 display에서만 쓰여서 공용 유틸로 빼지 않았다.
 */
final class LabelLinker {

    private static final Pattern BRACKET = Pattern.compile("\\[[^\\[\\]]{1,20}]");

    // 라벨 바로 뒤의 조사. 긴 것을 먼저 맞춘다. 한 글자 격조사는 뒤에 한글이 이어지면 단어의 일부("[피해자]이름")라 제외한다.
    private static final Pattern LABEL_WITH_JOSA =
            Pattern.compile("\\[[^\\[\\]]{1,20}](으로|이나|이랑|이라|로|나|랑|라|[이가은는을를과와](?![가-힣]))?");

    private enum Batchim { NONE, YES, RIEUL }

    private final Map<String, String> values;
    private final String sentText;

    LabelLinker(List<MaskLabel> labels, Collection<String> sentTexts) {
        this.values = labels.stream().collect(Collectors.toMap(MaskLabel::label, MaskLabel::value));
        this.sentText = String.join("\n", sentTexts);
    }

    /** 보낸 텍스트에 없어 믿지 못하는 대괄호 단어, 나온 순서대로 한 번씩 */
    List<String> unknown(String text) {
        return BRACKET.matcher(text).results().map(MatchResult::group).filter(t -> !sentText.contains(t)).distinct().toList();
    }

    /** 믿을 수 있는 가명 라벨만 실제 값으로 바꾼 텍스트. 라벨 뒤 조사는 실제 값의 받침에 맞춘다 */
    String display(String text) {
        return LABEL_WITH_JOSA.matcher(text).replaceAll(m -> {
            String label = text.substring(m.start(), m.start(1) >= 0 ? m.start(1) : m.end());
            String josa = m.group(1);
            String value = sentText.contains(label) ? values.get(label) : null;
            if (value == null) {
                return Matcher.quoteReplacement(m.group());
            }
            return Matcher.quoteReplacement(value + (josa == null ? "" : fixJosa(josa, batchimOf(value))));
        });
    }

    private static String fixJosa(String josa, Batchim batchim) {
        if (batchim == null) {
            return josa;
        }
        boolean has = batchim != Batchim.NONE;
        return switch (josa) {
            case "이", "가" -> has ? "이" : "가";
            case "은", "는" -> has ? "은" : "는";
            case "을", "를" -> has ? "을" : "를";
            case "과", "와" -> has ? "과" : "와";
            case "이나", "나" -> has ? "이나" : "나";
            case "이랑", "랑" -> has ? "이랑" : "랑";
            case "이라", "라" -> has ? "이라" : "라";
            case "으로", "로" -> batchim == Batchim.YES ? "으로" : "로";
            default -> josa;
        };
    }

    /** 값의 마지막 글자로 받침을 판단한다. 판단할 수 없으면 null이라 원래 조사를 둔다. */
    private static Batchim batchimOf(String value) {
        char c = value.charAt(value.length() - 1);
        if (c >= '가' && c <= '힣') {
            int jongseong = (c - '가') % 28;
            return jongseong == 0 ? Batchim.NONE : jongseong == 8 ? Batchim.RIEUL : Batchim.YES;
        }
        if (c >= '0' && c <= '9') {
            // 계좌번호와 전화번호는 숫자를 하나씩 읽으므로 마지막 숫자의 소리(영 일 이 삼 사 오 육 칠 팔 구)로 본다
            return switch (c) {
                case '1', '7', '8' -> Batchim.RIEUL;
                case '0', '3', '6' -> Batchim.YES;
                default -> Batchim.NONE;
            };
        }
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
            // 글자 이름(엘, 알, 엠, 엔)으로 읽는다고 본 근사
            return switch (Character.toUpperCase(c)) {
                case 'L', 'R' -> Batchim.RIEUL;
                case 'M', 'N' -> Batchim.YES;
                default -> Batchim.NONE;
            };
        }
        return null;
    }
}
