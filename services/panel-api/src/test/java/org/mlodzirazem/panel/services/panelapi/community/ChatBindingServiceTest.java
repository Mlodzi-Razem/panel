/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.community;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.core.error.DomainException;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatBinding;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.community.TChatBindingRepository;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {"panel.community.chat-mode=demo", "panel.community.calendar-mode=demo", "panel.community.history-import-enabled=true"})
@PostgresTest
class ChatBindingServiceTest extends DomainTestSupport {
    private static final NewBinding KAWIARNIA = new NewBinding("COMMUNITY", "KAWIARNIA", "GENERAL", "GOOGLE_CHAT",
        "spaces/DEMOONE", "wszyscy@example.org", "https://drive.example.org/folder");

    @Autowired
    ChatBindingService bindings;

    @Autowired
    CommunityService community;

    @Autowired
    ChatArchive archive;

    @Autowired
    TChatBindingRepository bindingRows;

    private CommunityActor admin;
    private CommunityActor member;

    @BeforeEach
    void setUp() {
        admin = new CommunityActor(newMember("Anna", "Admin", "mazowieckie").getId(), "Anna A.", true, true);
        member = new CommunityActor(newMember("Marek", "Czlonek", "mazowieckie").getId(), "Marek C.", false, false);
    }

    @AfterEach
    void clean() {
        jdbc.execute("TRUNCATE community_best_answers, chat_messages_archive, chat_channel_bindings");
    }

    @Test
    void withoutABindingThePageRendersAnExplanationNotAnError() {
        CommunityFeed feed = community.feed(CommunityTab.ALL, member);

        assertThat(feed.status()).isEqualTo("NOT_CONFIGURED");
        assertThat(feed.threads()).isEmpty();
        assertThat(feed.canCompose()).isFalse();
    }

    @Test
    void onlyAdminsConnectAndAnOwnerHasOneLiveBinding() {
        assertThatThrownBy(() -> bindings.connect(member, KAWIARNIA))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("BINDING_NOT_ALLOWED"));

        BindingView view = bindings.connect(admin, KAWIARNIA);

