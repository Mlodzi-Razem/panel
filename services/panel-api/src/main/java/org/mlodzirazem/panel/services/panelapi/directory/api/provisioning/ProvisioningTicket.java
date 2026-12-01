package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

public record ProvisioningTicket(Dispatch dispatch, long taskId, ProvisioningTaskState state) {
    public enum Dispatch {
        ENQUEUED,
        DEDUPLICATED
    }
}
