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

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.NO_CONTENT;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleGroupSyncTest {
    private static final String GROUP = "zo.mazowieckie@mlodzirazem.org";
    private static final String BASE = GoogleDirectoryTestSupport.API + "/admin/directory/v1/groups/";
    private static final String GROUP_PATH = "zo.mazowieckie%40mlodzirazem.org";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);

    private static GroupMembershipSource source(Map<String, Set<String>> desired) {
        return today -> desired;
    }

    private static GroupSyncProperties props(boolean dryRun, boolean removals, int maxChanges, List<String> ignored) {
        return new GroupSyncProperties(true, dryRun, removals, maxChanges, ignored, "mlodzirazem.org");
    }

    private static void expectGroupWithMembers(GoogleDirectoryTestSupport t, String group, String membersJson) {
        t.server.expect(requestTo(BASE + group.replace("@", "%40") + "?fields=id")).andExpect(method(GET)).andRespond(withSuccess("{\"id\":\"g\"}", APPLICATION_JSON));
        t.server.expect(requestTo(org.hamcrest.Matchers.containsString("/groups/" + group.replace("@", "%40") + "/members?")))
                .andRespond(withSuccess("{\"members\":" + membersJson + "}", APPLICATION_JSON));
    }

    private static final String CURRENT = "[{\"id\":\"1\",\"email\":\"owner.o@mlodzirazem.org\",\"role\":\"OWNER\",\"type\":\"USER\"},"
        + "{\"id\":\"2\",\"email\":\"stays.s@mlodzirazem.org\",\"role\":\"MEMBER\",\"type\":\"USER\"},"
        + "{\"id\":\"3\",\"email\":\"gone.g@mlodzirazem.org\",\"role\":\"MEMBER\",\"type\":\"USER\"},"
        + "{\"id\":\"4\",\"email\":\"break.glass@mlodzirazem.org\",\"role\":\"MEMBER\",\"type\":\"USER\"},"
        + "{\"id\":\"5\",\"email\":\"nested@mlodzirazem.org\",\"role\":\"MEMBER\",\"type\":\"GROUP\"}]";

    private static Map<String, Set<String>> desired() {
        return Map.of(GROUP, new LinkedHashSet<>(List.of("stays.s@mlodzirazem.org", "new.n@mlodzirazem.org")));
    }

    @Test
    void dryRunReportsTheDifferencesAndChangesNothing() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        expectGroupWithMembers(t, GROUP, CURRENT);
        GoogleGroupSync sync = new GoogleGroupSync(t.client, source(desired()), props(true, true, 50, List.of("break.glass@mlodzirazem.org")), CLOCK);

        GroupSyncReport report = sync.run();

        assertThat(report.dryRun()).isTrue();
        assertThat(report.applied()).isZero();
        GroupSyncReport.GroupDiff diff = report.groups().getFirst();
        assertThat(diff.toAdd()).containsExactly("new.n@mlodzirazem.org");
        assertThat(diff.toRemove()).containsExactly("gone.g@mlodzirazem.org");
        assertThat(report.toString()).doesNotContain("@");
        assertThat(diff.toString()).doesNotContain("new.n");
        t.server.verify();
    }

    @Test
    void appliesAdditionsAndOnlyThenRemovalsWhenEnabled() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        expectGroupWithMembers(t, GROUP, CURRENT);
        t.server.expect(requestTo(BASE + GROUP_PATH + "/members")).andExpect(method(POST)).andRespond(withSuccess("{}", APPLICATION_JSON));
        GoogleGroupSync additionsOnly = new GoogleGroupSync(t.client, source(desired()), props(false, false, 50, List.of("break.glass@mlodzirazem.org")), CLOCK);

        assertThat(additionsOnly.run().applied()).isEqualTo(1);
        t.server.verify();

        GoogleDirectoryTestSupport u = new GoogleDirectoryTestSupport(true, true);
        u.expectTokenExchange();
        expectGroupWithMembers(u, GROUP, CURRENT);
        u.server.expect(requestTo(BASE + GROUP_PATH + "/members")).andExpect(method(POST)).andRespond(withSuccess("{}", APPLICATION_JSON));
        u.server.expect(requestTo(BASE + GROUP_PATH + "/members/gone.g%40mlodzirazem.org")).andExpect(method(DELETE)).andRespond(withStatus(NO_CONTENT));
        GoogleGroupSync full = new GoogleGroupSync(u.client, source(desired()), props(false, true, 50, List.of("break.glass@mlodzirazem.org")), CLOCK);

        assertThat(full.run().applied()).isEqualTo(2);
        u.server.verify();
    }

    @Test
    void aPlanBeyondTheLimitIsRefusedWhole() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        expectGroupWithMembers(t, GROUP, CURRENT);
        GoogleGroupSync sync = new GoogleGroupSync(t.client, source(desired()), props(false, true, 1, List.of("break.glass@mlodzirazem.org")), CLOCK);

        GroupSyncReport report = sync.run();

        assertThat(report.refusal()).isEqualTo("TOO_MANY_CHANGES");
        assertThat(report.applied()).isZero();
        t.server.verify();
    }

    @Test
    void aMissingGroupIsReportedAndNeverCreated() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(BASE + GROUP_PATH + "?fields=id")).andRespond(withStatus(NOT_FOUND));
        GoogleGroupSync sync = new GoogleGroupSync(t.client, source(desired()), props(false, true, 50, List.of()), CLOCK);

        GroupSyncReport report = sync.run();

        assertThat(report.missingGroups()).isEqualTo(1);
        assertThat(report.applied()).isZero();
        t.server.verify();
    }

    @Test
    void groupsOutsideTheManagedDomainAreSkipped() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        GoogleGroupSync sync = new GoogleGroupSync(t.client,
            source(Map.of("list@elsewhere.example", new LinkedHashSet<>(List.of("a.a@mlodzirazem.org")))), props(true, false, 50, List.of()), CLOCK);

        assertThat(sync.plan().groups()).isEmpty();
        t.server.verify();
    }
}
