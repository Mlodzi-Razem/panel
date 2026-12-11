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
package org.mlodzirazem.panel.services.panelapi.api.v1.elections;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.CallerResolver;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.Caller;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.member.MemberStatus;
import org.mlodzirazem.panel.services.panelapi.core.error.ForbiddenException;
import org.mlodzirazem.panel.services.panelapi.elections.KkwWorkflow;
import org.mlodzirazem.panel.services.panelapi.elections.ParityGroup;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class KkwWorkflowController {
    private final CallerResolver callers;
    private final KkwWorkflow workflow;
    private Caller member() {
        Caller c=callers.require();
        if(c.member().getStatus()==MemberStatus.REMOVED || c.member().getStatus()==MemberStatus.FORM_REQUEST)
            throw new ForbiddenException("Portal jest dostępny dla osób członkowskich.");
        return c;
    }
    public record Application(long questionId, @Nullable ParityGroup parityGroup, @Nullable String content, boolean consent, @Nullable String graphic) {}
    public record Content(@Nullable String content, @Nullable String graphic, boolean removeGraphic) {}
    public record LanternDecision(boolean approve, @Nullable String note) {}
    public record Assignment(List<Long> memberIds) {}
    public record Revision(int revision, KkwWorkflow.RequestInput input) {}
    @GetMapping("/kkw/portal") public List<KkwWorkflow.PublicElection> portal() { return workflow.portal(member().id()); }
    @GetMapping("/kkw/portal/{id}") public KkwWorkflow.PortalDetail detail(@PathVariable("id") long id) { return workflow.portalDetail(id,member().id()); }
    @PostMapping("/kkw/portal/{id}/apply") public void apply(@PathVariable("id") long id,@RequestBody Application input) {
        var caller=member();
        if(!input.consent()) throw new org.mlodzirazem.panel.services.panelapi.core.error.InvalidInputException("CONSENT_REQUIRED","Potwierdź wolę kandydowania i publikację latarnika.");
        workflow.apply(id,caller.id(),input.questionId(),input.parityGroup(),input.content(),input.graphic());
    }
    @PutMapping("/kkw/portal/{id}/lantern/{candidacy}") public void edit(@PathVariable("id") long id,@PathVariable("candidacy") long candidacy,@RequestBody Content input) { workflow.editLantern(id,candidacy,member().id(),input.content(),input.graphic(),input.removeGraphic()); }
    @PostMapping("/kkw/portal/{id}/withdraw/{candidacy}") public void withdraw(@PathVariable("id") long id,@PathVariable("candidacy") long candidacy,@RequestBody Content input) {
        var c=callers.require(); workflow.withdraw(id,candidacy,c.id(),c.permissions(),input.content());
    }
    @GetMapping("/kkw/admin/{id}") public KkwWorkflow.AdminDetail admin(@PathVariable("id") long id) { var c=callers.require(); return workflow.admin(id,c.id(),c.permissions()); }
    @PostMapping("/kkw/admin/{id}/lantern/{candidacy}/{version}") public void decide(@PathVariable("id") long id,@PathVariable("candidacy") long candidacy,@PathVariable("version") long version,@RequestBody LanternDecision input) {
        var caller=callers.require(); workflow.decideLantern(id,candidacy,version,caller.id(),caller.permissions(),input.approve(),input.note());
    }
    @PutMapping("/kkw/admin/{id}/assignments") public void assign(@PathVariable("id") long id,@RequestBody Assignment input) {
        var caller=callers.require(); workflow.assign(id,caller.id(),caller.permissions(),input.memberIds());
    }
    @PutMapping("/kkw/admin/{id}/info") public void info(@PathVariable("id") long id,@RequestBody KkwWorkflow.PublicInfo input) { var c=callers.require(); workflow.saveInfo(id,c.id(),c.permissions(),input); }
    @PostMapping("/kkw/admin/{id}/draw") public void draw(@PathVariable("id") long id,@RequestBody Assignment input) { var c=callers.require(); workflow.draw(id,c.id(),c.permissions(),input.memberIds()); }
    @GetMapping("/kkw/access") public Map<String,Boolean> access() {
        var c=callers.require(); long commission=workflow.commissionId();
        return Map.of("read",workflow.canReadCommission(c.id(),c.permissions(),commission),"manage",workflow.canManageCommission(c.id(),c.permissions(),commission),"canSubmitRequest",workflow.canSubmitRequest(c.id()));
    }
    @GetMapping("/kkw/options") public KkwWorkflow.Options options() { callers.require(); return workflow.options(); }
    @GetMapping("/kkw/requests") public List<KkwWorkflow.Request> requests() { var c=callers.require(); return workflow.requests(c.id(),c.permissions()); }
    @PostMapping("/kkw/requests") public Map<String,Long> submit(@RequestBody KkwWorkflow.RequestInput input) { return Map.of("id",workflow.submitRequest(member().id(),input)); }
    @PutMapping("/kkw/requests/{id}") public void revise(@PathVariable("id") long id,@RequestBody Revision input) { var c=callers.require(); workflow.reviseRequest(id,c.id(),c.permissions(),input.revision(),input.input()); }
    @GetMapping("/kkw/requests/{id}/history") public List<KkwWorkflow.History> history(@PathVariable("id") long id) { var c=callers.require(); return workflow.history(id,c.id(),c.permissions()); }
    @PostMapping("/kkw/requests/{id}/decision") public Map<String,Long> decideRequest(@PathVariable("id") long id,@RequestBody KkwWorkflow.RequestDecision input) { var c=callers.require(); Long election=workflow.decideRequest(id,c.id(),c.permissions(),input); return election==null?Map.of():Map.of("electionId",election); }
}
