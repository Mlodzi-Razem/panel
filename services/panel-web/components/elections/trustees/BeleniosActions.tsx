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
import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";
import ActionButton from "@/components/form/ActionButton";
import {
    beleniosResultAction,
    beleniosSetupAction,
    beleniosSyncAction,
    beleniosTallyAction,
} from "@/app/actions/elections";
import formStyles from "@/components/form/Form.module.scss";

export default function BeleniosActions({electionId, canSetup, canSync, canTally, canFetch, waitingForTrustees=false}: {
    electionId: number;
    canSetup: boolean;
    waitingForTrustees?: boolean;
    canSync: boolean;
    canTally: boolean;
    canFetch: boolean;
}) {
    const t = useTranslations("elections.trustees.belenios");
    const router = useRouter();
    const refresh = () => router.refresh();

    return <div className={formStyles.buttons}>
        {canSetup && <ActionButton variant="primary" label={waitingForTrustees?"Sprawdź gotowość kluczy i dokończ konfigurację":"Przygotuj głosowanie w Beleniosie"} onSuccess={refresh}
                                   action={() => beleniosSetupAction(electionId)}/>}
        {canSync && <ActionButton label={t("sync")} onSuccess={refresh}
                                  action={() => beleniosSyncAction(electionId)}/>}
        {canTally && <ActionButton variant="danger" label={t("tally")} confirmMessage={t("tallyConfirm")}
                                   onSuccess={refresh} action={() => beleniosTallyAction(electionId)}/>}
        {canFetch && <ActionButton label={t("fetchResult")} onSuccess={refresh}
                                   action={() => beleniosResultAction(electionId)}/>}
    </div>;
}
