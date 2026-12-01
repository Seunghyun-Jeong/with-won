package com.withwon.employee.incident.dto;

import com.withwon.domain.employee.Employee;

public record EmployeeProfileResponse(
        Long employeeId,
        String name
) {

    public static EmployeeProfileResponse from(Employee employee) {
        return new EmployeeProfileResponse(employee.getId(), employee.getName());
    }
}
