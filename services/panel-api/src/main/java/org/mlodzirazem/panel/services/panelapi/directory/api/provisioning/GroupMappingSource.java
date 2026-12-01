package org.mlodzirazem.panel.services.panelapi.directory.api.provisioning;

import java.util.Optional;

public interface GroupMappingSource {
    Optional<GroupMapping> mapping(long mappingId);

    record GroupMapping(String groupObjectId, boolean active) {
    }
}
