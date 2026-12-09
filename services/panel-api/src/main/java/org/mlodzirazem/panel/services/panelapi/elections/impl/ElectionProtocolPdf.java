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
package org.mlodzirazem.panel.services.panelapi.elections.impl;

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.elections.BallotMode;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionKind;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResult;
import org.mlodzirazem.panel.services.panelapi.elections.ParityGroup;
import org.mlodzirazem.panel.services.panelapi.elections.ResultEntry;
import org.mlodzirazem.panel.services.panelapi.elections.ResultOutcome;
import org.mlodzirazem.panel.services.panelapi.elections.ResultStatus;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class ElectionProtocolPdf {
    static final ZoneId ZONE = ZoneId.of("Europe/Warsaw");

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d.MM.yyyy, HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d.MM.yyyy", Locale.ROOT);

    record Data(
        long electionId,
        String title,
        ElectionKind kind,
        String decisionReference,
        String commission,
        String organ,
        @Nullable Instant votingOpenAt,
        @Nullable Instant votingCloseAt,
        @Nullable LocalDate rollDate,
        @Nullable Integer minTurnoutPercent,
        boolean blankVote,
        ElectionResult result,
        @Nullable String votingSiteUrl,
        @Nullable String beleniosUuid,
        @Nullable String fingerprint,
        Instant generatedAt,
        @Nullable Instant credentialsVerifiedAt
    ) {
    }

    private ElectionProtocolPdf() {
    }

    static byte[] render(Data data) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            BaseFont base = BaseFont.createFont(BaseFont.HELVETICA, BaseFont.CP1250, BaseFont.NOT_EMBEDDED);
            Font body = new Font(base, 10);
            Font bold = new Font(base, 10, Font.BOLD);
            Font small = new Font(base, 8);
            Font title = new Font(base, 15, Font.BOLD);

            Document document = new Document(PageSize.A4, 56, 56, 56, 64);
            PdfWriter.getInstance(document, out);
            document.open();

            ElectionResult result = data.result();
            boolean approved = result.status() == ResultStatus.APPROVED;

            Paragraph heading = new Paragraph(approved ? "PROTOKÓŁ WYNIKU WYBORÓW" : "PROJEKT PROTOKOŁU WYNIKU WYBORÓW",
                title);
            heading.setAlignment(Element.ALIGN_CENTER);
            document.add(heading);
            Paragraph subtitle = new Paragraph(data.title(), bold);
            subtitle.setAlignment(Element.ALIGN_CENTER);
            document.add(subtitle);
            document.add(blank(body));

            section(document, bold, "1. Wybory");
            field(document, body, "Rodzaj", kind(data.kind()));
            field(document, body, "Organ", data.organ());
            field(document, body, "Komisja", data.commission());
            field(document, body, "Uchwała o zarządzeniu wyborów", data.decisionReference());
            field(document, body, "Głosowanie", period(data.votingOpenAt(), data.votingCloseAt()));
            field(document, body, "Karta do głosowania", ballot(result.ballotMode()));
            field(document, body, "Liczba miejsc do obsadzenia", String.valueOf(result.seatsToFill()));
            field(document, body, "Pełny skład organu", String.valueOf(result.seatsFull()));
            field(document, body, "Limit miejsc na grupę parytetową", String.valueOf(result.parityCap()));
            document.add(blank(body));

            section(document, bold, "2. Frekwencja");
            field(document, body, "Dzień spisu", data.rollDate() == null ? null : DATE.format(data.rollDate()));
            field(document, body, "Uprawnieni do głosowania", number(result.rollSize()));
            field(document, body, "Głosujący", number(result.votedCount()));
            field(document, body, "Frekwencja", turnout(result.votedCount(), result.rollSize()));
            field(document, body, "Minimalna frekwencja",
                data.minTurnoutPercent() == null ? "nie określono" : data.minTurnoutPercent() + "%");
            field(document, body, "Wymagana frekwencja osiągnięta", result.quorumMet() ? "tak" : "nie");
            if (data.blankVote()) {
                field(document, body, "Głosy puste", number(result.blankVotes()));
            }
            document.add(blank(body));

            section(document, bold, "3. Wyniki");
            document.add(table(result, body, bold));
            document.add(blank(body));
            field(document, body, "Nieobsadzone miejsca", String.valueOf(result.unfilled()));
            if (!result.tied().isEmpty()) {
                field(document, body, "Remis", "wymaga rozstrzygnięcia przez komisję");
            }
            document.add(blank(body));

            section(document, bold, "4. Zatwierdzenie");
            if (approved) {
                field(document, body, "Uchwała komisji", result.approvalDecisionReference());
                field(document, body, "Zatwierdzono", result.approvedAt() == null ? null
                    : DATE_TIME.format(result.approvedAt().atZone(ZONE)));
                field(document, body, "Objęcie mandatów", result.termStart() == null ? null
                    : DATE.format(result.termStart()));
            } else {
                field(document, body, "Stan", "wynik niezatwierdzony");
            }
            document.add(blank(body));

            section(document, bold, "5. Weryfikacja głosowania");
            String site = data.votingSiteUrl() == null || data.votingSiteUrl().isBlank() || data.beleniosUuid() == null
                ? null : data.votingSiteUrl() + "/elections/" + data.beleniosUuid() + "/";
            field(document, body, "Strona głosowania", site);
            field(document, body, "Identyfikator głosowania", data.beleniosUuid());
            field(document, body, "Odcisk wyborów", data.fingerprint());
            if (data.credentialsVerifiedAt() != null) {
                document.add(new Paragraph("Kody do głosowania wygenerował serwer głosowania; przed zatwierdzeniem nikt nie"
                    + " pobrał ich części prywatnej (sprawdzono: " + DATE_TIME.format(data.credentialsVerifiedAt().atZone(ZONE))
                    + ").", body));
            }
            document.add(blank(body));
            document.add(blank(body));

            Paragraph signatures = new Paragraph("Podpisy członków komisji:", body);
            document.add(signatures);
            for (int i = 0; i < 5; i++) {
                document.add(new Paragraph("…………………………………………", body));
            }
            document.add(blank(body));

            Paragraph footer = new Paragraph("Wybory nr " + data.electionId() + " · wygenerowano "
                + DATE_TIME.format(data.generatedAt().atZone(ZONE)), small);
            footer.setAlignment(Element.ALIGN_RIGHT);
            document.add(footer);

            document.close();
            return out.toByteArray();
        } catch (DocumentException | IOException failure) {
            throw new IllegalStateException("Cannot render the election protocol", failure);
        }
    }

    private static PdfPTable table(ElectionResult result, Font body, Font bold) {
        boolean acceptance = result.ballotMode() == BallotMode.ACCEPTANCE;
        PdfPTable table = acceptance ? new PdfPTable(new float[]{4, 2, 1.2f, 1.2f, 1.4f, 2.2f})
            : new PdfPTable(new float[]{5, 2, 1.4f, 2.6f});
        table.setWidthPercentage(100);
        header(table, bold, "Kandydat(ka)");
        header(table, bold, "Grupa");
        if (acceptance) {
            header(table, bold, "Za");
            header(table, bold, "Przeciw");
            header(table, bold, "Wstrzym.");
        } else {
            header(table, bold, "Głosy");
        }
        header(table, bold, "Wynik");

        for (ResultEntry entry : result.entries()) {
            table.addCell(cell(entry.candidateName(), body));
            table.addCell(cell(group(entry.group()), body));
            if (acceptance) {
                table.addCell(cell(number(entry.votesFor()), body));
                table.addCell(cell(number(entry.votesAgainst()), body));
                table.addCell(cell(number(entry.votesAbstain()), body));
            } else {
                table.addCell(cell(String.valueOf(entry.votes()), body));
            }
            table.addCell(cell(outcome(entry.outcome()), body));
        }

        return table;
    }

    private static void header(PdfPTable table, Font bold, String text) {
        PdfPCell cell = cell(text, bold);
        cell.setGrayFill(0.9f);
        table.addCell(cell);
    }

    private static PdfPCell cell(String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setPadding(4);
        return cell;
    }

    private static void section(Document document, Font bold, String text) throws DocumentException {
        document.add(new Paragraph(text, bold));
    }

    private static void field(Document document, Font body, String label, @Nullable String value)
        throws DocumentException {
        Paragraph line = new Paragraph();
        line.add(new Phrase(label + ": ", body));
        line.add(new Phrase(value == null || value.isBlank() ? "—" : value, body));
        document.add(line);
    }

    private static Paragraph blank(Font body) {
        return new Paragraph(" ", body);
    }

    private static String number(@Nullable Integer value) {
        return value == null ? "—" : String.valueOf(value);
    }

    static String turnout(@Nullable Integer voted, @Nullable Integer roll) {
        if (voted == null || roll == null || roll == 0) {
            return "—";
        }
        return String.format(Locale.ROOT, "%.1f%%", voted * 100.0 / roll).replace('.', ',');
    }

    private static @Nullable String period(@Nullable Instant from, @Nullable Instant to) {
        if (from == null || to == null) {
            return null;
        }
        return DATE_TIME.format(from.atZone(ZONE)) + " – " + DATE_TIME.format(to.atZone(ZONE));
    }

    private static String kind(ElectionKind kind) {
        return switch (kind) {
            case GENERAL_ASSEMBLY -> "Walne Zgromadzenie";
            case DISTRICT_ASSEMBLY -> "Zgromadzenie Okręgu";
            case SUPPLEMENTARY -> "Wybory uzupełniające";
            case BODY -> "Wybory do organu";
        };
    }

    private static String ballot(@Nullable BallotMode mode) {
        if (mode == null) {
            return "—";
        }
        return switch (mode) {
            case PLURALITY -> "wybór kandydatów";
            case ACCEPTANCE -> "akceptacyjna (za / przeciw / wstrzymuję się)";
        };
    }

    private static String group(ParityGroup group) {
        return switch (group) {
            case FEMALE -> "kobiety";
            case NON_FEMALE -> "pozostałe osoby";
        };
    }

    private static String outcome(ResultOutcome outcome) {
        return switch (outcome) {
            case ELECTED -> "wybrany(-a)";
            case SKIPPED_PARITY -> "pominięty(-a) z powodu parytetu";
            case NOT_ELECTED -> "niewybrany(-a)";
            case REJECTED_BY_VOTERS -> "nie uzyskał(a) akceptacji";
        };
    }
}
