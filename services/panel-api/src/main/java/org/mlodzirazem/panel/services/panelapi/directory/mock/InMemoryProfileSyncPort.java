/*
 * Copyright (C) 2026 Stowarzyszenie Młodzi Razem
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.mlodzirazem.panel.services.panelapi.directory.mock;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-process stand-in for the directory's business cards and buildings (dev and tests; selected with
 * {@code panel.google.profile-sync.provider=memory}). It counts its writes, so a test can prove that an unchanged card
 * is not written again. An unknown address reads as an empty card and is created on its first write.
 */
@Component
@ConditionalOnProperty(name = "panel.google.profile-sync.provider", havingValue = "memory")
@EnableConfigurationProperties(ProfileSyncProperties.class)
public class InMemoryProfileSyncPort implements ProfileSyncPort {
    private final ProfileSyncProperties properties;
    private final Map<String, RemoteProfile> users = new ConcurrentHashMap<>();
    private final Map<String, String> buildings = new ConcurrentHashMap<>();
    private final AtomicInteger userWrites = new AtomicInteger();
    private final AtomicInteger buildingWrites = new AtomicInteger();

    public InMemoryProfileSyncPort(ProfileSyncProperties properties) {
        this.properties = properties;
    }

    @Override
    public Mode mode() {
        if (!properties.enabled()) {
            return Mode.DISABLED;
        }

        return properties.dryRun() ? Mode.DRY_RUN : Mode.LIVE;
    }

    @Override
    public Optional<RemoteProfile> read(String email) {
        // Every address "exists" in the stand-in, with an empty card until the first write.
        return Optional.of(users.getOrDefault(email.toLowerCase(java.util.Locale.ROOT), new RemoteProfile("", "", null, null)));
    }

    @Override
    public boolean write(String email, String title, String department, @Nullable String buildingId) {
        if (mode() != Mode.LIVE) {
            throw new ProfileSyncException("WRITES_DISABLED");
        }

        String key = email.toLowerCase(java.util.Locale.ROOT);
        RemoteProfile before = users.getOrDefault(key, new RemoteProfile("", "", null, null));
        String building = buildingId != null ? buildingId : before.buildingId();
        RemoteProfile after = new RemoteProfile(title, department, building, before.photoUrl());

        if (after.equals(before)) {
            return false;
        }

        users.put(key, after);
        userWrites.incrementAndGet();
        return true;
    }

    @Override
    public boolean ensureBuilding(String buildingId, String name, boolean apply) {
        if (name.equals(buildings.get(buildingId))) {
            return false;
        }

        if (apply && mode() == Mode.LIVE) {
            buildings.put(buildingId, name);
            buildingWrites.incrementAndGet();
        }

        return true;
    }

    /** Test helper: puts a user as Google would hold it. */
    public void seed(String email, RemoteProfile profile) {
        users.put(email.toLowerCase(java.util.Locale.ROOT), profile);
    }

    public Map<String, String> buildings() {
        return Map.copyOf(buildings);
    }

    public int userWrites() {
        return userWrites.get();
    }

    public int buildingWrites() {
        return buildingWrites.get();
    }
}
