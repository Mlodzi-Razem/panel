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
import Link from "next/link";
import {useTranslations} from "next-intl";
import {CheckCircleIcon, WarningCircleIcon} from "@phosphor-icons/react/ssr";
import styles from "./ActivationPage.module.scss";

export function ActivationUnavailableScreen() {
    const t = useTranslations("accounts.activation.unavailable");
    return <section className={styles.card}>
        <div className={styles.statusBlock}>
            <span className={`${styles.statusIcon} ${styles.statusIconDanger}`} aria-hidden>
                <WarningCircleIcon weight="fill"/>
            </span>
            <h1 className={styles.title}>{t("title")}</h1>
            <p className={styles.body}>{t("body")}</p>
        </div>
    </section>;
}

export function ActivationDoneScreen({address}: {address: string}) {
    const t = useTranslations("accounts.activation.done");
    return <section className={styles.card}>
        <div className={styles.statusBlock}>
            <span className={`${styles.statusIcon} ${styles.statusIconSuccess}`} aria-hidden>
                <CheckCircleIcon weight="fill"/>
            </span>
            <h1 className={styles.title}>{t("title")}</h1>
            <p className={styles.address}>{address}</p>
            <Link href="/login" className={styles.signIn}>{t("signIn")}</Link>
        </div>
    </section>;
}
