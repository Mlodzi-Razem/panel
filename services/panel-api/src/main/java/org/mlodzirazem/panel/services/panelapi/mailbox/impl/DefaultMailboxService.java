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

package org.mlodzirazem.panel.services.panelapi.mailbox.impl;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleAccess;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleScopes;
import org.mlodzirazem.panel.services.panelapi.googleauth.GoogleUserTokens;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Address;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentRef;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.AttachmentView;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Contact;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.DraftResult;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageContent;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageMode;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Label;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.LabelType;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.MessageView;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ModifyRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.OutgoingAttachment;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendRequest;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SendResult;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Sender;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.SharedMailbox;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadDetail;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadPage;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ThreadSummary;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.Unread;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxService;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.Future;
import java.util.regex.Pattern;

class DefaultMailboxService implements MailboxService {
    static final List<String> SYSTEM_ORDER = List.of("INBOX", "SENT", "DRAFT", "STARRED", "IMPORTANT", "SPAM", "TRASH");
    private static final int SHORT_CACHE_SECONDS = 30;
    private static final Pattern ID = Pattern.compile("[A-Za-z0-9_-]{1,128}");
    private static final Pattern ATTACHMENT_ID = Pattern.compile("[A-Za-z0-9_.:-]{1,2048}");
    private static final int MAX_DRAFT_PAGES = 10;
    private static final int MAX_ATTACHMENTS = 25;
    private static final Set<String> SCOPES = Set.of(GoogleScopes.GMAIL_MODIFY);

    private record Key(long memberId, String value) {
    }

    private final GoogleUserTokens tokens;
    private final GmailClient client;
    private final ImageProxy images;
    private final AuditLog auditLog;
    private final MailDirectory directory;
    private final Cache<Key, ThreadSummary> summaries;
    private final Cache<Key, List<Label>> labelCache;
    private final Cache<Key, ThreadPage> pageCache;
    private final Cache<Key, Unread> unreadCache;
    private final Cache<Key, List<Sender>> senderCache;

    DefaultMailboxService(GoogleUserTokens tokens, GmailClient client, ImageProxy images, AuditLog auditLog,
                          int cacheSeconds) {
        this(tokens, client, images, auditLog, MailDirectory.NONE, cacheSeconds);
    }

    DefaultMailboxService(GoogleUserTokens tokens, GmailClient client, ImageProxy images, AuditLog auditLog,
                          MailDirectory directory, int cacheSeconds) {
        this.directory = directory;
        this.tokens = tokens;
        this.client = client;
        this.images = images;
        this.auditLog = auditLog;
        this.summaries = Caffeine.newBuilder().maximumSize(5000).expireAfterWrite(Duration.ofSeconds(cacheSeconds)).build();
        Duration shortTtl = Duration.ofSeconds(Math.min(cacheSeconds, SHORT_CACHE_SECONDS));
        this.pageCache = Caffeine.newBuilder().maximumSize(500).expireAfterWrite(shortTtl).build();
        this.unreadCache = Caffeine.newBuilder().maximumSize(500).expireAfterWrite(shortTtl).build();
        this.senderCache = Caffeine.newBuilder().maximumSize(500).expireAfterWrite(Duration.ofSeconds(cacheSeconds)).build();
        this.labelCache = Caffeine.newBuilder().maximumSize(500).expireAfterWrite(Duration.ofSeconds(cacheSeconds)).build();
    }

    @Override
    public List<Label> labels(long memberId) {
        Key key = new Key(memberId, "labels");
        List<Label> cached = labelCache.getIfPresent(key);

        if (cached != null) {
            return cached;
        }

        GoogleAccess access = access(memberId);
        List<JsonNode> wanted = new ArrayList<>();

        for (JsonNode label : client.labels(access).path("labels")) {
            String id = label.path("id").asString("");
            boolean system = label.path("type").asString("").equalsIgnoreCase("system");

            if (system ? SYSTEM_ORDER.contains(id) : !id.isEmpty()) {
                wanted.add(label);
            }
        }

        List<Label> result = parallel(wanted, label -> {
            String id = label.path("id").asString();
            JsonNode detail = client.label(access, id);
            boolean system = label.path("type").asString("").equalsIgnoreCase("system");

            return new Label(id, label.path("name").asString(id), system ? LabelType.SYSTEM : LabelType.USER,
                detail.path("threadsUnread").asInt(0), detail.path("threadsTotal").asInt(0));
        });

        List<Label> sorted = new ArrayList<>(result);
        sorted.sort(Comparator.<Label>comparingInt(l -> l.type() == LabelType.SYSTEM ? SYSTEM_ORDER.indexOf(l.id()) : 1000)
            .thenComparing(l -> l.name().toLowerCase()));
        List<Label> immutable = List.copyOf(sorted);
        labelCache.put(key, immutable);

        return immutable;
    }

