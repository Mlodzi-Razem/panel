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
import { useTranslations } from "next-intl";
import { CheckCircleIcon } from "@phosphor-icons/react/ssr";
import { Month, Money } from "@/components/fees/format";
import { Badge, Card } from "@/components/page/Page";
import { EmptyState } from "@/components/ui/Blocks";
import { MyFees } from "@/panel-api/fees/types";
import styles from "./Start.module.scss";

export default function MyAffairs({fees, recruitment}: {
    fees: MyFees | null;
    recruitment: Record<string, number> | null;
}) {
    const t = useTranslations('start');
    const toConduct = recruitment?.['TO_CONDUCT'] ?? 0;
    const recommended = (recruitment?.['RECOMMENDED'] ?? 0) + (recruitment?.['ZK_VOTING'] ?? 0);
    const nothing = fees === null && recruitment === null;
    return <Card id="start-affairs" title={t('affairsTitle')}>
        {nothing
            ? <EmptyState icon={<CheckCircleIcon aria-hidden/>} title={t('affairsEmpty')}/>
            : <ul className={styles.affairs}>
                {fees && <li className={styles.affair}>
                    <Link href="/fees">
                        <strong>{t('fees')}</strong><br/>
                        <small>{fees.arrears.months > 0
                            ? t('feesArrears', {months: fees.arrears.months})
                            : fees.nextDue
                                ? <>{t('feesNext')} <Month value={fees.nextDue.month}/>: <Money value={fees.nextDue.amount}/></>
                                : t('feesOk')}</small>
                    </Link>
                    <Badge tone={fees.arrears.months > 0 ? 'danger' : 'success'}>
                        {fees.arrears.months > 0 ? t('feesDue') : t('feesPaid')}
                    </Badge>
                </li>}
                {recruitment && <li className={styles.affair}>
                    <Link href="/rekrutacja">
                        <strong>{t('recruitment')}</strong><br/>
                        <small>{t('recruitmentCounts', {conduct: toConduct, voting: recommended})}</small>
                    </Link>
                    {toConduct > 0 && <Badge tone="warning">{toConduct}</Badge>}
                </li>}
            </ul>}
    </Card>;
}
