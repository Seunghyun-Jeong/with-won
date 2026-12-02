package com.withwon.employee.compensation.service;

import com.withwon.domain.incident.EmployeeIncidentAccessService;
import com.withwon.employee.compensation.service.SimilarCaseComparer.CaseView;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Comparison;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Group;
import com.withwon.employee.compensation.service.SimilarCaseComparer.ItemLine;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Stats;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 비슷한 사례 조회(담당자 확인, 읽기, 비교). 비교 규칙은 SimilarCaseComparer. */
@Service
public class SimilarCaseService {

    public record SimilarCases(Long incidentId, Group group, List<CaseView> cases, Stats stats) {
    }

    private final EmployeeIncidentAccessService access;
    private final SimilarCaseReader reader;
    private final SimilarCaseComparer comparer = new SimilarCaseComparer();

    public SimilarCaseService(EmployeeIncidentAccessService access, SimilarCaseReader reader) {
        this.access = access;
        this.reader = reader;
    }

    @Transactional(readOnly = true)
    public SimilarCases find(Long employeeId, Long incidentId) {
        access.getAssignedIncident(employeeId, incidentId);
        List<ItemLine> subject = reader.subjectLines(incidentId).orElseThrow(
                () -> new SimilarCaseBasisMissingException("자율배상 점검 결과가 아직 없어 비슷한 사례를 찾을 수 없습니다."));
        Comparison result = comparer.compare(subject, reader.candidates(incidentId));
        return new SimilarCases(incidentId, result.group(), result.cases(), result.stats());
    }
}
