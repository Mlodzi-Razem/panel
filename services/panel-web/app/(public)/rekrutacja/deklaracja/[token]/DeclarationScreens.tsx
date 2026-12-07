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

import React from "react";
import {useTranslations} from "next-intl";
import {CheckCircleIcon, HourglassMediumIcon, WarningCircleIcon} from "@phosphor-icons/react/ssr";
import styles from "./DeclarationPage.module.scss";

export type DeclarationStatusKind = "unavailable" | "expired" | "closed" | "error";

export function LinkUnavailableScreen() {
    const t = useTranslations("recruitmentDeclaration.status");
    return <section className={styles.card}>
        <div className={styles.statusBlock}>
            <span className={`${styles.statusIcon} ${styles.statusIconDanger}`} aria-hidden>
                <WarningCircleIcon weight="fill"/>
            </span>
            <h1 className={styles.statusTitle}>{t("linkTitle")}</h1>
            <p className={styles.statusBody}>{t("linkBody")}</p>
            <p className={styles.statusBody}>{t("contactHint")}</p>
        </div>
    </section>;
}

export function FinalScreen() {
    const t = useTranslations("recruitmentDeclaration.final");
    const tContact = useTranslations("recruitmentDeclaration.status");
    return <section className={styles.card}>
        <div className={styles.statusBlock}>
            <span className={`${styles.statusIcon} ${styles.statusIconSuccess}`} aria-hidden>
                <CheckCircleIcon weight="fill"/>
            </span>
            <h1 className={styles.statusTitle}>{t("title")}</h1>
            <p className={styles.statusBody}>{t("lead")}</p>
            <h2 className={styles.cardTitle}>{t("probationTitle")}</h2>
            <p className={styles.statusBody}>{t("probationBody")}</p>
            <p className={styles.statusBody}>{tContact("contactHint")}</p>
        </div>
    </section>;
}

export function PendingScreen() {
    const t = useTranslations("recruitmentDeclaration.pending");
    const tContact = useTranslations("recruitmentDeclaration.status");
    return <section className={styles.card}>
        <div className={styles.statusBlock}>
            <span className={`${styles.statusIcon} ${styles.statusIconSuccess}`} aria-hidden>
                <HourglassMediumIcon weight="fill"/>
            </span>
            <h1 className={styles.statusTitle}>{t("title")}</h1>
            <p className={styles.statusBody}>{t("lead")}</p>
            <p className={styles.statusBody}>{tContact("contactHint")}</p>
        </div>
    </section>;
}
