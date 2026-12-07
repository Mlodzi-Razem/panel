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

import React, {useId, useState, useTransition} from "react";
import {useTranslations} from "next-intl";
import {activateAccountAction} from "@/app/actions/accounts";
import Button from "@/components/button/Button";
import {Notice} from "@/components/page/Page";
import formStyles from "@/components/form/Form.module.scss";
import {ActivationDoneScreen, ActivationUnavailableScreen} from "./ActivationScreens";
import styles from "./ActivationPage.module.scss";

const MIN_PASSWORD_LENGTH = 12;

type Failure = "tooShort" | "mismatch" | "invalid" | "error";

export default function ActivationForm({token, address}: {token: string; address: string}) {
    const t = useTranslations("accounts.activation");
    const baseId = useId();
    const [password, setPassword] = useState("");
    const [repeat, setRepeat] = useState("");
    const [failure, setFailure] = useState<Failure | null>(null);
    const [done, setDone] = useState<string | null>(null);
    const [gone, setGone] = useState(false);
    const [pending, startTransition] = useTransition();

    if (gone) {
        return <ActivationUnavailableScreen/>;
    }
    if (done !== null) {
        return <ActivationDoneScreen address={done}/>;
    }

    function submit(event: React.FormEvent<HTMLFormElement>) {
        event.preventDefault();
        if (pending) {
            return;
        }
        if (password.length < MIN_PASSWORD_LENGTH) {
            setFailure("tooShort");
            return;
        }
        if (password !== repeat) {
            setFailure("mismatch");
            return;
        }
        setFailure(null);
        startTransition(async () => {
            const outcome = await activateAccountAction(token, password);
            switch (outcome.kind) {
                case "done":
                    setPassword("");
                    setRepeat("");
                    setDone(outcome.address);
                    return;
                case "unavailable":
                    setGone(true);
                    return;
                case "tooShort":
                case "invalid":
                    setFailure(outcome.kind);
                    return;
                default:
                    setFailure("error");
            }
        });
    }

    const passwordId = `${baseId}-password`;
    const repeatId = `${baseId}-repeat`;

    return <section className={styles.card}>
        <h1 className={styles.title}>{t("title")}</h1>
        <p className={styles.address}>{address}</p>
        <form className={styles.form} onSubmit={submit} noValidate>
            <div className={formStyles.field}>
                <label className={formStyles.label} htmlFor={passwordId}>{t("password")}</label>
                <input id={passwordId}
                       name="password"
                       className={formStyles.input}
                       type="password"
                       autoComplete="new-password"
                       value={password}
                       minLength={MIN_PASSWORD_LENGTH}
                       maxLength={100}
                       required
                       onChange={event => setPassword(event.target.value)}/>
            </div>
            <div className={formStyles.field}>
                <label className={formStyles.label} htmlFor={repeatId}>{t("repeat")}</label>
                <input id={repeatId}
                       name="repeat"
                       className={formStyles.input}
                       type="password"
                       autoComplete="new-password"
                       value={repeat}
                       maxLength={100}
                       required
                       onChange={event => setRepeat(event.target.value)}/>
            </div>
            <div aria-live="polite">
                {failure && <Notice tone="danger" role="alert">{t(`errors.${failure}`)}</Notice>}
            </div>
            <div className={styles.actions}>
                <Button type="submit" disabled={pending}>{pending ? t("submitting") : t("submit")}</Button>
            </div>
        </form>
    </section>;
}
