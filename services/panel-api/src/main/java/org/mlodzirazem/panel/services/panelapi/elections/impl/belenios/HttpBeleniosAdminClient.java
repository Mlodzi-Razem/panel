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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.net.HttpRetryException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

class HttpBeleniosAdminClient implements BeleniosAdminClient {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration TOKEN_MARGIN = Duration.ofSeconds(60);
    private static final Set<String> NESTED_ERRORS = Set.of("ValidationError", "VoterListError", "CastError", "Invalid");

    private final RestClient restClient;
    private final String apiRoot;
    private final String service;
    private final String username;
    private final String password;
    private final Clock clock;

    private @Nullable AuthToken cached;
    private @Nullable Long accountId;

    HttpBeleniosAdminClient(BeleniosProperties properties) {
        this(RestClient.builder().requestFactory(timeouts()).build(), properties, Clock.systemUTC());
    }

    HttpBeleniosAdminClient(RestClient restClient, BeleniosProperties properties, Clock clock) {
        this.restClient = restClient;
        this.apiRoot = stripTrailingSlashes(properties.baseUrl()) + "/api";
        this.service = properties.adminService();
        this.username = properties.adminUsername();
        this.password = properties.adminPassword();
        this.clock = clock;
    }

    @Override
    public synchronized AuthToken login() {
        AuthToken token = cached;

        if (token != null && clock.instant().isBefore(token.expiration().minus(TOKEN_MARGIN))) {
            return token;
        }

        return freshLogin();
    }

    @Override
    public String createDraft(JsonNode draft) {
        JsonNode owned = withOwner(draft);
        JsonNode node = parse("createDraft", authorized("createDraft", HttpMethod.POST, "/elections", write(owned), null));

        if (!node.isString()) {
            throw malformed("createDraft");
        }

        return node.asString();
    }

    private JsonNode withOwner(JsonNode draft) {
        if (!(draft instanceof ObjectNode object) || (object.path("owners").isArray() && !object.path("owners").isEmpty())) {
            return draft;
        }

        ObjectNode copy = object.deepCopy();
        copy.putArray("owners").add(accountId());

        return copy;
    }

    private synchronized long accountId() {
        Long id = accountId;

        if (id == null) {
            JsonNode account = parse("account", authorized("account", HttpMethod.GET, "/account", null, null));

            if (!account.path("id").isIntegralNumber()) {
                throw malformed("account");
            }

            id = account.path("id").asLong();
            accountId = id;
        }

        return id;
    }

    @Override
    public Versioned<JsonNode> draft(String uuid) {
        byte[] bytes = authorized("draft", HttpMethod.GET, "/elections/{uuid}/draft", null, null, uuid);

        return new Versioned<>(parse("draft", bytes), version(bytes));
    }

    @Override
    public void putDraft(String uuid, JsonNode draft, @Nullable String ifMatch) {
        authorized("putDraft", HttpMethod.PUT, "/elections/{uuid}/draft", write(draft), ifMatch, uuid);
    }

    @Override
    public Versioned<List<Voter>> draftVoters(String uuid) {
        byte[] bytes = authorized("draftVoters", HttpMethod.GET, "/elections/{uuid}/draft/voters", null, null, uuid);
        JsonNode node = parse("draftVoters", bytes);
        List<Voter> voters = new ArrayList<>();

        for (JsonNode item : node) {
            voters.add(voter(item));
        }

        return new Versioned<>(List.copyOf(voters), version(bytes));
    }

    @Override
    public void putDraftVoters(String uuid, List<Voter> voters, @Nullable String ifMatch) {
        ArrayNode array = JSON.createArrayNode();

        for (Voter voter : voters) {
            ObjectNode item = array.addObject();

            if (voter.address() != null) {
                item.put("address", voter.address());
            }

            if (voter.login() != null) {
                item.put("login", voter.login());
            }

            if (voter.weight() != null) {
                item.put("weight", voter.weight());
            }
        }

        authorized("putDraftVoters", HttpMethod.PUT, "/elections/{uuid}/draft/voters", write(array), ifMatch, uuid);
    }

