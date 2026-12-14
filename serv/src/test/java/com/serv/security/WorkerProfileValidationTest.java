package com.serv.security;

import com.serv.database.entities.Photo;
import com.serv.database.entities.Worker;
import com.serv.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkerProfileValidationTest extends IntegrationTest {

    private Worker worker;

    @BeforeEach
    void setUp() {
        worker = createWorker("worker@venus.test");
    }

    private ResultActions patchProfile(String body) throws Exception {
        return mvc.perform(patch("/account/worker/profile").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions patchProfile(Map<String, ?> body) throws Exception {
        return patchProfile(toJson(body));
    }

    private Worker fresh() {
        return workerRepository.findById(worker.getId()).orElseThrow();
    }

    @Test
    @DisplayName("Valid fields are saved and trimmed")
    void validUpdate() throws Exception {
        patchProfile(Map.of("username", "  Luna  ", "bodyType", "athletic",
                "birthdate", "1995-06-15", "description", "Hello")).andExpect(status().isOk());
        Worker w = fresh();
        assertThat(w.getUsername()).isEqualTo("Luna");
        assertThat(w.getBodyType().name()).isEqualTo("ATHLETIC");
        assertThat(w.getAge()).isGreaterThanOrEqualTo(18);
    }

    @ParameterizedTest
    @ValueSource(strings = {"bodyType", "eyeColor", "hairColor"})
    @DisplayName("Unknown enum values give 400 instead of a server error")
    void invalidEnums(String field) throws Exception {
        patchProfile(Map.of(field, "PURPLE_UNICORN")).andExpect(status().isBadRequest());
        patchProfile(Map.of(field, "'; DROP TABLE users; --")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("The phone number is not changed by the profile form: only with a code received by SMS")
    void phoneChangedOnlyBySms() throws Exception {
        patchProfile(Map.of("phone", "0791234567")).andExpect(status().isConflict());
        patchProfile(Map.of("phone", "")).andExpect(status().isOk()); // unchanged (no number yet)
        assertThat(fresh().getPhone()).isNull();
        jdbc.update("UPDATE workers SET phone = '+41791234567' WHERE id = ?", worker.getId());
        // The same number, typed differently, is accepted (the page may send the form back)
        patchProfile(Map.of("phone", "0791234567")).andExpect(status().isOk());
        patchProfile(Map.of("phone", "")).andExpect(status().isConflict());
        assertThat(fresh().getPhone()).isEqualTo("+41791234567");
    }

    @Test
    @DisplayName("The address is optional free text, as precise as the advertiser chooses, shown on the public profile")
    void address() throws Exception {
        patchProfile(Map.of("address", "  Rue de Berne 12, 1201 Genève  ")).andExpect(status().isOk());
        assertThat(fresh().getAddress()).isEqualTo("Rue de Berne 12, 1201 Genève");
        patchProfile(Map.of("address", "Quartier des Pâquis")).andExpect(status().isOk());
        assertThat(fresh().getAddress()).isEqualTo("Quartier des Pâquis");
        patchProfile(Map.of("address", "   ")).andExpect(status().isOk());
        assertThat(fresh().getAddress()).isNull();

        Worker visible = createVisibleWorker("visible@venus.test");
        mvc.perform(patch("/account/worker/profile").header("Authorization", bearer(visible))
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("address", "Rue du Rhône 1"))))
                .andExpect(status().isOk());
        mvc.perform(get("/workers/" + visible.getId())).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.address").value("Rue du Rhône 1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"line\nbreak", "tab\there", "nul\u0000char"})
    @DisplayName("An address with control characters (line breaks…) is rejected")
    void addressControlCharacters(String address) throws Exception {
        patchProfile(Map.of("address", address.translateEscapes())).andExpect(status().isBadRequest());
        patchProfile(Map.of("address", "x".repeat(com.serv.common.InputLimits.ADDRESS_MAX + 1))).andExpect(status().isBadRequest());
        assertThat(fresh().getAddress()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"+99912345678", "+4112345", "12345", "phone", "+41 79 123", "0041-79-123", "+123456789012345678901", "<script>"})
    @DisplayName("Invalid phone numbers are rejected")
    void invalidPhone(String phone) throws Exception {
        patchProfile(Map.of("phone", phone)).andExpect(status().isBadRequest());
        assertThat(fresh().getPhone()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"2000-02-30", "2000-13-01", "31/02/2000", "1990/01/01", "yesterday", "0000-01-01", "1800-01-01"})
    @DisplayName("Impossible or malformed birthdates are rejected (no lenient date rolling)")
    void invalidBirthdate(String date) throws Exception {
        patchProfile(Map.of("birthdate", date)).andExpect(status().isBadRequest());
        assertThat(fresh().getBirthdate()).isNull();
    }

    @Test
    @DisplayName("A birthdate in the future is rejected instead of banning the account")
    void futureBirthdate() throws Exception {
        patchProfile(Map.of("birthdate", java.time.LocalDate.now().plusDays(1).toString())).andExpect(status().isBadRequest());
        assertThat(fresh().isBanned()).isFalse();
    }

    @Test
    @DisplayName("A birthdate under 18 hides the profile without locking the account, so a typing mistake can be corrected")
    void minorHiddenButCorrectable() throws Exception {
        patchProfile(Map.of("birthdate", java.time.LocalDate.now().toString())).andExpect(status().isOk());
        Worker w = fresh();
        assertThat(w.isMinor()).isTrue();
        assertThat(w.isInvalid()).isTrue();
        assertThat(w.isBanned()).isFalse();
        assertThat(w.isLocked()).isFalse();
        assertThat(w.isValid()).isFalse();

        // The same token still works: the advertiser fixes the date
        String adult = java.time.LocalDate.now().minusYears(30).toString();
        patchProfile(Map.of("birthdate", adult)).andExpect(status().isOk());
        assertThat(fresh().isMinor()).isFalse();
        assertThat(fresh().getBirthdate()).hasToString(adult);
    }

    @Test
    @DisplayName("Oversized text fields are rejected")
    void oversizedText() throws Exception {
        patchProfile(Map.of("username", "x".repeat(51))).andExpect(status().isBadRequest());
        patchProfile(Map.of("shortDescription", "x".repeat(46))).andExpect(status().isBadRequest());
        patchProfile(Map.of("description", "x".repeat(5001))).andExpect(status().isBadRequest());
        assertThat(fresh().getUsername()).isNull();
    }

    @Test
    @DisplayName("An invalid field rejects the whole update (no half-applied changes)")
    void atomicUpdate() throws Exception {
        patchProfile(Map.of("username", "Luna", "bodyType", "NOPE")).andExpect(status().isBadRequest());
        assertThat(fresh().getUsername()).isNull();
    }

    @Test
    @DisplayName("Unknown geographic zones and services are rejected")
    void unknownReferences() throws Exception {
        patchProfile(Map.of("geographicZoneId", 99999)).andExpect(status().isBadRequest());
        patchProfile(Map.of("services", java.util.List.of("does-not-exist"))).andExpect(status().isBadRequest());
        mvc.perform(patch("/account/worker/updateservices").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("[99999]")).andExpect(status().isBadRequest());
        mvc.perform(patch("/account/worker/updateservices").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("[null]")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A worker cannot use another worker's photo as main photo")
    void foreignMainPhoto() throws Exception {
        Worker other = createVisibleWorker("other@venus.test");
        Photo foreign = photoRepository.findByWorker(other).get(0);

        patchProfile(Map.of("mainPhotoId", foreign.getId().toString())).andExpect(status().isNotFound());
        mvc.perform(patch("/account/worker/photos/" + foreign.getId() + "/main").header("Authorization", bearer(worker)))
                .andExpect(status().isNotFound());
        assertThat(fresh().getMainPhoto()).isNull();
    }

    @Test
    @DisplayName("Malformed ids give 400, never 500")
    void malformedIds() throws Exception {
        patchProfile(Map.of("mainPhotoId", "not-a-uuid")).andExpect(status().isBadRequest());
        mvc.perform(patch("/account/worker/photos/not-a-uuid/main").header("Authorization", bearer(worker)))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/account/worker/photos/reorder").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("[\"not-a-uuid\"]")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A worker cannot reorder another worker's photos")
    void foreignReorder() throws Exception {
        Worker other = createVisibleWorker("other@venus.test");
        Photo foreign = photoRepository.findByWorker(other).get(0);
        mvc.perform(patch("/account/worker/photos/reorder").header("Authorization", bearer(worker))
                        .contentType(MediaType.APPLICATION_JSON).content(toJson(java.util.List.of(foreign.getId().toString()))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Fields a worker must not control are ignored (mass assignment)")
    void massAssignment() throws Exception {
        patchProfile("{\"username\":\"Luna\",\"isBanned\":true,\"banned\":false,\"certifiedAt\":\"2030-01-01T00:00:00\",\"certificationExpiresAt\":\"2099-01-01T00:00:00\",\"isCertified\":true,"
                + "\"galleryPositionPriority\":999999,\"remainingDaysCredit\":9999,\"role\":\"ADMIN\",\"tokenVersion\":5}")
                .andExpect(status().isOk());
        Worker w = fresh();
        assertThat(w.getCertifiedAt()).isNull();
        assertThat(w.getCertificationExpiresAt()).isNull();
        assertThat(w.isCertified()).isFalse();
        assertThat(w.getGalleryPositionPriority()).isZero();
        assertThat(w.getRemainingDaysCredit()).isNull();
        assertThat(w.getTokenVersion()).isZero();
    }

    @Test
    @DisplayName("Availability and visibility require an explicit boolean")
    void togglesRequireValue() throws Exception {
        mvc.perform(patch("/account/worker/availability").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(patch("/account/worker/visibility").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":\"yes\"}")).andExpect(status().isBadRequest());
        mvc.perform(patch("/account/worker/visibility").header("Authorization", bearer(worker))
                .contentType(MediaType.APPLICATION_JSON).content("{\"hidden\":true}")).andExpect(status().isOk());
        assertThat(fresh().isHidden()).isTrue();
    }

    @Test
    @DisplayName("Spoken languages are validated (level 1-4, known language)")
    void spokenLanguages() throws Exception {
        String url = "/account/worker/spoken-languages";
        mvc.perform(post(url).header("Authorization", bearer(worker)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"languages\":[{\"language\":\"FR\",\"level\":9}]}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).header("Authorization", bearer(worker)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"languages\":[{\"language\":\"KLINGON\",\"level\":2}]}")).andExpect(status().isBadRequest());
        mvc.perform(post(url).header("Authorization", bearer(worker)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"languages\":null}")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("A certified worker cannot open a new certification request")
    void certifiedCannotRequestAgain() throws Exception {
        Worker w = fresh();
        w.certify(java.time.LocalDateTime.now(), 8, 2); // renewal opens in 6 months
        workerRepository.save(w);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/account/worker/request-certification")
                .header("Authorization", bearer(worker))).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("No alert is sent to the authorities for a rejected (invalid) birthdate")
    void noAlertOnInvalidDate() throws Exception {
        patchProfile(Map.of("birthdate", "2999-01-01")).andExpect(status().isBadRequest());
        org.mockito.Mockito.verify(mailSender, never()).send(any(jakarta.mail.internet.MimeMessage.class));
    }
}