    @Override
    public ThreadPage threads(long memberId, @Nullable String label, @Nullable String query, @Nullable String pageToken,
                              int size) {
        if (ALL_MAIL.equals(label)) {
            label = null;
        }

        if (label != null && !label.isBlank()) {
            check(label, ID);
        }

        if (query != null && query.length() > 500) {
            throw MailboxException.invalid("QUERY_TOO_LONG", "The query is too long");
        }

        if (pageToken != null && pageToken.length() > 512) {
            throw MailboxException.invalid("INVALID_PAGE_TOKEN", "The page token is not valid");
        }

        boolean first = pageToken == null || pageToken.isBlank();
        Key pageKey = new Key(memberId, "page:" + label + ":" + query + ":" + size);
        ThreadPage cachedPage = first ? pageCache.getIfPresent(pageKey) : null;

        if (cachedPage != null) {
            return cachedPage;
        }

        GoogleAccess access = access(memberId);
        JsonNode list = client.threads(access, label, query, pageToken, Math.max(1, Math.min(size, 100)));
        List<JsonNode> ids = new ArrayList<>();
        list.path("threads").forEach(ids::add);

        List<ThreadSummary> threads = parallel(ids, item -> summary(memberId, access, item));
        String next = list.path("nextPageToken").asString("");

        ThreadPage page = new ThreadPage(threads, next.isEmpty() ? null : next);

        if (first) {
            pageCache.put(pageKey, page);
        }

        return page;
    }

    private ThreadSummary summary(long memberId, GoogleAccess access, JsonNode item) {
        String id = item.path("id").asString();
        Key key = new Key(memberId, "t:" + id + ":" + item.path("historyId").asString(""));
        ThreadSummary cached = summaries.getIfPresent(key);

        if (cached != null) {
            return cached;
        }

        JsonNode thread = client.threadMetadata(access, id);
        JsonNode messages = thread.path("messages");
        JsonNode first = messages.isEmpty() ? thread : messages.get(0);
        JsonNode last = messages.isEmpty() ? thread : messages.get(messages.size() - 1);
        Set<String> labels = new LinkedHashSet<>();
        Set<String> people = new LinkedHashSet<>();
        boolean attachments = false;

        for (JsonNode message : messages) {
            labels.addAll(GmailMessageParser.labels(message));
            JsonNode payload = message.path("payload");

            for (Address from : GmailMessageParser.addresses(payload, "From")) {
                people.add(from.email().toLowerCase());
            }

            attachments |= payload.path("mimeType").asString("").toLowerCase().startsWith("multipart/mixed");
        }

        ThreadSummary summary = new ThreadSummary(
            id,
            GmailMessageParser.subject(first.path("payload")),
            item.path("snippet").asString(thread.path("snippet").asString("")),
            named(GmailMessageParser.first(GmailMessageParser.addresses(last.path("payload"), "From"))),
            Math.max(1, people.size()),
            GmailMessageParser.date(last, last.path("payload")),
            labels.contains("UNREAD"),
            labels.contains("STARRED"),
            attachments,
            List.copyOf(labels),
            messages.size()
        );
        summaries.put(key, summary);

        return summary;
    }

    @Override
    public ThreadDetail thread(long memberId, String threadId, ImageMode mode) {
        check(threadId, ID);
        GoogleAccess access = access(memberId);
        JsonNode thread = client.threadFull(access, threadId);
        Set<String> labels = new LinkedHashSet<>();
        List<MessageView> views = new ArrayList<>();
        String subject = "";

        for (JsonNode message : thread.path("messages")) {
            labels.addAll(GmailMessageParser.labels(message));

            if (views.isEmpty()) {
                subject = GmailMessageParser.subject(message.path("payload"));
            }

            MessageView view = GmailMessageParser.view(message, mode, (mid, aid) -> client.attachment(access, mid, aid),
                images::rewrite);
            views.add(new MessageView(view.id(), named(view.from()), view.to().stream().map(this::named).toList(),
                view.cc().stream().map(this::named).toList(), view.date(), view.unread(), view.starred(), view.html(),
                view.text(), view.hasRemoteImages(), view.attachments(), view.headers()));
        }

        return new ThreadDetail(threadId, subject, List.copyOf(labels), views);
    }

