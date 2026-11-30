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

package org.mlodzirazem.panel.services.panelapi.directory.google;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.directory.sync.GroupSyncPort;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class DirectoryGroupSyncAdapterTest {
    private static final String ZO = "zo.mazowieckie@mlodzirazem.org";
    private static final String OTHER = "zo.slaskie@mlodzirazem.org";
    private static final String BASE = GoogleDirectoryTestSupport.API + "/admin/directory/v1/groups/";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneOffset.UTC);
    private static final Map<String, Set<String>> DESIRED = Map.of(
        ZO, new LinkedHashSet<>(List.of("ala.a@mlodzirazem.org", "break.glass@mlodzirazem.org")),
        OTHER, new LinkedHashSet<>(List.of("ola.o@mlodzirazem.org")));

    private static GroupSyncProperties props(boolean dryRun) {
        return new GroupSyncProperties(true, dryRun, false, 50, List.of("break.glass@mlodzirazem.org"), "mlodzirazem.org");
    }

    private static StaticListableBeanFactory beans(GoogleGroupSync sync) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();

        if (sync != null) {
            factory.addBean("sync", sync);
        }

        return factory;
    }

    private static DirectoryGroupSyncAdapter adapter(GoogleGroupSync sync, GoogleDirectoryTestSupport t, boolean dryRun) {
        return new DirectoryGroupSyncAdapter(beans(sync).getBeanProvider(GoogleGroupSync.class), today -> DESIRED,
            props(dryRun), t.properties, CLOCK);
    }

    @Test
    void withoutTheGoogleSyncItOnlyReportsWhatThePanelWouldKeepAndTouchesNothing() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(false, false);
        DirectoryGroupSyncAdapter adapter = adapter(null, t, true);

        assertThat(adapter.mode()).isEqualTo(GroupSyncPort.Mode.DISABLED);

        GroupSyncPort.Plan plan = adapter.plan(List.of(ZO));

        assertThat(plan.mode()).isEqualTo(GroupSyncPort.Mode.DISABLED);
        assertThat(plan.groups()).hasSize(1);
        assertThat(plan.groups().getFirst().compared()).isFalse();
        assertThat(plan.groups().getFirst().toAdd()).containsExactly("ala.a@mlodzirazem.org");
        assertThat(plan.groups().getFirst().desiredCount()).isEqualTo(1);
        assertThat(plan.plannedChanges()).isZero();
        assertThat(adapter.apply(List.of(ZO)).applied()).isZero();
        t.server.verify();
    }

    @Test
    void aDryRunComparesOnlyTheNamedGroupsAndChangesNothing() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(BASE + "zo.mazowieckie%40mlodzirazem.org?fields=id")).andExpect(method(GET))
                .andRespond(withSuccess("{\"id\":\"g\"}", APPLICATION_JSON));
        t.server.expect(requestTo(org.hamcrest.Matchers.containsString("/groups/zo.mazowieckie%40mlodzirazem.org/members?")))
                .andRespond(withSuccess("{\"members\":[]}", APPLICATION_JSON));
        DirectoryGroupSyncAdapter adapter = adapter(new GoogleGroupSync(t.client, today -> DESIRED, props(true), CLOCK), t, true);

        assertThat(adapter.mode()).isEqualTo(GroupSyncPort.Mode.DRY_RUN);

        GroupSyncPort.Outcome outcome = adapter.apply(List.of(ZO));

        assertThat(outcome.applied()).isZero();
        assertThat(outcome.plan().groups()).hasSize(1);
        assertThat(outcome.plan().groups().getFirst().toAdd()).containsExactly("ala.a@mlodzirazem.org");
        assertThat(outcome.plan().plannedChanges()).isEqualTo(1);
        t.server.verify();
    }

    @Test
    void liveModeAppliesAdditionsToTheNamedGroupOnly() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(true, true);
        t.expectTokenExchange();
        t.server.expect(requestTo(BASE + "zo.mazowieckie%40mlodzirazem.org?fields=id")).andExpect(method(GET))
                .andRespond(withSuccess("{\"id\":\"g\"}", APPLICATION_JSON));
        t.server.expect(requestTo(org.hamcrest.Matchers.containsString("/groups/zo.mazowieckie%40mlodzirazem.org/members?")))
                .andRespond(withSuccess("{\"members\":[]}", APPLICATION_JSON));
        t.server.expect(requestTo(BASE + "zo.mazowieckie%40mlodzirazem.org/members")).andExpect(method(POST))
                .andRespond(withSuccess("{}", APPLICATION_JSON));
        DirectoryGroupSyncAdapter adapter = adapter(new GoogleGroupSync(t.client, today -> DESIRED, props(false), CLOCK), t, false);

        assertThat(adapter.mode()).isEqualTo(GroupSyncPort.Mode.LIVE);
        assertThat(adapter.apply(List.of(ZO)).applied()).isEqualTo(1);
        t.server.verify();
    }

    @Test
    void googleFailuresBecomeACodeWithoutGoogleText() {
        GoogleDirectoryTestSupport t = new GoogleDirectoryTestSupport(false, false);
        GoogleGroupSync disabledClient = new GoogleGroupSync(t.client, today -> DESIRED, props(true), CLOCK);
        DirectoryGroupSyncAdapter adapter = adapter(disabledClient, t, true);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> adapter.plan(List.of(ZO)))
            .isInstanceOf(GroupSyncPort.GroupSyncException.class)
            .extracting(e -> ((GroupSyncPort.GroupSyncException) e).code()).isEqualTo("DISABLED");
    }
}
