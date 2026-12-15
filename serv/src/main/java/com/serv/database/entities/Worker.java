package com.serv.database.entities;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.serv.common.*;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.SQLRestriction;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;

/**
 * An advertiser's account: public profile, media, services, languages, availability, certification and age
 * verification state, terms acceptance and gallery position.
 */
@Data
@NoArgsConstructor
@Entity
@EqualsAndHashCode(callSuper = true)
@DiscriminatorValue("WORKER")
@Table(name = TableNames.WORKERS, indexes = {
        @Index(name = "idx_worker_available_position", columnList = "isAvailable, galleryPositionPriority")
})
public class Worker extends VenusUser {

    @ToString.Exclude
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "main_photo_id")
    private Photo mainPhoto;

    @ToString.Exclude
    @BatchSize(size = 20)
    @OneToMany(mappedBy = "worker", cascade = CascadeType.ALL, orphanRemoval = true)
    @SQLRestriction("photo_type = 'GALLERY'")
    @OrderBy("sortOrder ASC") // the order chosen by the advertiser, everywhere (public profile included)
    private Collection<Photo> photos = new ArrayList<>();

    @ToString.Exclude
    @OneToMany(mappedBy = "worker", cascade = CascadeType.ALL, orphanRemoval = true)
    private Collection<Comment> comments = new ArrayList<>();

    @ToString.Exclude
    @BatchSize(size = 20)
    @OneToMany(mappedBy = "worker", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private Collection<Video> videos = new ArrayList<>();

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = TableNames.WORKER_SERVICES,
            joinColumns = @JoinColumn(name = "worker_id"),
            inverseJoinColumns = @JoinColumn(name = "service_id")
    )
    private List<Service> services = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "body_type", length = 16)
    private BodyType bodyType;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "eye_color")
    private EyeColor eyeColor;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "hair_color")
    private HairColor hairColor;
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "gender")
    private Gender gender;

    private String phone;

    // Use to sort the photos in the gallery. Higher comes first.
    private int galleryPositionPriority;

    /** Times of the advertiser's refreshes (back to the top of the gallery), only the last 24 hours are kept. */
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = TableNames.WORKER_GALLERY_REFRESHES, joinColumns = @JoinColumn(name = "worker_id"))
    @Column(name = "refreshed_at", nullable = false)
    @ToString.Exclude
    private List<Instant> galleryRefreshes = new ArrayList<>();

    // by SYSTEM
    // Has the worker been active today?
    private boolean hasBeenActiveToday;
    // No more days available for the worker
    private boolean isExpired = false;
    // invalid status
    private boolean isInvalid;

    /**
     * The advertiser accepted the current version of the worker terms ({@code WORKER_TERMS}) in
     * {@link #termsLanguage}. Cleared when the admins publish a new version in that language: the
     * profile stays visible until {@link #termsGraceUntil}, then is hidden until the new version is accepted.
     */
    @Column(name = "terms_accepted", columnDefinition = "BOOLEAN NOT NULL DEFAULT FALSE")
    private boolean termsAccepted = false;
    /** Language and version of the last accepted terms, and when (legal proof: the text is never overwritten). */
    @Column(name = "terms_language", length = 5)
    private String termsLanguage;
    @Column(name = "terms_version")
    private Integer termsVersion;
    @Column(name = "terms_accepted_at")
    private Instant termsAcceptedAt;
    /**
     * A new version was published while the advertiser had accepted the previous one: the profile stays public
     * until then (setting TERMS_ACCEPTANCE_DAYS). Computed on each read, no scheduled job. Null otherwise.
     */
    @Column(name = "terms_grace_until")
    private Instant termsGraceUntil;

    // by WORKERS
    // hidden by the worker himself. The profile won't appear in the gallery
    private boolean isHidden = false;
    // Available for work by the worker himself. If not available, the profile will still appear, but as unavailable
    private boolean isAvailable = true;

    /**
     * Zone whose visitors were last told of this profile's arrival (city alerts): a new email only when the public
     * profile shows up in another zone, never twice for the same one in a row.
     */
    @Column(name = "announced_zone_id")
    private Integer announcedZoneId;

    /** Comments of their profile this advertiser flagged, and how many an admin restored (hint of abuse). */
    @Column(name = "comments_flagged", nullable = false)
    private int commentsFlagged = 0;

    @Column(name = "comment_flags_rejected", nullable = false)
    private int commentFlagsRejected = 0;

    // Instant stored as UTC timestamp
    @Column(name = "last_refreshed")
    private Instant lastRefreshed;

    // SQL DATE (no time component, no time zone)
    @Column(name = "birthdate")
    private java.time.LocalDate birthdate;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "short_description", length = 50)
    private String shortDescription;

    @Column(name = "remaining_days_credit")
    private Integer remainingDaysCredit;

    @Column(name = "verification_code")
    private String verificationCode;

    @Column(name = "certified_at")
    private LocalDateTime certifiedAt;

    /** End of the current certification, fixed when it is approved (a later change of the setting does not move it). */
    @Column(name = "certification_expires_at")
    private LocalDateTime certificationExpiresAt;

    /** From this date the advertiser may send a new certification photo, while still certified. */
    @Column(name = "certification_renewable_from")
    private LocalDateTime certificationRenewableFrom;

    @OneToOne(fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    @JoinColumn(name = "last_certification_request_id")
    private CertificationRequest lastCertificationRequest;

    /**
     * Age certified by an admin from identity documents (does not expire), with the birthdate read on them. Required
     * to publish the profile; the birthdate cannot be changed afterwards (the advertiser may show a chosen age).
     */
    @Column(name = "age_certified_at")
    private LocalDateTime ageCertifiedAt;

    @Column(name = "age_certified_birthdate")
    private java.time.LocalDate ageCertifiedBirthdate;

    /** What the profile says about the age: the certified one (badge), a chosen one, or nothing. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    @Column(name = "age_display", length = 16, nullable = false, columnDefinition = "varchar(16) default 'REAL'")
    private com.serv.common.AgeDisplay ageDisplay = com.serv.common.AgeDisplay.REAL;

    /** The age shown with {@link com.serv.common.AgeDisplay#CHOSEN} (18 to 99). */
    @Column(name = "chosen_age")
    private Integer chosenAge;

    /**
     * When an admin closed the account. A closed account is never deleted at once: its identity documents are kept
     * for {@link #IDENTITY_RETENTION} after the closure (legal obligation); everything else is erased at closure.
     */
    @Column(name = "closed_at")
    private Instant closedAt;

    /**
     * Address shown on the profile with a link to open it in a map site; optional, and as precise as the advertiser
     * chooses (a street, a district, or the full address of a salon).
     */
    @Column(name = "address", length = com.serv.common.InputLimits.ADDRESS_MAX)
    private String address;

    /**
     * When the advertiser confirmed {@link #phone} with a code received by SMS (required to publish). The number is
     * changed only through that confirmation: a new number waits in {@link #pendingPhone} until its code is typed.
     */
    @Column(name = "phone_verified_at")
    private Instant phoneVerifiedAt;

    /** Number waiting for its code (E.164); the current {@link #phone} stays until then. */
    @Column(name = "pending_phone", length = 16)
    private String pendingPhone;

    /** Hash of the code sent to {@link #pendingPhone} (never the code itself). */
    @Column(name = "phone_code_hash", length = 100)
    private String phoneCodeHash;

    @Column(name = "phone_code_sent_at")
    private Instant phoneCodeSentAt;

    @Column(name = "phone_code_expires_at")
    private Instant phoneCodeExpiresAt;

    /** Wrong codes typed for the current code. */
    @Column(name = "phone_code_attempts", nullable = false, columnDefinition = "int default 0")
    private int phoneCodeAttempts;

    public static final java.time.Period IDENTITY_RETENTION = java.time.Period.ofYears(10);
    public static final int CHOSEN_AGE_MIN = 18;
    public static final int CHOSEN_AGE_MAX = 99;

    /** The advertiser's age verification request, if any (one per advertiser, reused). */
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @OneToOne(mappedBy = "worker", fetch = FetchType.LAZY)
    private AgeVerification ageVerification;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(
            name = TableNames.WORKER_LANGUAGES,
            joinColumns = @JoinColumn(name = "worker_id")
    )
    private Set<WorkerLanguage> spokenLanguages = new HashSet<>();

    @OneToMany(mappedBy = "worker", cascade = CascadeType.ALL, orphanRemoval = true)
    @ToString.Exclude
    private List<Report> reports = new ArrayList<>();

    /** Presence calendar: the stays the advertiser forecasts, by date (past ones are ignored, removed at the next save). */
    // Loaded with the account (DTOs are built outside transactions), by a separate query batched over the gallery
    @OneToMany(mappedBy = "worker", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @org.hibernate.annotations.Fetch(org.hibernate.annotations.FetchMode.SELECT)
    @OrderBy("startDate ASC")
    @org.hibernate.annotations.BatchSize(size = 50)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<PresencePeriod> presencePeriods = new ArrayList<>();

    /** The stays not over yet (the current one first), from the presence calendar. */
    public List<PresencePeriod> upcomingPresence() {
        java.time.LocalDate today = com.serv.common.PresenceCalendar.today();
        return presencePeriods.stream().filter(p -> !p.getEndDate().isBefore(today)).toList();
    }

    /** The stay under way, if any (presence calendar). */
    public java.util.Optional<PresencePeriod> currentStay() {
        java.time.LocalDate today = com.serv.common.PresenceCalendar.today();
        return presencePeriods.stream().filter(p -> p.includes(today)).findFirst();
    }

    /**
     * The zone the profile shows: the city of the stay under way, otherwise the profile's own zone. The gallery's
     * zone filter follows the same rule (WorkerService).
     */
    public GeographicZone getShownZone() {
        return currentStay().map(PresencePeriod::getZone).orElse(getGeographicZone());
    }

    public Worker(Email email, String password) {
        super(email, password, null);
        // The inactivity clock starts at registration: a new profile has INACTIVE_AFTER to make its first refresh
        this.lastRefreshed = Instant.now();
    }

    /** Without a refresh for this long, the profile shows as unavailable until the next refresh. */
    public static final java.time.Duration INACTIVE_AFTER = java.time.Duration.ofDays(5);

    /** No refresh for {@link #INACTIVE_AFTER} (computed on read, nothing is scheduled). */
    public boolean isInactive() {
        return lastRefreshed == null || !lastRefreshed.isAfter(Instant.now().minus(INACTIVE_AFTER));
    }

    /** When the profile turns unavailable without a refresh (null when it already is). */
    public Instant inactiveFrom() {
        return lastRefreshed == null ? null : lastRefreshed.plus(INACTIVE_AFTER);
    }

    /** What visitors see: available by the advertiser's own choice and refreshed recently. */
    public boolean isAvailableNow() {
        return isAvailable && !isInactive();
    }

    public Worker(String username, Email email, String password) {
        this(email,password);
        this.username = username;
    }

    public static final int MAX_AGE = 120;

    private static final java.time.format.DateTimeFormatter ISO_DATE =
            java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(java.time.format.ResolverStyle.STRICT);
    private static final java.time.format.DateTimeFormatter FR_DATE =
            java.time.format.DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(java.time.format.ResolverStyle.STRICT);

    /**
     * Parses a birthdate in {@code yyyy-MM-dd} or {@code dd/MM/yyyy} format. Blank clears the birthdate.
     *
     * @throws IllegalArgumentException for an unparsable or impossible date (e.g. 2000-02-30),
     *                                  a date in the future, or an age above {@value #MAX_AGE}
     */
    public void parseAndSetBirthdate(String birthdate) {
        this.birthdate = parseBirthdate(birthdate);
    }

    /** The date of {@link #parseAndSetBirthdate}, without setting it (null when blank). */
    public static java.time.LocalDate parseBirthdate(String birthdate) {
        if (birthdate == null || birthdate.isBlank()) return null;
        String value = birthdate.trim();
        java.time.LocalDate date;
        try {
            date = value.matches("\\d{4}-\\d{2}-\\d{2}")
                    ? java.time.LocalDate.parse(value, ISO_DATE)
                    : java.time.LocalDate.parse(value, FR_DATE);
        } catch (java.time.format.DateTimeParseException e) {
            throw new IllegalArgumentException("Invalid birthdate format.");
        }
        java.time.LocalDate today = java.time.LocalDate.now();
        if (date.isAfter(today) || date.isBefore(today.minusYears(MAX_AGE))) {
            throw new IllegalArgumentException("Invalid birthdate.");
        }
        return date;
    }


    /** A birthdate is set and gives an age under 18 (the profile is then hidden). */
    public boolean isMinor() {
        return birthdate != null && getAge() < 18;
    }

    public int getAge() {
        if (this.birthdate == null) return 0;
        return java.time.Period.between(this.birthdate, java.time.LocalDate.now()).getYears();
    }


    // Option A: subscription tier
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // see AppSetting.name
    private SubscriptionTier subscriptionTier = SubscriptionTier.BASIC; // BASIC, STANDARD, PREMIUM

    // Option B: extra storage bought separately (in bytes)
    @Column(name = "extra_storage_purchased")
    private Long extraStoragePurchased = 0L;

    /**
     * Storage allowed for photos and videos together.
     *
     * @param freeLimitBytes limit of a free account, set by the admins ({@code STORAGE_LIMIT_MB})
     */
    public long getMaxStorageBytes(long freeLimitBytes) {
        // Paid tiers are not sold yet (the site is free): their limits stay as they were, never below the free one
        long baseLimit = subscriptionTier == null ? freeLimitBytes : switch (subscriptionTier) {
            case STANDARD -> Math.max(freeLimitBytes, 200L * 1024 * 1024);
            case PREMIUM -> Math.max(freeLimitBytes, 1024L * 1024 * 1024);
            default -> freeLimitBytes;
        };

        // Case 2: extra storage bought separately
        long extra = (extraStoragePurchased != null) ? extraStoragePurchased : 0L;

        return baseLimit + extra;
    }

    /** Published: adult with a certified age, not closed, and none of the hiding states. */
    public boolean isValid(){
        return getAge() >= 18 && hasAgeCertificationOnRecord() && isPhoneVerified() && !isClosed() && !isInvalid() && !isBanned()
                && !isExpired() && !isHidden() && !isLocked() && termsAllowPublic();
    }

    public boolean isClosed() {
        return closedAt != null;
    }

    /** The current number was confirmed with a code received by SMS. */
    public boolean isPhoneVerified() {
        return phoneVerifiedAt != null && !isBlank(phone);
    }

    /** Forgets the number waiting for its code. */
    public void clearPendingPhone() {
        pendingPhone = null;
        phoneCodeHash = null;
        phoneCodeSentAt = null;
        phoneCodeExpiresAt = null;
        phoneCodeAttempts = 0;
    }

    /** The age shown on the profile and the gallery card (null: hidden), as chosen by the advertiser. */
    public Integer getDisplayedAge() {
        return switch (ageDisplay == null ? com.serv.common.AgeDisplay.REAL : ageDisplay) {
            case REAL -> birthdate == null ? null : getAge();
            case CHOSEN -> chosenAge;
            case HIDDEN -> null;
        };
    }

    /** The "age certified" badge: only with the real age. */
    public boolean isAgeBadgeShown() {
        return (ageDisplay == null || ageDisplay == com.serv.common.AgeDisplay.REAL) && isAgeCertified();
    }

    /** The current terms are accepted, or a new version was published less than the allowed delay ago. */
    public boolean termsAllowPublic() {
        return termsAccepted || (termsGraceUntil != null && termsGraceUntil.isAfter(Instant.now()));
    }

    /** Fields required for a profile to be shown publicly (codes shown to admins, translated by the front). */
    public static final List<String> REQUIRED_FIELDS = List.of(
            "USERNAME", "EMAIL", "DESCRIPTION", "LOCATION", "PHONE", "BIRTHDATE", "SERVICES", "PHOTOS");

    /**
     * Why this profile is not publicly visible: missing fields ({@link #REQUIRED_FIELDS}), then
     * {@code MINOR}, {@code BANNED}, {@code LOCKED}, {@code HIDDEN}, {@code EXPIRED}, {@code TERMS} (current worker terms not accepted, delay over). Empty for a valid profile.
     * Not a getter on purpose (not serialized with the entity).
     */
    public List<String> profileIssues() {
        List<String> issues = new ArrayList<>();
        if (isBlank(getUsername())) issues.add("USERNAME");
        if (getEmail() == null || isBlank(getEmail().getValue())) issues.add("EMAIL");
        if (isBlank(description)) issues.add("DESCRIPTION");
        if (getGeographicZone() == null) issues.add("LOCATION");
        if (isBlank(phone)) issues.add("PHONE");
        if (birthdate == null) issues.add("BIRTHDATE");
        if (services == null || services.isEmpty()) issues.add("SERVICES");
        if (photos == null || photos.isEmpty()) issues.add("PHOTOS");
        if (isMinor()) issues.add("MINOR");
        if (isBanned()) issues.add("BANNED");
        if (isLocked()) issues.add("LOCKED");
        if (isHidden) issues.add("HIDDEN");
        if (isExpired) issues.add("EXPIRED");
        if (!termsAllowPublic()) issues.add("TERMS");
        if (!hasAgeCertificationOnRecord()) issues.add("AGE_NOT_CERTIFIED");
        if (!isBlank(phone) && phoneVerifiedAt == null) issues.add("PHONE_NOT_VERIFIED");
        if (isClosed()) issues.add("CLOSED");
        return issues;
    }

    /** All required fields are filled and the advertiser is an adult (drives {@code isInvalid}). */
    public boolean hasCompleteProfile() {
        return profileIssues().stream().noneMatch(i -> REQUIRED_FIELDS.contains(i) || "MINOR".equals(i));
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Certified, and the profile still shows the birthdate read on the document. */
    public boolean isAgeCertified() {
        return ageCertifiedAt != null && ageCertifiedBirthdate != null && ageCertifiedBirthdate.equals(birthdate);
    }

    /** An admin certified the age (from identity documents). */
    public boolean hasAgeCertificationOnRecord() {
        return ageCertifiedAt != null;
    }

    /** Records a certification: the birthdate read on the document becomes the profile's. */
    public void certifyAge(java.time.LocalDate documentBirthdate, LocalDateTime at) {
        this.birthdate = documentBirthdate;
        this.ageCertifiedBirthdate = documentBirthdate;
        this.ageCertifiedAt = at;
    }

    public void clearAgeCertification() {
        this.ageCertifiedAt = null;
        this.ageCertifiedBirthdate = null;
    }

    /** Certified until the end date set at approval: computed on each read, nothing to expire. */
    public boolean isCertified() {
        return certificationExpiresAt != null && LocalDateTime.now().isBefore(certificationExpiresAt);
    }

    /** A new certification can be requested: never certified, expired, or within the renewal period. */
    public boolean canRequestCertification() {
        return !isCertified() || (certificationRenewableFrom != null && !LocalDateTime.now().isBefore(certificationRenewableFrom));
    }

    /**
     * Records an approved certification.
     *
     * @param validityMonths {@code CERTIFICATION_VALIDITY_MONTHS} at the time of approval
     * @param renewalMonths  {@code CERTIFICATION_RENEWAL_MONTHS} at the time of approval
     */
    public void certify(LocalDateTime approvedAt, int validityMonths, int renewalMonths) {
        this.certifiedAt = approvedAt;
        this.certificationExpiresAt = approvedAt.plusMonths(validityMonths);
        this.certificationRenewableFrom = certificationExpiresAt.minusMonths(renewalMonths);
    }

    public void addPhoto(Photo photo) {
        this.photos.add(photo);
    }

    public void removePhoto(Photo photo) {
        this.photos.remove(photo);
    }

    public void addVideo(Video video) {this.videos.add(video);}

    public void removeVideo(Video video) {this.videos.remove(video);}

    public void addSpokenLanguage(WorkerLanguage language) {this.spokenLanguages.add(language);}

    public void setActive(boolean active) {
        this.isAvailable = active;
        this.hasBeenActiveToday = active;
    }

    public void clearCertification() {
        CertificationRequest request = this.getLastCertificationRequest();
        if (request != null) {
            request.setStatus(CertificationStatus.NOT_CERTIFIED);
        }
        this.setCertifiedAt(null);
        this.setCertificationExpiresAt(null);
        this.setCertificationRenewableFrom(null);
        this.setVerificationCode(null);
    }

    public void removeComment(Comment comment) {
        this.comments.remove(comment);
        comment.setWorker(null);
    }

    public void setShortDescription(String shortDescription) {
        if (shortDescription != null && shortDescription.length() > 45) {
            // Truncates with an ellipsis when the text is too long
            this.shortDescription = shortDescription.substring(0, 42) + "...";
        } else {
            this.shortDescription = shortDescription;
        }
    }

    private enum SubscriptionTier{
        BASIC, STANDARD, PREMIUM
    }

    public UserRole getRole(){
        return UserRole.WORKER;
    }
}
