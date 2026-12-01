package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

public enum ProvisioningTaskState {
    PENDING,
    RUNNING,
    HELD,
    DONE,
    FAILED,
    SUPERSEDED;

    public boolean open() {
        return this == PENDING || this == RUNNING || this == HELD;
    }
}
