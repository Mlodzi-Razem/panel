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
import { useTranslations } from "next-intl";
import { Badge } from "@/components/page/Page";
import { FormattedCaseDate, caseStatusTone } from "@/components/recruitment/format";
import styles from "@/components/recruitment/recruitment.module.scss";
import { Stage } from "@/components/recruitment/stages";

/**
 * The case stages as a track: horizontal on wide screens, vertical below 768 px. Past stages carry their date,
 * the current one is marked with aria-current="step" and owns the actions (children), which the page fills from
 * the server's transitions. Purely presentational: no state machine lives here.
 */
export default function CaseStageTrack({stages, children}: {
    stages: Stage[];
    children?: React.ReactNode;
}) {
    const t = useTranslations("recruitment");
    const tEnums = useTranslations("enums");
    const current = stages.find(stage => stage.state === "current");
    const currentLabel = current ? tEnums(`recruitmentStatus.${current.status}`) : "";

    return <div className={styles.stageTrackWrap}>
        <ol className={styles.stageTrack} aria-label={t("stageTrackLabel")}>
            {stages.map(stage => {
                const label = tEnums(`recruitmentStatus.${stage.status}`);
                const stateLabel = stage.state === "current" ? t("stageCurrent")
                    : stage.state === "done" ? t("stageDone")
                        : stage.state === "skipped" ? t("stageSkipped") : t("stageUpcoming");

                return <li key={stage.status}
                           className={styles.stage}
                           data-state={stage.state}
                           data-tone={stage.status === "REJECTED" ? "danger" : caseStatusTone(stage.status)}
                           aria-current={stage.state === "current" ? "step" : undefined}>
                    <span className={styles.stageMarker} aria-hidden/>
                    <span className={styles.stageBody}>
                        <span className={styles.stageName}>{label}</span>
                        <span className={styles.stageMeta}>
                            <span className={styles.visuallyHidden}>{stateLabel}: </span>
                            {stage.date
                                ? <FormattedCaseDate value={stage.date}/>
                                : stage.state === "done" ? <span>{t("stageNoDate")}</span> : null}
                        </span>
                    </span>
                </li>;
            })}
        </ol>
        {children && <div className={styles.stageActions} role="group"
                          aria-label={t("stageActionsTitle", {status: currentLabel})}>
            <p className={styles.stageActionsTitle}>
                <Badge tone={current ? caseStatusTone(current.status) : "neutral"}>{currentLabel}</Badge>
                {" "}{t("stageActionsTitle", {status: currentLabel})}
            </p>
            {children}
        </div>}
    </div>;
}
