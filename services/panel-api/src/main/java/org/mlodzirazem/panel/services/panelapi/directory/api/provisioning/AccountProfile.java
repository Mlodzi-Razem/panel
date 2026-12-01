package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

public record AccountProfile(
    String accountNumber,
    @Nullable String employeeId,
    String givenName,
    String surname,
    String displayName,
    @Nullable String department,
    @Nullable String mail
) {
    @Override
    public String toString() {
        return "AccountProfile[accountNumber=" + accountNumber + ']';
    }
}
