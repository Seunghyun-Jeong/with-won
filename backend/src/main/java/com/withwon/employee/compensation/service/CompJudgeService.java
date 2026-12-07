package com.withwon.employee.compensation.service;

import static java.util.stream.Collectors.toSet;

import com.withwon.domain.transaction.CounterpartyType;
import com.withwon.domain.transaction.TransactionChannel;
import com.withwon.global.util.AccountNumbers;
import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.CheckItem.JudgeBy;
import com.withwon.integration.ai.dto.CheckItem.Scope;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.MaskLabel;
import com.withwon.integration.ai.dto.TagItem;
import com.withwon.integration.ai.service.AmountNormalizer;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/**
 * 자율배상 점검 항목 판정(직원-35 제외 사유, 36 과실의 check_result와 응답 불일치(answer_mismatch)). 규칙은 시트 "자율배상 점검 항목" 탭 헤더이고 LLM은 쓰지 않는다.
 * 정리(태그)는 AI가, 규칙과 계산은 이 코드가, 결정은 담당자가 한다. 상태 없이 입력만 보고 결과 dto를 반환하며 저장하지 않는다.
 *
 * <p>판정 방식별 규칙
 * <ul>
 *   <li>DOC: 근거 검증을 통과한(VERIFIED) 태그가 있으면 해당, 없으면 NEEDS_CHECK. 서류에 없다는 것은 하지 않았다는 증거가 아니라 DOC는 비해당이 나오지 않는다.
 *       NEEDS_CHECK, NO_EVIDENCE 태그는 근거를 믿을 수 없어 근거로 치지 않는다.</li>
 *   <li>DOC_ONLY(FT_ID_LOST_UNREPORTED, FT_ID_COPY_STORED, FT_PW_MEMO, FT_NO_LOCK): 근거는 DOC와 같고, 없으면 NEEDS_CHECK가 아니라 비해당이다.
 *       피해자가 숨기기 쉬워 서류 말고는 알 길이 없는 과실이고, 입증은 은행 몫이라 근거 없이 과실로 보지 않는다.</li>
 *   <li>DOC_RECORD(EX_SELF_ORDER, 거래마다): 직접 이체한 서류 근거가 있고 그 거래에 새 기기나 원격 접속 기록이 없으면(NONE) 해당,
 *       기록이 있는데(REMOTE_OR_NEW_DEVICE) 근거가 없으면 비해당, 나머지는 NEEDS_CHECK.
 *       기록 UNKNOWN은 "기록 없음"으로 치지 않는다. 기록이 없는 것과 아직 모르는 것을 같게 두면 950만원 같은 원격 이체도 근거만 있으면 해당이 된다.</li>
 *   <li>MANUAL: 신청서 응답 말고는 늘 NEEDS_CHECK. 담당자가 판단한다.</li>
 *   <li>DATA(EX_FACE, EX_CARD, EX_EFIN, EX_WARNED, EX_PRIOR_RELIEF): 거래 사실만으로 정하고 태그와 신청서 응답은 쓰지 않는다. 모르는 값(null, UNKNOWN)은
 *       기본값으로 넘기지 않고 NEEDS_CHECK다. 다른 사건 접수일 목록이 null이면 아직 안 본 것이고 빈 목록이면 다른 사건이 없는 것이다. 규칙이 없는 코드는 예외다.</li>
 * </ul>
 *
 * <p>신청서 응답: 해당이 되는 응답(hitAnswers)은 검증된 서류 근거와 같게 본다. 해당이 아닌 응답, 모름, 응답 없음은 판정을 바꾸지 않는다.
 * 응답 불일치(answerMismatch)는 신청서 응답을 뺀 판정과 응답이 해당과 비해당으로 서로 반대일 때다. NEEDS_CHECK는 반대가 아니고,
 * 모름과 없음은 반대 판단에 쓰지 않는다. 그래서 LLM에는 응답을 안 보내고(TaggingService) 여기서 견준다.
 * 거래 단위 항목의 사건 단위 응답("사고 이체를 내가 직접 했다")은 시트 규칙대로 사건의 모든 거래에 서류 근거로 친다.
 *
 * <p>거래 단위 태그의 거래 연결은 근거에 쓴 계좌 가명 라벨(ACCOUNT)이 있으면 매핑 테이블로 실제 계좌로 바꿔 숫자만 비교하고(금액도 있으면 함께 거른다),
 * 라벨이 없으면 금액만으로 사건 거래를 거른다. 어느 쪽이든 정확히 한 거래가 남을 때만 연결하고, 아니면 아무 거래에도 붙이지 않고
 * unlinkedTags로 따로 낸다(엉뚱한 거래의 근거가 되는 것보다 낫다). 금액만으로 연결하는 것은 태깅이 근거에 라벨을 매번 넣지 않기 때문이다(12-02 사건 925020).
 * 라벨이 있는데 안 맞으면 금액으로 되돌아가지 않는다. LLM이 다른 계좌라고 짚은 것이라 금액만 같은 거래에 붙이면 엉뚱한 근거가 된다.
 * 금액만 연결은 사건 목록에 없는 다른 이체가 같은 금액이면 잘못 붙을 수 있으나, 원격 기록이 있으면 판정은 그대로 NEEDS_CHECK다.
 */