    @Override
    public Versioned<DraftTrustees> draftTrustees(String uuid) {
        byte[] bytes = authorized("draftTrustees", HttpMethod.GET, "/elections/{uuid}/draft/trustees", null, null, uuid);
        JsonNode node = parse("draftTrustees", bytes);

        if (!node.isArray() || node.size() != 2 || !node.get(0).isString()) {
            throw malformed("draftTrustees");
        }

        TrusteesMode mode = switch (node.get(0).asString()) {
            case "Basic" -> TrusteesMode.BASIC;
            case "Threshold" -> TrusteesMode.THRESHOLD;
            default -> throw malformed("draftTrustees");
        };

        JsonNode body = node.get(1);
        List<DraftTrustee> trustees = new ArrayList<>();

        for (JsonNode item : body.path("trustees")) {
            trustees.add(new DraftTrustee(text(item, "address"), text(item, "name") == null ? "" : text(item, "name"),
                text(item, "token"), integer(item, "state")));
        }

        return new Versioned<>(new DraftTrustees(mode, integer(body, "threshold"), List.copyOf(trustees)), version(bytes));
    }

    @Override
    public void setTrusteesThreshold(String uuid, int threshold, @Nullable String ifMatch) {
        ArrayNode request = JSON.createArrayNode().add("SetThreshold").add(threshold);
        trusteesRequest("setTrusteesThreshold", uuid, request, ifMatch);
    }

    @Override
    public void setTrusteesBasic(String uuid, @Nullable String ifMatch) {
        trusteesRequest("setTrusteesBasic", uuid, JSON.valueToTree("SetBasic"), ifMatch);
    }

    @Override
    public void resetTrustees(String uuid, @Nullable String ifMatch) {
        trusteesRequest("resetTrustees", uuid, JSON.valueToTree("Reset"), ifMatch);
    }

    @Override
    public void addTrustee(String uuid, String address, String name, @Nullable String ifMatch) {
        ArrayNode request = JSON.createArrayNode().add("Add");
        request.addObject().put("address", address).put("name", name);
        trusteesRequest("addTrustee", uuid, request, ifMatch);
    }

    @Override
    public void deleteTrustee(String uuid, String address, @Nullable String ifMatch) {
        authorized("deleteTrustee", HttpMethod.DELETE, "/elections/{uuid}/draft/trustees/{address}", null, ifMatch,
            uuid, address);
    }

    @Override
    public DraftStatus draftStatus(String uuid) {
        JsonNode node = parse("draftStatus",
            authorized("draftStatus", HttpMethod.GET, "/elections/{uuid}/draft/status", null, null, uuid));

        return new DraftStatus(
            node.path("num_voters").asInt(0),
            node.path("credentials_ready").asBoolean(false),
            integer(node, "credentials_left"),
            node.path("trustees_ready").asBoolean(false),
            node.path("nh_and_weights_compatible").asBoolean(false),
            node.path("credential_authority_visited").asBoolean(false),
            node.path("voter_authentication_visited").asBoolean(false),
            node.path("trustees_setup_step").asInt(0),
            variantName(node.path("restricted_mode_error"))
        );
    }

    @Override
    public @Nullable String credentialAuthorityToken(String uuid) {
        byte[] bytes = authorized("credentialAuthorityToken", HttpMethod.GET, "/elections/{uuid}/draft/credentials/token",
            null, null, uuid);
        String text = new String(bytes, StandardCharsets.UTF_8).strip();

        if (text.startsWith("\"")) {
            text = parse("credentialAuthorityToken", bytes).asString().strip();
        }

        return !"null".equals(text) && text.matches("[A-Za-z0-9_-]{1,200}") ? text : null;
    }

    @Override
    public void validateDraft(String uuid, @Nullable String ifMatch) {
        authorized("validateDraft", HttpMethod.POST, "/elections/{uuid}/draft", write(JSON.valueToTree("ValidateElection")),
            ifMatch, uuid);
    }

    @Override
    public Versioned<AutoDates> autoDates(String uuid) {
        byte[] bytes = authorized("autoDates", HttpMethod.GET, "/elections/{uuid}/automatic-dates", null, null, uuid);
        JsonNode node = parse("autoDates", bytes);

        return new Versioned<>(new AutoDates(instant(node.path("open")), instant(node.path("close")),
            instant(node.path("publish")), instant(node.path("grace_period"))), version(bytes));
    }

    @Override
    public void putAutoDates(String uuid, AutoDates dates, @Nullable String ifMatch) {
        ObjectNode body = JSON.createObjectNode();
        putSeconds(body, "open", dates.open());
        putSeconds(body, "close", dates.close());
        putSeconds(body, "publish", dates.publish());
        putSeconds(body, "grace_period", dates.gracePeriod());
        authorized("putAutoDates", HttpMethod.PUT, "/elections/{uuid}/automatic-dates", write(body), ifMatch, uuid);
    }

