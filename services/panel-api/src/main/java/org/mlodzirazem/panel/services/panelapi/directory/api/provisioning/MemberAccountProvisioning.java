package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import java.util.List;
import java.util.Optional;

public interface MemberAccountProvisioning {
    boolean enabled();

    ProvisioningTicket enqueue(ProvisioningRequest request);

    Optional<ProvisioningTaskView> task(long taskId);

    ProvisioningTaskView retry(long taskId);

    ProvisioningTaskView release(long taskId);

    AccountState accountState(AccountSubject subject);

    TemporaryAccessPass issueTemporaryAccessPass(long accountId);

    GroupCheck checkGroup(String groupObjectId);

    List<DirectoryGroupMember> groupMembers(String groupObjectId);

    AddressAvailability addressAvailability(String address);
}
