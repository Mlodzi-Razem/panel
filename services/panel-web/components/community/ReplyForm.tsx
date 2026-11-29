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

"use client";

import React from "react";
import { useTranslations } from "next-intl";
import { replyAction } from "@/app/actions/community";
import ActionForm from "@/components/form/ActionForm";
import { TextAreaField } from "@/components/form/Fields";

export default function ReplyForm({threadId}: { threadId: string }) {
    const t = useTranslations('kawiarnia');
    return <ActionForm action={replyAction.bind(null, threadId)} submitLabel={t('reply')} successMessage={t('posted')}
                       resetOnSuccess ariaLabel={t('reply')}>
        <TextAreaField name="text" label={t('replyLabel')} required maxLength={3000}/>
    </ActionForm>;
}
