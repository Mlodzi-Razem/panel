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

package org.mlodzirazem.panel.services.panelapi.chatclient;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.AttachmentContent;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.DirectResult;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessagePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.MessageView;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.PostRequest;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.ReactionDetail;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.SpacePage;
import org.mlodzirazem.panel.services.panelapi.chatclient.ChatClientModels.UploadFile;

import java.util.List;

public interface ChatClientService {
    SpacePage spaces(long memberId, @Nullable String pageToken);

    MessagePage messages(long memberId, String space, @Nullable String pageToken, @Nullable String thread);

    default MessageView post(long memberId, String space, PostRequest request) {
        return post(memberId, space, request, List.of());
    }

    MessageView post(long memberId, String space, PostRequest request, List<UploadFile> files);

    MessageView edit(long memberId, String message, String text);

    void delete(long memberId, String message);

    void addReaction(long memberId, String message, String emoji);

    void removeReaction(long memberId, String message, String emoji);

    List<ReactionDetail> reactions(long memberId, String message);

    void markRead(long memberId, String space);

    DirectResult direct(long memberId, String email);

    AttachmentContent attachment(long memberId, String attachment);
}
