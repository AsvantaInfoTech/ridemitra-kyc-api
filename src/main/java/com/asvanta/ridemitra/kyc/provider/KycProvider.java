package com.asvanta.ridemitra.kyc.provider;

import java.util.List;
import java.util.Map;

/** Responses use Cashfree's field names, so the mock and the real client are interchangeable. */
public interface KycProvider {

    /** @return the URL where the user signs in to DigiLocker and gives consent */
    String createDigiLockerUrl(String verificationId, List<String> documents, String serviceBaseUrl);

    /** @return PENDING, AUTHENTICATED, EXPIRED or CONSENT_DENIED */
    String digiLockerStatus(String verificationId);

    Map<String, Object> digiLockerDocument(String verificationId, String documentType);

    Map<String, Object> vehicleRc(String verificationId, String vehicleNumber, String categoryHint);
}
