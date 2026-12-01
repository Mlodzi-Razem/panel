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

package org.mlodzirazem.panel.services.panelapi.notifications;

/**
 * What a member can switch on or off. A mandatory category (statutory deadlines of the recruitment, decisions about the
 * recipient) cannot be switched off in the Panel channel. The defaults are the starting point of a member who has not
 * chosen anything.
 */
public enum NotificationCategory {
    RECRUITMENT_DEADLINES("Terminy rekrutacji", true, DeliveryMode.INSTANT, DeliveryMode.INSTANT),
    RECRUITMENT("Sprawy rekrutacyjne", false, DeliveryMode.INSTANT, DeliveryMode.DIGEST),
    MANDATES_PERSONAL("Twoje mandaty", true, DeliveryMode.INSTANT, DeliveryMode.INSTANT),
    ORGAN_COMPOSITION("Skład Twojego organu", false, DeliveryMode.OFF, DeliveryMode.DIGEST),
    FEES("Twoje składki", false, DeliveryMode.OFF, DeliveryMode.DIGEST),
    FEES_SUMMARY("Podsumowanie składek okręgu", false, DeliveryMode.OFF, DeliveryMode.DIGEST),
    ANNOUNCEMENTS("Ogłoszenia", false, DeliveryMode.OFF, DeliveryMode.DIGEST),
    GOOGLE_SYNC("Błędy synchronizacji z Google", false, DeliveryMode.INSTANT, DeliveryMode.DIGEST),
    MENTIONS("Wzmianki", false, DeliveryMode.INSTANT, DeliveryMode.DIGEST);

    private final String label;
    private final boolean mandatory;
    private final DeliveryMode chatDefault;
    private final DeliveryMode emailDefault;

    NotificationCategory(String label, boolean mandatory, DeliveryMode chatDefault, DeliveryMode emailDefault) {
        this.label = label;
        this.mandatory = mandatory;
        this.chatDefault = chatDefault;
        this.emailDefault = emailDefault;
    }

    public String label() {
        return label;
    }

    public boolean mandatory() {
        return mandatory;
    }

    /** The mode used when the member has not chosen one. The panel channel is on for everybody. */
    public DeliveryMode defaultMode(NotificationChannel channel) {
        return switch (channel) {
            case PANEL -> DeliveryMode.INSTANT;
            case CHAT -> chatDefault;
            case EMAIL -> emailDefault;
        };
    }
}
