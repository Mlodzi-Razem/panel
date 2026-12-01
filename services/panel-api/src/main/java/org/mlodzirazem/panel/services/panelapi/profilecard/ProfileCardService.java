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
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembership;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyTemplate;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMemberRepository;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(ProfileSyncProperties.class)
public class ProfileCardService {
    private static final String ELLIPSIS = "…";
    private static final List<BodyKind> KIND_ORDER = List.of(BodyKind.NATIONAL_BOARD, BodyKind.NATIONAL_COUNCIL,
        BodyKind.PRESS_SPOKESPERSON, BodyKind.NATIONAL_IT_PROXY, BodyKind.PEER_COURT, BodyKind.AUDIT_COMMISSION,
        BodyKind.ELECTORAL_COMMISSION, BodyKind.TEAM, BodyKind.GENERAL_ASSEMBLY, BodyKind.DISTRICT_BOARD,
        BodyKind.DISTRICT_COMMISSIONER, BodyKind.LOCAL_CIRCLE, BodyKind.DISTRICT_ASSEMBLY, BodyKind.DISTRICT);
    private static final List<String> ROLE_ORDER = List.of("CHAIR", "PRESIDIUM_CO_CHAIR", "COORDINATOR", "VICE_CHAIR",
        "VICE_COORDINATOR", "SECRETARY", "TREASURER", "DISTRICT_TREASURER", "SPOKESPERSON", "PROXY");
    private static final Comparator<TBodyMembership> IMPORTANCE = Comparator
        .comparingInt((TBodyMembership bm) -> scopeRank(bm.getBody()))
        .thenComparingInt(bm -> kindRank(bm.getBody()))
        .thenComparingInt(bm -> roleRank(bm.getMemberType().getCode()))
        .thenComparing(TBodyMembership::getValidFrom)
        .thenComparing(TBodyMembership::getId);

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

    String title(List<TBodyMembership> active) {
        String label = active.stream().min(IMPORTANCE)
            .map(bm -> bm.getMemberType().getName().strip() + " " + bm.getBody().getName().strip())
            .orElse(properties.memberTitle());

        return limit(label);
    }

    String limit(String title) {
        int max = Math.max(properties.maxTitleLength(), 2);

        return title.length() <= max ? title : title.substring(0, max - 1).stripTrailing() + ELLIPSIS;
    }

    private static int scopeRank(TBody body) {
        TBodyTemplate template = body.getBodyTemplate();

        return template != null && template.getScope() == BodyScope.GLOBAL ? 0 : 1;
    }

    private static int kindRank(TBody body) {
        BodyKind kind = body.kind();
        int index = kind == null ? -1 : KIND_ORDER.indexOf(kind);

        return index < 0 ? KIND_ORDER.size() : index;
    }

    private static int roleRank(@Nullable String code) {
        int index = code == null ? -1 : ROLE_ORDER.indexOf(code);

        if (index >= 0) {
            return index;
        }

        return "MEMBER".equals(code) ? ROLE_ORDER.size() + 1 : ROLE_ORDER.size();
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