@Service
public class CompJudgeService {

    public enum Status { APPLIES, NOT_APPLIES, NEEDS_CHECK }

    /** 거래에 새 기기나 원격 접속 기록이 있는지. 모르면 UNKNOWN이고 없음(NONE)과 다르다. */
    public enum AccessRecord { REMOTE_OR_NEW_DEVICE, NONE, UNKNOWN }

    /** 그 거래의 경고 안내에 고객이 정상 거래라고 답했는지. 모르면 UNKNOWN이고 경고 없음(NONE)과 다르다. bank_security_events(직원-20)를 판정 입력으로 요약한 값이라 DB 값 목록이 아니다. */
    public enum WarningRecord { CLAIMED_NORMAL, NONE, UNKNOWN }

    /** channel, counterpartyType, warning이 null이면 모른다는 뜻이다. */
    public record CaseTx(Long id, String counterpartyAccount, BigDecimal amount, LocalDateTime occurredAt,
                         TransactionChannel channel, CounterpartyType counterpartyType, AccessRecord access, WarningRecord warning) {
    }

    /** 결과 한 줄(check_result 한 행). txId는 사건 단위 항목이면 null. tags는 이 줄에 쓴 검증된 태그, answer와 access는 쓴 신청서 응답과 기록 값(없으면 null). */
    public record Line(String itemCode, Long txId, Status status, boolean answerMismatch, List<TagItem> tags,
                       String answer, AccessRecord access) {
    }

    public record Result(List<Line> lines, List<TagItem> unlinkedTags) {
    }

    private enum AnswerSide { HIT, MISS, NONE }

    public Result judge(List<CheckItem> items, List<TagItem> tags, Map<String, String> answers, List<CaseTx> txs,
                        List<MaskLabel> labels, List<LocalDateTime> otherIncidentSubmittedAt) {
        List<TagItem> verified = tags.stream().filter(t -> t.finding().status() == EvidenceStatus.VERIFIED).toList();
        List<Line> lines = new ArrayList<>();
        List<TagItem> unlinked = new ArrayList<>();
        for (CheckItem item : items) {
            if (item.judgeBy() == JudgeBy.DATA) {
                // 거래 사실만으로 정해서 태그와 신청서 응답은 쓰지 않는다(응답 불일치도 없다).
                if (item.scope() == Scope.INCIDENT) {
                    lines.add(dataLine(item, null, incidentDataStatus(item.code(), txs, otherIncidentSubmittedAt)));
                } else {
                    txs.forEach(tx -> lines.add(dataLine(item, tx, dataStatus(item.code(), tx))));
                }
                continue;
            }
            // 담당자 항목은 태그를 받지 않아 근거는 신청서 응답뿐이다.
            List<TagItem> own = item.judgeBy() == JudgeBy.MANUAL ? List.of()
                    : verified.stream().filter(t -> t.itemCode().equals(item.code())).toList();
            String answer = answers.get(item.code());
            if (item.scope() == Scope.INCIDENT) {
                lines.add(line(item, null, own, answer, null));
                continue;
            }
            Map<Long, List<TagItem>> linked = new HashMap<>();
            for (TagItem tag : own) {
                List<CaseTx> found = txsOf(tag, txs, labels);
                if (found.size() == 1) {
                    linked.computeIfAbsent(found.getFirst().id(), k -> new ArrayList<>()).add(tag);
                } else {
                    unlinked.add(tag);
                }
            }
            for (CaseTx tx : txs) {
                lines.add(line(item, tx, linked.getOrDefault(tx.id(), List.of()), answer, tx.access()));
            }
        }
        return new Result(lines, unlinked);
    }

    private static Line dataLine(CheckItem item, CaseTx tx, Status status) {
        return new Line(item.code(), tx == null ? null : tx.id(), status, false, List.of(), null, null);
    }

    private static Status dataStatus(String code, CaseTx tx) {
        return switch (code) {
            case "EX_FACE" -> tx.channel() == null ? Status.NEEDS_CHECK
                    : yes(tx.channel() == TransactionChannel.BRANCH || tx.channel() == TransactionChannel.ATM);
            case "EX_CARD" -> tx.channel() == null ? Status.NEEDS_CHECK : yes(tx.channel() == TransactionChannel.CARD);
            // 카드 결제는 받는 곳이 비어 여기서 NEEDS_CHECK가 나오지만 EX_CARD가 해당이라 그대로 둔다.
            case "EX_EFIN" -> tx.counterpartyType() == null ? Status.NEEDS_CHECK : yes(tx.counterpartyType() == CounterpartyType.EFIN);
            case "EX_WARNED" -> tx.warning() == null || tx.warning() == WarningRecord.UNKNOWN ? Status.NEEDS_CHECK
                    : yes(tx.warning() == WarningRecord.CLAIMED_NORMAL);
            default -> throw new IllegalArgumentException("판정 규칙이 없는 데이터 항목: " + code);
        };
    }

