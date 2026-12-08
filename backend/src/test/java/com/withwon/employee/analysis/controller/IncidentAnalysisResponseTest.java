package com.withwon.employee.analysis.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.withwon.domain.incident.FraudMethod;
import com.withwon.domain.incident.FraudType;
import com.withwon.integration.ai.dto.IncidentAnalysis;
import com.withwon.integration.ai.dto.StoredFraudType;
import java.util.List;
import org.junit.jupiter.api.Test;

// EMP-05 응답의 사건 분류: 결과가 있으면 값, 한국어 이름, 이유, 수단 목록을 채우고 없으면 null
class IncidentAnalysisResponseTest {

    private static IncidentAnalysisResponse from(IncidentAnalysis.FraudResult fraud) {
        return IncidentAnalysisResponse.from(new IncidentAnalysis(List.of(), List.of(), null, List.of(), List.of(), fraud),
                List.of(), List.of());
    }

    @Test
    void 사건_분류_결과가_있으면_수법과_수단을_채운다() {
        var response = from(new IncidentAnalysis.FraudResult(
                new StoredFraudType(FraudType.AGENCY_IMPERSONATION, "검찰을 사칭했다", "{\"status\":\"VERIFIED\"}"),
                List.of(FraudMethod.MALICIOUS_APP, FraudMethod.LINK), true));

        var fraud = response.fraudType();
        assertThat(fraud.value()).isEqualTo("AGENCY_IMPERSONATION");
        assertThat(fraud.label()).isEqualTo("기관 사칭");
        assertThat(fraud.reason()).isEqualTo("검찰을 사칭했다");
        assertThat(fraud.finding()).isEqualTo("{\"status\":\"VERIFIED\"}");
        assertThat(fraud.methods()).extracting(IncidentAnalysisResponse.Method::code, IncidentAnalysisResponse.Method::label)
                .containsExactly(tuple("MALICIOUS_APP", "악성 앱"),
                        tuple("LINK", "링크 클릭"));
        assertThat(fraud.outdated()).isTrue();
    }

    @Test
    void 사건_분류_결과가_없으면_null이다() {
        assertThat(from(null).fraudType()).isNull();
    }
}