    @Override
    public Versioned<ElectionStatus> electionStatus(String uuid) {
        byte[] bytes = authorized("electionStatus", HttpMethod.GET, "/elections/{uuid}", null, null, uuid);
        JsonNode node = parse("electionStatus", bytes);

        if (!node.path("state").isString()) {
            throw malformed("electionStatus");
        }

        try {
            return new Versioned<>(new ElectionStatus(
                ElectionPhase.fromWire(node.path("state").asString()),
                node.path("sealed").asBoolean(false),
                instant(node.path("auto_delete_date")),
                instant(node.path("auto_archive_date"))
            ), version(bytes));
        } catch (IllegalArgumentException e) {
            throw malformed("electionStatus");
        }
    }

    @Override
    public void adminRequest(String uuid, AdminAction action, @Nullable String ifMatch) {
        authorized("adminRequest", HttpMethod.POST, "/elections/{uuid}", write(JSON.valueToTree(action.wire())), ifMatch,
            uuid);
    }

    @Override
    public JsonNode trustees(String uuid) {
        return parse("trustees", authorized("trustees", HttpMethod.GET, "/elections/{uuid}/trustees", null, null, uuid));
    }

    @Override
    public Roots roots(String uuid) {
        JsonNode node = parse("roots", authorized("roots", HttpMethod.GET, "/elections/{uuid}/roots", null, null, uuid));

        return new Roots(text(node, "setup_data"), text(node, "last_ballot_event"), text(node, "encrypted_tally"),
            text(node, "last_shuffle_event"), text(node, "last_pd_event"), text(node, "result"));
    }

    @Override
    public JsonNode object(String uuid, String hash) {
        return parse("object", authorized("object", HttpMethod.GET, "/elections/{uuid}/objects/{hash}", null, null, uuid, hash));
    }

    @Override
    public @Nullable JsonNode result(String uuid) {
        String hash = roots(uuid).result();

        return hash == null ? null : object(uuid, hash);
    }

    @Override
    public PartialDecryptions partialDecryptions(String uuid) {
        JsonNode node = parse("partialDecryptions", authorized("partialDecryptions", HttpMethod.GET,
            "/elections/{uuid}/partial-decryptions", null, null, uuid));
        List<PartialDecryptionTrustee> trustees = new ArrayList<>();

        for (JsonNode item : node.path("trustees")) {
            trustees.add(new PartialDecryptionTrustee(
                item.path("address").asString(""),
                item.path("token").asString(""),
                item.path("done").asBoolean(false)
            ));
        }

        return new PartialDecryptions(List.copyOf(trustees), integer(node, "threshold"));
    }

    @Override
    public Set<String> votedLogins(String uuid) {
        JsonNode node = parse("votedLogins",
            authorized("votedLogins", HttpMethod.GET, "/elections/{uuid}/records", null, null, uuid));
        Set<String> logins = new LinkedHashSet<>();

        for (JsonNode item : node) {
            String login = text(item, "username");

            if (login != null) {
                logins.add(login.strip().toLowerCase(Locale.ROOT));
            }
        }

        return Set.copyOf(logins);
    }

    private void trusteesRequest(String operation, String uuid, JsonNode request, @Nullable String ifMatch) {
        authorized(operation, HttpMethod.POST, "/elections/{uuid}/draft/trustees", write(request), ifMatch, uuid);
    }

    private synchronized AuthToken freshLogin() {
        ObjectNode body = JSON.createObjectNode();
        body.put("username", username);
        body.put("password", password);
        byte[] bytes = send("login", HttpMethod.POST, "/login/{service}", write(body), null, null, service);
        JsonNode node = parse("login", bytes);

        if (!node.path("token").isString() || !node.path("expiration").isNumber()) {
            throw malformed("login");
        }

        AuthToken token = new AuthToken(node.path("token").asString(),
            Instant.ofEpochMilli(Math.round(node.path("expiration").asDouble() * 1000)));
        cached = token;

        return token;
    }

    private synchronized void invalidate(String token) {
        AuthToken current = cached;

        if (current != null && current.token().equals(token)) {
            cached = null;
        }
    }

