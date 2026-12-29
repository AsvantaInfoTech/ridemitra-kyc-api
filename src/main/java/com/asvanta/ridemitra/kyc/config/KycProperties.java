package com.asvanta.ridemitra.kyc.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "kyc")
public record KycProperties(
        Mode mode,
        String jwtSecret,
        String redirectUrl,
        boolean mockAutoApprove,
        int hourlyLimit,
        Cashfree cashfree) {

    public enum Mode { MOCK, SANDBOX, PRODUCTION }

    public record Cashfree(String clientId, String clientSecret) {
    }

    public KycProperties {
        if (mode == null) {
            mode = Mode.MOCK;
        }
        if (mode != Mode.MOCK && (cashfree == null || blank(cashfree.clientId()) || blank(cashfree.clientSecret()))) {
            throw new IllegalStateException("kyc.cashfree.client-id and client-secret are required in " + mode + " mode");
        }
        if (mode == Mode.PRODUCTION && blank(jwtSecret)) {
            throw new IllegalStateException("JWT_SECRET is required in PRODUCTION mode");
        }
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
