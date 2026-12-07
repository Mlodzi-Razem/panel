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

package org.mlodzirazem.panel.services.panelapi.api.v1.accounts;

import org.mlodzirazem.panel.services.panelapi.accounts.WorkspaceAccountException;
import org.mlodzirazem.panel.services.panelapi.api.v1.common.ErrorResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = {WorkspaceAccountsController.class, PublicAccountActivationController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
class WorkspaceAccountsExceptionAdvice {
    @ExceptionHandler(WorkspaceAccountException.class)
    ResponseEntity<ErrorResponse> accounts(WorkspaceAccountException e) {
        HttpStatus status = switch (e.getKind()) {
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case CONFLICT -> HttpStatus.CONFLICT;
            case INVALID -> HttpStatus.UNPROCESSABLE_ENTITY;
            case UNAVAILABLE -> HttpStatus.BAD_GATEWAY;
        };

        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
            .body(ErrorResponse.of(e.getCode(), e.getCode()));
    }
}
