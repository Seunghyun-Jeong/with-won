package com.withwon.customer.evidence.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.withwon.auth.AuthSessionService;
import com.withwon.domain.ai.PrecheckStatus;
import com.withwon.integration.ai.dto.ConfirmationField;
import com.withwon.integration.ai.dto.ConfirmationRequest;
import com.withwon.integration.ai.dto.CustomerConfirmation;
import com.withwon.integration.ai.dto.PrecheckMessage;
import com.withwon.integration.ai.dto.UploadPrecheckReport;
import com.withwon.integration.ai.dto.UploadPrecheckReport.Item;
import com.withwon.integration.ai.service.UploadConfirmationService;
import com.withwon.integration.ai.service.UploadPrecheckQueryService;
import com.withwon.integration.ai.service.UploadPrecheckRetryService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CustomerEvidencePrecheckControllerTest {

    private final UploadPrecheckQueryService service = mock(UploadPrecheckQueryService.class);
    private final UploadConfirmationService confirmationService = mock(UploadConfirmationService.class);
    private final UploadPrecheckRetryService retryService = mock(UploadPrecheckRetryService.class);
    private final CustomerEvidencePrecheckController controller = new CustomerEvidencePrecheckController(service, confirmationService, retryService);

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
        CustomerConfirmation confirmation = new CustomerConfirmation(LocalDateTime.of(2026, 12, 7, 10, 0),
                List.of(new CustomerConfirmation.Field("caseNumber", "접수번호", "2026-005678", true)));
        Item item = new Item(55L, 101L, "INCIDENT_CONFIRMATION", PrecheckStatus.BLOCKED, false,
                List.of(new PrecheckMessage("WRONG_DOCUMENT", "다른 서류로 보입니다")),
                List.of(new PrecheckMessage("NAME_MISMATCH", "이름이 다릅니다")),
                List.of(new ConfirmationField("caseNumber", "접수번호", "2026-005679", true, 3)), confirmation);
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
        assertEquals("WRONG_DOCUMENT", first.path("reasons").get(0).path("code").stringValue());
        assertEquals("다른 서류로 보입니다", first.path("reasons").get(0).path("message").stringValue());
        assertEquals("NAME_MISMATCH", first.path("notices").get(0).path("code").stringValue());
        JsonNode field = first.path("fields").get(0);
        assertEquals("caseNumber", field.path("key").stringValue());
        assertEquals("접수번호", field.path("label").stringValue());
        assertEquals("2026-005679", field.path("value").stringValue());
        assertTrue(field.path("required").booleanValue());
        assertEquals(3, field.path("seq").intValue());
        assertEquals("2026-12-07T10:00:00", first.path("confirmation").path("confirmedAt").stringValue());
        JsonNode confirmed = first.path("confirmation").path("fields").get(0);
        assertEquals("2026-005678", confirmed.path("value").stringValue());
        assertTrue(confirmed.path("edited").booleanValue());
    }

    @Test
    void 확인하지_않은_서류의_confirmation과_못_읽은_칸의_값은_null로_내보낸다() {
        Item item = new Item(55L, 101L, "ID_CARD", PrecheckStatus.UNAVAILABLE, false, List.of(), List.of(),
                List.of(new ConfirmationField("name", "성명", null, true, null)), null);
        when(service.read(7L, 10L)).thenReturn(new UploadPrecheckReport(true, false, List.of(item)));

        JsonNode first = JsonMapper.shared().valueToTree(controller.read(customer(7L), 10L).getBody()).path("evidences").get(0);

        assertTrue(first.has("confirmation") && first.path("confirmation").isNull());
        assertTrue(first.path("fields").get(0).path("value").isNull());
        assertTrue(first.path("fields").get(0).path("seq").isNull());
    }

    @Test
    void 확인은_로그인한_고객의_id와_경로의_서류_파일로_저장하고_조회_결과를_돌려준다() {
        ConfirmationRequest request = new ConfirmationRequest(101L, Map.of("name", "김우리"));
        UploadPrecheckReport report = new UploadPrecheckReport(true, false, List.of());
        when(confirmationService.confirm(7L, 10L, 55L, request)).thenReturn(report);

        var result = controller.confirm(customer(7L), 10L, 55L, request);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(report, result.getBody());
        verify(confirmationService).confirm(7L, 10L, 55L, request);
    }

    @Test
    void 재시도는_로그인한_고객의_id와_경로의_서류_파일로_요청하고_조회_결과를_돌려준다() {
        UploadPrecheckReport report = new UploadPrecheckReport(true, false, List.of());
        when(retryService.retry(7L, 10L, 55L)).thenReturn(report);

        var result = controller.retry(customer(7L), 10L, 55L);

        assertEquals(HttpStatus.OK, result.getStatusCode());
        assertEquals(report, result.getBody());
        verify(retryService).retry(7L, 10L, 55L);
    }
}
