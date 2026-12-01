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

-- Package C (KOM): the notification centre.
--
-- notifications: what a member is told. Rows are append-only: the only thing that changes is read_at (once, from NULL),
--   enforced by a trigger. The text is never stored: the row keeps a template key and parameters that carry no personal
--   data (object numbers, counts, dates, organ names, error codes); the title is rendered when the row is read.
--   dedup_key = recipient | kind | object | period (a day unless the source chooses another), UNIQUE.
--   Rows go away with the member (ON DELETE CASCADE) and after the retention period (nightly job, 180 days by default).
-- notification_deliveries: the outward channels (Chat, e-mail) of one notification; operational state, not history.
--   The panel channel needs no row: the notification itself is it. The error is stored as a code only.
-- notification_preferences: member x category x channel; a missing row means the default of the category.
-- notification_chat_spaces: the direct-message space of the Panel MR Chat app with a member (cache of spaces.setup).
-- notification_organ_posts: events of an organ posted into the Chat space bound to it (purpose ANNOUNCEMENTS); like a
--   delivery, operational state with a retry schedule and an error code.

CREATE SEQUENCE seq_notifications_id;

CREATE TABLE notifications
(
    id                  BIGINT      NOT NULL DEFAULT nextval('seq_notifications_id') PRIMARY KEY,
    recipient_member_id BIGINT      NOT NULL REFERENCES members (id) ON DELETE CASCADE,
    category            TEXT        NOT NULL,
    kind                TEXT        NOT NULL,
    object_type         TEXT        NOT NULL,
    object_id           BIGINT,
    template_key        TEXT        NOT NULL,
    params              JSONB       NOT NULL DEFAULT '{}'::jsonb,
    link_path           TEXT        NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at             TIMESTAMPTZ,
    dedup_key           TEXT        NOT NULL,
    CONSTRAINT notifications_dedup_key_uq UNIQUE (dedup_key),
    CONSTRAINT notifications_link_chk CHECK (link_path LIKE '/%' AND char_length(link_path) <= 300),
    CONSTRAINT notifications_dedup_chk CHECK (char_length(dedup_key) <= 300)
);

CREATE INDEX notifications_recipient_idx ON notifications (recipient_member_id, id DESC);
CREATE INDEX notifications_unread_idx ON notifications (recipient_member_id) WHERE read_at IS NULL;
CREATE INDEX notifications_created_idx ON notifications (created_at);

CREATE FUNCTION notifications_append_only() RETURNS trigger AS
$$
BEGIN
    IF (OLD.id, OLD.recipient_member_id, OLD.category, OLD.kind, OLD.object_type, OLD.object_id, OLD.template_key,
        OLD.params, OLD.link_path, OLD.created_at, OLD.dedup_key)
        IS DISTINCT FROM
       (NEW.id, NEW.recipient_member_id, NEW.category, NEW.kind, NEW.object_type, NEW.object_id, NEW.template_key,
        NEW.params, NEW.link_path, NEW.created_at, NEW.dedup_key)
    THEN
        RAISE EXCEPTION 'notifications are append-only: only read_at changes' USING ERRCODE = '23514';
    END IF;

    IF OLD.read_at IS NOT NULL AND NEW.read_at IS DISTINCT FROM OLD.read_at THEN
        RAISE EXCEPTION 'a notification is marked as read once' USING ERRCODE = '23514';
    END IF;

    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER notifications_append_only_trg BEFORE UPDATE ON notifications
    FOR EACH ROW EXECUTE FUNCTION notifications_append_only();

CREATE SEQUENCE seq_notification_deliveries_id;

CREATE TABLE notification_deliveries
(
    id              BIGINT      NOT NULL DEFAULT nextval('seq_notification_deliveries_id') PRIMARY KEY,
    notification_id BIGINT      NOT NULL REFERENCES notifications (id) ON DELETE CASCADE,
    channel         TEXT        NOT NULL,
    mode            TEXT        NOT NULL DEFAULT 'INSTANT',
    status          TEXT        NOT NULL DEFAULT 'PENDING',
    attempts        INTEGER     NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    error_code      TEXT,
    sent_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT notification_deliveries_channel_chk CHECK (channel IN ('CHAT', 'EMAIL')),
    CONSTRAINT notification_deliveries_mode_chk CHECK (mode IN ('INSTANT', 'DIGEST')),
    CONSTRAINT notification_deliveries_status_chk CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT notification_deliveries_error_chk CHECK (error_code IS NULL OR error_code ~ '^[A-Z0-9_]{1,64}$'),
    CONSTRAINT notification_deliveries_uq UNIQUE (notification_id, channel)
);

CREATE INDEX notification_deliveries_due_idx ON notification_deliveries (next_attempt_at) WHERE status = 'PENDING';

CREATE TABLE notification_preferences
(
    member_id  BIGINT      NOT NULL REFERENCES members (id) ON DELETE CASCADE,
    category   TEXT        NOT NULL,
    channel    TEXT        NOT NULL,
    mode       TEXT        NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (member_id, category, channel),
    CONSTRAINT notification_preferences_channel_chk CHECK (channel IN ('PANEL', 'CHAT', 'EMAIL')),
    CONSTRAINT notification_preferences_mode_chk CHECK (mode IN ('OFF', 'INSTANT', 'DIGEST')),
    CONSTRAINT notification_preferences_digest_chk CHECK (mode <> 'DIGEST' OR channel = 'EMAIL')
);

CREATE TABLE notification_chat_spaces
(
    member_id  BIGINT      NOT NULL PRIMARY KEY REFERENCES members (id) ON DELETE CASCADE,
    space_name TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE SEQUENCE seq_notification_organ_posts_id;

CREATE TABLE notification_organ_posts
(
    id              BIGINT      NOT NULL DEFAULT nextval('seq_notification_organ_posts_id') PRIMARY KEY,
    body_id         BIGINT      REFERENCES bodies (id) ON DELETE CASCADE,
    district_id     BIGINT      REFERENCES bodies (id) ON DELETE CASCADE,
    kind            TEXT        NOT NULL,
    object_id       BIGINT,
    params          JSONB       NOT NULL DEFAULT '{}'::jsonb,
    link_path       TEXT        NOT NULL,
    dedup_key       TEXT        NOT NULL,
    status          TEXT        NOT NULL DEFAULT 'PENDING',
    attempts        INTEGER     NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    error_code      TEXT,
    sent_at         TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT notification_organ_posts_dedup_uq UNIQUE (dedup_key),
    CONSTRAINT notification_organ_posts_owner_chk CHECK (body_id IS NOT NULL OR district_id IS NOT NULL),
    CONSTRAINT notification_organ_posts_status_chk CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'SKIPPED')),
    CONSTRAINT notification_organ_posts_error_chk CHECK (error_code IS NULL OR error_code ~ '^[A-Z0-9_]{1,64}$')
);

CREATE INDEX notification_organ_posts_due_idx ON notification_organ_posts (next_attempt_at) WHERE status = 'PENDING';
