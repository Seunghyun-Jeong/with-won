package com.withwon.customer.incident.service;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;
import java.util.Set;

final class CompensationQuestionnaire {
    private static final Set<String> OTHER_OPTIONS = Set.of("YES", "NO", "OTHER");
    private static final Map<String, Set<String>> OPTIONS = Map.of(
            "smishingLink", OTHER_OPTIONS,
            "untrustedApp", OTHER_OPTIONS,
            "idLossReport", Set.of("YES", "NO", "NA"),
            "storedIdCopy", OTHER_OPTIONS,
            "storedAccountCredentials", OTHER_OPTIONS,
            "screenLock", OTHER_OPTIONS);
    private static final Set<String> LEGACY_FIELDS = Set.of("executed", "approved", "openedLink", "remoteApp", "sharedAccess",
            "savedCredentials", "screenLock", "bankWarning", "priorApplication", "dispute");
    private static final Set<String> LEGACY_OPTIONS = Set.of("YES", "NO", "UNKNOWN", "NA");

    private CompensationQuestionnaire() {}

    static boolean usesUpdatedForm(JsonNode compensation) {
        return compensation.hasNonNull("unauthorizedTransferConfirmed") || compensation.path("questionnaire").has("smishingLink");
    }

    static void validate(JsonNode compensation) {
        JsonNode answers = compensation.path("questionnaire");
        if (!answers.isObject()) throw invalidAnswers();
        if (!usesUpdatedForm(compensation)) {
            if (answers.size() != LEGACY_FIELDS.size()
                    || LEGACY_FIELDS.stream().anyMatch(key -> !LEGACY_OPTIONS.contains(answers.path(key).asText()))) {
                throw invalidAnswers();
            }
            if (!"NO".equals(answers.path("executed").asText()) || !"NO".equals(answers.path("approved").asText())) {
                throw missingConfirmation();
            }
            return;
        }

        JsonNode confirmation = compensation.path("unauthorizedTransferConfirmed");
        if (!confirmation.isBoolean() || !confirmation.asBoolean()) throw missingConfirmation();
        int expectedFields = OPTIONS.size();
        for (var question : OPTIONS.entrySet()) {
            String answer = answers.path(question.getKey()).asText();
            if (!question.getValue().contains(answer)) throw invalidAnswers();
            JsonNode detail = answers.get(question.getKey() + "Other");
            if (detail != null && (!"OTHER".equals(answer) || !optionalText(detail, 200))) throw invalidAnswers();
            if (detail != null) expectedFields++;
        }
        if (answers.has("incidentNotes")) {
            if (!optionalText(answers.get("incidentNotes"), 2000)) throw invalidAnswers();
            expectedFields++;
        }
        if (answers.size() != expectedFields) throw invalidAnswers();
    }

    private static boolean optionalText(JsonNode value, int limit) {
        return value.isTextual() && value.asText().length() <= limit;
    }

    private static IllegalArgumentException invalidAnswers() {
        return new IllegalArgumentException("문진표 문항과 답변을 확인해 주세요.");
    }

    private static IllegalArgumentException missingConfirmation() {
        return new IllegalArgumentException("책임분담 대상 거래를 직접 실행하거나 승인한 사실이 없는지 확인해 주세요.");
    }
}
