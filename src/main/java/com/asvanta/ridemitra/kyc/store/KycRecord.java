package com.asvanta.ridemitra.kyc.store;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Only what is needed to show a verified badge. No Aadhaar number, address, photo or XML is stored.
 */
@Entity
@Table(name = "kyc_verifications")
public class KycRecord {

    public enum Type { DIGILOCKER, RC }

    public enum Status { PENDING, VERIFIED, FAILED }

    @Id
    @Column(length = 50)
    public String verificationId;

    @Column(nullable = false)
    public String userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Type type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    public Status status = Status.PENDING;

    public String documents;
    public String nameOnDocument;
    public Integer birthYear;
    public String aadhaarLast4;
    public String dlLast4;
    public String vehicleNumber;
    public Boolean ownerNameMatch;
    public String failureReason;

    @Column(nullable = false)
    public Instant consentAt = Instant.now();

    public Instant verifiedAt;
}
