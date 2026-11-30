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

package org.mlodzirazem.panel.services.panelapi.members.impl;

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.members.PermissionCatalog;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PermissionCatalogTest {
    private static final String GOOD = """
        groups:
          - { code: G, pl: "Grupa", en: "Group" }
        permissions:
          - code: FEES_READ
            short: fees.read
            group: G
            name: { pl: "A", en: "A" }
            description: { pl: "B", en: "B" }
            scopes: [LOCAL, GLOBAL]
            sensitive: false
        """;

    @Test
    void theShippedCatalogueNamesEveryPermissionOnceWithItsScopes() {
        YamlPermissionCatalog catalog = new YamlPermissionCatalog();

        assertThat(catalog.all().stream().map(PermissionCatalog.Definition::code))
            .containsExactlyInAnyOrder(PermissionType.values());
        assertThat(catalog.all().stream().map(PermissionCatalog.Definition::shortCode)).doesNotHaveDuplicates();
        assertThat(catalog.all()).allSatisfy(d -> {
            assertThat(d.name().pl()).isNotBlank();
            assertThat(d.description().en()).isNotBlank();
            assertThat(d.scopes()).isNotEmpty();
            assertThat(catalog.groups().stream().map(PermissionCatalog.Group::code)).contains(d.groupCode());
        });
        assertThat(catalog.find(PermissionType.ORGANS_ADMIN).orElseThrow().scopes())
            .containsExactly(PermissionScope.GLOBAL);
        assertThat(catalog.allows(PermissionType.BODY_COMPOSITION_MANAGE, PermissionScope.BODY)).isTrue();
        assertThat(catalog.allows(PermissionType.FEES_MANAGE, PermissionScope.LOCAL)).isFalse();
    }

    @Test
    void validatorSeesEveryDifferenceBetweenYamlJavaAndDatabase() {
        List<String> java = Arrays.stream(PermissionType.values()).map(Enum::name).toList();

        assertThat(PermissionCatalogValidator.problems(java, java, java)).isEmpty();

        List<String> yamlWithoutOne = java.stream().filter(n -> !n.equals("FEES_READ")).toList();
        assertThat(PermissionCatalogValidator.problems(yamlWithoutOne, java, java))
            .singleElement().asString().contains("FEES_READ").contains("no entry in permissions.yml");

        List<String> yamlWithExtra = new java.util.ArrayList<>(java);
        yamlWithExtra.add("NEW_ONE");
        assertThat(PermissionCatalogValidator.problems(yamlWithExtra, java, java))
            .singleElement().asString().contains("NEW_ONE").contains("not in the Java enum");

        assertThat(PermissionCatalogValidator.problems(java, java, yamlWithoutOne))
            .singleElement().asString().contains("FEES_READ").contains("not in the database enum");

        List<String> databaseWithExtra = new java.util.ArrayList<>(java);
        databaseWithExtra.add("ONLY_IN_DB");
        assertThat(PermissionCatalogValidator.problems(java, java, databaseWithExtra))
            .singleElement().asString().contains("ONLY_IN_DB").contains("not in the Java enum");
    }

    @Test
    void malformedCataloguesStopTheApplicationWithTheBrokenEntryNamed() {
        assertThat(new YamlPermissionCatalog(yaml(GOOD)).all()).hasSize(1);

        assertBroken(GOOD.replace("FEES_READ", "NO_SUCH_PERMISSION"), "NO_SUCH_PERMISSION");
        assertBroken(GOOD.replace("group: G", "group: X"), "unknown group X");
        assertBroken(GOOD.replace("[LOCAL, GLOBAL]", "[LOCAL, MOON]"), "unknown scope MOON");
        assertBroken(GOOD.replace("[LOCAL, GLOBAL]", "[]"), "allows no scope");
        assertBroken(GOOD.replace("fees.read", "FeesRead"), "shortcut");
        assertBroken(GOOD.replace("sensitive: false", "sensitive: maybe"), "sensitive");
        assertBroken(GOOD.replace("name: { pl: \"A\", en: \"A\" }", "name: { pl: \"A\" }"), "'en'");
        assertBroken(GOOD + "  - " + GOOD.substring(GOOD.indexOf("code: FEES_READ")), "defined twice");
    }

    private static void assertBroken(String yaml, String fragment) {
        assertThatThrownBy(() -> new YamlPermissionCatalog(yaml(yaml)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("permissions.yml")
            .hasMessageContaining(fragment);
    }

    private static ByteArrayInputStream yaml(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
