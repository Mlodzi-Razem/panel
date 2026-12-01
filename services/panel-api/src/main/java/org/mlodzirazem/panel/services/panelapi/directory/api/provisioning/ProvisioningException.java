package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

import java.time.Duration;

public class ProvisioningException extends RuntimeException {
    private final ProvisioningErrorCode code;
    private final @Nullable Duration retryAfter;

    public ProvisioningException(ProvisioningErrorCode code) {
        this(code, null);
    }

    public ProvisioningException(ProvisioningErrorCode code, @Nullable Duration retryAfter) {
        super(code.name(), null, false, false);
        this.code = code;
        this.retryAfter = retryAfter;
    }

    public ProvisioningErrorCode code() {
        return code;
    }

    public @Nullable Duration retryAfter() {
        return retryAfter;
    }

    public boolean transientFailure() {
        return code.retryable();
    }
}
