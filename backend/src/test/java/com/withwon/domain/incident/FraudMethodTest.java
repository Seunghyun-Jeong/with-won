package com.withwon.domain.incident;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.integration.ai.dto.CheckItems;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

// 태깅 항목 코드에서 사건 분류의 수단을 만드는 규칙(LLM을 다시 부르지 않는다)
class FraudMethodTest {

    @Test
    void 항목_코드를_수단으로_바꾸고_enum_선언_순서로_준다() {
        assertThat(FraudMethod.fromItemCodes(List.of("EX_SELF_ORDER", "FT_MALICIOUS_APP", "FT_SMISHING_LINK")))
                .containsExactly(FraudMethod.LINK, FraudMethod.MALICIOUS_APP, FraudMethod.SELF_TRANSFER);
    }

    @Test
    void 정보를_준_항목_여러_개는_정보_제공_하나로_합친다() {
        assertThat(FraudMethod.fromItemCodes(List.of("FT_GAVE_ID", "FT_GAVE_PERSONAL", "FT_GAVE_ACCOUNT_PW", "FT_GAVE_SECURITY",
                "FT_GAVE_OTHER"))).containsExactly(FraudMethod.INFO_GIVEN);
        assertThat(FraudMethod.fromItemCodes(List.of("FT_GAVE_DEVICE", "FT_GAVE_DEVICE"))).containsExactly(FraudMethod.DEVICE_GIVEN);
    }

    @Test
    void 수단이_없는_항목과_모르는_코드는_무시한다() {
        assertThat(FraudMethod.fromItemCodes(List.of("FT_NO_SUCH_ITEM", "EX_SOMETHING_ELSE"))).isEmpty();
        assertThat(FraudMethod.fromItemCodes(List.of())).isEmpty();
    }

    @Test
    void 매핑한_코드는_모두_점검_항목_목록에_있다() {
        List<String> known = CheckItems.ALL.stream().map(i -> i.code()).toList();
        for (FraudMethod method : FraudMethod.values()) {
            assertThat(method.itemCodes()).isNotEmpty().allMatch(known::contains);
        }
        assertThat(Arrays.stream(FraudMethod.values()).flatMap(m -> m.itemCodes().stream())).doesNotHaveDuplicates();
    }
}
