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

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.members.PermissionCatalog;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Start-up check: {@code permissions.yml}, the Java enum {@link PermissionType} and the PostgreSQL enum
 * {@code permission_type} must name exactly the same permissions. A permission added in only one of the three places
 * would be invisible in the matrix or impossible to store, so the application refuses to start and says which.
 */
@Component
@Order(0)
@RequiredArgsConstructor
class PermissionCatalogValidator implements ApplicationRunner {
    private final PermissionCatalog catalog;
    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        List<String> inDatabase = jdbc.queryForList(
            "SELECT e.enumlabel FROM pg_enum e JOIN pg_type t ON t.oid = e.enumtypid WHERE t.typname = 'permission_type'",
            String.class);

        List<String> problems = problems(
            catalog.all().stream().map(d -> d.code().name()).toList(),
            Arrays.stream(PermissionType.values()).map(Enum::name).toList(),
            inDatabase);

        if (!problems.isEmpty()) {
            throw new IllegalStateException("The permission catalogue is out of step with the code and the database: "
                + String.join("; ", problems) + ". Adding a permission needs the enum, a migration and an entry in "
                + YamlPermissionCatalog.RESOURCE + " (docs/adoc/features/permissions.adoc).");
        }
    }

    /** The differences between the three lists, empty when they are the same set. Pure, so it is unit-tested. */
    static List<String> problems(Collection<String> yaml, Collection<String> java, Collection<String> database) {
        List<String> problems = new java.util.ArrayList<>();

        report(problems, "has no entry in " + YamlPermissionCatalog.RESOURCE, java, yaml, "the Java enum");
        report(problems, "is in " + YamlPermissionCatalog.RESOURCE + " but not in the Java enum", yaml, java, null);
        report(problems, "is in the Java enum but not in the database enum permission_type", java, database, null);
        report(problems, "is in the database enum permission_type but not in the Java enum", database, java, null);

        return problems;
    }

    private static void report(List<String> problems, String what, Collection<String> from, Collection<String> in,
                               String origin) {
        Set<String> missing = new TreeSet<>(from);
        missing.removeAll(in);

        if (!missing.isEmpty()) {
            problems.add((origin == null ? "" : origin + ": ") + String.join(", ", missing) + " " + what);
        }
    }
}
