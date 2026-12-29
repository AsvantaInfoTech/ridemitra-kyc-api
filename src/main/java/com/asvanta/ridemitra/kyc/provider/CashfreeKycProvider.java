package com.asvanta.ridemitra.kyc.provider;

import com.asvanta.ridemitra.kyc.config.KycProperties;
import com.asvanta.ridemitra.kyc.web.ApiException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Cashfree Secure ID. Sandbox and production differ only in base URL and keys. */
@Component
@ConditionalOnExpression("!'${kyc.mode:mock}'.equalsIgnoreCase('mock')")
public class CashfreeKycProvider implements KycProvider {

    private static final Logger log = LoggerFactory.getLogger(CashfreeKycProvider.class);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    private final RestClient client;
    private final String redirectUrl;

    public CashfreeKycProvider(KycProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        this.client = RestClient.builder()
                .baseUrl(properties.mode() == KycProperties.Mode.PRODUCTION
                        ? "https://api.cashfree.com/verification"
                        : "https://sandbox.cashfree.com/verification")
                .requestFactory(factory)
                .defaultHeader("x-client-id", properties.cashfree().clientId())
                .defaultHeader("x-client-secret", properties.cashfree().clientSecret())
                .build();
        this.redirectUrl = properties.redirectUrl();
    }

    @Override
    public String createDigiLockerUrl(String verificationId, List<String> documents, String serviceBaseUrl) {
        Map<String, Object> body = Map.of(
                "verification_id", verificationId,
                "document_requested", documents,
                "redirect_url", redirectUrl,
                "user_flow", "signup",
                "purpose", "Driver KYC",
                "company_name", "RideMitra");
        Map<String, Object> response = post("/digilocker", body);
        Object url = response.get("url");
        if (url == null) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "DigiLocker did not return a link. Please try again.");
        }
        return url.toString();
    }

    @Override
    public String digiLockerStatus(String verificationId) {
        Map<String, Object> response = call(() -> client.get()
                .uri(uri -> uri.path("/digilocker").queryParam("verification_id", verificationId).build())
                .retrieve()
                .body(JSON));
        return String.valueOf(response.getOrDefault("status", "PENDING"));
    }

    @Override
    public Map<String, Object> digiLockerDocument(String verificationId, String documentType) {
        return call(() -> client.get()
                .uri(uri -> uri.path("/digilocker/document/{type}")
                        .queryParam("verification_id", verificationId)
                        .build(documentType))
                .retrieve()
                .body(JSON));
    }

    @Override
    public Map<String, Object> vehicleRc(String verificationId, String vehicleNumber, String categoryHint) {
        return post("/vehicle-rc", Map.of("verification_id", verificationId, "vehicle_number", vehicleNumber));
    }

    private Map<String, Object> post(String path, Map<String, Object> body) {
        return call(() -> client.post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JSON));
    }

    private Map<String, Object> call(Supplier<Map<String, Object>> request) {
        try {
            Map<String, Object> response = request.get();
            return response == null ? Map.of() : response;
        } catch (RestClientResponseException e) {
            String message = message(e.getResponseBodyAsString());
            // Log the status and provider message only, never document contents
            log.warn("Cashfree returned {}: {}", e.getStatusCode().value(), message);
            HttpStatus status = e.getStatusCode().value() == 429 ? HttpStatus.TOO_MANY_REQUESTS : HttpStatus.BAD_GATEWAY;
            throw new ApiException(status, "Verification provider: " + message);
        } catch (ResourceAccessException e) {
            throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "Verification provider is not reachable. Try again.");
        }
    }

    private static String message(String body) {
        try {
            Object message = JsonParserFactory.getJsonParser().parseMap(body).get("message");
            return message == null ? "request failed" : message.toString();
        } catch (RuntimeException e) {
            return "request failed";
        }
    }
}
