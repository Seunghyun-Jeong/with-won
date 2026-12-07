package com.withwon.customer.incident.controller;

import org.springframework.data.domain.Page;

import java.util.List;

public record CustomerIncidentListResponse(
        List<CustomerIncidentListItemResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {

    public static CustomerIncidentListResponse from(Page<CustomerIncidentListItemResponse> incidents) {
        return new CustomerIncidentListResponse(
                incidents.getContent(),
                incidents.getNumber(),
                incidents.getSize(),
                incidents.getTotalElements(),
                incidents.getTotalPages());
    }
}
