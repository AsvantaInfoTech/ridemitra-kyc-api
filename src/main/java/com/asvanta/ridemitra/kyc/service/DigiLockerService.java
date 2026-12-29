package com.asvanta.ridemitra.kyc.service;

import com.asvanta.ridemitra.kyc.provider.KycProvider;
import com.asvanta.ridemitra.kyc.store.KycRecord;
import com.asvanta.ridemitra.kyc.store.KycRecordRepository;
import com.asvanta.ridemitra.kyc.web.ApiException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class DigiLockerService {

    private static final List<String> SUPPORTED = List.of("AADHAAR", "DRIVING_LICENSE");

    public record Started(String verificationId, String url) {
    }

    /** status: PENDING, VERIFIED, EXPIRED, CONSENT_DENIED or FAILED */
    public record Checked(String status, Map<String, Object> user) {
    }

    private final KycProvider provider;
    private final KycRecordRepository records;
    private final RateLimiter rateLimiter;

    public DigiLockerService(KycProvider provider, KycRecordRepository records, RateLimiter rateLimiter) {
        this.provider = provider;
        this.records = records;
        this.rateLimiter = rateLimiter;
    }

    public Started start(String userId, List<String> requested, String serviceBaseUrl) {
        List<String> documents = requested == null || requested.isEmpty() ? List.of("AADHAAR") : requested;
        if (!SUPPORTED.containsAll(documents)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Supported documents: AADHAAR, DRIVING_LICENSE.");
        }
        rateLimiter.check(userId);

        KycRecord record = new KycRecord();
        record.verificationId = "RM_" + UUID.randomUUID().toString().replace("-", "");
        record.userId = userId;
        record.type = KycRecord.Type.DIGILOCKER;
        record.documents = String.join(",", documents);

        String url = provider.createDigiLockerUrl(record.verificationId, documents, serviceBaseUrl);
        records.save(record);
        return new Started(record.verificationId, url);
    }

    public Checked check(String userId, String verificationId) {
        KycRecord record = records.findById(verificationId)
                .filter(r -> r.userId.equals(userId) && r.type == KycRecord.Type.DIGILOCKER)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Verification request not found."));

        if (record.status == KycRecord.Status.VERIFIED) {
            return new Checked("VERIFIED", verifiedUser(userId));
        }
        if (record.status == KycRecord.Status.FAILED) {
            return new Checked("FAILED", Map.of());
        }

        String status = provider.digiLockerStatus(verificationId);
        if ("EXPIRED".equals(status) || "CONSENT_DENIED".equals(status)) {
            fail(record, status);
            return new Checked(status, Map.of());
        }
        if (!"AUTHENTICATED".equals(status)) {
            return new Checked("PENDING", Map.of());
        }

        for (String type : record.documents.split(",")) {
            Map<String, Object> document = provider.digiLockerDocument(verificationId, type);
            String documentStatus = String.valueOf(document.get("status"));
            if ("AADHAAR_NOT_LINKED".equals(documentStatus)) {
                fail(record, documentStatus);
                return new Checked("FAILED", Map.of());
            }
            if (!"SUCCESS".equals(documentStatus)) {
                return new Checked("PENDING", Map.of());
            }
            record.nameOnDocument = text(document.get("name"));
            if ("AADHAAR".equals(type)) {
                record.aadhaarLast4 = last4(document.get("uid"));
                record.birthYear = document.get("year_of_birth") instanceof Number year ? year.intValue() : null;
            } else {
                record.dlLast4 = last4(document.get("dl_number"));
            }
        }
        record.status = KycRecord.Status.VERIFIED;
        record.verifiedAt = Instant.now();
        records.save(record);
        return new Checked("VERIFIED", verifiedUser(userId));
    }

    /** The verified flags, using the field names of the app's User type. */
    public Map<String, Object> verifiedUser(String userId) {
        Map<String, Object> user = new LinkedHashMap<>();
        for (KycRecord r : records.findByUserIdAndStatusOrderByVerifiedAtDesc(userId, KycRecord.Status.VERIFIED)) {
            if (r.aadhaarLast4 != null && !user.containsKey("id_verified")) {
                user.put("id_verified", true);
                user.put("id_type", "AADHAAR");
                user.put("id_masked_number", "XXXX XXXX " + r.aadhaarLast4);
                user.put("id_verified_at", r.verifiedAt.toString());
            }
            if (r.dlLast4 != null && !user.containsKey("dl_verified")) {
                user.put("dl_verified", true);
                user.put("dl_number", "XXXXXXXX" + r.dlLast4);
                user.put("dl_verified_at", r.verifiedAt.toString());
            }
        }
        return user;
    }

    private void fail(KycRecord record, String reason) {
        record.status = KycRecord.Status.FAILED;
        record.failureReason = reason;
        records.save(record);
    }

    private static String text(Object value) {
        return value == null ? null : value.toString();
    }

    private static String last4(Object value) {
        String text = value == null ? "" : value.toString();
        return text.length() < 4 ? null : text.substring(text.length() - 4);
    }
}
