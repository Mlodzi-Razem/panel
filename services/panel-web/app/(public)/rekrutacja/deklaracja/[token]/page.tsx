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
import {getDeclarationForm} from "@/panel-api/recruitment/declarationForm";
import DeclarationShell from "./DeclarationShell";
import DeclarationWizard from "./DeclarationWizard";
import {FinalScreen, LinkUnavailableScreen, PendingScreen} from "./DeclarationScreens";

export const dynamic = "force-dynamic";

export async function generateMetadata(): Promise<Metadata> {
    const t = await getTranslations("recruitmentDeclaration");
    return {
        title: t("metaTitle"),
        robots: {index: false, follow: false},
    };
}

export default async function DeclarationFormPage({params}: {params: Promise<{token: string}>}) {
    const {token} = await params;
    const result = await getDeclarationForm(token);

    if (result.kind !== "form") {
        return <DeclarationShell>
            <LinkUnavailableScreen/>
        </DeclarationShell>;
    }

    const {status, expiresAt, scanState} = result.form;
    if (status === "SIGNED") {
        return <DeclarationShell>
            <FinalScreen/>
        </DeclarationShell>;
    }

    if (scanState === "PENDING") {
        return <DeclarationShell>
            <PendingScreen/>
        </DeclarationShell>;
    }

    return <DeclarationShell>
        <DeclarationWizard token={token}
                           expiresAt={expiresAt ?? ""}
                           initialStep={status === "FILLED" ? "upload" : "landing"}/>
    </DeclarationShell>;
}
