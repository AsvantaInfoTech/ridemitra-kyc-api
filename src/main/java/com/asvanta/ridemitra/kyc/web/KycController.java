package com.asvanta.ridemitra.kyc.web;

import com.asvanta.ridemitra.kyc.config.KycProperties;
import com.asvanta.ridemitra.kyc.security.AuthFilter;
import com.asvanta.ridemitra.kyc.service.DigiLockerService;
import com.asvanta.ridemitra.kyc.service.VehicleRcService;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api")
public class KycController {

    public record StartRequest(boolean consent, List<String> documents) {
    }

    public record RcRequest(
            @JsonProperty("registration_number") String registrationNumber,
            @JsonProperty("category_hint") String categoryHint) {
    }

    private final DigiLockerService digiLocker;
    private final VehicleRcService vehicleRc;
    private final KycProperties properties;

    public KycController(DigiLockerService digiLocker, VehicleRcService vehicleRc, KycProperties properties) {
        this.digiLocker = digiLocker;
        this.vehicleRc = vehicleRc;
        this.properties = properties;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "mode", properties.mode().name());
    }

    @PostMapping("/kyc/digilocker/start")
    public ApiResponse<DigiLockerService.Started> start(
            @RequestAttribute(AuthFilter.USER_ID) String userId, @RequestBody StartRequest request) {
        if (!request.consent()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Your consent is needed to verify documents.");
        }
        String baseUrl = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString();
        return ApiResponse.ok(digiLocker.start(userId, request.documents(), baseUrl));
    }

    @GetMapping("/kyc/digilocker/{verificationId}/status")
    public ApiResponse<DigiLockerService.Checked> status(
            @RequestAttribute(AuthFilter.USER_ID) String userId, @PathVariable String verificationId) {
        return ApiResponse.ok(digiLocker.check(userId, verificationId));
    }

    @GetMapping("/kyc/status")
    public ApiResponse<Map<String, Object>> current(@RequestAttribute(AuthFilter.USER_ID) String userId) {
        return ApiResponse.ok(Map.of("user", digiLocker.verifiedUser(userId)));
    }

    @PostMapping("/verify/vehicle-rc")
    public ApiResponse<Map<String, Object>> vehicleRc(
            @RequestAttribute(AuthFilter.USER_ID) String userId, @RequestBody RcRequest request) {
        return ApiResponse.ok(vehicleRc.verify(userId, request.registrationNumber(), request.categoryHint()));
    }

    /** Optional DigiLocker redirect target: set KYC_REDIRECT_URL to this path on a public HTTPS host. */
    @GetMapping(value = "/kyc/digilocker/return", produces = MediaType.TEXT_HTML_VALUE)
    public String returned() {
        return Pages.page("Done", "<p>Go back to the RideMitra app to finish.</p>"
                + "<p><a href=\"ridemitra://profile/verify-license\">Open RideMitra</a></p>");
    }
}
