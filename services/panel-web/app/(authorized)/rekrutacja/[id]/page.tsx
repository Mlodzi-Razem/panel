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
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

import React from "react";
import Link from "next/link";
import { getTranslations } from "next-intl/server";
import { updateRecruitmentCaseAction, sendCaseReminderAction, addCaseNoteAction } from "@/app/actions/recruitment";
import ActionButton from "@/components/form/ActionButton";
import ActionForm from "@/components/form/ActionForm";
import { TextAreaField, TextField } from "@/components/form/Fields";
import ApiErrorNotice from "@/components/members/ApiErrorNotice";
import CaseClocks from "@/components/recruitment/CaseClocks";
import CaseDecisions from "@/components/recruitment/CaseDecisions";
import CaseStageTrack from "@/components/recruitment/CaseStageTrack";
import CaseTimeline from "@/components/recruitment/CaseTimeline";
import CaseTransitions, { DecidingBodyOption } from "@/components/recruitment/CaseTransitions";
import CandidateDataCorrection from "@/components/recruitment/CandidateDataCorrection";
import DuplicateWarnings from "@/components/recruitment/DuplicateWarnings";
import DeclarationLinkButton from "@/components/recruitment/DeclarationLinkButton";
import DeclarationScanButton from "@/components/recruitment/DeclarationScanButton";
import { candidateName, caseStatusTone, FormattedCaseDate } from "@/components/recruitment/format";
import { buildStages } from "@/components/recruitment/stages";
import styles from "@/components/recruitment/recruitment.module.scss";
import {
    Badge,
    Card,
    DescriptionList,
    Muted,
    Notice,
    Page,
} from "@/components/page/Page";
import { requireMe } from "@/panel-api/members/requireMe";
import { getCaseTransitions, getRecruitmentCase } from "@/panel-api/members/recruitment";
import { listBodies } from "@/panel-api/members/bodies";
import { PERMISSIONS } from "@/panel-api/members/types";

const nonBlank = (v: string | null | undefined): v is string => typeof v === "string" && v.trim() !== "";

/** The statuses whose edges belong to the M3 engine — decision input appears from here on. */
const POST_DECLARATION_STATUSES = [
    'DECLARATION_RECEIVED', 'PROBATION', 'PROBATION_EXTENDED', 'ZO_RECOMMENDED', 'ZK_VOTING', 'ACCEPTED', 'REJECTED',
];

