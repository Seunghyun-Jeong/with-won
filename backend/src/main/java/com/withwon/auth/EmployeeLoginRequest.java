package com.withwon.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmployeeLoginRequest(
        @NotBlank @Size(max = 80) String loginId,
        @NotBlank String password
) {
}
