package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.PrecheckStatus;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

// 다음으로 갈 수 있는지는 상태값 하나가 정한다.
class PrecheckStatusTest {

    @Test
    void 통과와_점검_불가만_다음으로_갈_수_있다() {
        List<PrecheckStatus> proceed = Arrays.stream(PrecheckStatus.values()).filter(PrecheckStatus::canProceed).toList();

        assertThat(proceed).containsExactlyInAnyOrder(PrecheckStatus.PASSED, PrecheckStatus.UNAVAILABLE);
    }

    @Test
    void 점검_중_막힘_동의_없음은_갈_수_없다() {
        assertThat(PrecheckStatus.CHECKING.canProceed()).isFalse();
        assertThat(PrecheckStatus.BLOCKED.canProceed()).isFalse();
        assertThat(PrecheckStatus.NOT_CONSENTED.canProceed()).isFalse();
    }
}
