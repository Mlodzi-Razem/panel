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

package org.mlodzirazem.panel.services.panelapi.directory.provisioning;

import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.audit.AuditLog;
import org.mlodzirazem.panel.services.panelapi.audit.AuditPayload;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.AccountProvisioningFinished;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.AccountSubject;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.ProvisioningErrorCode;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.ProvisioningException;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.ProvisioningOperation;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.ProvisioningTaskState;
import org.mlodzirazem.panel.services.panelapi.directory.api.provisioning.SubjectKind;
import org.mlodzirazem.panel.services.panelapi.directory.provisioning.ProvisioningTasks.Task;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Component
@ConditionalOnProperty(prefix = "panel.directory.provisioning", name = "enabled", havingValue = "true")
class ProvisioningWorker {
    static final Duration LEASE = Duration.ofMinutes(5);

    private final ProvisioningGate gate;
    private final ProvisioningTasks tasks;
    private final ProvisioningExecutor executor;
    private final AccountRegistry registry;
    private final ProvisioningProperties properties;
    private final AuditLog auditLog;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final String owner = UUID.randomUUID().toString();
    private volatile @Nullable Instant throttledUntil;

    ProvisioningWorker(ProvisioningGate gate, ProvisioningTasks tasks, ProvisioningExecutor executor, AccountRegistry registry,
                       ProvisioningProperties properties, AuditLog auditLog, ApplicationEventPublisher events,
                       PlatformTransactionManager transactionManager, Clock clock) {
        this.gate = gate;
        this.tasks = tasks;
        this.executor = executor;
        this.registry = registry;
        this.properties = properties;
        this.auditLog = auditLog;
        this.events = events;
        this.transaction = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "${panel.directory.provisioning.poll-interval:15s}",
        fixedDelayString = "${panel.directory.provisioning.poll-interval:15s}")
    void poll() {
        try {
            runOnce();
        } catch (RuntimeException e) {
            log.error("provisioning poll failed: {}", e.getClass().getSimpleName());
        }
    }

    int runOnce() {
        if (!gate.enabled() || paused()) {
            return 0;
        }

        return runClaimed(tasks.claim(owner, clock.instant(), LEASE, properties.batchSize(), properties));
    }

    int runClaimed(List<Task> claimed) {
        for (Task task : claimed) {
            if (paused()) {
                tasks.reschedule(task.id(), owner, throttledUntil, null, false);
                continue;
            }

            try {
                process(task);
            } catch (RuntimeException e) {
                log.error("provisioning task {} could not be processed: {}", task.id(), e.getClass().getSimpleName());
            }
        }

        return claimed.size();
    }

    private boolean paused() {
        return throttledUntil != null && clock.instant().isBefore(throttledUntil);
    }

    private void process(Task task) {
        if (!tasks.extendLease(task.id(), owner, clock.instant().plus(LEASE))) {
            log.warn("provisioning task {} lost its lease before it started; another worker runs it", task.id());
            return;
        }

        try {
            ProvisioningExecutor.Result result = executor.run(task);

            if (result.deferUntil() != null) {
                tasks.reschedule(task.id(), owner, result.deferUntil(), null, false);
                return;
            }

            complete(task, null, result.alreadyDone(), result.accountId());
        } catch (ProvisioningException e) {
            fail(task, e);
        } catch (RuntimeException e) {
            log.error("provisioning task {} ({}) failed unexpectedly: {}", task.id(), task.operation(), e.getClass().getSimpleName());
            finishQuietly(task, ProvisioningErrorCode.INTERNAL);
        }
    }

    private void fail(Task task, ProvisioningException e) {
        ProvisioningErrorCode code = e.code();

        if (!retryable(task, code)) {
            log.warn("provisioning task {} ({}) failed: {}", task.id(), task.operation(), code);
            finishQuietly(task, code);
            return;
        }

        if (task.attempts() >= properties.maxAttempts()) {
            log.warn("provisioning task {} ({}) failed: ATTEMPTS_EXHAUSTED after {}", task.id(), task.operation(), code);
            finishQuietly(task, ProvisioningErrorCode.ATTEMPTS_EXHAUSTED);
            return;
        }

        Instant next = clock.instant().plus(delay(e, task.attempts()));
        log.info("provisioning task {} ({}) will be retried after {} (attempt {})", task.id(), task.operation(), code, task.attempts());

        if (code == ProvisioningErrorCode.GRAPH_THROTTLED && (throttledUntil == null || next.isAfter(throttledUntil))) {
            throttledUntil = next;
        }

        tasks.reschedule(task.id(), owner, next, code, true);
    }

    private boolean retryable(Task task, ProvisioningErrorCode code) {
        return switch (code) {
            case GRAPH_THROTTLED, GRAPH_UNAVAILABLE -> true;
            case GRAPH_FORBIDDEN -> accountOf(task) != null
                && accountOf(task).createdAt().plus(properties.forbiddenGrace()).isAfter(clock.instant());
            default -> false;
        };
    }

    Duration delay(ProvisioningException e, int attempts) {
        Duration retryAfter = e.retryAfter();

        if (retryAfter != null) {
            return retryAfter.compareTo(Duration.ofSeconds(1)) < 0 ? Duration.ofSeconds(1) : retryAfter;
        }

        long factor = 1L << Math.min(Math.max(attempts - 1, 0), 20);
        Duration backoff = properties.backoffInitial().multipliedBy(factor);

        if (backoff.compareTo(properties.backoffMax()) > 0) {
            backoff = properties.backoffMax();
        }

        double jitter = 0.8 + ThreadLocalRandom.current().nextDouble() * 0.4;
        Duration jittered = Duration.ofMillis((long) (backoff.toMillis() * jitter));

        return jittered.compareTo(properties.backoffMax()) > 0 ? properties.backoffMax() : jittered;
    }

    private AccountRegistry.@Nullable Account accountOf(Task task) {
        return registry.find(task.subject())
            .or(() -> task.relatedCaseId() == null ? java.util.Optional.empty()
                : registry.find(new AccountSubject.Candidate(task.relatedCaseId())))
            .orElse(null);
    }

    private void finishQuietly(Task task, ProvisioningErrorCode code) {
        try {
            complete(task, code, false, null);
        } catch (RuntimeException e) {
            log.error("provisioning task {} could not be finished: {}", task.id(), e.getClass().getSimpleName());
        }
    }

    private void complete(Task task, @Nullable ProvisioningErrorCode failure, boolean alreadyDone, @Nullable Long knownAccountId) {
        boolean succeeded = failure == null;
        Long accountId = knownAccountId != null ? knownAccountId : succeeded ? null : accountOf(task) == null ? null : accountOf(task).id();

        transaction.executeWithoutResult(status -> {
            boolean written = tasks.finish(task.id(), owner, succeeded ? ProvisioningTaskState.DONE : ProvisioningTaskState.FAILED,
                failure, clock.instant());

            if (!written) {
                log.warn("provisioning task {} lost its lease; the outcome is not recorded by this worker", task.id());
                return;
            }

            ProvisioningOutcomes.announce(auditLog, events, task, succeeded, failure, alreadyDone, accountId);
        });
    }
}