    @Override
    public void modify(long memberId, String threadId, ModifyRequest request) {
        check(threadId, ID);
        List<String> add = request.addLabelIds() == null ? List.of() : request.addLabelIds();
        List<String> remove = request.removeLabelIds() == null ? List.of() : request.removeLabelIds();

        if (add.size() > 20 || remove.size() > 20) {
            throw MailboxException.invalid("TOO_MANY_LABELS", "Too many labels");
        }

        add.forEach(l -> check(l, ID));
        remove.forEach(l -> check(l, ID));
        client.modifyThread(access(memberId), threadId, add, remove);
        forget(memberId);
    }

    @Override
    public void trash(long memberId, String threadId) {
        check(threadId, ID);
        client.trash(access(memberId), threadId);
        forget(memberId);
    }

    @Override
    public void untrash(long memberId, String threadId) {
        check(threadId, ID);
        client.untrash(access(memberId), threadId);
        forget(memberId);
    }

    @Override
    public AttachmentContent attachment(long memberId, String messageId, String attachmentId) {
        return attachment(access(memberId), messageId, attachmentId);
    }

    private AttachmentContent attachment(GoogleAccess access, String messageId, String attachmentId) {
        check(messageId, ID);
        check(attachmentId, ATTACHMENT_ID);
        JsonNode message = client.messageFull(access, messageId);

        if (attachmentId.startsWith(GmailMessageParser.PART_PREFIX)) {
            String partId = attachmentId.substring(GmailMessageParser.PART_PREFIX.length());
            JsonNode part = find(message.path("payload"), p -> p.path("partId").asString("").equals(partId));

            if (part == null || part.path("body").path("data").asString("").isEmpty()) {
                throw notFound();
            }

            return content(part, GmailClient.decode(part.path("body").path("data").asString()));
        }

        JsonNode part = find(message.path("payload"), p -> p.path("body").path("attachmentId").asString("").equals(attachmentId));

        return part == null
            ? new AttachmentContent("attachment", "application/octet-stream", client.attachment(access, messageId, attachmentId))
            : content(part, client.attachment(access, messageId, attachmentId));
    }

    @Override
    public ImageContent image(String url, String signature) {
        return images.fetch(url, signature);
    }

    @Override
    public SendResult send(long memberId, SendRequest request, List<OutgoingAttachment> attachments) {
        String threadId = optional(request.threadId());
        String draftId = optional(request.draftId());
        GoogleAccess access = access(memberId);
        List<OutgoingAttachment> all = withKept(access, request, attachments);
        From from = from(memberId, access, request.from());
        MimeComposer.Composed composed = MimeComposer.compose(from.email(), from.name(), request, all, true);
        JsonNode sent = client.send(access, composed.bytes(), threadId);

        if (draftId != null) {
            try {
                client.deleteDraft(access, draftId);
            } catch (MailboxException ignored) {
            }
        }

        forget(memberId);
        auditLog.record("MAIL_SENT", AuditPayload.of("memberId", memberId)
            .withId("recipients", composed.recipients()).withId("attachments", composed.attachments()));

        return new SendResult(sent.path("id").asString(""), sent.path("threadId").asString(""));
    }

    @Override
    public DraftResult createDraft(long memberId, SendRequest request, List<OutgoingAttachment> attachments) {
        String threadId = optional(request.threadId());
        GoogleAccess access = access(memberId);
        List<OutgoingAttachment> all = withKept(access, request, attachments);
        From from = from(memberId, access, request.from());
        MimeComposer.Composed composed = MimeComposer.compose(from.email(), from.name(), request, all, false);
        JsonNode draft = client.createDraft(access, composed.bytes(), threadId);
        forget(memberId);

        return draftResult(access, draft, !all.isEmpty());
    }