    private static Status incidentDataStatus(String code, List<CaseTx> txs, List<LocalDateTime> others) {
        if (!code.equals("EX_PRIOR_RELIEF")) {
            throw new IllegalArgumentException("판정 규칙이 없는 데이터 항목: " + code);
        }
        return priorRelief(txs, others);
    }

    /** 다른 사건 접수일이 이번 첫 피해 거래보다 엄격히 앞서면 해당. 목록이나 거래가 없으면 아직 못 본 것이라 NEEDS_CHECK. */
    private static Status priorRelief(List<CaseTx> txs, List<LocalDateTime> others) {
        if (others == null || txs.isEmpty()) {
            return Status.NEEDS_CHECK;
        }
        LocalDateTime first = txs.stream().map(CaseTx::occurredAt).min(LocalDateTime::compareTo).orElseThrow();
        return yes(others.stream().anyMatch(t -> t.isBefore(first)));
    }

    private static Status yes(boolean applies) {
        return applies ? Status.APPLIES : Status.NOT_APPLIES;
    }

    private static Line line(CheckItem item, CaseTx tx, List<TagItem> evidence, String answer, AccessRecord access) {
        AnswerSide side = side(item, answer);
        Status base = status(item.judgeBy(), !evidence.isEmpty(), access);
        Status judged = side == AnswerSide.HIT ? status(item.judgeBy(), true, access) : base;
        boolean mismatch = answerMismatch(item, answer, base);
        return new Line(item.code(), tx == null ? null : tx.id(), judged, mismatch, evidence, answer, access);
    }

    /** 응답 불일치 규칙. base는 신청서 응답을 뺀 판정이고(담당자가 확정한 값도 같은 자리에 쓴다), 해당과 비해당이 응답과 서로 반대일 때만 true다. */
    public static boolean answerMismatch(CheckItem item, String answer, Status base) {
        AnswerSide side = side(item, answer);
        return (base == Status.APPLIES && side == AnswerSide.MISS) || (base == Status.NOT_APPLIES && side == AnswerSide.HIT);
    }

    /** docEvidence는 검증된 서류 태그나 해당 응답이 있는지. MANUAL은 해당 응답만 근거다. */
    private static Status status(JudgeBy judgeBy, boolean docEvidence, AccessRecord access) {
        return switch (judgeBy) {
            case DOC -> docEvidence ? Status.APPLIES : Status.NEEDS_CHECK;
            case DOC_ONLY -> docEvidence ? Status.APPLIES : Status.NOT_APPLIES;
            case DOC_RECORD -> switch (access) {
                case NONE -> docEvidence ? Status.APPLIES : Status.NEEDS_CHECK;
                case REMOTE_OR_NEW_DEVICE -> docEvidence ? Status.NEEDS_CHECK : Status.NOT_APPLIES;
                case UNKNOWN -> Status.NEEDS_CHECK;
            };
            case MANUAL -> docEvidence ? Status.APPLIES : Status.NEEDS_CHECK;
            case DATA -> throw new IllegalStateException("데이터 항목은 dataStatus로 판정한다");
        };
    }

    private static AnswerSide side(CheckItem item, String answer) {
        if (answer == null || answer.equals("UNKNOWN")) {
            return AnswerSide.NONE;
        }
        return item.hitAnswers().contains(answer) ? AnswerSide.HIT : AnswerSide.MISS;
    }

    /** 태그의 텍스트와 근거 인용문에 쓴 계좌 가명 라벨이 있으면 라벨 계좌와 금액에 맞는 거래들, 라벨이 없으면 금액에 맞는 거래들. 둘 다 없으면 비어 있다. */
    private static List<CaseTx> txsOf(TagItem tag, List<CaseTx> txs, List<MaskLabel> labels) {
        List<String> texts = Stream.concat(Stream.of(tag.finding().text()),
                tag.finding().evidence().stream().map(Evidence::maskedQuote)).toList();
        Set<String> accounts = labels.stream().filter(l -> l.kind() == MaskLabel.Kind.ACCOUNT)
                .filter(l -> texts.stream().anyMatch(t -> t.contains(l.label())))
                .map(l -> AccountNumbers.digits(l.value())).collect(toSet());
        Set<Long> amounts = texts.stream().flatMap(t -> AmountNormalizer.find(t).stream())
                .map(AmountNormalizer.Amount::won).collect(toSet());
        boolean labeled = !accounts.isEmpty();
        if (!labeled && amounts.isEmpty()) {
            return List.of();
        }
        return txs.stream()
                .filter(tx -> !labeled || accounts.contains(AccountNumbers.digits(tx.counterpartyAccount())))
                .filter(tx -> amounts.isEmpty() || amounts.stream().anyMatch(w -> tx.amount().compareTo(BigDecimal.valueOf(w)) == 0))
                .toList();
    }
}
