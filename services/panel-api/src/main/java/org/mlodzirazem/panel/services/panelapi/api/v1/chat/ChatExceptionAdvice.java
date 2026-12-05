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

package org.mlodzirazem.panel.services.panelapi.api.v1.chat;

import org.mlodzirazem.panel.services.panelapi.api.v1.common.ErrorResponse;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(assignableTypes = ChatController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
class ChatExceptionAdvice {
    @ExceptionHandler(ChatClientException.class)
    ResponseEntity<ErrorResponse> chat(ChatClientException e) {
        HttpStatus status = switch (e.getKind()) {
            case GRANT_REQUIRED -> HttpStatus.CONFLICT;
            case THROTTLED -> HttpStatus.SERVICE_UNAVAILABLE;
            case NOT_FOUND -> HttpStatus.NOT_FOUND;
            case INVALID -> HttpStatus.BAD_REQUEST;
            case FORBIDDEN -> HttpStatus.FORBIDDEN;
            case TOO_LARGE -> HttpStatus.valueOf(413);
            case UPSTREAM -> HttpStatus.BAD_GATEWAY;
        };

        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON)
            .body(ErrorResponse.of(e.getCode(), e.getMessage()));
    }
}
