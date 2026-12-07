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

package org.mlodzirazem.panel.services.panelapi.recruitment.reminders;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest;
import org.mlodzirazem.panel.services.panelapi.notifications.OrganPost;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.mlodzirazem.panel.services.panelapi.recruitment.DeclarationScanUploaded;
import org.mlodzirazem.panel.services.panelapi.recruitment.RecruitmentCaseStatusChanged;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
class RecruitmentNotificationSource {
    private final NotificationPublisher notifications;

    @EventListener
    void onStatusChanged(RecruitmentCaseStatusChanged event) {
        try {
            Audience zo = Audience.WithPermission.districtBoard(PermissionType.RECRUITMENT_MANAGE, event.districtBodyId());
            Audience zk = new Audience.WithPermission(PermissionType.RECRUITMENT_APPROVE, null);

            switch (event.to()) {
                case NEW -> {
                    tell(NotificationKind.RECRUITMENT_NEW_CASE, zo, event);
                    notifications.postToOrganSpace(OrganPost.ofDistrict(NotificationKind.RECRUITMENT_NEW_CASE,
                        event.districtBodyId(), event.caseId(), Map.of("number", Long.toString(event.caseId()))));
                }
                case DECLARATION_RECEIVED -> tell(NotificationKind.RECRUITMENT_DECLARATION_RECEIVED, zo, event);
                case ZO_RECOMMENDED -> tell(NotificationKind.RECRUITMENT_ZO_RECOMMENDATION, zk, event);
                case ZK_VOTING -> tell(NotificationKind.RECRUITMENT_ZK_VOTING, zk, event);
                case ACCEPTED, REJECTED -> {
                    tell(NotificationKind.RECRUITMENT_CLOSED, zo, event);
                    tell(NotificationKind.RECRUITMENT_CLOSED, zk, event);
                }
                default -> {
                }
            }
        } catch (RuntimeException e) {
            log.warn("recruitment notification for case {} failed: {}", event.caseId(), e.getClass().getSimpleName());
        }
    }

    @EventListener
    void onScanUploaded(DeclarationScanUploaded event) {
        try {
            Audience zo = Audience.WithPermission.districtBoard(PermissionType.RECRUITMENT_MANAGE, event.districtBodyId());

            notifications.publish(new NotificationRequest(NotificationKind.RECRUITMENT_DECLARATION_SCAN_UPLOADED, zo,
                event.caseId(), Map.of("number", Long.toString(event.caseId())),
                Long.toString(event.submissionId())));
        } catch (RuntimeException e) {
            log.warn("declaration scan notification for case {} failed: {}", event.caseId(),
                e.getClass().getSimpleName());
        }
    }

    private void tell(NotificationKind kind, Audience audience, RecruitmentCaseStatusChanged event) {
        notifications.publish(new NotificationRequest(kind, audience, event.caseId(),
            Map.of("number", Long.toString(event.caseId()))));
    }
}
