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
package org.mlodzirazem.panel.services.panelapi.elections.impl;

import lombok.RequiredArgsConstructor;
import org.mlodzirazem.panel.services.panelapi.core.error.ConflictException;
import org.mlodzirazem.panel.services.panelapi.elections.Election;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionEventType;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionParameters;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionProtocolService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResult;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResultService;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionService;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBody;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.body.TBodyRepository;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(ElectionProtocolProperties.class)
class DefaultElectionProtocolService implements ElectionProtocolService {
    private final ElectionService elections;
    private final ElectionResultService results;
    private final TBodyRepository bodies;
    private final ElectionProtocolProperties properties;
    private final ElectionEventLog eventLog;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public byte[] protocol(long electionId) {
        Election election = elections.get(electionId);
        ElectionResult result = results.result(electionId);

        if (result == null) {
            throw new ConflictException("RESULT_NOT_COMPUTED", "The result of the election is not computed");
        }

        ElectionParameters parameters = election.parameters();

        return ElectionProtocolPdf.render(new ElectionProtocolPdf.Data(
            election.id(),
            election.title(),
            election.kind(),
            election.decisionReference(),
            bodyName(election.kkwBodyId()),
            parameters == null ? "—" : bodyName(parameters.targetBodyId()),
            election.schedule().votingOpenAt(),
            election.schedule().votingCloseAt(),
            parameters == null ? null : parameters.rollDate(),
            parameters == null ? null : parameters.minTurnoutPercent(),
            parameters != null && parameters.blankVote(),
            result,
            properties.votingSiteUrl(),
            election.beleniosUuid(),
            election.electionFingerprint(),
            clock.instant(),
            eventLog.firstOccurrence(electionId, ElectionEventType.CREDENTIALS_SECRECY_VERIFIED)));
    }

    private String bodyName(long id) {
        return bodies.findById(id).map(TBody::getName).orElse("—");
    }
}
