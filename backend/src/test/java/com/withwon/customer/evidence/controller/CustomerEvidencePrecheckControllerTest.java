package com.withwon.customer.evidence.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.auth.AuthSessionService;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CustomerEvidencePrecheckControllerTest {

    private final UploadPrecheckQueryService service = mock(UploadPrecheckQueryService.class);
    private final CustomerEvidencePrecheckController controller = new CustomerEvidencePrecheckController(service);

    private static Authentication customer(long id) {
        Authentication authentication = mock(Authentication.class);
        when(authentication.getPrincipal()).thenReturn(new AuthSessionService.SessionPrincipal(id, "CUSTOMER"));
        return authentication;
    }

    @Test
    void 로그인한_고객의_id로_본인_사건만_조회한다() {
        UploadPrecheckReport report = new UploadPrecheckReport(true, false, List.of());
        when(service.read(7L, 10L)).thenReturn(report);

        var result = controller.read(customer(7L), 10L);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(report, result.getBody());
        verify(service).read(7L, 10L);
    }

    @Test
    void 응답은_동의_여부와_전체_가능_여부와_서류별_상태를_담는다() {
        Item item = new Item(55L, 101L, "INCIDENT_CONFIRMATION", PrecheckStatus.BLOCKED, false,
                List.of(new PrecheckMessage("MISSING_FIELDS", "사건번호를 읽지 못했습니다")),
                List.of(new PrecheckMessage("NAME_MISMATCH", "이름이 다릅니다")));
        when(service.read(7L, 10L)).thenReturn(new UploadPrecheckReport(true, false, List.of(item)));

        JsonNode json = JsonMapper.shared().valueToTree(controller.read(customer(7L), 10L).getBody());

        assertTrue(json.path("externalAiConsented").booleanValue());
        assertFalse(json.path("canProceed").booleanValue());
        JsonNode first = json.path("evidences").get(0);
        assertEquals(55L, first.path("evidenceFileId").longValue());
        assertEquals(101L, first.path("evidenceVersionId").longValue());
        assertEquals("INCIDENT_CONFIRMATION", first.path("documentType").stringValue());
        assertEquals("BLOCKED", first.path("status").stringValue());
        assertFalse(first.path("canProceed").booleanValue());
        assertEquals("MISSING_FIELDS", first.path("reasons").get(0).path("code").stringValue());
        assertEquals("사건번호를 읽지 못했습니다", first.path("reasons").get(0).path("message").stringValue());
        assertEquals("NAME_MISMATCH", first.path("notices").get(0).path("code").stringValue());
    }
}
