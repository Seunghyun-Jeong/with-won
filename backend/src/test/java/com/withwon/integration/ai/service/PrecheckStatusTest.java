package com.withwon.integration.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.withwon.domain.ai.PrecheckStatus;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

// 다음으로 갈 수 있는지는 상태값 하나가 정한다.
class PrecheckStatusTest {

    @Test
    void 점검이_막지_않는_상태는_통과_점검_중_점검_불가다() {
        List<PrecheckStatus> proceed = Arrays.stream(PrecheckStatus.values()).filter(PrecheckStatus::canProceed).toList();

        assertThat(proceed).containsExactlyInAnyOrder(PrecheckStatus.PASSED, PrecheckStatus.CHECKING, PrecheckStatus.UNAVAILABLE);
    }

    @Test
    void 막힘_동의_없음은_갈_수_없다() {
        assertThat(PrecheckStatus.BLOCKED.canProceed()).isFalse();
        assertThat(PrecheckStatus.NOT_CONSENTED.canProceed()).isFalse();
    }
}
