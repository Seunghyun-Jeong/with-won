package com.withwon.customer.consent.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record CreateConsentsRequest(@NotEmpty List<@Valid @NotNull ConsentItem> consents) {

    public record ConsentItem(
            @NotNull String consentType,
            @NotNull String consentVersion,
            @NotNull Boolean agreed
    ) {
    }
}
