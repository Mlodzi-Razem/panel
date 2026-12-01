/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.directory.provisioning;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.directory.api.GraphAppToken;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.AddressAvailability;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.GroupCheck;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.ProvisioningErrorCode;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.ProvisioningException;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.TemporaryAccessPass;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

@Component
class GraphDirectoryClient {
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };
    private static final Pattern SAFE_CODE = Pattern.compile("[A-Za-z0-9_.-]{1,64}");
    private static final Pattern ADDRESS = Pattern.compile("^[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9.-]{1,255}$");
    private static final String USER_SELECT = "$select=id,userPrincipalName,employeeId,accountEnabled,userType,createdDateTime,assignedLicenses";
    private static final String PASSWORD_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!#$%&*+-=?@";
    private static final int MAX_PAGES = 100;

    record Reply(int status, @Nullable Map<String, Object> body, @Nullable Duration retryAfter, boolean unreadable) {
        boolean ok() {
            return status >= 200 && status < 300;
        }

        @Nullable String errorCode() {
            return body != null && body.get("error") instanceof Map<?, ?> error
                && error.get("code") instanceof String code && SAFE_CODE.matcher(code).matches() ? code : null;
        }

        boolean mentions(String text) {
            if (body == null || !(body.get("error") instanceof Map<?, ?> error)) {
                return false;
            }

            if (error.get("message") instanceof String message && message.toLowerCase().contains(text.toLowerCase())) {
                return true;
            }

            return error.get("details") instanceof List<?> details && details.stream().anyMatch(
                d -> d instanceof Map<?, ?> m && m.get("code") instanceof String c && c.toLowerCase().contains(text.toLowerCase()));
        }

        boolean conflict() {
            return mentions("ObjectConflict") || mentions("already exists");
        }

        @Override
        public String toString() {
            return "Reply[" + status + ']';
        }
    }

    record NewUser(String userPrincipalName, String displayName, String givenName, String surname,
                   @Nullable String department, @Nullable String employeeId, @Nullable String mail) {
        @Override
        public String toString() {
            return "NewUser[redacted]";
        }
    }

    private final GraphAppToken token;
    private final ProvisioningProperties properties;
    private final Clock clock;
    private final RestClient restClient;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    GraphDirectoryClient(GraphAppToken token, ProvisioningProperties properties, Clock clock) {
        this(token, properties, clock, defaultRestClient());
    }

    GraphDirectoryClient(GraphAppToken token, ProvisioningProperties properties, Clock clock, RestClient restClient) {
        this.token = token;
        this.properties = properties;
        this.clock = clock;
        this.restClient = restClient;
    }

    Optional<GraphUser> user(String objectId) {
        Reply reply = call(HttpMethod.GET, "/v1.0/users/{id}?" + USER_SELECT, null, null, uuid(objectId));
        return userOrEmpty(reply);
    }

    Optional<GraphUser> userByUpn(String userPrincipalName) {
        Reply reply = call(HttpMethod.GET, "/v1.0/users/{upn}?" + USER_SELECT, null, null, userPrincipalName);
        return userOrEmpty(reply);
    }

    List<String> userIdsByEmployeeId(String employeeId) {
        Reply reply = call(HttpMethod.GET, "/v1.0/users?$filter={filter}&$select=id&$top=2&$count=true",
            null, Map.of("ConsistencyLevel", "eventual"), "employeeId eq '" + employeeId.replace("'", "''") + "'");

        if (!reply.ok()) {
            throw failure(reply);
        }

        return ids(reply.body());
    }

    String createUser(NewUser user) {
        Map<String, Object> body = new LinkedHashMap<>();
        String unit = properties.membersAdministrativeUnitId();

        if (!unit.isBlank()) {
            body.put("@odata.type", "#microsoft.graph.user");
        }

        body.put("accountEnabled", true);
        body.put("displayName", user.displayName());
        body.put("mailNickname", user.userPrincipalName().substring(0, user.userPrincipalName().indexOf('@')));
        body.put("userPrincipalName", user.userPrincipalName());
        body.put("givenName", user.givenName());
        body.put("surname", user.surname());
        body.put("usageLocation", properties.usageLocation());

        if (user.department() != null) {
            body.put("department", user.department());
        }

        if (user.employeeId() != null) {
            body.put("employeeId", user.employeeId());
        }

        if (properties.setMail() && user.mail() != null) {
            body.put("mail", user.mail());
        }

        body.put("passwordProfile", Map.of("forceChangePasswordNextSignIn", false, "password", randomPassword()));

        Reply reply = unit.isBlank()
            ? call(HttpMethod.POST, "/v1.0/users", body, null)
            : call(HttpMethod.POST, "/v1.0/directory/administrativeUnits/{unit}/members", body, null, uuid(unit));

        if (reply.status() == 400 && reply.conflict()) {
            throw new ProvisioningException(ProvisioningErrorCode.UPN_CONFLICT);
        }

        if (!reply.ok()) {
            throw failure(reply);
        }

        if (reply.body() != null && reply.body().get("id") instanceof String id && PrivateUuid.valid(id)) {
            return id.toLowerCase();
        }

        throw new ProvisioningException(ProvisioningErrorCode.GRAPH_UNAVAILABLE);
    }

    void patchUser(String objectId, Map<String, Object> properties) {
        Reply reply = call(HttpMethod.PATCH, "/v1.0/users/{id}", properties, null, uuid(objectId));

        if (reply.status() == 400 && reply.conflict()) {
            throw new ProvisioningException(ProvisioningErrorCode.UPN_CONFLICT);
        }

        if (!reply.ok()) {
            throw failure(reply);
        }
    }

    void assignLicense(String objectId, @Nullable String addSku, Collection<String> removeSkus) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("addLicenses", addSku == null ? List.of() : List.of(Map.of("skuId", addSku, "disabledPlans", List.of())));
        body.put("removeLicenses", List.copyOf(removeSkus));

        Reply reply = call(HttpMethod.POST, "/v1.0/users/{id}/assignLicense", body, null, uuid(objectId));

        if (reply.status() == 400 && reply.mentions("license")) {
            throw new ProvisioningException(ProvisioningErrorCode.LICENSE_UNAVAILABLE);
        }

        if (!reply.ok()) {
            throw failure(reply);
        }
    }

    void revokeSignInSessions(String objectId) {
        try {
            call(HttpMethod.POST, "/v1.0/users/{id}/revokeSignInSessions", null, null, uuid(objectId));
        } catch (ProvisioningException ignored) {
        }
    }

    void deleteUser(String objectId) {
        Reply reply = call(HttpMethod.DELETE, "/v1.0/users/{id}", null, null, uuid(objectId));

        if (!reply.ok() && reply.status() != 404) {
            throw failure(reply);
        }
    }

    boolean addGroupMember(String groupId, String userId) {
        String user = uuid(userId);
        Reply reply = call(HttpMethod.POST, "/v1.0/groups/{group}/members/$ref",
            Map.of("@odata.id", token.graphUrl() + "/v1.0/directoryObjects/" + user), null, uuid(groupId));

        if (reply.ok()) {
            return true;
        }

        if (reply.status() == 400 && reply.mentions("already exist")) {
            return false;
        }

        if (reply.status() == 400 && (reply.mentions("don't exist") || reply.mentions("do not exist"))) {
            throw new ProvisioningException(ProvisioningErrorCode.GRAPH_UNAVAILABLE);
        }

        throw failure(reply);
    }

    boolean removeGroupMember(String groupId, String userId) {
        String path = removeMemberPath(groupId, userId);
        Reply reply = call(HttpMethod.DELETE, path, null, null);

        if (reply.ok()) {
            return true;
        }

        if (reply.status() == 404) {
            return false;
        }

        throw failure(reply);
    }

    static String removeMemberPath(String groupId, String userId) {
        String path = "/v1.0/groups/" + uuid(groupId) + "/members/" + uuid(userId) + "/$ref";

        if (!path.endsWith("/$ref")) {
            throw new IllegalStateException("A group member is removed with /$ref");
        }

        return path;
    }

    GroupCheck checkGroup(String groupId) {
        Reply group = call(HttpMethod.GET, "/v1.0/groups/{group}?$select=id,isAssignableToRole,membershipRule", null, null, uuid(groupId));

        if (group.status() == 404) {
            return GroupCheck.NOT_FOUND;
        }

        if (!group.ok() || group.body() == null) {
            throw failure(group);
        }

        if (Boolean.TRUE.equals(group.body().get("isAssignableToRole"))) {
            return GroupCheck.ROLE_ASSIGNABLE;
        }

        if (group.body().get("membershipRule") instanceof String rule && !rule.isBlank()) {
            return GroupCheck.DYNAMIC;
        }

        String unit = properties.groupAdministrativeUnitId();

        if (!unit.isBlank()) {
            Reply member = call(HttpMethod.GET, "/v1.0/directory/administrativeUnits/{unit}/members/{group}?$select=id",
                null, null, uuid(unit), uuid(groupId));

            if (member.status() == 404) {
                return GroupCheck.OUTSIDE_ADMINISTRATIVE_UNIT;
            }

            if (!member.ok()) {
                throw failure(member);
            }
        }

        return GroupCheck.MANAGEABLE;
    }

    Set<String> groupUserIds(String groupId) {
        return pagedIds("/v1.0/groups/{group}/members/microsoft.graph.user?$select=id&$top=999", uuid(groupId));
    }

    Set<String> groupOwnerIds(String groupId) {
        return pagedIds("/v1.0/groups/{group}/owners?$select=id&$top=999", uuid(groupId));
    }

    TemporaryAccessPass issueTemporaryAccessPass(String objectId) {
        long minutes = properties.tapLifetime().toMinutes();
        Reply reply = call(HttpMethod.POST, "/v1.0/users/{id}/authentication/temporaryAccessPassMethods",
            Map.of("isUsableOnce", true, "lifetimeInMinutes", minutes), null, uuid(objectId));

        if (!reply.ok()) {
            throw failure(reply);
        }

        if (reply.body() != null && reply.body().get("temporaryAccessPass") instanceof String pass && !pass.isBlank()) {
            long lifetime = reply.body().get("lifetimeInMinutes") instanceof Number n ? n.longValue() : minutes;
            char[] chars = pass.toCharArray();

            try {
                return new TemporaryAccessPass(chars, clock.instant().plus(Duration.ofMinutes(lifetime)), true);
            } finally {
                java.util.Arrays.fill(chars, '\0');
            }
        }

        throw new ProvisioningException(ProvisioningErrorCode.GRAPH_UNAVAILABLE);
    }

    AddressAvailability addressAvailability(String address) {
        String value = address.strip().toLowerCase();

        if (!ADDRESS.matcher(value).matches()) {
            return AddressAvailability.UNKNOWN;
        }

        try {
            String users = "mail eq '" + value + "' or userPrincipalName eq '" + value + "' or proxyAddresses/any(p:p eq 'smtp:" + value + "')";
            String groups = "mail eq '" + value + "' or proxyAddresses/any(p:p eq 'smtp:" + value + "')";

            Reply user = call(HttpMethod.GET, "/v1.0/users?$filter={filter}&$top=1&$select=id&$count=true",
                null, Map.of("ConsistencyLevel", "eventual"), users);
            Reply group = call(HttpMethod.GET, "/v1.0/groups?$filter={filter}&$top=1&$select=id&$count=true",
                null, Map.of("ConsistencyLevel", "eventual"), groups);

            if (!user.ok() || !group.ok()) {
                return AddressAvailability.UNKNOWN;
            }

            return ids(user.body()).isEmpty() && ids(group.body()).isEmpty()
                ? AddressAvailability.FREE
                : AddressAvailability.TAKEN;
        } catch (RuntimeException e) {
            return AddressAvailability.UNKNOWN;
        }
    }

    ProvisioningException failure(Reply reply) {
        int status = reply.status();

        if (status == 429) {
            return new ProvisioningException(ProvisioningErrorCode.GRAPH_THROTTLED, reply.retryAfter());
        }

        if (status == 403) {
            return new ProvisioningException(ProvisioningErrorCode.GRAPH_FORBIDDEN);
        }

        if (status == 404) {
            return new ProvisioningException(ProvisioningErrorCode.GRAPH_NOT_FOUND);
        }

        if (status >= 500 || status == 401 || status == 408 || status == 409) {
            return new ProvisioningException(ProvisioningErrorCode.GRAPH_UNAVAILABLE);
        }

        return new ProvisioningException(ProvisioningErrorCode.GRAPH_REJECTED);
    }

    private Optional<GraphUser> userOrEmpty(Reply reply) {
        if (reply.status() == 404) {
            return Optional.empty();
        }

        if (!reply.ok() || reply.body() == null) {
            throw failure(reply);
        }

        Map<String, Object> body = reply.body();
        Set<String> skus = new HashSet<>();

        if (body.get("assignedLicenses") instanceof List<?> licenses) {
            for (Object license : licenses) {
                if (license instanceof Map<?, ?> m && m.get("skuId") instanceof String sku) {
                    skus.add(sku.toLowerCase());
                }
            }
        }

        Instant created = null;

        if (body.get("createdDateTime") instanceof String text) {
            try {
                created = Instant.parse(text);
            } catch (RuntimeException ignored) {
            }
        }

        return Optional.of(new GraphUser(
            string(body.get("id")) == null ? "" : string(body.get("id")).toLowerCase(),
            string(body.get("userPrincipalName")),
            string(body.get("employeeId")),
            body.get("accountEnabled") instanceof Boolean b ? b : null,
            string(body.get("userType")),
            created,
            Set.copyOf(skus)));
    }

    private Set<String> pagedIds(String template, Object... vars) {
        Set<String> ids = new LinkedHashSet<>();
        Reply reply = call(HttpMethod.GET, template, null, null, vars);

        for (int page = 0; ; page++) {
            if (!reply.ok()) {
                throw failure(reply);
            }

            ids.addAll(ids(reply.body()));

            Object next = reply.body() == null ? null : reply.body().get("@odata.nextLink");

            if (!(next instanceof String link) || link.isBlank()) {
                return ids;
            }

            if (page >= MAX_PAGES || !link.startsWith(token.graphUrl() + "/")) {
                throw new ProvisioningException(ProvisioningErrorCode.GRAPH_REJECTED);
            }

            URI nextPage;

            try {
                nextPage = URI.create(link);
            } catch (IllegalArgumentException e) {
                throw new ProvisioningException(ProvisioningErrorCode.GRAPH_REJECTED);
            }

            reply = send(restClient.method(HttpMethod.GET).uri(nextPage), null, null);
        }
    }

    private static List<String> ids(@Nullable Map<String, Object> body) {
        List<String> ids = new ArrayList<>();

        if (body != null && body.get("value") instanceof List<?> values) {
            for (Object value : values) {
                if (value instanceof Map<?, ?> m && m.get("id") instanceof String id) {
                    ids.add(id.toLowerCase());
                }
            }
        }

        return ids;
    }

    private Reply call(HttpMethod method, String pathTemplate, @Nullable Object body,
                       @Nullable Map<String, String> headers, Object... variables) {
        requireEnabled();

        try {
            return send(restClient.method(method).uri(token.graphUrl() + pathTemplate, variables), body, headers);
        } catch (ProvisioningException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ProvisioningException(ProvisioningErrorCode.GRAPH_UNAVAILABLE);
        }
    }

    private Reply send(RestClient.RequestBodySpec request, @Nullable Object body, @Nullable Map<String, String> headers) {
        requireEnabled();

        String bearer;

        try {
            bearer = token.bearer();
        } catch (RuntimeException e) {
            throw new ProvisioningException(ProvisioningErrorCode.GRAPH_UNAVAILABLE);
        }

        try {
            request.header("Authorization", "Bearer " + bearer).accept(MediaType.APPLICATION_JSON);

            if (headers != null) {
                headers.forEach(request::header);
            }

            if (body != null) {
                request.contentType(MediaType.APPLICATION_JSON).body(body);
            }

            return request.exchange((req, response) -> {
                int status = response.getStatusCode().value();
                Duration retryAfter = retryAfter(response.getHeaders().getFirst("Retry-After"));
                boolean noContent = status == 204 || response.getHeaders().getContentLength() == 0;

                if (noContent) {
                    return new Reply(status, null, retryAfter, false);
                }

                try {
                    return new Reply(status, response.bodyTo(JSON_OBJECT), retryAfter, false);
                } catch (RuntimeException e) {
                    return new Reply(status, null, retryAfter, true);
                }
            }, true);
        } catch (ProvisioningException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ProvisioningException(ProvisioningErrorCode.GRAPH_UNAVAILABLE);
        }
    }

    private void requireEnabled() {
        if (!properties.enabled() || !token.configured()) {
            throw new ProvisioningException(ProvisioningErrorCode.PROVISIONING_DISABLED);
        }
    }

    private static @Nullable Duration retryAfter(@Nullable String header) {
        if (header == null) {
            return null;
        }

        try {
            long seconds = Long.parseLong(header.strip());
            return seconds < 0 ? null : Duration.ofSeconds(Math.min(seconds, Duration.ofHours(1).toSeconds()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static @Nullable String string(@Nullable Object value) {
        return value instanceof String s && !s.isBlank() ? s.strip() : null;
    }

    private static String uuid(String value) {
        if (!PrivateUuid.valid(value)) {
            throw new IllegalArgumentException("An object id must be a UUID");
        }

        return value.toLowerCase();
    }

    private String randomPassword() {
        StringBuilder password = new StringBuilder(40);

        for (int i = 0; i < 40; i++) {
            password.append(PASSWORD_ALPHABET.charAt(random.nextInt(PASSWORD_ALPHABET.length())));
        }

        return password.toString();
    }

    private static RestClient defaultRestClient() {
        HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(20));

        return RestClient.builder().requestFactory(factory).build();
    }

    static final class PrivateUuid {
        private PrivateUuid() {
        }

        static boolean valid(@Nullable String value) {
            return value != null && ProvisioningProperties.UUID.matcher(value).matches();
        }
    }
}
