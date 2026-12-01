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

package org.mlodzirazem.panel.services.panelapi.profilecard;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.bodies.BodyMembershipService;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncPort;
import org.mlodzirazem.panel.services.panelapi.directory.sync.ProfileSyncProperties;
import org.mlodzirazem.panel.services.panelapi.members.AffiliationService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberRepository;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Computes the business card and the directory target of a member from the register: active mandates (the same source
 * as the function history), the primary district and the office derived from it. Nothing here talks to Google except
 * the optional photo lookup, which fails soft.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(ProfileSyncProperties.class)
public class ProfileCardService {
    private static final String ELLIPSIS = "…";

    private final TMemberRepository members;
    private final BodyMembershipService memberships;
    private final AffiliationService affiliations;
    private final ProfileSyncPort directory;
    private final ProfileSyncProperties properties;

    @Transactional(readOnly = true)
    public ProfileCard card(long memberId) {
        TMember member = members.findById(memberId).orElseThrow(() -> new NotFoundException("Member", memberId));
        List<TBodyMembership> active = sorted(memberships.activeOf(memberId));
        TBody district = affiliations.primaryDistrict(memberId).orElse(null);
        List<ProfileCard.Function> functions = active.stream().map(bm -> new ProfileCard.Function(bm.getBody().getId(),
            bm.getBody().getName(), bm.getMemberType().getName(), bm.getValidFrom(), bm.getValidTo())).toList();
        String email = blankToNull(member.getDomainEmail());

        return new ProfileCard(memberId, displayName(member), blankToNull(member.getPronouns()), blankToNull(member.getMemberId()),
            email, district == null ? null : new ProfileCard.District(district.getId(), district.getName()),
            district == null ? null : new ProfileCard.Office(buildingId(district.getId()), district.getName()),
            functions, title(active), email == null ? null : photo(email));
    }

    /** The directory target of the member, empty when the member has no work address (nothing to mirror to). */
    @Transactional(readOnly = true)
    Optional<ProfileTarget> target(long memberId) {
        TMember member = members.findById(memberId).orElse(null);

        if (member == null || blankToNull(member.getDomainEmail()) == null) {
            return Optional.empty();
        }

        TBody district = affiliations.primaryDistrict(memberId).orElse(null);

        return Optional.of(new ProfileTarget(memberId, blankToNull(member.getMemberId()),
            member.getDomainEmail().strip().toLowerCase(Locale.ROOT), title(sorted(memberships.activeOf(memberId))),
            district == null ? "" : district.getName(), district == null ? null : district.getId(),
            district == null ? null : buildingId(district.getId())));
    }

    String buildingId(long districtId) {
        return properties.buildingPrefix() + districtId;
    }

    /** Functions joined with the configured separator; a member without one gets the member title; cut to the limit. */
    String title(List<TBodyMembership> active) {
        LinkedHashSet<String> labels = new LinkedHashSet<>();
        active.forEach(bm -> labels.add(bm.getMemberType().getName().strip() + " " + bm.getBody().getName().strip()));

        return limit(labels.isEmpty() ? properties.memberTitle() : String.join(properties.titleSeparator(), labels));
    }

    String limit(String title) {
        int max = Math.max(properties.maxTitleLength(), 2);

        return title.length() <= max ? title : title.substring(0, max - 1).stripTrailing() + ELLIPSIS;
    }

    private static List<TBodyMembership> sorted(List<TBodyMembership> active) {
        return active.stream().sorted(Comparator.comparing(TBodyMembership::getValidFrom)
            .thenComparing(TBodyMembership::getId)).toList();
    }

    private @Nullable String photo(String email) {
        try {
            if (directory.mode() == ProfileSyncPort.Mode.DISABLED) {
                return null;
            }

            return directory.read(email).map(ProfileSyncPort.RemoteProfile::photoUrl).orElse(null);
        } catch (RuntimeException e) {
            log.debug("Profile photo lookup failed: {}", e.getClass().getSimpleName());
            return null;
        }
    }

    private static String displayName(TMember member) {
        String preferred = member.getPreferredName();

        return preferred != null && !preferred.isBlank() ? preferred
            : (member.getPreferredNameFirst() + " " + member.getPreferredNameLast()).strip();
    }

    private static @Nullable String blankToNull(@Nullable String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
