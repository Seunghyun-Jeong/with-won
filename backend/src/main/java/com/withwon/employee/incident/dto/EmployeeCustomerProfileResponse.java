package com.withwon.employee.incident.dto;

import com.withwon.domain.customer.Customer;

public record EmployeeCustomerProfileResponse(
        Long customerId,
        String name,
        String phone
) {

    public static EmployeeCustomerProfileResponse from(Customer customer) {
        return new EmployeeCustomerProfileResponse(customer.getId(), customer.getName(), customer.getPhone());
    }
}
