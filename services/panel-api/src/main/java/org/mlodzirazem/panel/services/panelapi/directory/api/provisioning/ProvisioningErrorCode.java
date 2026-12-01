package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

public enum ProvisioningErrorCode {
    PROVISIONING_DISABLED(false),
    GRAPH_PERMISSIONS_TOO_BROAD(false),
    ACTION_NOT_PERMITTED(false),
    TASK_NOT_RETRYABLE(false),

    HOLD_DESTRUCTIVE_DISABLED(false),
    HOLD_DESTRUCTIVE_LIMIT(false),
    HOLD_STALE(false),

    SUBJECT_NOT_FOUND(false),
    PROFILE_INCOMPLETE(false),
    PRECONDITION_FAILED(false),
    GROUP_MAPPING_NOT_FOUND(false),

    ACCOUNT_NOT_REGISTERED(false),
    ACCOUNT_ALREADY_REGISTERED(false),
    ACCOUNT_NOT_MANAGED(false),
    ACCOUNT_DISABLED(false),
    ADOPTION_NO_MATCH(false),
    UPN_CONFLICT(false),
    MEMBER_NUMBER_TAKEN_IN_ENTRA(false),
    GROUP_NOT_MANAGEABLE(false),
    LICENSE_UNAVAILABLE(false),

    GRAPH_THROTTLED(true),
    GRAPH_UNAVAILABLE(true),
    GRAPH_FORBIDDEN(true),
    GRAPH_NOT_FOUND(false),
    GRAPH_REJECTED(false),
    ATTEMPTS_EXHAUSTED(false),
    INTERNAL(false);

    private final boolean retryable;

    ProvisioningErrorCode(boolean retryable) {
        this.retryable = retryable;
    }

    public boolean retryable() {
        return retryable;
    }
}