    @Override
    public DraftResult updateDraft(long memberId, String draftId, SendRequest request, List<OutgoingAttachment> attachments) {
        check(draftId, ID);
        String threadId = optional(request.threadId());
        GoogleAccess access = access(memberId);
        List<OutgoingAttachment> all = withKept(access, request, attachments);
        From from = from(memberId, access, request.from());
        MimeComposer.Composed composed = MimeComposer.compose(from.email(), from.name(), request, all, false);
        JsonNode draft = client.updateDraft(access, draftId, composed.bytes(), threadId);
        forget(memberId);

        return draftResult(access, draft, !all.isEmpty());
    }

    @Override
    public void deleteDraft(long memberId, String draftId) {
        check(draftId, ID);
        client.deleteDraft(access(memberId), draftId);
        forget(memberId);
    }

    @Override
    public DraftResult draftOfMessage(long memberId, String messageId) {
        check(messageId, ID);
        GoogleAccess access = access(memberId);
        String pageToken = null;

        for (int page = 0; page < MAX_DRAFT_PAGES; page++) {
            JsonNode drafts = client.drafts(access, pageToken);

            for (JsonNode draft : drafts.path("drafts")) {
                if (draft.path("message").path("id").asString("").equals(messageId)) {
                    return draftResult(access, draft, true);
                }
            }

            pageToken = drafts.path("nextPageToken").asString("");

            if (pageToken.isEmpty()) {
                break;
            }
        }

        throw notFound();
    }

    @Override
    public Unread unread(long memberId) {
        Key key = new Key(memberId, "unread");
        Unread cached = unreadCache.getIfPresent(key);

        if (cached != null) {
            return cached;
        }

        Unread fresh = new Unread(client.label(access(memberId), "INBOX").path("threadsUnread").asInt(0));
        unreadCache.put(key, fresh);

        return fresh;
    }

    @Override
    public List<Contact> contacts(long memberId, @Nullable String query) {
        access(memberId);

        if (query == null || query.strip().length() < 2 || query.length() > 100) {
            return List.of();
        }

        return directory.search(query, CONTACT_LIMIT);
    }

    @Override
    public List<SharedMailbox> sharedMailboxes(long memberId) {
        access(memberId);

        return directory.sharedMailboxes(memberId);
    }

    @Override
    public List<Sender> senders(long memberId) {
        Key key = new Key(memberId, "senders");
        List<Sender> cached = senderCache.getIfPresent(key);

        if (cached != null) {
            return cached;
        }

        GoogleAccess access = access(memberId);
        List<Sender> found = new ArrayList<>();

        for (JsonNode item : client.sendAs(access).path("sendAs")) {
            String email = item.path("sendAsEmail").asString("").strip();
            String status = item.path("verificationStatus").asString("accepted");

            if (email.isEmpty() || !(status.isEmpty() || status.equalsIgnoreCase("accepted"))) {
                continue;
            }

            found.add(new Sender(email, item.path("displayName").asString("").strip(),
                item.path("isPrimary").asBoolean(false)));
        }

        found.sort(Comparator.<Sender>comparingInt(sender -> sender.primary() ? 0 : 1)
            .thenComparing(Sender::email, String.CASE_INSENSITIVE_ORDER));
        List<Sender> immutable = List.copyOf(found);
        senderCache.put(key, immutable);

        return immutable;
    }

    private record From(String email, @Nullable String name) {
    }

    private From from(long memberId, GoogleAccess access, @Nullable String requested) {
        String own = directory.name(memberId).orElse(null);

        if (requested == null || requested.isBlank() || requested.strip().equalsIgnoreCase(access.email())) {
            return new From(access.email(), own);
        }

        for (Sender sender : senders(memberId)) {
            if (sender.email().equalsIgnoreCase(requested.strip())) {
                return new From(sender.email(), sender.name().isBlank() ? own : sender.name());
            }
        }

        throw MailboxException.invalid("SENDER_NOT_ALLOWED", "The sender is not one of the mailbox aliases");
    }

    private GoogleAccess access(long memberId) {
        return tokens.access(memberId, SCOPES).orElseThrow(MailboxException::grantRequired);
    }

    @Override
    public void invalidate(long memberId) {
        forget(memberId);
    }

    private void forget(long memberId) {
        pageCache.asMap().keySet().removeIf(k -> k.memberId() == memberId);
        unreadCache.asMap().keySet().removeIf(k -> k.memberId() == memberId);
        summaries.asMap().keySet().removeIf(k -> k.memberId() == memberId);
        labelCache.asMap().keySet().removeIf(k -> k.memberId() == memberId);
        senderCache.asMap().keySet().removeIf(k -> k.memberId() == memberId);
    }