        assertThat(view.state()).isEqualTo("ACTIVE");
        assertThat(view.spaceName()).isEqualTo("spaces/DEMOONE");
        assertThat(view.displayName()).isNotBlank();
        assertThat(view.membershipGroup()).isEqualTo("wszyscy@example.org");
        assertThatThrownBy(() -> bindings.connect(admin, KAWIARNIA))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("BINDING_EXISTS"));
        assertThatThrownBy(() -> bindings.connect(admin, new NewBinding("COMMUNITY", "INNA", "GENERAL", "GOOGLE_CHAT", "Kawiarnia", null, null)))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_VALUE"));
        assertThatThrownBy(() -> bindings.connect(admin, new NewBinding("COMMUNITY", "INNA", "GENERAL", "GOOGLE_CHAT", "spaces/DEMOGONE", null, null)))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("SPACE_NOT_FOUND"));
        assertThat(auditPayloads("community :: binding-connect")).doesNotContain("DEMOONE").contains("spaceName");
    }

    @Test
    void anAdminEditsTheFolderAndGroupButNotAnArchivedBinding() {
        BindingView view = bindings.connect(admin, KAWIARNIA);

        BindingView edited = bindings.update(admin, view.id(), "kawiarnia@example.org", "https://drive.example.org/inny");

        assertThat(edited.membershipGroup()).isEqualTo("kawiarnia@example.org");
        assertThat(edited.driveFolderUrl()).isEqualTo("https://drive.example.org/inny");
        assertThat(bindings.update(admin, view.id(), null, null).driveFolderUrl()).isNull();
        assertThatThrownBy(() -> bindings.update(member, view.id(), null, null))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("BINDING_NOT_ALLOWED"));
        assertThatThrownBy(() -> bindings.update(admin, view.id(), "nie-adres", null))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_VALUE"));

        bindings.archive(admin, view.id());

        assertThatThrownBy(() -> bindings.update(admin, view.id(), null, null))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("BINDING_ARCHIVED"));
    }

    @Test
    void reactionsAreCheckedBeforeGoogleIsCalledAndRepliesNeedTheMembersGrant() {
        bindings.connect(admin, KAWIARNIA);
        CommunityFeed feed = community.feed(CommunityTab.ALL, member);
        String message = feed.threads().getFirst().messageId();

        assertThat(message).contains("/messages/");
        assertThatThrownBy(() -> community.react(member, message, "🦄"))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_VALUE"));
        assertThatThrownBy(() -> community.react(member, "spaces/INNA/messages/x", "👍"))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("INVALID_VALUE"));
        assertThatThrownBy(() -> community.reply(member, feed.threads().getFirst().id(), "Odpowiedź"))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("GOOGLE_GRANT_REQUIRED"));
    }

    @Test
    void anOrganHoldsSeveralChannelsAndASpaceBelongsToOneOrganOnly() {
        BindingView first = bindings.connectChannel(admin.memberId(), 7L, "spaces/DEMOONE");
        BindingView second = bindings.connectChannel(admin.memberId(), 7L, "spaces/DEMOTWO");

        assertThat(first.id()).isNotEqualTo(second.id());
        assertThat(bindings.list()).noneMatch(b -> b.id() == first.id() || b.id() == second.id());
        assertThatThrownBy(() -> bindings.connectChannel(admin.memberId(), 8L, "spaces/DEMOONE"))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("CHANNEL_ALREADY_LINKED"));
        assertThatThrownBy(() -> bindings.archiveChannel(admin.memberId(), 8L, first.id()))
            .isInstanceOf(DomainException.class);

        bindings.archiveChannel(admin.memberId(), 7L, first.id());

        assertThat(bindings.connectChannel(admin.memberId(), 8L, "spaces/DEMOONE").spaceName()).isEqualTo("spaces/DEMOONE");
    }

    @Test
    void nationalChannelsSitBesideTheKawiarniaWithoutReplacingIt() {
        BindingView cafe = bindings.connect(admin, KAWIARNIA);
        BindingView national = bindings.connectNationalChannel(admin.memberId(), "spaces/DEMOTWO");

        assertThat(bindings.nationalChannels()).extracting(BindingView::id).containsExactly(national.id());
        assertThat(bindings.list()).extracting(BindingView::id).containsExactly(cafe.id());
        assertThat(community.feed(CommunityTab.ALL, member).status()).isEqualTo("OK");

        bindings.archiveNationalChannel(admin.memberId(), national.id());

        assertThat(bindings.nationalChannels()).isEmpty();
        assertThatThrownBy(() -> bindings.archiveNationalChannel(admin.memberId(), cafe.id()))
            .isInstanceOf(DomainException.class);
    }

    @Test
    void aDeletedSpaceMarksTheBindingMissingAndThePageStillRendersFromTheArchive() {
        BindingView view = bindings.connect(admin, KAWIARNIA);
        int live = community.feed(CommunityTab.ALL, member).threads().size();

        assertThat(live).isPositive();

        jdbc.update("UPDATE chat_channel_bindings SET space_name = 'spaces/DEMOGONE' WHERE id = ?", view.id());

        CommunityFeed feed = community.feed(CommunityTab.ALL, member);

        assertThat(feed.status()).isEqualTo("MISSING");
        assertThat(feed.threads()).hasSize(live);
        assertThat(feed.canCompose()).isFalse();
        assertThat(bindings.list().getFirst().state()).isEqualTo("MISSING");
        assertThat(bindings.list().getFirst().missingSince()).isNotNull();
        assertThat(bindings.list().getFirst().lastErrorCode()).isEqualTo("CHAT_HTTP_404");
        assertThatThrownBy(() -> community.createThread(member, PostKind.DISCUSSION, null, "Hej", List.of()))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("COMMUNITY_READ_ONLY"));

        BindingView back = bindings.reconnect(admin, view.id(), "spaces/DEMOTWO");

        assertThat(back.state()).isEqualTo("ACTIVE");
        assertThat(back.missingSince()).isNull();
        assertThat(community.feed(CommunityTab.ALL, member).status()).isEqualTo("OK");
    }

    @Test
    void leavingForThePanelKeepsTheHistoryAndTakesNewPosts() {
        BindingView view = bindings.connect(admin, KAWIARNIA);
        int before = community.feed(CommunityTab.ALL, member).threads().size();
        bindings.switchToNative(admin, view.id());

        CommunityFeed feed = community.feed(CommunityTab.ALL, member);

        assertThat(feed.status()).isEqualTo("OK");
        assertThat(feed.nativeReplies()).isTrue();
        assertThat(feed.threads()).hasSize(before);

        CommunityThread created = community.createThread(member, PostKind.QUESTION, "panel", "Czy działa bez Chatu?", List.of());
        community.reply(admin, created.id(), "Działa.");

        CommunityThread read = community.feed(CommunityTab.QUESTIONS, member).threads().stream()
            .filter(t -> t.id().equals(created.id())).findFirst().orElseThrow();

        assertThat(read.replyCount()).isEqualTo(1);
        assertThat(read.replies().getFirst().text()).isEqualTo("Działa.");
        assertThat(read.canMarkBestAnswer()).isTrue();
        community.markBestAnswer(member, created.id(), read.replies().getFirst().id());
        assertThat(community.feed(CommunityTab.QUESTIONS, member).threads().stream()
            .filter(t -> t.id().equals(created.id())).findFirst().orElseThrow().bestAnswer()).isNotNull();
    }

    @Test
    void archivingFreesTheOwnerForANewBinding() {
        BindingView view = bindings.connect(admin, KAWIARNIA);
        bindings.archive(admin, view.id());

        assertThat(community.feed(CommunityTab.ALL, member).status()).isEqualTo("NOT_CONFIGURED");
        assertThat(bindings.connect(admin, KAWIARNIA).id()).isNotEqualTo(view.id());
    }

    @Test
    void messagesDeletedInChatDisappearAndImagesAndReactionsAreKept() {
        BindingView view = bindings.connect(admin, KAWIARNIA);
        TChatBinding binding = bindingRows.findById(view.id()).orElseThrow();
        Instant old = Instant.parse("2026-09-01T10:00:00Z");
        Instant recent = Instant.parse("2026-12-01T10:00:00Z");
        ChatAttachment photo = new ChatAttachment("spaces/DEMOONE/messages/b.b/attachments/x1", "foto.jpg", "image/jpeg");
        ChatThread kept = new ChatThread("spaces/DEMOONE/threads/a", "spaces/DEMOONE/messages/a.a", "Stary", null, old, 0,
            List.of());
        ChatThread live = new ChatThread("spaces/DEMOONE/threads/b", "spaces/DEMOONE/messages/b.b", "Zdjęcie", null, recent, 2,
            List.of(), List.of(photo), List.of(new ChatReaction("👍", 2)));
        ChatThread gone = new ChatThread("spaces/DEMOONE/threads/c", "spaces/DEMOONE/messages/c.c", "Usunięty", null, recent, 0,
            List.of());
        archive.syncThreads(binding, List.of(kept, live, gone));

        archive.sync(binding, new ChatWindow(List.of(live), Set.of("spaces/DEMOONE/messages/b.b"),
            Instant.parse("2026-11-01T00:00:00Z")));

        List<ChatThread> threads = archive.threads(binding).stream().map(ChatArchive.Archived::thread).toList();
        assertThat(threads).extracting(ChatThread::id)
            .containsExactlyInAnyOrder("spaces/DEMOONE/threads/a", "spaces/DEMOONE/threads/b");
        ChatThread photoThread = threads.stream().filter(t -> t.id().endsWith("/b")).findFirst().orElseThrow();
        assertThat(photoThread.attachments()).containsExactly(photo);
        assertThat(photoThread.reactions()).containsExactly(new ChatReaction("👍", 2));
    }

    @Test
    void historyImportFillsTheArchive() {
        BindingView view = bindings.connect(admin, KAWIARNIA);
        int imported = bindings.importHistory(admin, view.id());

        assertThat(imported).isPositive();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chat_messages_archive WHERE binding_id = ?", Integer.class, view.id()))
            .isEqualTo(imported);
        assertThatThrownBy(() -> bindings.importHistory(member, view.id()))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("BINDING_NOT_ALLOWED"));
        assertThat(auditCount("community :: history-import")).isEqualTo(1);
    }

    @Test
    void anonymisingAMemberRemovesTheAuthorFromTheCopy() {
        bindings.connect(admin, KAWIARNIA);
        CommunityThread created = community.createThread(member, PostKind.DISCUSSION, null, "Moja opinia", List.of());

        assertThat(community.anonymizeMember(member.memberId())).isEqualTo(1);

        CommunityThread read = community.feed(CommunityTab.ALL, admin).threads().stream()
            .filter(t -> t.id().equals(created.id())).findFirst().orElseThrow();

        assertThat(read.authorLabel()).isEqualTo("—");
        assertThat(read.text()).isEqualTo("Moja opinia");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM chat_messages_archive WHERE author_member_id IS NOT NULL AND anonymized",
            Integer.class)).isZero();
    }
}
