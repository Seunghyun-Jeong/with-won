package com.withwon.employee.review.controller;

import com.fasterxml.jackson.annotation.JsonRawValue;
import java.util.List;

/**
 * 검수 화면 자료 응답(명세 EMP-11). 지금은 서류 구역(section=EVIDENCE)의 evidenceFiles, classifications, documentChecks만 채운다. 나머지 명세 필드는 그 기능을 만들 때 더한다.
 * 분류 결과는 AI 제안이다. 서류의 실제 종류는 evidenceFiles의 documentType이고, 담당자가 확정했으면(classificationSource가 EMPLOYEE) decided가 true다.
 * documentChecks는 AI 서류 점검(직원-24) 결과로 점검한 서류 파일마다 하나다. outdated는 점검한 서류 버전이 최신이 아니거나 더 새 점검 작업이 결과를 못 냈다는 뜻이다.
 * evidence는 저장된 근거 JSON(evidenceVersionId, seq, quote, verified)을 그대로 내보낸다. JSON 구조의 주인이 AnalysisRows라 다시 정의하지 않는다.
 */
public record ReviewDataResponse(List<EvidenceFileItem> evidenceFiles, List<Classification> classifications,
                                 List<DocumentCheckItem> documentChecks) {

    /** evidenceVersionId는 그 서류 파일의 가장 최근 버전이다. */
    public record EvidenceFileItem(long evidenceFileId, String documentType, String classificationSource, long evidenceVersionId) {
    }

    public record Classification(long evidenceFileId, long evidenceVersionId, long analysisVersionId, String suggestedType,
                                 String reason, String status, @JsonRawValue String evidence, boolean decided) {
    }

    /** evidenceVersionId는 점검한 서류 버전이고 analysisVersionId는 점검 결과 행이다. */
    public record DocumentCheckItem(long evidenceFileId, long evidenceVersionId, long analysisVersionId, boolean needsSupplement,
                                    List<DocumentIssue> issues, boolean outdated) {
    }

    public record DocumentIssue(String text, String status, @JsonRawValue String evidence) {
    }
}
