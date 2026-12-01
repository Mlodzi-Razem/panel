package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import java.time.Instant;
import java.util.Arrays;

public final class TemporaryAccessPass implements AutoCloseable {
    private final char[] value;
    private final Instant expiresAt;
    private final boolean usableOnce;
    private boolean destroyed;

    public TemporaryAccessPass(char[] value, Instant expiresAt, boolean usableOnce) {
        this.value = value.clone();
        this.expiresAt = expiresAt;
        this.usableOnce = usableOnce;
    }

    public String reveal() {
        if (destroyed) {
            throw new IllegalStateException("The Temporary Access Pass was destroyed");
        }
        return new String(value);
    }

    public Instant expiresAt() {
        return expiresAt;
    }

    public boolean usableOnce() {
        return usableOnce;
    }

    public void destroy() {
        Arrays.fill(value, '\0');
        destroyed = true;
    }

    @Override
    public void close() {
        destroy();
    }

    @Override
    public String toString() {
        return "TemporaryAccessPass[redacted]";
    }
}
