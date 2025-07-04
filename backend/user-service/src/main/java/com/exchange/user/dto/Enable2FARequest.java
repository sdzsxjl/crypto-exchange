package com.exchange.user.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class Enable2FARequest {

    @NotBlank(message = "2FA code is required")
    private String code;
}
