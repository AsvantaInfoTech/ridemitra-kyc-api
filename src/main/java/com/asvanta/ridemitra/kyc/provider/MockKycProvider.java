package com.asvanta.ridemitra.kyc.provider;

import com.asvanta.ridemitra.kyc.config.KycProperties;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Component;

/**
 * No external calls and no cost. DigiLocker consent is a local page with Approve / Deny buttons.
 * Vehicle numbers ending in 0 are reported as invalid so the failure path can be tested.
 */
@Component
@ConditionalOnExpression("'${kyc.mode:mock}'.equalsIgnoreCase('mock')")
public class MockKycProvider implements KycProvider {

    private record Sample(String maker, String model, String colour, String fuel, String vehicleClass, String seats) {
    }

    private static final Map<String, Sample> SAMPLES = Map.of(
            "KA41MG0551", new Sample("MARUTI SUZUKI INDIA LTD", "Wagon R", "Silky Silver", "PETROL", "Motor Car", "5"),
            "TN68AV3112", new Sample("ROYAL ENFIELD", "Hunter 350", "Rebel Blue", "PETROL", "M-Cycle/Scooter", "2"),
            "KA01AA1234", new Sample("BAJAJ AUTO LTD", "RE Compact", "Yellow & Black", "CNG", "Three Wheeler", "4"),
            "AP02CM5892", new Sample("HYUNDAI MOTOR INDIA LTD", "Creta", "Polar White", "DIESEL", "Motor Car", "5"));

    private final Map<String, String> decisions = new ConcurrentHashMap<>();
    private final boolean autoApprove;

    public MockKycProvider(KycProperties properties) {
        this.autoApprove = properties.mockAutoApprove();
    }

    public void decide(String verificationId, boolean approve) {
        decisions.put(verificationId, approve ? "AUTHENTICATED" : "CONSENT_DENIED");
    }

    @Override
    public String createDigiLockerUrl(String verificationId, List<String> documents, String serviceBaseUrl) {
        return serviceBaseUrl + "/mock/digilocker/" + verificationId;
    }

    @Override
    public String digiLockerStatus(String verificationId) {
        return decisions.getOrDefault(verificationId, autoApprove ? "AUTHENTICATED" : "PENDING");
    }

    @Override
    public Map<String, Object> digiLockerDocument(String verificationId, String documentType) {
        if ("DRIVING_LICENSE".equals(documentType)) {
            return Map.of("status", "SUCCESS", "name", "Test Driver", "dl_number", "KA51201900001234",
                    "dob", "01-01-1995");
        }
        return Map.of("status", "SUCCESS", "name", "Test Driver", "uid", "xxxxxxxx1234", "year_of_birth", 1995);
    }

    @Override
    public Map<String, Object> vehicleRc(String verificationId, String vehicleNumber, String categoryHint) {
        if (vehicleNumber.endsWith("0")) {
            return Map.of("status", "INVALID", "reg_no", vehicleNumber);
        }
        Sample sample = SAMPLES.get(vehicleNumber);
        if (sample == null) {
            sample = switch (categoryHint == null ? "" : categoryHint) {
                case "Bike" -> SAMPLES.get("TN68AV3112");
                case "Auto" -> SAMPLES.get("KA01AA1234");
                default -> SAMPLES.get("KA41MG0551");
            };
        }
        return Map.of("status", "VALID", "rc_status", "ACTIVE", "reg_no", vehicleNumber, "owner", "Test Driver",
                "vehicle_manufacturer_name", sample.maker(), "model", sample.model(),
                "vehicle_colour", sample.colour(), "type", sample.fuel(), "class", sample.vehicleClass(),
                "vehicle_seat_capacity", sample.seats());
    }
}
