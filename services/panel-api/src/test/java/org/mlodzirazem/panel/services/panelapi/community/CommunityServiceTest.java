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
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.TMember;
import org.mlodzirazem.panel.services.panelapi.test.DomainTestSupport;
import org.mlodzirazem.panel.services.panelapi.test.db.PostgresTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The community feed over the demo space: decoding, the sidebar and who may mark the best answer. */
@SpringBootTest(properties = {"panel.community.chat-mode=demo", "panel.community.calendar-mode=demo", "panel.community.history-import-enabled=true"})
@PostgresTest
class CommunityServiceTest extends DomainTestSupport {
    @Autowired
    CommunityService service;

    @Autowired
    ChatBindingService bindingService;

    @Autowired
    ChatSpaceClient chat;

    private CommunityActor author;
    private CommunityActor other;
    private CommunityActor moderator;
    private CommunityActor admin;

    @BeforeEach
    void setUp() {
        TMember a = newMember("Ada", "Autorka", "mazowieckie");
        TMember o = newMember("Olek", "Obcy", "mazowieckie");
        TMember m = newMember("Maja", "Moderatorka", "mazowieckie");
        author = new CommunityActor(a.getId(), "Ada A.", false, false);
        other = new CommunityActor(o.getId(), "Olek O.", false, false);
        moderator = new CommunityActor(m.getId(), "Maja M.", true, false);
        admin = new CommunityActor(m.getId(), "Maja M.", true, true);
        bindingService.connect(admin, new NewBinding("COMMUNITY", "KAWIARNIA", "GENERAL", "GOOGLE_CHAT", "spaces/DEMOTEST", null, null));
    }

    @AfterEach
    void clean() {
        jdbc.execute("TRUNCATE community_best_answers, chat_messages_archive, chat_channel_bindings");
    }

    @Test
    void theFeedDecodesKindsTopicsAndCountsAndFiltersByTab() {
        CommunityFeed all = service.feed(CommunityTab.ALL, other);

        assertThat(all.mode()).isEqualTo(ChatMode.DEMO);
        assertThat(all.status()).isEqualTo("OK");
        assertThat(all.threads()).extracting(CommunityThread::kind)
            .contains(PostKind.QUESTION, PostKind.DISCUSSION, PostKind.POLL, PostKind.PRAISE, PostKind.ANNOUNCEMENT);

        CommunityThread poll = all.threads().stream().filter(t -> t.text().startsWith("Kiedy spotykamy")).findFirst().orElseThrow();
        assertThat(poll.kind()).isEqualTo(PostKind.POLL);
        assertThat(poll.options()).hasSize(3);
        assertThat(poll.text()).doesNotContain("○").doesNotContain("[Ankieta]");

        assertThat(service.feed(CommunityTab.QUESTIONS, other).threads()).isNotEmpty().allMatch(t -> t.kind() == PostKind.QUESTION);
        assertThat(service.feed(CommunityTab.ANNOUNCEMENTS, other).threads()).isNotEmpty()
            .allMatch(t -> t.kind() == PostKind.ANNOUNCEMENT);
        assertThat(service.feed(CommunityTab.POLLS, other).threads()).isNotEmpty().allMatch(t -> t.kind() == PostKind.POLL);
    }

    @Test
    void theSidebarListsUnansweredQuestionsAndTopics() {
        CommunityThread.Sidebar sidebar = service.feed(CommunityTab.ALL, other).sidebar();

        assertThat(sidebar.unanswered()).isNotEmpty().allMatch(t -> t.kind() == PostKind.QUESTION && t.replyCount() == 0);
        assertThat(sidebar.topics()).isNotEmpty().allMatch(t -> t.threads() > 0);
    }

    @Test
    void aThreadCreatedInThePanelIsSignedAndItsAuthorMarksTheBestAnswer() {
        CommunityThread created = service.createThread(author, PostKind.QUESTION, "#Test", "Jak to działa?", List.of());

        assertThat(created.kind()).isEqualTo(PostKind.QUESTION);
        assertThat(created.topic()).isEqualTo("test");
        assertThat(created.authorLabel()).isEqualTo("Ada A.");
        assertThat(created.canMarkBestAnswer()).isTrue();
        assertThat(auditPayloads("community :: create-thread")).doesNotContain("Jak to działa?");

        assertThat(service.feed(CommunityTab.QUESTIONS, other).sidebar().unanswered())
            .extracting(CommunityThread::id).contains(created.id());
    }

    @Test
    void onlyTheAuthorOrAModeratorMarksAndOnlyOnQuestionsWithTheirReplies() {
        CommunityThread t1 = service.feed(CommunityTab.QUESTIONS, other).threads().stream()
            .filter(t -> t.replyCount() > 0).findFirst().orElseThrow();
        String reply = t1.replies().getFirst().id();

        assertThat(t1.canMarkBestAnswer()).isFalse();
        assertThatThrownBy(() -> service.markBestAnswer(other, t1.id(), reply))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("BEST_ANSWER_NOT_ALLOWED"));

        service.markBestAnswer(moderator, t1.id(), reply);

        CommunityThread marked = service.feed(CommunityTab.QUESTIONS, other).threads().stream()
            .filter(t -> t.id().equals(t1.id())).findFirst().orElseThrow();
        assertThat(marked.bestAnswer()).isNotNull();
        assertThat(marked.bestAnswer().replyId()).isEqualTo(reply);
        assertThat(auditCount("community :: best-answer-mark")).isEqualTo(1);

        assertThatThrownBy(() -> service.markBestAnswer(moderator, t1.id(), "spaces/DEMO/messages/nope"))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("REPLY_NOT_FOUND"));

        CommunityThread discussion = service.feed(CommunityTab.ALL, other).threads().stream()
            .filter(t -> t.kind() == PostKind.DISCUSSION && t.replyCount() > 0).findFirst().orElseThrow();
        assertThatThrownBy(() -> service.markBestAnswer(moderator, discussion.id(), discussion.replies().getFirst().id()))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_A_QUESTION"));

        service.clearBestAnswer(moderator, t1.id());
        assertThat(service.feed(CommunityTab.QUESTIONS, other).threads().stream()
            .filter(t -> t.id().equals(t1.id())).findFirst().orElseThrow().bestAnswer()).isNull();
    }

    @Test
    void pollsNeedTwoToSixOptionsAndAnnouncementsAreNotComposable() {
        assertThatThrownBy(() -> service.createThread(author, PostKind.POLL, null, "Ankieta?", List.of("tylko jedna")))
            .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.createThread(author, PostKind.ANNOUNCEMENT, null, "Ogłaszam", List.of()))
            .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> service.createThread(author, PostKind.DISCUSSION, null, "  ", List.of()))
            .isInstanceOf(DomainException.class);

        CommunityThread poll = service.createThread(author, PostKind.POLL, null, "Kiedy?", List.of("Rano", "Wieczorem"));
        assertThat(poll.options()).containsExactly("Rano", "Wieczorem");
        assertThat(chat.listThreads("spaces/DEMOTEST", 50)).extracting(ChatThread::id).contains(poll.id());
    }
}
