package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

public record DirectoryGroupMember(
    String objectId,
    @Nullable Long accountId,
    @Nullable Long memberId,
    boolean member,
    boolean owner
) {
}
