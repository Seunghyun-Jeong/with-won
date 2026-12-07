package com.withwon.integration.ai.service;

import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.service.AmountNormalizer.Amount;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI가 댄 근거를 검증하는 한 곳(직원-9). 타임라인, 요약, 과실 근거, 보고서가 같이 쓴다.
 * 기준은 이번 호출에 실제로 보낸 마스킹된 텍스트다. 마스킹에 실패해 보내지 않은 fragment와 다른 사건의 fragment는 없는 ID로 본다.
 * 인용문은 공백 차이만 무시하고 포함 여부로 본다. OCR과 STT가 띄어쓰기를 들쭉날쭉하게 내고 LLM도 공백을 바꿔 옮기기 때문이다.
 * 글자를 바꾼 인용문(실제 이름, 고친 맞춤법)은 확인되지 않은 것으로 둔다.
 * 날짜, 시각(inVerified)과 금액(unverifiedAmounts)도 확인된 근거에 적힌 것만 믿는다.
 */
final class EvidenceVerifier {

    private final Map<Long, String> sent;

    /** sent: 보낸 fragment ID와 그 마스킹된 텍스트 */
    EvidenceVerifier(Map<Long, String> sent) {
        this.sent = sent;
    }

    Evidence verify(long fragmentId, String quote) {
        String text = sent.get(fragmentId);
        if (text == null) {
            return new Evidence(null, quote, quote, false);
        }
        return new Evidence(fragmentId, quote, quote, contains(text, quote));
    }

    /** 확인된 근거의 마스킹된 텍스트 가운데 하나에 part가 들어 있는가. 날짜, 시각 표현이 근거에 실제로 있는지 볼 때 쓴다. */
    boolean inVerified(List<Evidence> evidence, String part) {
        return evidence.stream().filter(Evidence::verified).anyMatch(e -> contains(sent.get(e.fragmentId()), part));
    }

    /**
     * 텍스트 속 금액 가운데 확인된 근거의 마스킹된 텍스트에 같은 값(원 단위)이 없는 것, 나온 순서대로 한 번씩.
     * LLM이 더한 합계나 잘못 옮긴 금액을 잡는다. 근거마다 "300만원", "-3,000,000원"처럼 단위가 달라 AmountNormalizer로 맞춰 본다.
     */
    List<String> unverifiedAmounts(String text, List<Evidence> evidence) {
        Set<Long> shown = evidence.stream().filter(Evidence::verified)
                .flatMap(e -> AmountNormalizer.find(sent.get(e.fragmentId())).stream())
                .map(Amount::won).collect(Collectors.toSet());
        return AmountNormalizer.find(text).stream().filter(a -> !shown.contains(a.won()))
                .map(Amount::text).distinct().toList();
    }

    /**
     * 근거 검증 결과. 근거가 모두 맞아도 doubtful(매핑하지 못한 가명 라벨, 근거에 없는 금액처럼 작업이 찾은 의심할 점)이면 NEEDS_CHECK로 내린다.
     * 확인된 근거가 하나도 없으면 의심할 점과 상관없이 근거 부족이다.
     */
    static EvidenceStatus status(List<Evidence> evidence, boolean doubtful) {
        long verified = evidence.stream().filter(Evidence::verified).count();
        if (verified == 0) {
            return EvidenceStatus.NO_EVIDENCE;
        }
        return verified == evidence.size() && !doubtful ? EvidenceStatus.VERIFIED : EvidenceStatus.NEEDS_CHECK;
    }

    private static boolean contains(String text, String part) {
        String p = squash(part);
        return !p.isEmpty() && squash(text).contains(p);
    }

    private static String squash(String s) {
        return s.replaceAll("\\s+", "");
    }
}
