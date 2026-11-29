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

-- START package (fork on Google Workspace): organ announcements on the start page and the "Kawiarnia Centralna"
-- community (Google Chat space) bookkeeping.
--
-- announcements: published by a member holding a mandate in the organ (or an admin). Rows are append-only: the only
-- allowed UPDATE is the one-time withdrawal (withdrawn_at / withdrawn_by_id); there is no DELETE.
-- chat_channel_bindings: which Chat space (or the Panel itself) stands for a community / organ / district / group.
--   The space is identified by its immutable resource name (spaces/...), never by its display name. Nothing is
--   hard-coded: "Kawiarnia Centralna" is the binding of the community chosen by panel.community.community-code.
-- chat_messages_archive: the Panel's copy of the messages (filled on every read, by the history import and by the
--   PANEL_NATIVE provider); the community view is always rendered from it, so a deleted space cannot break a page.
-- community_best_answers: the "best answer" mark of a question thread, kept in the Panel, not in Chat.

CREATE SEQUENCE seq_announcements_id;

CREATE TABLE announcements
(
    id              BIGINT       NOT NULL DEFAULT nextval('seq_announcements_id') PRIMARY KEY,
    body_id         BIGINT       NOT NULL REFERENCES bodies (id),
    title           TEXT         NOT NULL,
    content         TEXT,
    link_url        TEXT,
    urgent_until    DATE,
    published_by_id BIGINT       NOT NULL REFERENCES members (id),
    published_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    withdrawn_by_id BIGINT REFERENCES members (id),
    withdrawn_at    TIMESTAMPTZ,
    CONSTRAINT announcements_title_chk CHECK (btrim(title) <> '' AND char_length(title) <= 120),
    CONSTRAINT announcements_content_chk CHECK (content IS NULL OR char_length(content) <= 2000),
    CONSTRAINT announcements_link_chk CHECK (link_url IS NULL OR (char_length(link_url) <= 500
        AND link_url ~* '^https?://')),
    CONSTRAINT announcements_withdrawal_chk CHECK ((withdrawn_at IS NULL) = (withdrawn_by_id IS NULL))
);

CREATE INDEX announcements_published_idx ON announcements (published_at DESC, id DESC);
CREATE INDEX announcements_body_idx ON announcements (body_id);

CREATE FUNCTION announcements_append_only() RETURNS trigger AS
$$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'announcements are append-only: withdraw instead of deleting' USING ERRCODE = '23514';
    END IF;
    IF OLD.withdrawn_at IS NOT NULL THEN
        RAISE EXCEPTION 'announcement already withdrawn' USING ERRCODE = '23514';
    END IF;
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.body_id IS DISTINCT FROM OLD.body_id
        OR NEW.title IS DISTINCT FROM OLD.title OR NEW.content IS DISTINCT FROM OLD.content
        OR NEW.link_url IS DISTINCT FROM OLD.link_url OR NEW.urgent_until IS DISTINCT FROM OLD.urgent_until
        OR NEW.published_by_id IS DISTINCT FROM OLD.published_by_id
        OR NEW.published_at IS DISTINCT FROM OLD.published_at THEN
        RAISE EXCEPTION 'announcements are append-only: only the withdrawal can be written' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER announcements_append_only_trg BEFORE UPDATE OR DELETE ON announcements
    FOR EACH ROW EXECUTE FUNCTION announcements_append_only();

CREATE SEQUENCE seq_chat_channel_bindings_id;

CREATE TABLE chat_channel_bindings
(
    id                   BIGINT      NOT NULL DEFAULT nextval('seq_chat_channel_bindings_id') PRIMARY KEY,
    owner_kind           TEXT        NOT NULL,
    owner_ref            TEXT        NOT NULL,
    purpose              TEXT        NOT NULL DEFAULT 'GENERAL',
    provider             TEXT        NOT NULL,
    space_name           TEXT,
    display_name_cached  TEXT,
    membership_group     TEXT,
    drive_folder_url     TEXT,
    state                TEXT        NOT NULL DEFAULT 'ACTIVE',
    missing_since        TIMESTAMPTZ,
    last_seen_at         TIMESTAMPTZ,
    last_error_code      TEXT,
    created_by_id        BIGINT REFERENCES members (id),
    created_at           TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by_id        BIGINT REFERENCES members (id),
    updated_at           TIMESTAMPTZ,
    CONSTRAINT chat_bindings_owner_kind_chk CHECK (owner_kind IN ('COMMUNITY', 'BODY', 'DISTRICT', 'GROUP')),
    CONSTRAINT chat_bindings_purpose_chk CHECK (purpose IN ('GENERAL', 'ANNOUNCEMENTS')),
    CONSTRAINT chat_bindings_provider_chk CHECK (provider IN ('GOOGLE_CHAT', 'PANEL_NATIVE')),
    CONSTRAINT chat_bindings_state_chk CHECK (state IN ('ACTIVE', 'MISSING', 'ARCHIVED')),
    CONSTRAINT chat_bindings_space_name_chk CHECK (space_name IS NULL OR space_name ~ '^spaces/[A-Za-z0-9_-]+$'),
    CONSTRAINT chat_bindings_drive_chk CHECK (drive_folder_url IS NULL OR drive_folder_url ~* '^https://')
);

CREATE UNIQUE INDEX chat_bindings_owner_uq ON chat_channel_bindings (owner_kind, owner_ref, purpose)
    WHERE state <> 'ARCHIVED';

CREATE SEQUENCE seq_chat_messages_archive_id;

CREATE TABLE chat_messages_archive
(
    id               BIGINT      NOT NULL DEFAULT nextval('seq_chat_messages_archive_id') PRIMARY KEY,
    binding_id       BIGINT      NOT NULL REFERENCES chat_channel_bindings (id),
    message_name     TEXT        NOT NULL,
    thread_name      TEXT        NOT NULL,
    thread_start     BOOLEAN     NOT NULL,
    -- NULL after the member was anonymised (or for a message typed in Chat by someone the Panel cannot identify)
    author_member_id BIGINT REFERENCES members (id),
    author_label     TEXT,
    anonymized       BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at       TIMESTAMPTZ NOT NULL,
    text             TEXT        NOT NULL,
    post_kind        TEXT,
    topic            TEXT,
    reaction_count   INTEGER     NOT NULL DEFAULT 0,
    synced_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at       TIMESTAMPTZ,
    CONSTRAINT chat_archive_message_uq UNIQUE (binding_id, message_name)
);

CREATE INDEX chat_archive_thread_idx ON chat_messages_archive (binding_id, thread_name);
CREATE INDEX chat_archive_author_idx ON chat_messages_archive (author_member_id) WHERE author_member_id IS NOT NULL;

CREATE TABLE community_best_answers
(
    thread_id    TEXT        NOT NULL PRIMARY KEY,
    reply_id     TEXT        NOT NULL,
    marked_by_id BIGINT      NOT NULL REFERENCES members (id),
    marked_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT community_best_answers_ids_chk CHECK (
        btrim(thread_id) <> '' AND char_length(thread_id) <= 300 AND btrim(reply_id) <> '' AND char_length(reply_id) <= 300)
);
