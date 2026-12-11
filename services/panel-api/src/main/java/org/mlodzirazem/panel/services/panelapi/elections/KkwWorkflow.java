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
package org.mlodzirazem.panel.services.panelapi.elections;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException;
import org.mlodzirazem.panel.services.panelapi.core.error.NotFoundException;
import org.mlodzirazem.panel.services.panelapi.members.EffectivePermissions;
import org.mlodzirazem.panel.services.panelapi.members.ElectoralRightsService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.BodyKind;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyMembershipRepository;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MemberStatus;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MembershipType;
import org.mlodzirazem.panel.services.panelapi.notifications.Audience;
import org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;

/** Organization-facing workflow. Never returns raw election administration records to members. */
@Service
@RequiredArgsConstructor
@Transactional
public class KkwWorkflow {
    private static final Set<BodyKind> TARGETS = Set.of(BodyKind.NATIONAL_BOARD,
        BodyKind.PEER_COURT, BodyKind.AUDIT_COMMISSION, BodyKind.ELECTORAL_COMMISSION, BodyKind.DISTRICT_BOARD);
    // Assemblies and ordinary district affiliation are not executive/office mandates.
    private static final Set<BodyKind> REQUESTER_BODIES = Set.of(BodyKind.NATIONAL_BOARD,
        BodyKind.NATIONAL_COUNCIL, BodyKind.PEER_COURT, BodyKind.AUDIT_COMMISSION,
        BodyKind.ELECTORAL_COMMISSION, BodyKind.DISTRICT_BOARD, BodyKind.DISTRICT_COMMISSIONER);
    private final JdbcClient jdbc;
    private final ElectionService elections;
    private final ElectionResultService results;
    private final ElectoralRightsService rights;
    private final TBodyRepository bodies;
    private final TBodyMembershipRepository memberships;
    private final Clock clock;
    private final org.mlodzirazem.panel.services.panelapi.notifications.NotificationPublisher notifications;
    private void notify(org.mlodzirazem.panel.services.panelapi.notifications.NotificationKind kind,org.mlodzirazem.panel.services.panelapi.notifications.Audience audience,long objectId,String key){
        notifications.publish(new org.mlodzirazem.panel.services.panelapi.notifications.NotificationRequest(kind,audience,objectId,java.util.Map.of(),key));
    }

    public record Option(long id, String name, @Nullable BodyKind kind) {}
    public record Options(List<Option> targets, List<Option> commissions) {}
    public record RequestInput(long commissionId, long targetId, @Nullable String title, @Nullable ElectionKind kind,
        int seats, @Nullable String rationale, @Nullable ElectionSchedule schedule) {}
    public record Request(long id, long requesterId, String requesterName, long commissionId, long targetId, String title, ElectionKind kind,
        int seats, String rationale, ElectionSchedule schedule, String status, int revision, @Nullable String note,
        @Nullable Long electionId, Instant createdAt, boolean canManage) {}
    public record RequestDecision(int revision, @Nullable String action, @Nullable String note, @Nullable String reference) {}
    public record History(String action, Instant createdAt) {}
    public record Lantern(long id, long candidacyId, String content, String status, Instant createdAt, @Nullable String note, @Nullable String graphic) {}
    public record PublishedCandidate(long candidacyId, String name, long questionId, @Nullable String lantern, @Nullable String graphic, @Nullable String memberNumber, @Nullable ParityGroup parityGroup, boolean pendingLantern) {}
    public record OwnCandidacy(long id, long questionId, boolean consent, @Nullable VerificationDecision decision,
        @Nullable String reason, boolean withdrawn, List<Lantern> versions, @Nullable ParityGroup parityGroup) {}
    public record Contact(long memberId, String name, @Nullable String email) {}
    public record Document(String title,String url) {}
    public record PublicInfo(String description,List<Document> documents) {}
    public record PublicElection(long id, String title, ElectionKind kind, String decisionReference, ElectionState state,
        ElectionSchedule schedule, @Nullable String targetName, @Nullable String districtName, boolean canApply, @Nullable Contact requester, String applicationStatus) {}
    public record PublicResult(String name, int votes, String outcome, @Nullable Integer votesFor, @Nullable Integer votesAgainst, @Nullable Integer votesAbstain) {}
    public record PortalDetail(PublicElection election, List<ElectionQuestion> questions, List<PublishedCandidate> candidates,
        List<OwnCandidacy> own, List<Contact> contacts, List<PublicResult> results, boolean canEditLantern, boolean canWithdraw, PublicInfo info) {}
    public record AdminDetail(List<Lantern> lanterns, List<Contact> contacts, List<Contact> available, @Nullable Request linkedRequest, PublicInfo info, @Nullable Contact requester, boolean lanternReviewOpen, boolean canManageLanterns) {}

