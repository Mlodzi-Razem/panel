package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

public record AccountProvisioningFinished(
    long taskId,
    ProvisioningOperation operation,
    SubjectKind subjectKind,
    long subjectId,
    boolean succeeded,
    @Nullable ProvisioningErrorCode errorCode,
    @Nullable Long accountId,
    @Nullable Long mappingId,
    @Nullable Long occurrenceId
) {
    public AccountSubject subject() {
        return subjectKind.subject(subjectId);
    }
}
