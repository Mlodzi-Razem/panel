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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.directory.google.GoogleDirectoryException.Code;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The Admin SDK Directory API (users, aliases, groups, group members) over plain REST. It is the only class that
 * talks to {@code admin.googleapis.com}. Rules it enforces itself:
 *
 * <ul>
 *     <li>nothing runs without {@code panel.google.directory.enabled}, and every write needs {@code write-enabled}
 *     as well;</li>
 *     <li>user and group keys are checked (an address of the Workspace domain or a numeric id) before they enter a
 *     URL, and group member keys likewise;</li>
 *     <li>the member number is the {@code organization} external id with six digits and leading zeros; another
 *     value already present is never overwritten ({@link Code#MEMBER_NUMBER_CONFLICT});</li>
 *     <li>no response body, header or cause leaves the class: a failure is a {@link GoogleDirectoryException} with a
 *     {@link Code} (Google's messages quote addresses).</li>
 * </ul>
 *
 * Tests run it against a stubbed {@link RestClient}; no real call is ever made by the application tests.
 */
@Slf4j
public class GoogleDirectoryClient {
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };
    private static final Pattern NUMERIC_ID = Pattern.compile("^[0-9]{1,32}$");
    private static final Pattern MEMBER_NUMBER = Pattern.compile("^[0-9]{6}$");
    private static final String ORGANIZATION = "organization";
    private static final int MAX_PAGES = 100;

    /** A group member entry; {@code role} is OWNER, MANAGER or MEMBER. */
    public record GroupMember(String id, String email, String role, String type, String status) {
        @Override
        public String toString() {
            return "GroupMember[redacted]";
        }
    }

    private final GoogleDirectoryProperties properties;
    private final GoogleAccessToken token;
    private final RestClient restClient;

    public GoogleDirectoryClient(GoogleDirectoryProperties properties, GoogleAccessToken token, RestClient restClient) {
        this.properties = properties;
        this.token = token;
        this.restClient = restClient;
    }

    public boolean enabled() {
        return properties.enabled();
    }

    // ---- users ------------------------------------------------------------------------------------------------

    public Optional<GoogleUser> getUser(String userKey) {
        requireEnabled();
        String key = checkedKey(userKey);

        Map<String, Object> body;
        try {
            body = restClient.get()
                .uri(properties.apiUrl() + "/admin/directory/v1/users/{key}?projection=full&viewType=admin_view", key)
                .header("Authorization", "Bearer " + token.bearer())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JSON_OBJECT);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw failure(e);
        } catch (RestClientException e) {
            throw failure(e);
        }

        return Optional.ofNullable(body).map(GoogleDirectoryClient::toUser);
    }

    /** All users of the domain (paginated, at most {@value #MAX_PAGES} pages of 500). */
    public List<GoogleUser> listUsers() {
        requireEnabled();
        List<GoogleUser> users = new ArrayList<>();
        String pageToken = null;

        for (int page = 0; page < MAX_PAGES; page++) {
            Map<String, Object> body = pageOf(
                properties.apiUrl() + "/admin/directory/v1/users?customer={customer}&domain={domain}&maxResults=500&projection=full"
                    + "&orderBy=email" + (pageToken == null ? "" : "&pageToken={pageToken}"),
                pageToken == null
                    ? new Object[]{properties.customer(), properties.workspaceDomain()}
                    : new Object[]{properties.customer(), properties.workspaceDomain(), pageToken});

            if (body.get("users") instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> user) {
                        users.add(toUser(castMap(user)));
                    }
                }
            }

            pageToken = body.get("nextPageToken") instanceof String next && !next.isBlank() ? next : null;

            if (pageToken == null) {
                return users;
            }
        }

        throw new GoogleDirectoryException(Code.TOO_MANY_PAGES);
    }

    /**
     * Writes the member number as the user's {@code organization} external id, keeping every other external id. The
     * same number again is a no-op; a different one is a {@link Code#MEMBER_NUMBER_CONFLICT}.
     *
     * @return true when something was written
     */
    public boolean setMemberNumber(String userKey, String memberNumber) {
        requireWritable();

        if (!MEMBER_NUMBER.matcher(memberNumber).matches()) {
            throw new GoogleDirectoryException(Code.REJECTED);
        }

        GoogleUser user = getUser(userKey).orElseThrow(() -> new GoogleDirectoryException(Code.NOT_FOUND));

        if (memberNumber.equals(user.memberNumber())) {
            return false;
        }

        if (user.memberNumber() != null) {
            throw new GoogleDirectoryException(Code.MEMBER_NUMBER_CONFLICT);
        }

        List<Map<String, String>> externalIds = new ArrayList<>();
        externalIds.add(Map.of("type", ORGANIZATION, "value", memberNumber));

        for (GoogleUser.ExternalId other : user.otherExternalIds()) {
            externalIds.add(Map.of("type", other.type(), "value", other.value()));
        }

        send(HttpMethod.PATCH, "/admin/directory/v1/users/{key}", checkedKey(userKey), Map.of("externalIds", externalIds));
        return true;
    }

    public void addAlias(String userKey, String alias) {
        requireWritable();
        send(HttpMethod.POST, "/admin/directory/v1/users/{key}/aliases", checkedKey(userKey),
            Map.of("alias", checkedAddress(alias)));
    }

    // ---- groups -----------------------------------------------------------------------------------------------

    public boolean groupExists(String groupKey) {
        requireEnabled();
        String key = checkedKey(groupKey);

        try {
            restClient.get()
                .uri(properties.apiUrl() + "/admin/directory/v1/groups/{key}?fields=id", key)
                .header("Authorization", "Bearer " + token.bearer())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .toBodilessEntity();
            return true;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return false;
            }
            throw failure(e);
        } catch (RestClientException e) {
            throw failure(e);
        }
    }

    /** Direct members of the group, every role, without derived membership. */
    public List<GroupMember> listGroupMembers(String groupKey) {
        requireEnabled();
        String key = checkedKey(groupKey);
        List<GroupMember> members = new ArrayList<>();
        String pageToken = null;

        for (int page = 0; page < MAX_PAGES; page++) {
            Map<String, Object> body = pageOf(
                properties.apiUrl() + "/admin/directory/v1/groups/{key}/members?maxResults=200&includeDerivedMembership=false"
                    + (pageToken == null ? "" : "&pageToken={pageToken}"),
                pageToken == null ? new Object[]{key} : new Object[]{key, pageToken});

            if (body.get("members") instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> raw) {
                        Map<String, Object> member = castMap(raw);
                        members.add(new GroupMember(
                            string(member, "id"), string(member, "email").toLowerCase(Locale.ROOT),
                            string(member, "role"), string(member, "type"), string(member, "status")));
                    }
                }
            }

            pageToken = body.get("nextPageToken") instanceof String next && !next.isBlank() ? next : null;

            if (pageToken == null) {
                return members;
            }
        }

        throw new GoogleDirectoryException(Code.TOO_MANY_PAGES);
    }

    /** Adds a plain MEMBER; owners and managers are decided in the Admin console or the Chat space, not here. */
    public void addGroupMember(String groupKey, String memberEmail) {
        requireWritable();
        send(HttpMethod.POST, "/admin/directory/v1/groups/{key}/members", checkedKey(groupKey),
            Map.of("email", checkedAddress(memberEmail), "role", "MEMBER"));
    }

    public void removeGroupMember(String groupKey, String memberEmail) {
        requireWritable();
        String group = checkedKey(groupKey);
        String member = checkedAddress(memberEmail);

        try {
            restClient.delete()
                .uri(properties.apiUrl() + "/admin/directory/v1/groups/{group}/members/{member}", group, member)
                .header("Authorization", "Bearer " + token.bearer())
                .retrieve()
                .toBodilessEntity();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return;
            }
            throw failure(e);
        } catch (RestClientException e) {
            throw failure(e);
        }
    }

    // ---- plumbing ---------------------------------------------------------------------------------------------

    private Map<String, Object> pageOf(String url, Object[] variables) {
        try {
            Map<String, Object> body = restClient.get()
                .uri(url, variables)
                .header("Authorization", "Bearer " + token.bearer())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JSON_OBJECT);
            return body == null ? Map.of() : body;
        } catch (RestClientException e) {
            throw failure(e);
        }
    }

    private void send(HttpMethod method, String path, String key, Object payload) {
        try {
            restClient.method(method)
                .uri(properties.apiUrl() + path, key)
                .header("Authorization", "Bearer " + token.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON)
                .body(payload)
                .retrieve()
                .toBodilessEntity();
        } catch (RestClientException e) {
            throw failure(e);
        }
    }

    private void requireEnabled() {
        if (!properties.enabled()) {
            throw new GoogleDirectoryException(Code.DISABLED);
        }
    }

    private void requireWritable() {
        requireEnabled();

        if (!properties.writeEnabled()) {
            throw new GoogleDirectoryException(Code.WRITES_DISABLED);
        }
    }

    private String checkedKey(String key) {
        String stripped = key.strip();

        if (NUMERIC_ID.matcher(stripped).matches()) {
            return stripped;
        }

        return checkedAddress(stripped);
    }

    /** An address of the Workspace domain, lower-cased; anything else never enters a URL or a body. */
    private String checkedAddress(String address) {
        String lower = address.strip().toLowerCase(Locale.ROOT);
        int at = lower.lastIndexOf('@');

        if (at <= 0 || !lower.substring(0, at).matches("[a-z0-9._%+'-]{1,64}")
            || !lower.substring(at + 1).equals(properties.workspaceDomain())) {
            throw new GoogleDirectoryException(Code.INVALID_KEY);
        }

        return lower;
    }

    private static GoogleDirectoryException failure(RestClientException e) {
        // Never the body or the cause: Google quotes the addressed users and groups.
        Code code;
        String detail;

        if (e instanceof RestClientResponseException rejection) {
            HttpStatusCode status = rejection.getStatusCode();
            detail = String.valueOf(status.value());
            code = switch (status.value()) {
                case 401, 403 -> Code.FORBIDDEN;
                case 404 -> Code.NOT_FOUND;
                case 400, 409 -> Code.REJECTED;
                default -> Code.UNAVAILABLE;
            };
        } else {
            detail = "no response";
            code = Code.UNAVAILABLE;
        }

        log.warn("Google Directory call failed: {} {}", code, detail);
        return new GoogleDirectoryException(code);
    }

    private static GoogleUser toUser(Map<String, Object> user) {
        String memberNumber = null;
        List<GoogleUser.ExternalId> others = new ArrayList<>();

        if (user.get("externalIds") instanceof List<?> externalIds) {
            for (Object item : externalIds) {
                if (!(item instanceof Map<?, ?> raw)) {
                    continue;
                }

                Map<String, Object> external = castMap(raw);
                String type = string(external, "type");
                String value = string(external, "value");

                if (ORGANIZATION.equals(type) && memberNumber == null && MEMBER_NUMBER.matcher(value).matches()) {
                    memberNumber = value;
                } else if (!type.isEmpty() && !value.isEmpty()) {
                    others.add(new GoogleUser.ExternalId(type, value));
                }
            }
        }

        Set<String> aliases = new LinkedHashSet<>();

        if (user.get("aliases") instanceof List<?> list) {
            for (Object alias : list) {
                if (alias instanceof String a && !a.isBlank()) {
                    aliases.add(a.strip().toLowerCase(Locale.ROOT));
                }
            }
        }

        return new GoogleUser(string(user, "id"), string(user, "primaryEmail").toLowerCase(Locale.ROOT),
            Boolean.TRUE.equals(user.get("suspended")), memberNumber, List.copyOf(others), List.copyOf(aliases));
    }

    private static String string(Map<String, Object> map, String key) {
        return map.get(key) instanceof String s ? s.strip() : "";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> raw) {
        return new LinkedHashMap<>((Map<String, Object>) raw);
    }
}
