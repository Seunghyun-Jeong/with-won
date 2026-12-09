package com.withwon.employee.incident.dto;

import com.withwon.domain.customer.Customer;
import java.util.List;

public record EmployeeCustomerProfileResponse(
        Long customerId,
        String name,
        String phone,
        List<String> maskedDebitAccounts
) {

    public static EmployeeCustomerProfileResponse from(Customer customer, List<String> maskedDebitAccounts) {
        return new EmployeeCustomerProfileResponse(customer.getId(), customer.getName(), customer.getPhone(),
                maskedDebitAccounts);
    }
}
