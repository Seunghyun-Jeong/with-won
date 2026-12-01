package com.withwon.customer.application.controller;

import com.withwon.customer.application.config.CustomerApplicationProperties;
import com.withwon.domain.checkitem.CheckItemConfigProjection;

import java.util.List;

public record CustomerApplicationConfigResponse(
        String schemaVersion,
        List<CheckItemResponse> checkItems) {

    public static CustomerApplicationConfigResponse from(CustomerApplicationProperties properties,
                                                         List<CheckItemConfigProjection> checkItems) {
        return new CustomerApplicationConfigResponse(
                properties.getSchemaVersion(),
                checkItems.stream()
                        .map(item -> new CheckItemResponse(
                                item.getItemCode(), item.getQuestion(), item.getAnswerType(),
                                item.getAnswerOptions(), Boolean.TRUE.equals(item.getRequired()), item.getScope()))
                        .toList());
    }

    public record CheckItemResponse(String itemCode, String question, String answerType,
                                    String answerOptions, boolean required, String scope) {
    }
}
