package com.exchange.user.dto;

import com.exchange.common.enums.KycLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserInfo {

    private Long id;
    private String uid;
    private String email;
    private String phone;
    private KycLevel kycLevel;
    private boolean googleAuthEnabled;
    private String refCode;
}
