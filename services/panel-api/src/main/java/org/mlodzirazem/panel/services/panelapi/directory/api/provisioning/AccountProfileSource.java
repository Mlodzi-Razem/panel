package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import java.util.Optional;

public interface AccountProfileSource {
    boolean supports(Class<? extends AccountSubject> subjectKind);

    Optional<AccountProfile> profile(AccountSubject subject);
}