    private byte[] authorized(String operation, HttpMethod method, String path, @Nullable String body,
                              @Nullable String ifMatch, Object... vars) {
        String token = login().token();

        try {
            return send(operation, method, path, body, ifMatch, token, vars);
        } catch (BeleniosApiException e) {
            if (e.status() != 401) {
                throw e;
            }
        }

        invalidate(token);

        return send(operation, method, path, body, ifMatch, login().token(), vars);
    }

    private byte[] send(String operation, HttpMethod method, String path, @Nullable String body, @Nullable String ifMatch,
                        @Nullable String token, Object... vars) {
        try {
            RestClient.RequestBodySpec spec = restClient.method(method)
                .uri(apiRoot + path, vars)
                .accept(MediaType.APPLICATION_JSON);

            if (token != null) {
                spec = spec.header("Authorization", "Bearer " + token);
            }

            if (ifMatch != null) {
                spec = spec.header("If-Match", ifMatch);
            }

            if (body != null) {
                spec = spec.contentType(MediaType.APPLICATION_JSON).body(body);
            }

            byte[] bytes = spec.retrieve().body(byte[].class);

            return bytes == null ? new byte[0] : bytes;
        } catch (RestClientResponseException e) {
            throw new BeleniosApiException(operation, e.getStatusCode().value(), errorCode(e.getResponseBodyAsByteArray()));
        } catch (RestClientException e) {
            throw new BeleniosApiException(operation, retryStatus(e), null);
        }
    }

    private static int retryStatus(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpRetryException retry && retry.responseCode() == 401) {
                return 401;
            }
        }

        return BeleniosApiException.STATUS_UNREACHABLE;
    }

    private static @Nullable String errorCode(byte[] body) {
        try {
            JsonNode error = JSON.readTree(body).path("error");
            String name = variantName(error);

            if (name == null) {
                return null;
            }

            if (NESTED_ERRORS.contains(name) && error.isArray() && error.size() == 2) {
                String inner = variantName(error.get(1));

                if (inner != null) {
                    name = name + ":" + inner;
                }
            }

            return name.matches("[A-Za-z0-9_:]{1,80}") ? name : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static @Nullable String variantName(JsonNode node) {
        if (node.isString()) {
            return node.asString();
        }

        if (node.isArray() && !node.isEmpty() && node.get(0).isString()) {
            return node.get(0).asString();
        }

        return null;
    }

    private static Voter voter(JsonNode item) {
        if (item.isString()) {
            String[] parts = item.asString().split(",", -1);

            return new Voter(blankToNull(parts, 0), blankToNull(parts, 1), parseWeight(blankToNull(parts, 2)));
        }

        JsonNode weight = item.path("weight");
        Long value = weight.isNumber() ? Long.valueOf(weight.asLong()) : parseWeight(weight.isString() ? weight.asString() : null);

        return new Voter(text(item, "address"), text(item, "login"), value);
    }

    private static @Nullable String blankToNull(String[] parts, int index) {
        if (index >= parts.length || parts[index].isBlank()) {
            return null;
        }

        return parts[index].strip();
    }

    private static @Nullable Long parseWeight(@Nullable String value) {
        if (value == null) {
            return null;
        }

        try {
            return Long.valueOf(value.strip());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static @Nullable String text(JsonNode node, String field) {
        JsonNode value = node.path(field);

        return value.isString() ? value.asString() : null;
    }

    private static @Nullable Integer integer(JsonNode node, String field) {
        JsonNode value = node.path(field);

        return value.isNumber() ? Integer.valueOf(value.asInt()) : null;
    }

    private static @Nullable Instant instant(JsonNode node) {
        return node.isNumber() ? Instant.ofEpochMilli(Math.round(node.asDouble() * 1000)) : null;
    }

    private static void putSeconds(ObjectNode body, String field, @Nullable Instant value) {
        if (value != null) {
            body.put(field, value.toEpochMilli() / 1000.0);
        }
    }

    private static String write(JsonNode node) {
        return JSON.writeValueAsString(node);
    }

    private static JsonNode parse(String operation, byte[] bytes) {
        try {
            return JSON.readTree(bytes);
        } catch (RuntimeException e) {
            throw malformed(operation);
        }
    }

    private static BeleniosApiException malformed(String operation) {
        return new BeleniosApiException(operation, BeleniosApiException.STATUS_MALFORMED, null);
    }

    private static String version(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);

            return Base64.getEncoder().withoutPadding().encodeToString(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static String stripTrailingSlashes(String value) {
        String result = value;

        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }

        return result;
    }

    private static SimpleClientHttpRequestFactory timeouts() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(30));

        return factory;
    }
}
