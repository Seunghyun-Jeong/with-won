package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CompensationQuestionnaireTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void acceptsUpdatedAnswersWithOnlyTheRequiredSelections() throws Exception {
        assertThatCode(() -> CompensationQuestionnaire.validate(updatedForm())).doesNotThrowAnyException();
    }

    @Test
    void acceptsOtherDetailsAndOptionalNotes() throws Exception {
        ObjectNode form = updatedForm();
        form.withObject("/questionnaire")
                .put("smishingLinkOther", "문자로 받은 내역을 확인 중입니다.")
                .put("incidentNotes", "확인할 참고사항이 있습니다.");
        assertThatCode(() -> CompensationQuestionnaire.validate(form)).doesNotThrowAnyException();
    }

    @Test
    void requiresTheSeparateConfirmationAndQuestionSpecificOptions() throws Exception {
        ObjectNode form = updatedForm();
        form.remove("unauthorizedTransferConfirmed");
        assertThatThrownBy(() -> CompensationQuestionnaire.validate(form)).isInstanceOf(IllegalArgumentException.class);
        form.put("unauthorizedTransferConfirmed", true);
        form.withObject("/questionnaire").put("idLossReport", "OTHER");
        assertThatThrownBy(() -> CompensationQuestionnaire.validate(form)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptsOlderClientsThatSentBothUnauthorizedTransferAnswers() throws Exception {
        var form = mapper.readTree("""
                {"questionnaire":{"executed":"NO","approved":"NO","openedLink":"UNKNOWN","remoteApp":"NO",
                 "sharedAccess":"NO","savedCredentials":"NO","screenLock":"YES","bankWarning":"NO",
                 "priorApplication":"NA","dispute":"NO"}}
                """);
        assertThatCode(() -> CompensationQuestionnaire.validate(form)).doesNotThrowAnyException();
    }

    private ObjectNode updatedForm() throws Exception {
        return (ObjectNode) mapper.readTree("""
                {"unauthorizedTransferConfirmed":true,
                 "questionnaire":{"smishingLink":"OTHER","untrustedApp":"YES","idLossReport":"NA",
                 "storedIdCopy":"NO","storedAccountCredentials":"YES","screenLock":"NO"}}
                """);
    }
}
