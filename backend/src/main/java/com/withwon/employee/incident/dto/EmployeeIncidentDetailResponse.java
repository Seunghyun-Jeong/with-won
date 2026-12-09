package com.withwon.employee.incident.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record EmployeeIncidentDetailResponse(
        IncidentSummaryResponse incident,
        // 담당자 이름은 목록(EMP-02)에서도 누구에게나 보이는 값이라 비담당 응답에도 넣는다.
        AssignmentResponse assignment,
        EmployeeCustomerProfileResponse customerProfile,
        List<ApplicationSummaryResponse> applications,
        LocalDateTime deadline,
        DamageSummaryResponse damageSummary,
        PermissionsResponse permissions,
        // 열람 권한으로 보는 응답에만 있다(담당자와 비담당 응답은 null).
        LocalDate viewUntil,
        List<ApplicationFormVersionSummaryResponse> applicationFormVersions,
        List<SupplementRequestSummaryResponse> supplementRequests,
        List<AmendmentRequestSummaryResponse> amendmentRequests,
        List<NoteResponse> notes,
        List<ReportSummaryResponse> reports,
        ReportDetailResponse reportDetail,
        AnalysisSummaryResponse analysisSummary,
        List<RefundResultSummaryResponse> refund,
        List<DecisionSummaryResponse> decisions,
        boolean refundBranchNotified,
        // 자율배상 영업점 지급 완료 수신 여부. 신청 상태는 종료 전까지 PAYOUT_PENDING이라 따로 내려 준다.
        boolean compensationBranchPaid,
        // compensation_calculations에 대응하는 도메인 엔티티가 아직 없어 compensation은 뺐다.
        // documentChecklist/review도 각각 서류 점검 규칙(직원-24), review 필드 명세가 없어서 뺐다 — 해당 요구사항이 구현되면 이 레코드에 필드를 추가해야 한다.
        Long version
) {
}
