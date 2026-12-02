package com.withwon.domain.ai;

/**
 * 업로드한 서류 하나의 사전 점검 상태(피해-27). 다음 단계로 갈 수 있는지(canProceed)를 정하는 곳은 여기 하나다.
 * 점검 불가는 CLOVA나 Claude 장애라 고객이 고칠 수 없어서 막지 않고 담당자 점검으로 넘긴다.
 */
public enum PrecheckStatus {
    /** 읽는 중이거나 점검 중 */
    CHECKING(false),
    /** 통과. 앱 입력과 다른 값은 안내만 붙는다. */
    PASSED(true),
    /** 못 읽음, 다른 서류, 필수 칸 없음 중 하나라 다시 올려야 한다. */
    BLOCKED(false),
    /** 장애로 점검하지 못함. 막지 않고 담당자가 확인한다. */
    UNAVAILABLE(true),
    /** 외부 AI 동의가 없어 서류를 읽지 않았다. */
    NOT_CONSENTED(false);

    private final boolean canProceed;

    PrecheckStatus(boolean canProceed) {
        this.canProceed = canProceed;
    }

    public boolean canProceed() {
        return canProceed;
    }
}
