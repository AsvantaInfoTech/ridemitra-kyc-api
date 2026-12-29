package com.asvanta.ridemitra.kyc.service;

import com.asvanta.ridemitra.kyc.config.KycProperties;
import com.asvanta.ridemitra.kyc.provider.KycProvider;
import com.asvanta.ridemitra.kyc.store.KycRecord;
import com.asvanta.ridemitra.kyc.store.KycRecordRepository;
import com.asvanta.ridemitra.kyc.web.ApiException;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class VehicleRcService {

    private static final Pattern PLATE = Pattern.compile("^([A-Z]{2})(\\d{1,2})([A-Z]{0,3})(\\d{4})$");

    private static final Map<String, String> STATES = Map.ofEntries(
            Map.entry("AP", "Andhra Pradesh"), Map.entry("AR", "Arunachal Pradesh"), Map.entry("AS", "Assam"),
            Map.entry("BR", "Bihar"), Map.entry("CG", "Chhattisgarh"), Map.entry("CH", "Chandigarh"),
            Map.entry("DL", "Delhi"), Map.entry("GA", "Goa"), Map.entry("GJ", "Gujarat"),
            Map.entry("HP", "Himachal Pradesh"), Map.entry("HR", "Haryana"), Map.entry("JH", "Jharkhand"),
            Map.entry("JK", "Jammu and Kashmir"), Map.entry("KA", "Karnataka"), Map.entry("KL", "Kerala"),
            Map.entry("MH", "Maharashtra"), Map.entry("ML", "Meghalaya"), Map.entry("MN", "Manipur"),
            Map.entry("MP", "Madhya Pradesh"), Map.entry("MZ", "Mizoram"), Map.entry("NL", "Nagaland"),
            Map.entry("OD", "Odisha"), Map.entry("PB", "Punjab"), Map.entry("PY", "Puducherry"),
            Map.entry("RJ", "Rajasthan"), Map.entry("SK", "Sikkim"), Map.entry("TN", "Tamil Nadu"),
            Map.entry("TR", "Tripura"), Map.entry("TS", "Telangana"), Map.entry("TG", "Telangana"),
            Map.entry("UK", "Uttarakhand"), Map.entry("UP", "Uttar Pradesh"), Map.entry("WB", "West Bengal"));

    // Order matters: longer names before shorter ones
    private static final String[][] BRANDS = {
            {"MARUTI", "Maruti Suzuki"}, {"ROYAL", "Royal Enfield"}, {"HYUNDAI", "Hyundai"}, {"KIA", "Kia"},
            {"TATA", "Tata"}, {"TOYOTA", "Toyota"}, {"HONDA", "Honda"}, {"MAHINDRA", "Mahindra"}, {"TVS", "TVS"},
            {"BAJAJ", "Bajaj"}, {"YAMAHA", "Yamaha"}, {"SUZUKI", "Suzuki"}, {"HERO", "Hero"},
            {"PIAGGIO", "Piaggio"}, {"ATUL", "Atul"}};

    private final KycProvider provider;
    private final KycRecordRepository records;
    private final RateLimiter rateLimiter;
    private final String source;

    public VehicleRcService(KycProvider provider, KycRecordRepository records, RateLimiter rateLimiter,
            KycProperties properties) {
        this.provider = provider;
        this.records = records;
        this.rateLimiter = rateLimiter;
        this.source = properties.mode() == KycProperties.Mode.MOCK ? "MOCK" : "CASHFREE_" + properties.mode();
    }

    public Map<String, Object> verify(String userId, String registrationNumber, String categoryHint) {
        String plate = registrationNumber == null ? ""
                : registrationNumber.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        if (plate.length() < 5 || plate.length() > 12) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Enter a valid vehicle number.");
        }
        rateLimiter.check(userId);

        KycRecord record = new KycRecord();
        record.verificationId = "RC_" + UUID.randomUUID().toString().replace("-", "");
        record.userId = userId;
        record.type = KycRecord.Type.RC;
        record.vehicleNumber = plate;

        Map<String, Object> rc = provider.vehicleRc(record.verificationId, plate, categoryHint);
        String rcStatus = text(rc, "rc_status");
        boolean valid = "VALID".equalsIgnoreCase(text(rc, "status"))
                && (rcStatus.isEmpty() || "ACTIVE".equalsIgnoreCase(rcStatus));
        if (!valid) {
            record.status = KycRecord.Status.FAILED;
            record.failureReason = rcStatus.isEmpty() ? "INVALID" : rcStatus;
            records.save(record);
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "No active RC found for this vehicle number.");
        }

        record.status = KycRecord.Status.VERIFIED;
        record.verifiedAt = Instant.now();
        record.ownerNameMatch = ownerMatches(userId, text(rc, "owner"));
        records.save(record);

        String category = category(text(rc, "class"));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("verified", true);
        data.put("rc_status", rcStatus.isEmpty() ? "ACTIVE" : rcStatus);
        data.put("registration_number", format(plate));
        data.put("state", STATES.getOrDefault(plate.substring(0, 2), plate.substring(0, 2)));
        data.put("rto_code", plate.substring(0, 4));
        data.put("vehicle_category", category);
        data.put("vehicle_class", text(rc, "class"));
        putIfPresent(data, "brand", brand(text(rc, "vehicle_manufacturer_name")));
        putIfPresent(data, "model", text(rc, "model"));
        putIfPresent(data, "maker_model", text(rc, "model"));
        putIfPresent(data, "color", text(rc, "vehicle_colour"));
        data.put("fuel_type", fuel(text(rc, "type")));
        Integer passengers = passengers(text(rc, "vehicle_seat_capacity"));
        if (passengers != null) {
            data.put("passenger_capacity", passengers);
        }
        // The owner's name is deliberately not returned: anyone can type any plate
        data.put("owner_name_match", record.ownerNameMatch);
        data.put("source", source);
        return data;
    }

    private Boolean ownerMatches(String userId, String owner) {
        return records.findByUserIdAndStatusOrderByVerifiedAtDesc(userId, KycRecord.Status.VERIFIED).stream()
                .filter(r -> r.type == KycRecord.Type.DIGILOCKER && r.nameOnDocument != null)
                .findFirst()
                .map(r -> !owner.isBlank() && normalise(r.nameOnDocument).equals(normalise(owner)))
                .orElse(null);
    }

    /** Ignores case, punctuation and word order. */
    private static String normalise(String name) {
        String[] words = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z ]", " ").trim().split("\\s+");
        Arrays.sort(words);
        return String.join(" ", words);
    }

    static String category(String vehicleClass) {
        String value = vehicleClass.toUpperCase(Locale.ROOT);
        if (value.contains("CYCLE") || value.contains("SCOOTER") || value.contains("MOPED")
                || value.contains("2W")) {
            return "Bike";
        }
        if (value.contains("THREE") || value.contains("RICKSHAW") || value.contains("3W")) {
            return "Auto";
        }
        return "Car";
    }

    private static String brand(String maker) {
        String value = maker.toUpperCase(Locale.ROOT);
        for (String[] brand : BRANDS) {
            if (value.contains(brand[0])) {
                return brand[1];
            }
        }
        return maker;
    }

    private static String fuel(String type) {
        String value = type.toUpperCase(Locale.ROOT);
        if (value.contains("CNG")) {
            return "CNG";
        }
        if (value.contains("DIESEL")) {
            return "Diesel";
        }
        if (value.contains("ELECTRIC") || value.equals("EV")) {
            return "EV";
        }
        return "Petrol";
    }

    /** Seats on the RC include the driver. */
    private static Integer passengers(String seats) {
        try {
            int count = Integer.parseInt(seats.trim()) - 1;
            return count > 0 ? count : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String format(String plate) {
        Matcher m = PLATE.matcher(plate);
        return m.matches()
                ? String.join(" ", m.group(1), m.group(2), m.group(3), m.group(4)).replaceAll("\\s+", " ")
                : plate;
    }

    private static String text(Map<String, Object> map, String key) {
        Object value = map.get(key);
        return value == null ? "" : value.toString();
    }

    private static void putIfPresent(Map<String, Object> map, String key, String value) {
        if (!value.isBlank()) {
            map.put(key, value);
        }
    }
}
