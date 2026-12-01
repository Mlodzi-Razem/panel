package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

public sealed interface AccountSubject {
    long id();

    record Member(long id) implements AccountSubject {
    }

    record Candidate(long id) implements AccountSubject {
    }
}
