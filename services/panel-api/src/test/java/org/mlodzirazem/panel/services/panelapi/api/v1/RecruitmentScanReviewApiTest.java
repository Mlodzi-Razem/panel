/*
 * Copyright (C) 2026 Stowarzyszenie Młodzi Razem
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mlodzirazem.panel.services.panelapi.api.v1;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.recruitment.eform.SyntheticPesel;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentScanReviewApiTest extends ApiTestSupport {
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    TMember zoA;
    TMember zoB;

    RestClient anon;

    @DynamicPropertySource
    static void declarationStorage(DynamicPropertyRegistry registry) throws IOException {
        Path storage = Files.createTempDirectory("declaration-scans-api-test");
        registry.add("panel.api.recruitment.declaration.storage-dir", () -> storage.toString());
    }

    @BeforeEach
    void setUp() {
        zoA = linked(newMember("Ola", "Okregowa", "mazowieckie"));
        grant(zoA, board("mazowieckie"), "COORDINATOR");
        zoB = linked(newMember("Oskar", "Slaski", "slaskie"));
        grant(zoB, board("slaskie"), "COORDINATOR");

        anon = RestClient.builder()
            .requestFactory(new JdkClientHttpRequestFactory())
            .defaultStatusHandler(HttpStatusCode::isError, (req, res) -> { })
            .build();
    }

    private long awaitingCase(String email) {
        Map<String, Object> body = Map.of(
            "districtBodyId", district("mazowieckie").getId(),
            "candidate", Map.of(
                "candidateFirstName", "Skan",
                "candidateLastName", "Skanowy",
                "candidateEmail", email
            )
        );

        long caseId = post(zoA, "/recruitment-cases", body).body().path("id").asLong();
        jdbc.update("UPDATE recruitment_cases SET status = 'AWAITING_DECLARATION' WHERE id = ?", caseId);
        return caseId;
    }

    private String filledToken(long caseId, int serial) {
        String token = post(zoA, "/recruitment-cases/" + caseId + "/declaration-link", Map.of())
            .body().path("token").asString();
        Map<String, Object> body = new java.util.LinkedHashMap<>(Map.of(
            "formalFirstName", "Skanda",
            "formalLastName", "Skanowa",
            "personalId", SyntheticPesel.of(LocalDate.of(2007, 4, 1), serial),
            "specialCategoryConsent", true));
        body.put("infoDutyAcknowledged", true);
        assertThat(call(HttpMethod.POST, "/public/declaration-form/" + token, null, body).status()).isEqualTo(200);
        return token;
    }

    private Res upload(String token, byte[] content) {
        ByteArrayResource filePart = new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return "deklaracja.jpg";
            }
        };

        MultiValueMap<String, Object> parts = new LinkedMultiValueMap<>();
        parts.add("file", filePart);

        ResponseEntity<String> entity = anon.post()
            .uri("http://localhost:" + port + "/public/declaration-form/" + token + "/scan")
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(parts)
            .retrieve().toEntity(String.class);

        String text = entity.getBody();

        return new Res(entity.getStatusCode().value(),
            text == null || text.isBlank() ? json.createObjectNode() : json.readTree(text));
    }

    private long submissionId(long caseId) {
        return jdbc.queryForObject("SELECT id FROM declaration_scan_submissions WHERE case_id = ?"
            + " ORDER BY id DESC LIMIT 1", Long.class, caseId);
    }

    @Test
    void candidateUploadsAndTheBoardSeesItPendingInTheDetailAndTheList() {
        long caseId = awaitingCase("skan-api@example.org");
        String token = filledToken(caseId, 61);

        Res uploaded = upload(token, JPEG);

        assertThat(uploaded.status()).isEqualTo(200);
        assertThat(uploaded.body().path("scanState").asString()).isEqualTo("PENDING");

        Res detail = get(zoA, "/recruitment-cases/" + caseId);

        assertThat(detail.body().path("pendingScan").path("mediaType").asString()).isEqualTo("image/jpeg");
        assertThat(detail.body().path("pendingScan").path("id").asLong()).isEqualTo(submissionId(caseId));

        Res list = get(zoA, "/recruitment-cases?size=50");
        boolean flagged = false;

        for (var item : list.body().path("items")) {
            if (item.path("id").asLong() == caseId) {
                flagged = item.path("declarationScanPending").asBoolean();
            }
        }

        assertThat(flagged).isTrue();
        assertThat(call(HttpMethod.GET, "/public/declaration-form/" + token, null, null)
            .body().path("scanState").asString()).isEqualTo("PENDING");
    }

    @Test
    void uploadAnswersBadInputWithUniformCodes() {
        long caseId = awaitingCase("skan-api-bledy@example.org");
        String token = filledToken(caseId, 62);

        assertThat(upload("zlfiony-token", JPEG)).extracting(Res::status, Res::code)
            .containsExactly(404, "TOKEN_INVALID");
        assertThat(upload(token, "to nie jest obraz".getBytes())).extracting(Res::status, Res::code)
            .containsExactly(422, "FILE_INVALID");

        jdbc.update("UPDATE declaration_form_sessions SET expires_at = now() - interval '1 hour'"
            + " WHERE case_id = ?", caseId);
        assertThat(upload(token, JPEG)).extracting(Res::status, Res::code)
            .containsExactly(410, "TOKEN_EXPIRED");
    }

    @Test
    void boardPreviewsAcceptsAndRejectsWithinItsDistrictOnly() {
        long caseId = awaitingCase("skan-api-ocena@example.org");
        String token = filledToken(caseId, 63);
        upload(token, JPEG);
        long submissionId = submissionId(caseId);
        String base = "/recruitment-cases/" + caseId + "/declaration-scans/" + submissionId;

        ResponseEntity<byte[]> file = anon.get().uri("http://localhost:" + port + base + "/file")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(sub(zoA), zoA.getDomainEmail()))
            .retrieve().toEntity(byte[].class);

        assertThat(file.getStatusCode().value()).isEqualTo(200);
        assertThat(file.getHeaders().getContentType()).isEqualTo(MediaType.IMAGE_JPEG);
        assertThat(file.getHeaders().getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(file.getBody()).isEqualTo(JPEG);

        ResponseEntity<byte[]> foreign = anon.get().uri("http://localhost:" + port + base + "/file")
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(sub(zoB), zoB.getDomainEmail()))
            .retrieve().toEntity(byte[].class);

        assertThat(foreign.getStatusCode().value()).isEqualTo(403);
        assertThat(post(zoB, base + "/accept", Map.of()).status()).isEqualTo(403);
        assertThat(post(zoB, base + "/reject", Map.of("reason", "Nie moje")).status()).isEqualTo(403);

        assertThat(post(zoA, base + "/reject", Map.of()).code()).isEqualTo("REJECTION_REQUIRES_REASON");

        Res rejected = post(zoA, base + "/reject", Map.of("reason", "Zdjęcie jest nieostre"));

        assertThat(rejected.status()).isEqualTo(200);
        assertThat(rejected.body().path("emailDispatch").asString()).isEqualTo("DISABLED");
        assertThat(get(zoA, "/recruitment-cases/" + caseId).body().has("pendingScan")).isFalse();

        assertThat(post(zoA, base + "/accept", Map.of()).code()).isEqualTo("SCAN_ALREADY_DECIDED");
    }

    @Test
    void acceptMovesTheCaseToDeclarationReceivedThroughTheScanChannel() {
        long caseId = awaitingCase("skan-api-przyjecie@example.org");
        String token = filledToken(caseId, 64);
        upload(token, JPEG);
        String base = "/recruitment-cases/" + caseId + "/declaration-scans/" + submissionId(caseId);

        assertThat(post(zoA, base + "/accept", Map.of()).status()).isEqualTo(204);

        Res detail = get(zoA, "/recruitment-cases/" + caseId);

        assertThat(detail.body().path("status").asString()).isEqualTo("DECLARATION_RECEIVED");
        assertThat(detail.body().path("declarationForm").asString()).isEqualTo("SCAN");
        assertThat(detail.body().has("pendingScan")).isFalse();

        boolean accepted = false;

        for (var event : detail.body().path("events")) {
            if ("DECLARATION_SCAN_ACCEPTED".equals(event.path("eventType").asString())) {
                accepted = true;
            }
        }

        assertThat(accepted).isTrue();
    }
}
