package com.withwon.employee.compensation.service;

import com.withwon.employee.compensation.service.CompJudgeService.Status;
import com.withwon.employee.compensation.service.SimilarCaseComparer.Candidate;
import com.withwon.employee.compensation.service.SimilarCaseComparer.ItemLine;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 비슷한 사례 비교에 쓸 점검 결과(check_results)를 DB에서 읽는다.
 * compensation_calculations는 팀원 표라 엔티티가 없어 JdbcTemplate으로 읽는다. 이 사건의 점검 결과는 지금 계산 행에 저장된 것을 쓰고,
 * 계산 전 판정 저장 위치가 생기면 이 클래스에서 읽는 곳만 바꾸면 된다(비교는 SimilarCaseComparer가 DB를 몰라 영향이 없다).
 * JSON 키가 없거나 모양이 틀리면 기본값으로 넘기지 않고 예외로 알린다.
 */
@Component
public class SimilarCaseReader {

    private final JdbcTemplate jdbc;
    private final JsonMapper json = JsonMapper.builder().build();

    public SimilarCaseReader(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 이 사건 자율배상 신청의 계산 행 중 version_no가 가장 큰 것의 점검 결과. 신청이나 계산 행이 없으면 비어 있다. */
    public Optional<List<ItemLine>> subjectLines(long incidentId) {
        List<String> rows = jdbc.queryForList("SELECT cc.check_results FROM applications a"
                + " JOIN compensation_calculations cc ON cc.application_id = a.id"
                + " WHERE a.incident_id = ? AND a.application_type = 'COMPENSATION'"
                + " ORDER BY cc.version_no DESC LIMIT 1", String.class, incidentId);
        return rows.stream().findFirst().map(this::lines);
    }

    /**
     * 결정(decisions)이 있는 자율배상 신청 중 이 사건이 아닌 것. 신청마다 version_no가 가장 큰 결정이 가리키는 계산 행을 쓴다.
     * 결정의 calculation_id가 null이면 어떤 점검 결과로 결정했는지 알 수 없어 그 후보는 뺀다(조인에서 빠진다).
     */
    public List<Candidate> candidates(long incidentId) {
        return jdbc.query("SELECT a.incident_id, cc.rate, cc.check_results, cc.calculation_data FROM applications a"
                + " JOIN decisions d ON d.application_id = a.id"
                + " JOIN compensation_calculations cc ON cc.id = d.calculation_id"
                + " WHERE a.application_type = 'COMPENSATION' AND a.incident_id <> ?"
                + " AND d.version_no = (SELECT MAX(d2.version_no) FROM decisions d2 WHERE d2.application_id = a.id)"
                + " ORDER BY a.incident_id", (rs, n) -> {
                    BigDecimal rate = rs.getBigDecimal("rate");
                    JsonNode data = json.readTree(rs.getString("calculation_data"));
                    JsonNode kind = data.get("rejectKind");
                    return new Candidate(rs.getLong("incident_id"), rate, kind == null || kind.isNull() ? null : kind.asString(),
                            lines(rs.getString("check_results")));
                }, incidentId);
    }

    private List<ItemLine> lines(String checkResults) {
        JsonNode lines = json.readTree(checkResults).get("lines");
        if (lines == null || !lines.isArray()) {
            throw new IllegalStateException("check_results에 lines 배열이 없습니다.");
        }
        List<ItemLine> result = new ArrayList<>();
        for (JsonNode line : lines) {
            JsonNode txId = line.get("txId");
            result.add(new ItemLine(line.required("itemCode").asString(), txId == null || txId.isNull() ? null : txId.asLong(),
                    Status.valueOf(line.required("status").asString())));
        }
        return result;
    }
}
