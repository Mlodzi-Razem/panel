package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import org.jspecify.annotations.Nullable;

public enum ProvisioningOperation {
    CREATE_TRIAL_ACCOUNT(false),
    CONVERT_TRIAL_TO_MEMBER(false),
    CREATE_MEMBER_ACCOUNT(false),
    ADOPT_MEMBER_ACCOUNT(false),
    DISABLE_ACCOUNT(true),
    ENABLE_ACCOUNT(false),
    DELETE_ACCOUNT(true),
    ADD_GROUP_MEMBER(false),
    REMOVE_GROUP_MEMBER(true);

    private final boolean destructive;

    ProvisioningOperation(boolean destructive) {
        this.destructive = destructive;
    }

    public boolean destructive() {
        return destructive;
    }

    public boolean groupOperation() {
        return this == ADD_GROUP_MEMBER || this == REMOVE_GROUP_MEMBER;
    }

    public @Nullable ProvisioningOperation opposite() {
        return switch (this) {
            case DISABLE_ACCOUNT -> ENABLE_ACCOUNT;
            case ENABLE_ACCOUNT -> DISABLE_ACCOUNT;
            case ADD_GROUP_MEMBER -> REMOVE_GROUP_MEMBER;
            case REMOVE_GROUP_MEMBER -> ADD_GROUP_MEMBER;
            default -> null;
        };
    }
}
