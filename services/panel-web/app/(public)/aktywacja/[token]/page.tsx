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

import type {Metadata} from "next";
import {getTranslations} from "next-intl/server";
import {getActivationOffer} from "@/panel-api/accounts/activation";
import ActivationForm from "./ActivationForm";
import ActivationShell from "./ActivationShell";
import {ActivationUnavailableScreen} from "./ActivationScreens";

export const dynamic = "force-dynamic";

export async function generateMetadata(): Promise<Metadata> {
    const t = await getTranslations("accounts.activation");
    return {
        title: t("metaTitle"),
        robots: {index: false, follow: false},
    };
}

export default async function ActivationPage({params}: {params: Promise<{token: string}>}) {
    const {token} = await params;
    const offer = await getActivationOffer(token);

    if (offer.kind !== "offer") {
        return <ActivationShell>
            <ActivationUnavailableScreen/>
        </ActivationShell>;
    }

    return <ActivationShell>
        <ActivationForm token={token} address={offer.address}/>
    </ActivationShell>;
}
