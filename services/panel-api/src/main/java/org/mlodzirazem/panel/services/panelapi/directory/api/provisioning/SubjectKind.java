package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

public enum SubjectKind {
    MEMBER,
    CANDIDATE;

    public static SubjectKind of(AccountSubject subject) {
        return subject instanceof AccountSubject.Member ? MEMBER : CANDIDATE;
    }

    public AccountSubject subject(long id) {
        return this == MEMBER ? new AccountSubject.Member(id) : new AccountSubject.Candidate(id);
    }
}