export default async function RecruitmentCasePage({params}: { params: Promise<{ id: string }> }) {
    const me = await requireMe();
    if (!me) {
        return null;
    }

    const {id} = await params;
    const caseId = Number.parseInt(id, 10);
    const t = await getTranslations("recruitment");
    const tEnums = await getTranslations("enums");

    const detail = await getRecruitmentCase(caseId);
    if (!detail.ok) {
        return <Page title={t("caseTitle", {id})} backHref="/rekrutacja" backLabel={t("title")}>
            <ApiErrorNotice error={detail.error}/>
        </Page>;
    }

    const candidateCase = detail.data;
    // the API omits null fields (NON_NULL), so an open case has no closedAt at all
    const open = candidateCase.closedAt == null;
    const postDeclaration = POST_DECLARATION_STATUSES.includes(candidateCase.status);
    const transitionsResult = await getCaseTransitions(caseId);
    const bodiesResult = await listBodies();

    const canManage = me.permissions.perDistrict
        .some(d => d.districtId === candidateCase.district.id
            && d.permissions.includes(PERMISSIONS.recruitmentManage));
    const canApprove = open && me.permissions.global.includes(PERMISSIONS.recruitmentApprove);

    // The deciding bodies the decision forms offer: the ZO of the case district (assessment,
    // resolution) and the ZK (national approvals); any other body would fail the engine checks.
    let districtBoard: DecidingBodyOption | null = null;
    let nationalBoard: DecidingBodyOption | null = null;
    if (bodiesResult.ok) {
        districtBoard = bodiesResult.data
            .find(body => body.kind === "DISTRICT_BOARD" && body.parentBodyId === candidateCase.district.id)
            ?? null;
        nationalBoard = bodiesResult.data.find(body => body.kind === "NATIONAL_BOARD") ?? null;
    }

    // the latest refused declaration, if any: the board sees why the candidate could not file it
    const lastBlock = [...candidateCase.events].reverse().find(event => event.eventType === "DECLARATION_BLOCKED");
    const blockPayload = (lastBlock?.payload && typeof lastBlock.payload === "object"
        ? lastBlock.payload : {}) as Record<string, unknown>;
    const blockReason = typeof blockPayload["reason"] === "string" ? blockPayload["reason"] : null;
    const stages = buildStages(candidateCase);

    const nameComparison = candidateCase.candidateNameComparison ?? null;
    const intakeName = [candidateCase.candidateFirstName, candidateCase.candidateLastName]
        .filter(nonBlank).join(" ");
    const declaredName = [nameComparison?.declarationPreferred?.first, nameComparison?.declarationPreferred?.last]
        .filter(nonBlank).join(" ");
    const nameMatch = nameComparison?.match ?? "INCOMPLETE";

    return <Page title={candidateName(candidateCase) || t("caseTitle", {id})}
                 backHref="/rekrutacja"
                 backLabel={t("title")}>
        <Card id="przeglad">
            <div className={styles.actions}>
                <Badge tone={caseStatusTone(candidateCase.status)}>
                    {tEnums(`recruitmentStatus.${candidateCase.status}`)}
                </Badge>
                <Badge tone="neutral">{tEnums(`recruitmentSource.${candidateCase.source}`)}</Badge>
                {candidateCase.rejectionReason && <Badge tone="danger">
                    {tEnums(`recruitmentRejectionReason.${candidateCase.rejectionReason}`)}
                </Badge>}
                {!open && <Muted>{t("closedOn")} <FormattedCaseDate value={candidateCase.closedAt}/></Muted>}
                {candidateCase.anonymizedAt && <Badge tone="neutral">{t("anonymizedBadge")}</Badge>}
            </div>
            {candidateCase.anonymizedAt
                ? <p className={styles.reason}>
                    {t("anonymizedOn")} <FormattedCaseDate value={candidateCase.anonymizedAt}/>
                    {" · "}{t("artifactsPurgedOn")} <FormattedCaseDate value={candidateCase.artifactsPurgedAt}/>
                </p>
                : candidateCase.anonymizationDueOn && <p className={styles.reason}>
                    {t("anonymizationDue")} <FormattedCaseDate value={candidateCase.anonymizationDueOn}/>
                    {candidateCase.artifactsDueOn && <>
                        {" · "}{t("artifactsDue")} <FormattedCaseDate value={candidateCase.artifactsDueOn}/>
                    </>}
                </p>}
            {open && candidateCase.status === "AWAITING_DECLARATION" && lastBlock && <Notice tone="danger" role="status">
                <p className={styles.blockedBanner}>
                    {t("blockedBanner", {
                        reason: blockReason && t.has(`blockReason.${blockReason}`)
                            ? t(`blockReason.${blockReason}`)
                            : t("blockedBannerUnknown"),
                    })}
                </p>
            </Notice>}
            {open && <DuplicateWarnings warnings={candidateCase.duplicateWarnings}/>}
            {candidateCase.rejectionNote && <p className={styles.rejectionNote}>
                <strong>{t("rejectionNoteShown")}:</strong> {candidateCase.rejectionNote}
            </p>}
            <DescriptionList>
                <div><dt>{t("fields.district")}</dt><dd>{candidateCase.district.name}</dd></div>
                <div><dt>{t("fields.email")}</dt><dd>{candidateCase.candidateEmail ?? "—"}</dd></div>
                <div><dt>{t("fields.phone")}</dt><dd>{candidateCase.candidatePhone ?? "—"}</dd></div>
                <div><dt>{t("fields.profile")}</dt><dd>{candidateCase.candidateSocialProfileUrl ?? "—"}</dd></div>
                <div><dt>{t("fields.birthDate")}</dt><dd>{candidateCase.candidateBirthDate ?? "—"}</dd></div>
                {candidateCase.acceptedMemberId != null && <div>
                    <dt>{t("admittedMember")}</dt>
                    <dd>
                        <Link href={`/members/${candidateCase.acceptedMemberId}`}
                              aria-label={t("openMemberRecord")}>
                            {candidateCase.acceptedMemberNumber ?? candidateCase.acceptedMemberId}
                        </Link>
                    </dd>
                </div>}
                {candidateCase.acceptedOn && <div>
                    <dt>{t("admittedOn")}</dt>
                    <dd><FormattedCaseDate value={candidateCase.acceptedOn}/></dd>
                </div>}
                <div><dt>{t("openedAt")}</dt><dd><FormattedCaseDate value={candidateCase.createdAt}/></dd></div>
                <div><dt>{t("updatedAt")}</dt><dd><FormattedCaseDate value={candidateCase.updatedAt}/></dd></div>
            </DescriptionList>
        </Card>

        {postDeclaration && candidateCase.declarationReceivedOn && <Card title={t("clocksCard")}
                                                                          hint={t("clocksCardHint")}>
            <CaseClocks candidateCase={candidateCase}/>
        </Card>}

        <Card title={t("transitionsCard")} hint={t("transitionsHint")}>
            <CaseStageTrack stages={stages}>
                {transitionsResult.ok && bodiesResult.ok && districtBoard
                    ? <CaseTransitions caseId={caseId} transitions={transitionsResult.data.transitions}
                                       canManage={canManage && open}
                                       canApprove={canApprove}
                                       postDeclaration={postDeclaration}
                                       districtBoard={districtBoard}
                                       nationalBoard={nationalBoard}/>
                    : <ApiErrorNotice error={transitionsResult.ok
                        ? (bodiesResult.ok
                            ? {status: 500, code: "INVALID_RESPONSE", message: ""}
                            : bodiesResult.error)
                        : transitionsResult.error}/>}
            </CaseStageTrack>
            {canManage && open && <div className={styles.actions}>
                <ActionButton action={sendCaseReminderAction.bind(null, caseId)}
                              label={t("sendReminder")}
                              variant="outline"
                              ariaLabel={t("sendReminderAria")}/>
                {candidateCase.status === "AWAITING_DECLARATION" && canManage
                    && <DeclarationLinkButton caseId={caseId}/>}
                {candidateCase.status === "AWAITING_DECLARATION" && canManage
                    && <DeclarationScanButton caseId={caseId}
                                              formalIdentifierPresent={candidateCase.formalIdentifierPresent}/>}
            </div>}
        </Card>

        <Card title={t("stageNamesCard")} hint={t("stageNamesHint")}>
            <DescriptionList>
                <div><dt>{t("stageCase")}</dt><dd>{intakeName || "—"}</dd></div>
                <div>
                    <dt>{t("stageDeclaration")}</dt>
                    <dd>{declaredName
                        ? <>
                            {declaredName}{" "}
                            {nameMatch === "SAME" && <Badge tone="success">{t("matchSame")}</Badge>}
                            {nameMatch === "DIFFERENT" && <Badge tone="info">{t("matchDifferent")}</Badge>}
                        </>
                        : <Muted>{candidateCase.formalIdentifierPresent ? t("declarationNotGiven") : t("declarationPending")}</Muted>}
                    </dd>
                </div>
                <div>
                    <dt>{t("stageInUse")}</dt>
                    <dd>
                        <strong>{candidateName(candidateCase) || "—"}</strong>
                        {candidateCase.candidateNameSource && <> <Muted>{t(`nameSource.${candidateCase.candidateNameSource}`)}</Muted></>}
                        {candidateCase.candidatePronouns && <> <Muted>({candidateCase.candidatePronouns})</Muted></>}
                    </dd>
                </div>
            </DescriptionList>
        </Card>

        {candidateCase.formalIdentifierPresent && <Card title={t("formalDataCard")} hint={t("formalDataHint")}>
            <DescriptionList>
                <div><dt>{t("correction.formalFirstName")}</dt><dd>{candidateCase.candidateFormalFirstName ?? "—"}</dd></div>
                <div><dt>{t("correction.formalLastName")}</dt><dd>{candidateCase.candidateFormalLastName ?? "—"}</dd></div>
                <div><dt>{t("correction.preferredFirstName")}</dt><dd>{candidateCase.candidatePreferredFirstName ?? "—"}</dd></div>
                <div><dt>{t("correction.preferredLastName")}</dt><dd>{candidateCase.candidatePreferredLastName ?? "—"}</dd></div>
                <div><dt>{t("correction.pronouns")}</dt><dd>{candidateCase.candidatePronouns ?? "—"}</dd></div>
                <div><dt>{t("correction.personalId")}</dt><dd>{t("personalIdOnFile")}</dd></div>
            </DescriptionList>
            {canManage && open && <div className={styles.actions}>
                <CandidateDataCorrection caseId={caseId} data={{
                    formalFirstName: candidateCase.candidateFormalFirstName ?? "",
                    formalLastName: candidateCase.candidateFormalLastName ?? "",
                    preferredFirstName: candidateCase.candidatePreferredFirstName ?? "",
                    preferredLastName: candidateCase.candidatePreferredLastName ?? "",
                    pronouns: candidateCase.candidatePronouns ?? "",
                }}/>
            </div>}
        </Card>}

        {postDeclaration && candidateCase.status !== "REJECTED" && candidateCase.status !== "ACCEPTED"
            && <Card title={t("decisionsCard")} hint={t("decisionsCardHint")}>
                <CaseDecisions caseId={caseId}
                               decisions={candidateCase.decisions}
                               status={candidateCase.status}
                               canManage={canManage && open}
                               canApprove={canApprove}/>
            </Card>}

        {canManage && open && <Card title={t("editCard")} hint={t("editHint")}>
            <ActionForm action={updateRecruitmentCaseAction.bind(null, caseId)}
                        submitLabel={t("save")}
                        successMessage={t("saved")}>
                <TextField name="candidateFirstName"
                           label={t("fields.firstName")}
                           required
                           defaultValue={candidateCase.candidateFirstName ?? undefined}/>
                <TextField name="candidateLastName"
                           label={t("fields.lastName")}
                           required
                           defaultValue={candidateCase.candidateLastName ?? ""}/>
                <TextField name="candidateEmail"
                           type="email"
                           label={t("fields.email")}
                           defaultValue={candidateCase.candidateEmail ?? ""}/>
                <TextField name="candidatePhone"
                           type="tel"
                           label={t("fields.phone")}
                           defaultValue={candidateCase.candidatePhone ?? ""}/>
                <TextField name="candidateSocialProfileUrl"
                           type="url"
                           label={t("fields.profile")}
                           defaultValue={candidateCase.candidateSocialProfileUrl ?? ""}/>
                <TextField name="candidateBirthDate"
                           type="date"
                           label={t("fields.birthDate")}
                           hint={t("fields.birthDateHint")}
                           defaultValue={candidateCase.candidateBirthDate ?? ""}/>
            </ActionForm>
        </Card>}

        {canManage && <Card title={t("noteCard")} hint={t("noteHint")}>
            <ActionForm action={addCaseNoteAction.bind(null, caseId)}
                        submitLabel={t("addNote")}
                        successMessage={t("noteAdded")}>
                <TextAreaField name="note" label={t("noteLabel")} required maxLength={2000}/>
            </ActionForm>
        </Card>}

        <Card title={t("timelineCard")} hint={t("timelineHint")}>
            <CaseTimeline events={candidateCase.events} rejectionNote={candidateCase.rejectionNote ?? null}/>
            <Notice tone="info">
                <p>{t("clocksHint")}</p>
            </Notice>
        </Card>
    </Page>;
}
