package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

import java.time.Instant;

public record ProvisioningTaskView(
    long id,
    ProvisioningOperation operation,
    AccountSubject subject,
    @Nullable Long mappingId,
    @Nullable Long occurrenceId,
    ProvisioningTaskState state,
    int attempts,
    Instant nextAttemptAt,
    @Nullable ProvisioningErrorCode errorCode,
    Instant createdAt,
    @Nullable Instant finishedAt
) {
}
