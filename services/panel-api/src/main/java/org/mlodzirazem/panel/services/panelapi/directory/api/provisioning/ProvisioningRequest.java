package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

public sealed interface ProvisioningRequest {
    ProvisioningOperation operation();

    AccountSubject subject();

    default @Nullable Long mappingIdOrNull() {
        return null;
    }

    default @Nullable Long occurrenceIdOrNull() {
        return null;
    }

    record CreateTrialAccount(long caseId) implements ProvisioningRequest {
        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.CREATE_TRIAL_ACCOUNT;
        }

        @Override
        public AccountSubject subject() {
            return new AccountSubject.Candidate(caseId);
        }
    }

    record ConvertTrialToMember(long caseId, long memberId) implements ProvisioningRequest {
        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.CONVERT_TRIAL_TO_MEMBER;
        }

        @Override
        public AccountSubject subject() {
            return new AccountSubject.Member(memberId);
        }
    }

    record CreateMemberAccount(long memberId) implements ProvisioningRequest {
        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.CREATE_MEMBER_ACCOUNT;
        }

        @Override
        public AccountSubject subject() {
            return new AccountSubject.Member(memberId);
        }
    }

    record AdoptMemberAccount(long memberId) implements ProvisioningRequest {
        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.ADOPT_MEMBER_ACCOUNT;
        }

        @Override
        public AccountSubject subject() {
            return new AccountSubject.Member(memberId);
        }
    }

    record DisableAccount(AccountSubject subject, long occurrenceId) implements ProvisioningRequest {
        public DisableAccount {
            Objects.requireNonNull(subject);
        }

        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.DISABLE_ACCOUNT;
        }

        @Override
        public Long occurrenceIdOrNull() {
            return occurrenceId;
        }
    }

    record EnableAccount(AccountSubject subject, long occurrenceId) implements ProvisioningRequest {
        public EnableAccount {
            Objects.requireNonNull(subject);
        }

        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.ENABLE_ACCOUNT;
        }

        @Override
        public Long occurrenceIdOrNull() {
            return occurrenceId;
        }
    }

    record DeleteTrialAccount(long caseId) implements ProvisioningRequest {
        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.DELETE_ACCOUNT;
        }

        @Override
        public AccountSubject subject() {
            return new AccountSubject.Candidate(caseId);
        }
    }

    record AddGroupMember(long memberId, long mappingId, long occurrenceId) implements ProvisioningRequest {
        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.ADD_GROUP_MEMBER;
        }

        @Override
        public AccountSubject subject() {
            return new AccountSubject.Member(memberId);
        }

        @Override
        public Long mappingIdOrNull() {
            return mappingId;
        }

        @Override
        public Long occurrenceIdOrNull() {
            return occurrenceId;
        }
    }

    record RemoveGroupMember(long memberId, long mappingId, long occurrenceId) implements ProvisioningRequest {
        @Override
        public ProvisioningOperation operation() {
            return ProvisioningOperation.REMOVE_GROUP_MEMBER;
        }

        @Override
        public AccountSubject subject() {
            return new AccountSubject.Member(memberId);
        }

        @Override
        public Long mappingIdOrNull() {
            return mappingId;
        }

        @Override
        public Long occurrenceIdOrNull() {
            return occurrenceId;
        }
    }
}
