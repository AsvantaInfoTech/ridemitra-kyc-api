package com.asvanta.ridemitra.kyc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "kyc.mode=mock",
        "kyc.mock-auto-approve=true",
        "kyc.jwt-secret=",
        "spring.datasource.url=jdbc:h2:mem:kyctest"
})
class KycApiTest {

    private static final ParameterizedTypeReference<Map<String, Object>> JSON = new ParameterizedTypeReference<>() {
    };

    @Value("${local.server.port}")
    int port;

    private RestClient client() {
        return RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultHeader("Authorization", "Bearer test-token")
                .build();
    }

    @Test
    void digiLockerFlowVerifiesAndMasksAadhaar() {
        Map<?, ?> started = data(post("/api/kyc/digilocker/start", Map.of("consent", true,
                "documents", List.of("AADHAAR"))));

        Map<?, ?> checked = data(client().get()
                .uri("/api/kyc/digilocker/{id}/status", started.get("verificationId"))
                .retrieve().body(JSON));

        assertThat(checked.get("status")).isEqualTo("VERIFIED");
        assertThat(((Map<?, ?>) checked.get("user")).get("id_masked_number")).isEqualTo("XXXX XXXX 1234");
    }

    @Test
    void vehicleRcReturnsDetailsWithoutOwnerName() {
        Map<?, ?> rc = data(post("/api/verify/vehicle-rc", Map.of("registration_number", "TN 68 AV 3112")));

        assertThat(rc.get("vehicle_category")).isEqualTo("Bike");
        assertThat(rc.get("brand")).isEqualTo("Royal Enfield");
        assertThat(rc.get("registration_number")).isEqualTo("TN 68 AV 3112");
        assertThat(rc.containsKey("owner")).isFalse();
    }

    @Test
    void inactiveVehicleIsRejected() {
        assertThatThrownBy(() -> post("/api/verify/vehicle-rc", Map.of("registration_number", "KA01AB1230")))
                .isInstanceOf(HttpClientErrorException.class);
    }

    @Test
    void requestWithoutTokenIsRejected() {
        assertThatThrownBy(() -> RestClient.create("http://localhost:" + port)
                .get().uri("/api/kyc/status").retrieve().body(JSON))
                .isInstanceOf(HttpClientErrorException.Unauthorized.class);
    }

    private Map<String, Object> post(String uri, Object body) {
        return client().post().uri(uri).contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JSON);
    }

    private static Map<?, ?> data(Map<String, Object> response) {
        return (Map<?, ?>) response.get("data");
    }
}
