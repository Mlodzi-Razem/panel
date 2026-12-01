package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

public record AccountState(
    AccountStatus status,
    @Nullable Long accountId,
    @Nullable AccountKind kind,
    @Nullable AccountOrigin origin,
    @Nullable String accountNumber,
    @Nullable ProvisioningOperation pendingOperation,
    @Nullable ProvisioningErrorCode lastError,
    @Nullable Instant updatedAt
) {
    public static AccountState none() {
        return new AccountState(AccountStatus.NONE, null, null, null, null, null, null, null);
    }

    public enum AccountKind {
        TRIAL,
        MEMBER
    }

    public enum AccountOrigin {
        CREATED,
        ADOPTED
    }
}
