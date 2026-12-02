package com.withwon.employee.compensation.controller;

import java.util.List;
import java.util.Map;

public record CompensationCheckItemsResponse(
        String schemaVersion,
        List<CheckItemLineResponse> checkItems,
        Map<String, String> customerAnswers
) {
}
