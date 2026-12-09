package com.withwon.employee.compensation.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.CheckItem;
import com.withwon.integration.ai.dto.Evidence;
import com.withwon.integration.ai.dto.EvidenceStatus;
import com.withwon.integration.ai.dto.FindingText;
import com.withwon.integration.ai.dto.TagItem;
import java.util.List;
import org.junit.jupiter.api.Test;

class CheckItemReferenceResponseTest {

    @Test
    void 글과_근거_인용문의_실제_계좌번호를_가린다() {
        var finding = new FindingText("1002-123-456789로 송금", "1002-123-456789 계좌", EvidenceStatus.VERIFIED,
                List.of(new Evidence(1L, "계좌 1002-123-456789", "계좌 [받은계좌1]", true)), List.of(), List.of());

        var response = CheckItemReferenceResponse.from(new TagItem("ITEM", CheckItem.Kind.values()[0], finding));

        assertThat(response.text()).isEqualTo("****-***-**6789로 송금");
        assertThat(response.displayText()).isEqualTo("****-***-**6789 계좌");
        assertThat(response.evidence()).extracting(EvidenceQuoteResponse::quote).containsExactly("계좌 ****-***-**6789");
    }
}