    private DraftResult draftResult(GoogleAccess access, JsonNode draft, boolean withContent) {
        JsonNode message = draft.path("message");
        String messageId = message.path("id").asString("");
        List<AttachmentView> attachments = List.of();
        List<String> bcc = List.of();

        if (withContent && !messageId.isEmpty()) {
            JsonNode full = client.messageFull(access, messageId);
            attachments = GmailMessageParser.body(full.path("payload"), (mid, aid) -> client.attachment(access, mid, aid),
                    messageId).attachments().stream()
                .filter(attachment -> !attachment.inline())
                .toList();
            bcc = GmailMessageParser.addresses(full.path("payload"), "Bcc").stream()
                .map(Address::email)
                .filter(email -> !email.isBlank())
                .toList();
        }

        return new DraftResult(draft.path("id").asString(""), messageId, message.path("threadId").asString(""),
            attachments, bcc);
    }

    private List<OutgoingAttachment> withKept(GoogleAccess access, SendRequest request, List<OutgoingAttachment> files) {
        List<AttachmentRef> keep = request.keep() == null ? List.of() : request.keep();

        if (keep.isEmpty()) {
            return files;
        }

        if (keep.size() + files.size() > MAX_ATTACHMENTS) {
            throw new MailboxException(MailboxException.Kind.TOO_LARGE, "ATTACHMENTS_TOO_LARGE", "Too many attachments");
        }

        List<OutgoingAttachment> all = new ArrayList<>(files);

        for (AttachmentRef ref : keep) {
            AttachmentContent content = attachment(access, ref.messageId(), ref.attachmentId());
            all.add(new OutgoingAttachment(content.filename(), content.mimeType(), content.data()));
        }

        return all;
    }

    private static AttachmentContent content(JsonNode part, byte[] data) {
        String name = part.path("filename").asString("");
        String mime = part.path("mimeType").asString("application/octet-stream");

        return new AttachmentContent(name.isEmpty() ? "attachment" : name, mime, data);
    }

    private static @Nullable JsonNode find(JsonNode part, java.util.function.Predicate<JsonNode> match) {
        if (match.test(part)) {
            return part;
        }

        for (JsonNode child : part.path("parts")) {
            JsonNode found = find(child, match);

            if (found != null) {
                return found;
            }
        }

        return null;
    }

    private static @Nullable String optional(@Nullable String id) {
        if (id == null || id.isBlank()) {
            return null;
        }

        check(id, ID);

        return id;
    }

    private static void check(String value, Pattern pattern) {
        if (!pattern.matcher(value).matches()) {
            throw MailboxException.invalid("INVALID_ID", "The identifier is not valid");
        }
    }

    private static MailboxException notFound() {
        return new MailboxException(MailboxException.Kind.NOT_FOUND, "MAILBOX_NOT_FOUND", "The item does not exist");
    }

    private Address named(Address address) {
        if (!address.name().isBlank() || address.email().isBlank()) {
            return address;
        }

        return directory.nameByEmail(address.email()).map(name -> new Address(name, address.email())).orElse(address);
    }

    static final String ALL_MAIL = "ALL";
    static final int CONTACT_LIMIT = 10;
    static final int GMAIL_CONCURRENCY = 6;

    private static <I, O> List<O> parallel(List<I> items, java.util.function.Function<I, O> task) {
        if (items.size() <= 1) {
            return items.stream().map(task).toList();
        }

        Semaphore permits = new Semaphore(GMAIL_CONCURRENCY);

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<O>> futures = new ArrayList<>();

            for (I item : items) {
                futures.add(executor.submit(() -> {
                    permits.acquire();

                    try {
                        return task.apply(item);
                    } finally {
                        permits.release();
                    }
                }));
            }

            List<O> out = new ArrayList<>();

            for (Future<O> future : futures) {
                out.add(future.get());
            }

            return out;
        } catch (ExecutionException e) {
            if (e.getCause() instanceof MailboxException m) {
                throw m;
            }

            throw new MailboxException(MailboxException.Kind.UPSTREAM, "MAILBOX_UPSTREAM", "Google is not reachable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MailboxException(MailboxException.Kind.UPSTREAM, "MAILBOX_UPSTREAM", "Interrupted");
        }
    }
}
