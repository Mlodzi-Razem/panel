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

import type { ComposeInit } from "@/components/mailbox/MailComposer";
import { formatAddress, formatFullDate, htmlToText, sameAddress, textToHtml } from "@/components/mailbox/format";
import type { MailAddress, MailMessage, MailThread } from "@/panel-api/mailbox/types";

export type ComposeMode = 'reply' | 'replyAll' | 'forward';

export type QuoteTexts = {
    reply: (date: string, sender: string) => string;
    forwardHeader: string;
    from: string;
    date: string;
    subject: string;
    to: string;
};

function plainBody(message: MailMessage): string {
    if (message.text && message.text.trim()) {
        return message.text;
    }
    return message.html ? htmlToText(message.html) : '';
}

function prefixed(subject: string, prefix: string): string {
    const pattern = new RegExp(`^\\s*${prefix}\\s*:`, 'i');
    return pattern.test(subject) ? subject : `${prefix}: ${subject}`.trim();
}

function unique(addresses: string[], self: string): string[] {
    const out: string[] = [];
    for (const address of addresses) {
        if (!sameAddress(address, self) && !out.some(existing => sameAddress(existing, address))) {
            out.push(address);
        }
    }
    return out;
}

export function buildCompose(
    mode: ComposeMode, thread: MailThread, self: string, locale: string, texts: QuoteTexts,
): ComposeInit {
    const messages = thread.messages;
    const last = messages[messages.length - 1];
    const replyTarget = [...messages].reverse().find(message => message.from && !sameAddress(message.from.email, self)) ?? last;
    const senderOf = (address: MailAddress | null | undefined) => (address ? formatAddress(address) : '');
    const quote = (text: string, header: string) =>
        `<br><br><div>${textToHtml(header)}</div><blockquote style="margin:0 0 0 .8ex;border-left:2px solid #ccc;padding-left:1ex">${textToHtml(text)}</blockquote>`;

    if (mode === 'forward') {
        const header = [
            texts.forwardHeader,
            `${texts.from}: ${senderOf(last.from)}`,
            `${texts.date}: ${formatFullDate(last.date, locale)}`,
            `${texts.subject}: ${thread.subject}`,
            `${texts.to}: ${last.to.map(formatAddress).join(', ')}`,
        ].join('\n');
        return {
            mode,
            to: [],
            cc: [],
            subject: prefixed(thread.subject, 'Fwd'),
            bodyHtml: quote(plainBody(last), header),
            threadId: thread.id,
            kept: last.attachments.filter(attachment => !attachment.inline).map(attachment => ({
                messageId: last.id,
                attachmentId: attachment.id,
                filename: attachment.filename,
                size: attachment.size,
            })),
        };
    }

    const references = [last.headers.references, last.headers.messageId].filter(Boolean).join(' ').trim();
    const header = texts.reply(formatFullDate(replyTarget.date, locale), senderOf(replyTarget.from));
    const toList = replyTarget.from ? [replyTarget.from.email] : [];
    const everyone = mode === 'replyAll'
        ? {
            to: unique([...toList, ...replyTarget.to.map(address => address.email)], self),
            cc: unique(replyTarget.cc.map(address => address.email), self),
        }
        : {to: unique(toList, self).length > 0 ? unique(toList, self) : replyTarget.to.map(a => a.email).slice(0, 1), cc: []};

    return {
        mode,
        to: everyone.to,
        cc: everyone.cc.filter(address => !everyone.to.some(existing => sameAddress(existing, address))),
        subject: prefixed(thread.subject, 'Re'),
        bodyHtml: quote(plainBody(replyTarget), header),
        threadId: thread.id,
        ...(last.headers.messageId ? {inReplyTo: last.headers.messageId} : {}),
        ...(references ? {references} : {}),
    };
}
