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

package org.mlodzirazem.panel.services.panelapi.community.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.community.ChatCard;
import org.mlodzirazem.panel.services.panelapi.community.ChatMessage;
import org.mlodzirazem.panel.services.panelapi.community.ChatMessagesPage;
import org.mlodzirazem.panel.services.panelapi.community.ChatMode;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceInfo;
import org.mlodzirazem.panel.services.panelapi.community.CommunityBackendException;
import org.mlodzirazem.panel.services.panelapi.community.ChatReply;
import org.mlodzirazem.panel.services.panelapi.community.ChatSpaceClient;
import org.mlodzirazem.panel.services.panelapi.community.ChatThread;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/** Made-up threads for development (no real people, no real data); threads created in the demo live in memory. */
final class DemoChatSpaceClient implements ChatSpaceClient {
    private static final String SPACE = "spaces/DEMO";

    private final Clock clock;
    private final AtomicLong sequence = new AtomicLong(100);
    private final List<ChatThread> created = new CopyOnWriteArrayList<>();
    private final List<ChatCard> sentCards = new CopyOnWriteArrayList<>();

    DemoChatSpaceClient(Clock clock) {
        this.clock = clock;
    }

    @Override
    public ChatMode mode() {
        return ChatMode.DEMO;
    }

    @Override
    public ChatSpaceInfo space(String spaceName) {
        check(spaceName);

        return new ChatSpaceInfo(spaceName, "Kawiarnia Centralna (demo)");
    }

    @Override
    public List<ChatThread> listThreads(String spaceName, int limit) {
        check(spaceName);
        List<ChatThread> all = new ArrayList<>(seed());
        all.addAll(created);

        return all.stream().sorted(Comparator.comparing(ChatThread::lastActivityAt).reversed()).limit(limit).toList();
    }

    @Override
    public ChatMessagesPage listAllMessages(String spaceName, @Nullable String pageToken) {
        check(spaceName);
        List<ChatMessage> messages = new ArrayList<>();

        for (ChatThread t : listThreads(spaceName, 1000)) {
            messages.add(new ChatMessage(t.startMessageId(), t.id(), false, t.text(), t.senderName(), t.createdAt(), t.startReactions()));
            t.replies().forEach(r -> messages.add(new ChatMessage(r.id(), t.id(), true, r.text(), r.senderName(), r.createdAt(), r.reactionCount())));
        }

        messages.sort(Comparator.comparing(ChatMessage::createdAt));

        return new ChatMessagesPage(messages, null);
    }

    @Override
    public ChatThread createThread(String spaceName, String text) {
        check(spaceName);
        Instant now = clock.instant();
        String id = "t" + sequence.incrementAndGet();
        ChatThread thread = new ChatThread(SPACE + "/threads/" + id, SPACE + "/messages/" + id, text, null, now, 0, List.of());
        created.add(thread);

        return thread;
    }

    @Override
    public String directSpace(String userEmail) {
        // a stable made-up space per user; the address itself is not kept
        return "spaces/DM" + Integer.toHexString(userEmail.hashCode()).toUpperCase(java.util.Locale.ROOT);
    }

    @Override
    public void sendCard(String spaceName, ChatCard card) {
        sentCards.add(card);
    }

    /** The cards "sent" in the demo, for development and tests. */
    List<ChatCard> sentCards() {
        return List.copyOf(sentCards);
    }

    @Override
    public String threadUrl(String spaceName, String threadName) {
        return spaceUrl(spaceName);
    }

    @Override
    public String spaceUrl(String spaceName) {
        return "https://chat.google.com/";
    }

    /** A space whose id contains GONE answers like a deleted one, so the resilience can be tried in development. */
    private static void check(String spaceName) {
        if (spaceName.contains("GONE")) {
            throw new CommunityBackendException("CHAT_HTTP_404", true);
        }
    }

    private List<ChatThread> seed() {
        Instant now = clock.instant();

        return List.of(
            thread("t1", ago(now, 3), ago(now, 1), 12,
                "[Pytanie] #kampanie\n\nJak najlepiej zorganizować zbiórkę podpisów w małym mieście, w którym nie mamy koła?\n\n— Ola P.",
                reply("t1", "r1", "Zacznijcie od jednego stałego punktu w piątek po południu, ludzie wiedzą wtedy, gdzie nas szukać.", ago(now, 2), 9),
                reply("t1", "r2", "Pomaga lista osób, które obiecały pomoc, zanim wyjdziecie na ulicę.", ago(now, 1), 3)),
            thread("t2", ago(now, 30), ago(now, 26), 7,
                "[Dyskusja] #finanse\n\nCzy da się uprościć rozliczanie drobnych wydatków na wydarzeniach lokalnych?\n\n— Jan K.",
                reply("t2", "r3", "Wspólny arkusz z polami: kwota, kategoria, numer dokumentu. Reszta dzieje się w Panelu.", ago(now, 27), 4)),
            thread("t3", ago(now, 50), ago(now, 50), 2,
                "[Pytanie] #prawo\n\nKto może podpisać upoważnienie do zbiórki publicznej w imieniu koła?\n\n— Ewa M.",
                (ChatReply[]) new ChatReply[0]),
            thread("t4", ago(now, 70), ago(now, 60), 15,
                "[Ankieta] #wydarzenia\n\nKiedy spotykamy się na jesiennym zjeździe?\n\n○ Sobota rano\n○ Sobota po południu\n○ Niedziela\n\n— Marek T.",
                reply("t4", "r4", "Sobota rano najlepiej, bo część osób wraca pociągiem po południu.", ago(now, 61), 2)),
            thread("t5", ago(now, 100), ago(now, 98), 21,
                "[Pochwała] #wolontariat\n\nDziękujemy wszystkim, którzy w weekend zbierali podpisy. Wynik przeszedł nasze oczekiwania!\n\n— Ada W.",
                reply("t5", "r5", "Brawo!", ago(now, 99), 5)),
            thread("t6", ago(now, 140), ago(now, 140), 4,
                "[Ogłoszenie] #zarzad\n\nZarząd Krajowy zaprasza na otwarte spotkanie online w czwartek o 19:00.\n\n— ZK",
                (ChatReply[]) new ChatReply[0]));
    }

    private static Instant ago(Instant now, int hours) {
        return now.minus(Duration.ofHours(hours));
    }

    private static ChatReply reply(String thread, String id, String text, Instant at, int reactions) {
        return new ChatReply(SPACE + "/messages/" + id, text + "\n\n— Demo", null, at, reactions);
    }

    private static ChatThread thread(String id, Instant created, Instant ignoredLast, int reactions, String text,
                                     ChatReply... replies) {
        return new ChatThread(SPACE + "/threads/" + id, SPACE + "/messages/" + id, text, null, created, reactions, List.of(replies));
    }
}
