package com.withwon.domain.ai;

/**
 * 업로드한 서류 하나의 사전 점검 상태(피해-27). canProceed는 "점검이 막지 않음"이고 정하는 곳은 여기 하나다.
 * 서류별로 실제 넘어가려면 여기에 더해 고객이 서류 내용을 확인했어야 한다(UploadPrecheckQueryService). 점검 중(CHECKING)에도
 * 확인할 수 있고, 점검이 멈춰도 고객이 넘어갈 수 있어야 해서 막지 않는다. 확인한 뒤 다른 서류로 끝나면 BLOCKED가 된다.
 * 점검 불가는 CLOVA나 Claude 장애라 고객이 고칠 수 없어서 막지 않고 담당자 점검으로 넘긴다.
 */
public enum PrecheckStatus {
    /** 읽는 중이거나 점검 중. 점검이 막지 않아 확인하면 넘어간다. */
    CHECKING(true),
    /** 통과. 앱 입력과 다른 값은 안내만 붙는다. */
    PASSED(true),
    /** 못 읽음이나 다른 서류라 다시 올려야 한다. */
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