    public long commissionId() {
        var commissions = bodies.findAllByKind(BodyKind.ELECTORAL_COMMISSION);
        if (commissions.size() != 1) throw new ConflictException("KKW_CONFIGURATION", "W rejestrze musi istnieć dokładnie jedna KKW.");
        return commissions.getFirst().getId();
    }
    private boolean commissionMember(long actor, long commission) {
        return memberships.findActiveByBodyId(commission, LocalDate.now(clock)).stream()
            .anyMatch(m -> m.getMember().getId().equals(actor) && m.getMember().getStatus() == org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MemberStatus.ACTIVE);
    }
    @Transactional(readOnly = true)
    public boolean canSubmitRequest(long actor) {
        return memberships.findActiveByMemberId(actor, LocalDate.now(clock.withZone(ZoneId.of("Europe/Warsaw")))).stream()
            .anyMatch(m -> m.getBody().kind() != null && REQUESTER_BODIES.contains(m.getBody().kind())
                && m.getMember().getStatus() == MemberStatus.ACTIVE
                && m.getMember().getMembershipType() == MembershipType.ORDINARY);
    }
    private void requireRequestMandate(long actor) {
        if (!canSubmitRequest(actor))
            throw new ForbiddenException("KKW_REQUEST_MANDATE_REQUIRED",
                "Wniosek może złożyć wyłącznie osoba z aktywnym mandatem w uprawnionym organie.");
    }
    public boolean canManageCommission(long actor, EffectivePermissions permissions, long commission) {
        return commissionMember(actor, commission) && manages(permissions, commission);
    }
    public boolean canReadCommission(long actor, EffectivePermissions permissions, long commission) {
        return commissionMember(actor, commission) && reads(permissions, commission);
    }
    private @Nullable Contact requester(long id) {
        return jdbc.sql("SELECT m.id, m.preferred_name_first || ' ' || m.preferred_name_last AS name FROM elections e LEFT JOIN kkw_requests r ON r.election_id=e.id JOIN members m ON m.id=COALESCE(r.requester_id,e.created_by_id) WHERE e.id=:id")
            .param("id",id).query((rs,n)->new Contact(rs.getLong("id"),rs.getString("name"),null)).optional().orElse(null);
    }
    private static boolean manages(EffectivePermissions permissions, long commission) {
        return permissions.canOnBody(PermissionType.ELECTIONS_MANAGE, commission);
    }
    private static boolean reads(EffectivePermissions permissions, long commission) {
        return manages(permissions, commission) || permissions.canOnBody(PermissionType.ELECTIONS_READ, commission);
    }
    private TBody body(long id) { return bodies.findById(id).orElseThrow(() -> new NotFoundException("Body", id)); }
    private @Nullable String bodyName(@Nullable Long id) { return id == null ? null : body(id).getName(); }
    private Election lock(long id) {
        jdbc.sql("SELECT id FROM elections WHERE id=:id FOR UPDATE").param("id", id).query(Long.class).optional();
        return elections.get(id);
    }
    private static String text(@Nullable String value, int max) {
        if (value == null || value.isBlank() || value.length() > max) throw new InvalidInputException("KKW_TEXT_INVALID", "Uzupełnij wymagane pole (maks. " + max + " znaków).");
        return value.strip();
    }
    private static Instant instant(ResultSet rs, String column) throws SQLException { return rs.getTimestamp(column).toInstant(); }
    private boolean visible(Election e) {
        if (e.state() == ElectionState.DRAFT) return false;
        if (e.state() != ElectionState.CANCELLED) return true;
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM election_events WHERE election_id=:id AND event_type='NOMINATIONS_OPENED')")
            .param("id", e.id()).query(Boolean.class).single();
    }
    private @Nullable Long district(Election e) {
        if (e.districtBodyId() != null) return e.districtBodyId();
        if (e.parameters() == null) return null;
        TBody target = body(e.parameters().targetBodyId());
        return target.kind() != null && target.kind().isDistrictFunction() && target.getParentBody() != null
            ? target.getParentBody().getId() : null;
    }
    private boolean eligible(Election e, long memberId) {
        var info = rights.rightsOf(memberId);
        Long districtId = district(e);
        return districtId == null ? info.canVoteInNationalElection() : info.canVoteInDistrictElection(districtId);
    }
    private boolean beforeSilence(Election e) {
        Instant silence = e.schedule().silenceFrom();
        return silence != null && clock.instant().isBefore(silence)
            && Set.of(ElectionState.NOMINATIONS_OPEN, ElectionState.VERIFICATION, ElectionState.READY).contains(e.state());
    }
    private @Nullable String applicationBlockReason(Election e, long actor) {
        if (e.state() != ElectionState.NOMINATIONS_OPEN) return "Nabór kandydatur nie jest otwarty. Komisja musi ogłosić wybory, a zgłoszenia muszą być nadal otwarte.";
        Instant now = clock.instant(), start = e.schedule().nominationsOpenAt(), end = e.schedule().nominationsCloseAt();
        if (start == null || end == null) return "Nie ustalono terminu zgłoszeń.";
        if (now.isBefore(start)) return "Zgłaszanie kandydatur jeszcze się nie rozpoczęło.";
        if (!now.isBefore(end)) return "Termin zgłaszania kandydatur upłynął.";
        if (!beforeSilence(e)) return "Rozpoczęła się cisza wyborcza.";
        var info = rights.rightsOf(actor);
        if (!info.activeOrdinaryMember()) return "Kandydowanie wymaga aktywnego członkostwa zwyczajnego.";
        if (info.suspended()) return "Twoje konto ma zawieszone prawa wyborcze.";
        if (info.feeArrears()) return "Prawa wyborcze są zawieszone z powodu zaległości składkowych.";
        Long districtId = district(e);
        if (districtId != null && !districtId.equals(info.primaryDistrictId()))
            return "Te wybory wymagają przynależności macierzystej do okręgu: " + bodyName(districtId) + ".";
        return null;
    }
    private void requireApplicationOpen(Election e, long actor) {
        String reason = applicationBlockReason(e, actor);
        if (reason != null) throw new ForbiddenException("KKW_APPLICATION_BLOCKED", reason);
    }
    private PublicElection projection(Election e, long actor) {
        String reason = applicationBlockReason(e, actor);
        return new PublicElection(e.id(), e.title(), e.kind(), e.decisionReference(), e.state(), e.schedule(),
            bodyName(e.parameters() == null ? null : e.parameters().targetBodyId()), bodyName(district(e)), reason == null,
            requester(e.id()), reason == null ? "Możesz zgłosić kandydaturę i latarnik." : reason);
    }
    @Transactional(readOnly = true)
    public List<PublicElection> portal(long actor) {
        return elections.list().stream().filter(this::visible).map(e -> projection(e, actor)).toList();
    }
    @Transactional(readOnly = true)
    public PortalDetail portalDetail(long id, long actor) {
        Election e = elections.get(id);
        if (!visible(e)) throw new NotFoundException("Election", id);
        var candidates = elections.candidacies(id);
        List<PublishedCandidate> published = candidates.stream().filter(c -> c.decision() == VerificationDecision.ACCEPTED && c.withdrawnAt() == null && c.consentAt() != null)
             .map(c -> {
                Lantern v = publishedLantern(c.id());
                String number = jdbc.sql("SELECT COALESCE(member_id, '') FROM members WHERE id=:id").param("id",c.candidateMemberId()).query(String.class).optional().orElse("");
                return new PublishedCandidate(c.id(), c.candidateName(), c.questionId(), v==null?null:v.content(),v==null?null:v.graphic(),number,c.parityGroup(),v==null&&jdbc.sql("SELECT EXISTS(SELECT 1 FROM kkw_lantern_versions WHERE candidacy_id=:c AND status='PENDING' AND (content<>'' OR graphic IS NOT NULL))").param("c",c.id()).query(Boolean.class).single());
            }).toList();
        List<OwnCandidacy> own = candidates.stream().filter(c -> c.candidateMemberId() == actor)
            .map(c -> new OwnCandidacy(c.id(), c.questionId(), c.consentAt() != null, c.decision(), c.withdrawnAt() == null ? c.decisionReason() : c.withdrawalReason(), c.withdrawnAt() != null, versions(c.id()), c.parityGroup())).toList();
        ElectionResult result = e.state() == ElectionState.RESULT_PUBLISHED ? results.result(id) : null;
        List<PublicResult> publicResults = result == null ? List.of() : result.entries().stream()
            .map(v -> new PublicResult(v.candidateName(), v.votes(), v.outcome().name(), v.votesFor(), v.votesAgainst(), v.votesAbstain())).toList();
        return new PortalDetail(projection(e, actor), elections.questions(id), published, own, contacts(id), publicResults,
            beforeSilence(e) && eligible(e, actor), withdrawable(e), publicInfo(id));
    }
    public Candidacy submitNative(long id, NewCandidacy input, long actor) {
        Election e=lock(id);
        if(input.candidateMemberId()==actor) requireApplicationOpen(e, actor);
        if (input.candidateMemberId() != actor) throw new ForbiddenException("CANDIDACY_SELF_ONLY", "Only the candidate can submit the candidacy");
        Candidacy c = elections.submitCandidacy(id,input,actor);
        return c;
    }
    public void apply(long id, long actor, long question, @Nullable ParityGroup group, @Nullable String content, @Nullable String graphic) {
        Election e = lock(id);
        requireApplicationOpen(e, actor);
        Candidacy c = elections.submitCandidacy(id, new NewCandidacy(question, actor, group), actor);
        if (c.consentAt() == null) elections.recordConsent(id, c.id(), actor);
        saveVersion(c.id(), lanternText(content), validatedGraphic(graphic));
    }
    private Candidacy candidate(long id, long candidacy) {
        return elections.candidacies(id).stream().filter(c -> c.id() == candidacy).findFirst()
            .orElseThrow(() -> new NotFoundException("Candidacy", candidacy));
    }
    public void editLantern(long id, long candidacy, long actor, @Nullable String content, @Nullable String graphic, boolean removeGraphic) {
        Election e = lock(id);
        Candidacy c = candidate(id, candidacy);
        if (c.candidateMemberId() != actor || c.withdrawnAt() != null || c.decision() == VerificationDecision.REJECTED || !eligible(e, actor))
            throw new ForbiddenException("Brak uprawnień do edycji latarnika.");
        if (!beforeSilence(e)) throw new ConflictException("KKW_SILENCE", "Zmiany latarników są już zamknięte.");
        String image = removeGraphic ? null : graphic != null ? validatedGraphic(graphic) : versions(candidacy).stream().findFirst().map(Lantern::graphic).orElse(null);
        long version=saveVersion(candidacy, lanternText(content), image);
        notify(NotificationKind.KKW_LANTERN_SUBMITTED,new Audience.BodyMembers(e.kkwBodyId(),Set.of(actor)),id,"version:"+version);
    }
    private static String lanternText(@Nullable String value) {
        if(value == null) return "";
        if(value.length()>12000) throw new InvalidInputException("KKW_TEXT_INVALID","Maksymalnie 12000 znaków.");
        return value.strip();
    }
    private static final int MAX_GRAPHIC_BYTES = 10_000_000;
    private static final int MAX_GRAPHIC_DATA_URL = 23 + 4 * ((MAX_GRAPHIC_BYTES + 2) / 3);
    private static @Nullable String validatedGraphic(@Nullable String value) {
        if(value==null || value.isBlank()) return null;
        if(value.length()<=MAX_GRAPHIC_DATA_URL) {
            int comma=value.indexOf(',');
            if(comma>0) try {
                String mime=value.substring(0,comma);
                byte[] b=java.util.Base64.getDecoder().decode(value.substring(comma+1));
                boolean png=mime.equals("data:image/png;base64") && b.length>=8 && java.util.Arrays.equals(java.util.Arrays.copyOf(b,8),new byte[]{(byte)137,80,78,71,13,10,26,10});
                boolean jpg=mime.equals("data:image/jpeg;base64") && b.length>=3 && b[0]==(byte)255 && b[1]==(byte)216 && b[2]==(byte)255;
                if(b.length<=MAX_GRAPHIC_BYTES && (png||jpg)) return value;
            } catch(IllegalArgumentException ignored) { }
        }
        throw new InvalidInputException("KKW_GRAPHIC_INVALID","Grafika musi być plikiem PNG lub JPEG do 10 MB.");
    }
    private long saveVersion(long candidacy, String content, @Nullable String graphic) {
        jdbc.sql("UPDATE kkw_lantern_versions SET status='SUPERSEDED' WHERE candidacy_id=:c AND status='PENDING'")
            .param("c", candidacy).update();
        return jdbc.sql("INSERT INTO kkw_lantern_versions(candidacy_id,content,graphic) VALUES (:c,:content,:graphic) RETURNING id")
            .param("c", candidacy).param("content", content).param("graphic",graphic,java.sql.Types.VARCHAR).query(Long.class).single();
    }
    private List<Lantern> versions(long candidacy) {
        return jdbc.sql("SELECT * FROM kkw_lantern_versions WHERE candidacy_id=:id ORDER BY id DESC")
            .param("id", candidacy).query(KkwWorkflow::lantern).list();
    }
    private static Lantern lantern(ResultSet rs, int row) throws SQLException {
        return new Lantern(rs.getLong("id"), rs.getLong("candidacy_id"), rs.getString("content"), rs.getString("status"), instant(rs,"created_at"), rs.getString("note"),rs.getString("graphic"));
    }
    private @Nullable Lantern publishedLantern(long candidacy) {
        return jdbc.sql("SELECT * FROM kkw_lantern_versions WHERE candidacy_id=:id AND status='APPROVED' ORDER BY id DESC LIMIT 1")
            .param("id", candidacy).query(KkwWorkflow::lantern).optional().orElse(null);
    }
    public void decideLantern(long id, long candidacy, long version, long actor, EffectivePermissions permissions,
                              boolean approve, @Nullable String note) {
        Election e = lock(id);
        if (!canManageCommission(actor, permissions, e.kkwBodyId())) throw new ForbiddenException("ELECTIONS_MANAGE is required");
        Candidacy c = candidate(id, candidacy);
        if (c.candidateMemberId() == actor) throw new ForbiddenException("Nie można rozpatrywać własnego latarnika.");
        if (!beforeSilence(e)) throw new ConflictException("KKW_SILENCE", "Zmiany latarników są już zamknięte.");
        if (c.withdrawnAt() != null || c.decision() == VerificationDecision.REJECTED) throw new ConflictException("KKW_CANDIDACY_REJECTED", "Kandydatura została odrzucona.");
        // Review content independently. portalDetail publishes only accepted, consenting, non-withdrawn candidates.
        int changed = jdbc.sql("UPDATE kkw_lantern_versions SET status=:status,decided_at=now(),decided_by=:actor,note=:note WHERE id=:v AND candidacy_id=:c AND status='PENDING'")
            .param("status", approve ? "APPROVED" : "REJECTED").param("actor", actor).param("note", approve ? null : text(note,2000), java.sql.Types.VARCHAR)
            .param("v", version).param("c", candidacy).update();
        if (changed != 1) throw new ConflictException("KKW_STALE", "Wersja zmieniła się. Odśwież stronę.");
        notify(NotificationKind.KKW_LANTERN_DECIDED,new Audience.OfMember(c.candidateMemberId()),id,"version:"+version);
    }
    private boolean withdrawable(Election e) {
        return Set.of(ElectionState.NOMINATIONS_OPEN, ElectionState.VERIFICATION).contains(e.state())
            && e.beleniosUuid() == null && e.schedule().votingOpenAt() != null && clock.instant().isBefore(e.schedule().votingOpenAt());
    }
    public void withdraw(long id,long candidacy,long actor,EffectivePermissions permissions,@Nullable String reason) {
        Election e=lock(id); Candidacy c=candidate(id,candidacy);
        if(c.candidateMemberId()!=actor && !canManageCommission(actor,permissions,e.kkwBodyId())) throw new ForbiddenException("Brak uprawnień do wycofania.");
        if(!withdrawable(e) || c.withdrawnAt()!=null || c.decision()==VerificationDecision.REJECTED)
            throw new ConflictException("KKW_WITHDRAWAL_LOCKED","Wycofanie w tym stanie wymaga osobnego rozstrzygnięcia KKW.");
        String note=text(reason,500);
        jdbc.sql("UPDATE election_candidacies SET withdrawn_at=now(),withdrawn_by=:actor,withdrawal_reason=:note WHERE id=:c")
            .param("actor",actor).param("note",note).param("c",candidacy).update();
        jdbc.sql("INSERT INTO election_events(election_id,event_type,actor_member_id,payload,reason) VALUES (:id,'CANDIDACY_WITHDRAWN',:actor, jsonb_build_object('fields',jsonb_build_array('candidacy'),'ids',jsonb_build_object('candidacyId',:c)),:note)")
            .param("id",id).param("actor",actor).param("c",candidacy).param("note",note).update();
    }
    private PublicInfo publicInfo(long id) {
        String description=jdbc.sql("SELECT description FROM kkw_public_info WHERE election_id=:id").param("id",id).query(String.class).optional().orElse("");
        List<Document> docs=jdbc.sql("SELECT title,url FROM kkw_public_documents WHERE election_id=:id ORDER BY id").param("id",id).query((rs,n)->new Document(rs.getString("title"),rs.getString("url"))).list();
        return new PublicInfo(description,docs);
    }
    public void saveInfo(long id,long actor,EffectivePermissions permissions,PublicInfo info) {
        Election e=lock(id);
        if(!canManageCommission(actor,permissions,e.kkwBodyId())) throw new ForbiddenException("ELECTIONS_MANAGE is required");
        if(info.description()==null || info.description().length()>8000 || info.documents()==null || info.documents().size()>20)
            throw new InvalidInputException("KKW_DOCUMENT_INVALID","Maks. 8000 znaków opisu i 20 dokumentów.");
        // URLs are stored, not fetched. Only safe HTTPS hyperlinks are accepted.
        for(Document doc:info.documents()) {
            if(doc==null)throw new InvalidInputException("KKW_DOCUMENT_INVALID","Nieprawidłowy dokument.");
            text(doc.title(),200); String url=text(doc.url(),2000);
            try { var uri=java.net.URI.create(url); if(!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null)throw new IllegalArgumentException(); }
            catch(IllegalArgumentException ex){throw new InvalidInputException("KKW_DOCUMENT_INVALID","Dokument musi mieć prawidłowy adres HTTPS.");}
        }
        jdbc.sql("INSERT INTO kkw_public_info(election_id,description,updated_by) VALUES (:id,:description,:actor) ON CONFLICT(election_id) DO UPDATE SET description=excluded.description,updated_by=excluded.updated_by,updated_at=now()")
            .param("id",id).param("description",info.description().strip()).param("actor",actor).update();
        jdbc.sql("DELETE FROM kkw_public_documents WHERE election_id=:id").param("id",id).update();
        for(Document doc:info.documents())jdbc.sql("INSERT INTO kkw_public_documents(election_id,title,url) VALUES (:id,:title,:url)").param("id",id).param("title",doc.title().strip()).param("url",doc.url().strip()).update();
        jdbc.sql("INSERT INTO kkw_public_info_history(election_id,actor_id,snapshot) SELECT :id,:actor,jsonb_build_object('description',:description,'documents',COALESCE((SELECT jsonb_agg(jsonb_build_object('title',title,'url',url) ORDER BY id) FROM kkw_public_documents WHERE election_id=:id),'[]'::jsonb))")
            .param("id",id).param("actor",actor).param("description",info.description().strip()).update();
    }
    public void draw(long id,long actor,EffectivePermissions permissions,List<Long> excluded) {
        Election e=lock(id);
        if(!canManageCommission(actor,permissions,e.kkwBodyId()))throw new ForbiddenException("ELECTIONS_MANAGE is required");
        if(excluded==null)throw new InvalidInputException("KKW_ASSIGNMENT_INVALID","Nieprawidłowe wyłączenia.");
        var pool=new java.util.ArrayList<>(available(e).stream().map(Contact::memberId).filter(x->!excluded.contains(x)).toList());
        if(pool.size()<2)throw new ConflictException("KKW_ASSIGNMENT_INVALID","Za mało osób do losowania.");
        java.util.Collections.shuffle(pool,new java.security.SecureRandom());
        assign(id,actor,permissions,pool.subList(0,2));
    }
    private List<Contact> contacts(long id) {
        return jdbc.sql("SELECT m.id,m.preferred_name_first || ' ' || m.preferred_name_last AS name,m.domain_email FROM kkw_assignments a JOIN members m ON m.id=a.member_id WHERE a.election_id=:id AND NOT EXISTS (SELECT 1 FROM election_candidacies c WHERE c.election_id=a.election_id AND c.candidate_member_id=a.member_id) ORDER BY name")
            .param("id", id).query((rs,n)->new Contact(rs.getLong("id"),rs.getString("name"),rs.getString("domain_email"))).list();
    }
    private List<Contact> available(Election e) {
        Set<Long> candidates = new java.util.HashSet<>(elections.candidacies(e.id()).stream().map(Candidacy::candidateMemberId).toList());
        return memberships.findActiveByBodyId(e.kkwBodyId(), LocalDate.now(clock)).stream().map(m -> m.getMember())
            .filter(m -> !candidates.contains(m.getId())).map(m -> new Contact(m.getId(), m.getPreferredNameFirst()+" "+m.getPreferredNameLast(),m.getDomainEmail())).distinct().toList();
    }
    @Transactional(readOnly = true)
    public AdminDetail admin(long id, long actor, EffectivePermissions permissions) {
        Election e = elections.get(id);
        if (!canReadCommission(actor,permissions,e.kkwBodyId())) throw new ForbiddenException("ELECTIONS_READ is required");
        return new AdminDetail(elections.candidacies(id).stream().flatMap(c -> versions(c.id()).stream()).toList(), contacts(id), available(e),
            jdbc.sql("SELECT * FROM kkw_requests WHERE election_id=:id").param("id",id).query((rs,n)->readRequest(rs,permissions,actor)).optional().orElse(null),publicInfo(id),requester(id),beforeSilence(e),canManageCommission(actor,permissions,e.kkwBodyId()));
    }
    public void assign(long id, long actor, EffectivePermissions permissions, List<Long> selected) {
        Election e = lock(id);
        if (!canManageCommission(actor,permissions,e.kkwBodyId())) throw new ForbiddenException("ELECTIONS_MANAGE is required");
        if (e.state().isTerminal()) throw new ConflictException("KKW_CLOSED", "Procedura zakończona.");
        if (selected == null || selected.size() < 1 || selected.size() > 3 || new java.util.HashSet<>(selected).size() != selected.size()
            || !available(e).stream().map(Contact::memberId).toList().containsAll(selected)) throw new InvalidInputException("KKW_ASSIGNMENT_INVALID", "Wybierz 1–3 różne osoby z komisji, które nie kandydują.");
        jdbc.sql("DELETE FROM kkw_assignments WHERE election_id=:id").param("id", id).update();
        for (Long member : selected) jdbc.sql("INSERT INTO kkw_assignments(election_id,member_id,assigned_by) VALUES (:id,:member,:actor)")
            .param("id",id).param("member",member).param("actor",actor).update();
        String array = selected.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(",","{","}"));
        long assignment=jdbc.sql("INSERT INTO kkw_assignment_history(election_id,actor_id,member_ids) VALUES (:id,:actor,CAST(:ids AS BIGINT[])) RETURNING id")
            .param("id",id).param("actor",actor).param("ids",array).query(Long.class).single();
        for(Long member:selected)notify(NotificationKind.KKW_ASSIGNED,new Audience.OfMember(member),id,"assignment:"+assignment);
    }
    @Transactional(readOnly = true)
    public Options options() {
        return new Options(bodies.findAllWithTemplate().stream().filter(b -> b.kind()!=null && TARGETS.contains(b.kind()))
            .map(b->new Option(b.getId(),b.getName(),b.kind())).toList(), bodies.findAllByKind(BodyKind.ELECTORAL_COMMISSION).stream().map(b->new Option(b.getId(),b.getName(),b.kind())).toList());
    }
    private Request readRequest(ResultSet rs, EffectivePermissions permissions, long actor) throws SQLException {
        long commission = rs.getLong("commission_id");
        return new Request(rs.getLong("id"),rs.getLong("requester_id"),jdbc.sql("SELECT preferred_name_first || ' ' || preferred_name_last FROM members WHERE id=:id").param("id",rs.getLong("requester_id")).query(String.class).single(),commission,rs.getLong("target_id"),rs.getString("title"),ElectionKind.valueOf(rs.getString("kind")),rs.getInt("seats"),rs.getString("rationale"),
            new ElectionSchedule(rs.getTimestamp("nominations_open_at")==null?null:instant(rs,"nominations_open_at"),instant(rs,"nominations_close_at"),instant(rs,"verification_deadline_at"),instant(rs,"voting_open_at"),instant(rs,"voting_close_at"),instant(rs,"results_announcement_at"),instant(rs,"campaign_end_at"),rs.getBoolean("nominations_on_announcement")),
            rs.getString("status"),rs.getInt("revision"),rs.getString("note"),rs.getObject("election_id",Long.class),instant(rs,"created_at"),canManageCommission(actor,permissions,commission));
    }
    @Transactional(readOnly = true)
    public List<Request> requests(long actor, EffectivePermissions permissions) {
        return jdbc.sql("SELECT * FROM kkw_requests ORDER BY id DESC").query((rs,n)->readRequest(rs,permissions,actor)).list().stream()
            .filter(r->r.requesterId()==actor || canReadCommission(actor,permissions,r.commissionId())).toList();
    }
    private Request request(long id, EffectivePermissions permissions, long actor, boolean lock) {
        return jdbc.sql("SELECT * FROM kkw_requests WHERE id=:id"+(lock?" FOR UPDATE":"")).param("id",id)
            .query((rs,n)->readRequest(rs,permissions,actor)).optional().orElseThrow(()->new NotFoundException("Request",id));
    }
    @Transactional(readOnly = true)
    public List<History> history(long id,long actor,EffectivePermissions permissions) {
        Request r=request(id,permissions,actor,false);
        if(r.requesterId()!=actor && !canReadCommission(actor,permissions,r.commissionId())) throw new ForbiddenException("Brak dostępu do wniosku.");
        return jdbc.sql("SELECT action,created_at FROM kkw_request_history WHERE request_id=:id ORDER BY id DESC").param("id",id)
            .query((rs,n)->new History(rs.getString("action"),instant(rs,"created_at"))).list();
    }
    private void history(long id,long actor,String action) {
        jdbc.sql("INSERT INTO kkw_request_history(request_id,actor_id,action,snapshot) SELECT id,:actor,:action,to_jsonb(r) FROM kkw_requests r WHERE id=:id")
            .param("id",id).param("actor",actor).param("action",action).update();
    }
    private void validate(RequestInput input) {
        TBody target = body(input.targetId());
        if (target.kind()==null || !TARGETS.contains(target.kind()) || input.commissionId()!=commissionId()
            || (input.kind()!=ElectionKind.BODY && input.kind()!=ElectionKind.SUPPLEMENTARY) || input.seats()<1 || input.seats()>1000
            || input.schedule()==null || !input.schedule().complete() || input.schedule().campaignEndAt()==null)
            throw new InvalidInputException("KKW_REQUEST_INVALID","Uzupełnij organ, komisję, mandaty i terminarz.");
        input.schedule().validate(); if(input.schedule().nominationsOnAnnouncement() || input.schedule().campaignEndAt()!=null) input.schedule().validateQuarterHours(); text(input.title(),200); if(input.rationale()!=null && input.rationale().length()>5000) throw new InvalidInputException("KKW_TEXT_INVALID","Uzasadnienie jest zbyt długie.");
    }
    private JdbcClient.StatementSpec fields(JdbcClient.StatementSpec q, RequestInput input, String previousRationale) {
        ElectionSchedule s=java.util.Objects.requireNonNull(input.schedule());
        return q.param("title",text(input.title(),200)).param("kind",java.util.Objects.requireNonNull(input.kind()).name()).param("seats",input.seats()).param("rationale",input.rationale()==null ? previousRationale : input.rationale().strip())
            .param("target",input.targetId()).param("commission",input.commissionId())
            .param("announcement",s.nominationsOnAnnouncement()).param("a",s.nominationsOpenAt()==null?null:Timestamp.from(s.nominationsOpenAt()),java.sql.Types.TIMESTAMP).param("b",Timestamp.from(s.nominationsCloseAt()))
            .param("c",Timestamp.from(s.verificationDeadlineAt())).param("d",Timestamp.from(s.campaignEndAt()))
            .param("e",Timestamp.from(s.votingOpenAt())).param("f",Timestamp.from(s.votingCloseAt())).param("g",Timestamp.from(s.resultsAnnouncementAt()));
    }
    public long submitRequest(long actor, RequestInput input) {
        requireRequestMandate(actor);
        validate(input);
        long id=fields(jdbc.sql("""
            INSERT INTO kkw_requests(requester_id,commission_id,target_id,title,kind,seats,rationale,nominations_on_announcement,nominations_open_at,nominations_close_at,verification_deadline_at,campaign_end_at,voting_open_at,voting_close_at,results_announcement_at)
            VALUES (:actor,:commission,:target,:title,:kind,:seats,:rationale,:announcement,:a,:b,:c,:d,:e,:f,:g) RETURNING id
            """).param("actor",actor),input,"").query(Long.class).single(); history(id,actor,"SUBMITTED"); notify(NotificationKind.KKW_REQUEST_SUBMITTED,new Audience.BodyMembers(input.commissionId(),Set.of(actor)),id,"revision:1"); return id;
    }
    public void reviseRequest(long id,long actor,EffectivePermissions permissions,int revision,RequestInput input) {
        requireRequestMandate(actor);
        Request r=request(id,permissions,actor,true);
        if(r.requesterId()!=actor) throw new ForbiddenException("Tylko wnioskodawca może poprawić wniosek.");
        if(!r.status().equals("CORRECTION") || r.revision()!=revision) throw new ConflictException("KKW_STALE","Wniosek nie oczekuje na tę poprawkę.");
        validate(input);
        if(r.commissionId()!=input.commissionId()) throw new InvalidInputException("KKW_REQUEST_INVALID","Nie można zmienić komisji w korekcie.");
        fields(jdbc.sql("""
            UPDATE kkw_requests SET commission_id=:commission,target_id=:target,title=:title,kind=:kind,seats=:seats,rationale=:rationale,nominations_on_announcement=:announcement,nominations_open_at=:a,nominations_close_at=:b,verification_deadline_at=:c,campaign_end_at=:d,voting_open_at=:e,voting_close_at=:f,results_announcement_at=:g,status='PENDING',revision=revision+1,note=NULL,updated_at=now() WHERE id=:id
            """).param("id",id),input,r.rationale()).update(); history(id,actor,"RESUBMITTED"); notify(NotificationKind.KKW_REQUEST_SUBMITTED,new Audience.BodyMembers(r.commissionId(),Set.of(actor)),id,"revision:"+(r.revision()+1));
    }
    public @Nullable Long decideRequest(long id,long actor,EffectivePermissions permissions,RequestDecision decision) {
        Request r=request(id,permissions,actor,true);
        if(!canManageCommission(actor,permissions,r.commissionId())) throw new ForbiddenException("Brak uprawnień do rozpatrzenia wniosku.");
        if(r.requesterId()==actor) throw new ForbiddenException("KKW_SELF_REVIEW", "Własny wniosek musi rozpatrzyć inna uprawniona osoba z KKW.");
        if(!r.status().equals("PENDING") || r.revision()!=decision.revision()) throw new ConflictException("KKW_STALE","Wniosek został zmieniony.");
        String action=text(decision.action(),30); Long electionId=null;
        if(action.equals("APPROVED")) {
            String ref=text(decision.reference(),200);
            TBody target = body(r.targetId());
            Long districtId = target.kind() == BodyKind.DISTRICT_BOARD && target.getParentBody() != null ? target.getParentBody().getId() : null;
            ElectionKind kind = r.kind();
            electionId=elections.createDraft(new NewElection(r.title(),kind,districtId,r.commissionId(),ref),actor).id();
            elections.setSchedule(electionId,new ScheduleChange(r.schedule(),null,null),actor);
        } else if(!Set.of("CORRECTION","REJECTED").contains(action)) throw new InvalidInputException("KKW_REQUEST_INVALID","Nieprawidłowa decyzja.");
        String note=action.equals("APPROVED") ? null : text(decision.note(),2000);
        jdbc.sql("UPDATE kkw_requests SET status=:status,note=:note,election_id=:election,revision=revision+1,updated_at=now() WHERE id=:id")
            .param("status",action).param("note",note,java.sql.Types.VARCHAR).param("election",electionId,java.sql.Types.BIGINT).param("id",id).update();
        history(id,actor,action); notify(NotificationKind.KKW_REQUEST_DECIDED,new Audience.OfMember(r.requesterId()),id,"revision:"+(r.revision()+1)); return electionId;
    }
}
