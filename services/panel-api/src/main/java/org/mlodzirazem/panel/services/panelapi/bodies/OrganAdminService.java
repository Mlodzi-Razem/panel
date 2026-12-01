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

package org.mlodzirazem.panel.services.panelapi.bodies;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyCardinality;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;

import java.util.List;

public interface OrganAdminService {
    List<KindSummary> kinds();

    KindDetail kind(long kindId);

    KindDetail createKind(NewKind newKind);

    KindDetail updateKind(long kindId, @Nullable String name, @Nullable BodyCardinality cardinality);

    KindDetail archiveKind(long kindId);

    KindDetail restoreKind(long kindId);

    KindDetail addFunction(long kindId, String name);

    KindDetail renameFunction(long functionId, String name);

    KindDetail archiveFunction(long functionId);

    KindDetail restoreFunction(long functionId);

    Matrix matrix(long kindId);

    MatrixPreview updateMatrix(long kindId, List<CellChange> changes, boolean dryRun);

    record NewKind(
        String name,
        BodyScope scope,
        BodyCardinality cardinality,
        List<String> functions,
        @Nullable Long copyPermissionsFromKindId
    ) {
    }

    record KindSummary(
        long id,
        String name,
        BodyKind kind,
        BodyScope scope,
        BodyCardinality cardinality,
        boolean statutory,
        boolean archived,
        long organCount,
        int functionCount
    ) {
    }

    record FunctionView(
        long id,
        String name,
        @Nullable String code,
        boolean isDefault,
        boolean archived,
        long currentHolders
    ) {
    }

    record KindDetail(
        KindSummary summary,
        @Nullable Long parentTemplateId,
        List<FunctionView> functions,
        @Nullable String archiveBlocker
    ) {
    }

    record MatrixCell(long functionId, PermissionType permission, PermissionScope scope) {
    }

    record Matrix(long kindId, List<FunctionView> functions, List<MatrixCell> cells) {
    }

    record CellChange(long functionId, PermissionType permission, @Nullable PermissionScope scope) {
    }

    record MatrixChange(
        long functionId,
        PermissionType permission,
        @Nullable PermissionScope from,
        @Nullable PermissionScope to
    ) {
    }

    record MatrixPreview(boolean applied, List<MatrixChange> changes, long affectedMembers) {
    }
}
