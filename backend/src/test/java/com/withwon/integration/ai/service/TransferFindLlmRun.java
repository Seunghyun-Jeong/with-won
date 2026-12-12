package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.withwon.integration.ai.TestFiles;
import com.withwon.integration.ai.client.ClaudeLlmClient;
import com.withwon.integration.ai.dto.CaseKnown;
import com.withwon.integration.ai.dto.CaseKnown.Payee;
import com.withwon.integration.ai.dto.EvidenceFragment;
import com.withwon.integration.ai.dto.MaskInput;
import com.withwon.integration.ai.dto.MaskResult;
import com.withwon.integration.ai.dto.PrecheckAppInput.SelectedTransfer;
import com.withwon.integration.ai.dto.TransferFindResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

// 진짜 Claude로 사건사고사실확인원의 이체 찾기를 한 번 부른다(돈이 드는 호출, ./gradlew llmTest --tests '*TransferFindLlmRun*'로만).
// 실제로 정규식이 세 번째 이체를 놓친 사고개요 줄을 MaskService.maskForLlm으로 마스킹해 보낸다. 결과와 토큰 사용량은 build/llm-transfer-find/result.txt에 남긴다.
@Tag("llm")
class TransferFindLlmRun {

    private static final List<String> NARRATIVE = List.of(
            "사고개요",
            "(신고내용)",
            "성명불상 피의자가 정부24 과태료 사전통지를 사칭한 문자로 악성 앱을 설치하게 한 뒤 피해자 명의 우리은",
            "행 계좌(1002-829-146375)에서 국민은행 941802-00-275816(예금주 변상철)로 6,700,000원, 하나은",
            "행 620-308815-27507(예금주 주예린)로 5,000,000원을 이체하고, 금융회사 직원을 사칭하여 대출 취소",
            "상환 명목으로 카카오뱅크 3333-27-9014462(예금주 석동훈)로 3,000,000원을 이체하게 하여 편취하였",
            "다는 신고임.");

    // 보유 정보는 고른 거래 3건(원장 시각순)과 피해자 계좌, 이름이다.
    private static final CaseKnown KNOWN = new CaseKnown(List.of(), "한소윤", null, null, null, List.of("1002-829-146375"),
            List.of(new Payee("941802-00-275816", "변상철"), new Payee("620-308815-27507", "주예린"),
                    new Payee("3333-27-9014462", "석동훈")), List.of());

    private static final LocalDateTime AT = LocalDateTime.of(2026, 11, 18, 15, 10);
    private static final List<SelectedTransfer> SELECTED = List.of(
            new SelectedTransfer("국민은행", "94180200275816", 6_700_000L, AT),
            new SelectedTransfer("하나은행", "62030881527507", 5_000_000L, AT.plusMinutes(13)),
            new SelectedTransfer("카카오뱅크", "3333279014462", 3_000_000L, AT.plusHours(3)));

    @Test
    void 확인원_이체_찾기를_진짜_Claude로_한_번_부른다() throws IOException {
        String key = TestFiles.env().getProperty("ANTHROPIC_API_KEY");
        assumeTrue(key != null && !key.isBlank(), ".env에 ANTHROPIC_API_KEY가 없어 건너뜀");
        MaskResult masked = new MaskService().maskForLlm(
                NARRATIVE.stream().map(t -> new MaskInput(null, t)).toList(), KNOWN, List.of());
        List<EvidenceFragment> fragments = new ArrayList<>();
        for (int i = 0; i < NARRATIVE.size(); i++) {
            fragments.add(new EvidenceFragment(i + 1, "사건사고사실확인원", null, null, masked.texts().get(i)));
        }
        // ClaudeLlmClient는 토큰 수를 로그로만 남겨서 그 로그를 받아 파일에 적는다.
        Logger clientLog = (Logger) LoggerFactory.getLogger(ClaudeLlmClient.class);
        ListAppender<ILoggingEvent> usage = new ListAppender<>();
        usage.start();
        clientLog.addAppender(usage);

        TransferFindResult result;
        try {
            result = new TransferFindService(new ClaudeLlmClient(key)).find(fragments, masked.labels(), SELECTED);
        } finally {
            clientLog.detachAppender(usage);
        }

        StringBuilder sb = new StringBuilder("실패: " + (result.failure() == null ? null : result.failure().message()) + "\n");
        sb.append("\n== 토큰 사용량\n");
        usage.list.forEach(e -> sb.append(e.getFormattedMessage()).append('\n'));
        result.calls().forEach(c -> sb.append("\n== 호출 ").append(c.provider()).append(' ').append(c.model()).append(' ')
                .append(c.promptVersion()).append("\n-- 보낸 텍스트\n").append(c.input()).append("\n-- 응답\n").append(c.output()).append('\n'));
        sb.append("\n== 검증을 통과한 이체 ").append(result.transfers().size()).append("건\n");
        result.transfers().forEach(t -> sb.append(t).append('\n'));
        Path out = Path.of("build", "llm-transfer-find");
        Files.createDirectories(out);
        Files.writeString(out.resolve("result.txt"), sb.toString());
        System.out.println(sb);
        assertThat(result.failure()).isNull();
    }
}
