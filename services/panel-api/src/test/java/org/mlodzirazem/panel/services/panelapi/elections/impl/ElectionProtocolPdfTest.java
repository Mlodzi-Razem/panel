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

import org.junit.jupiter.api.Test;
import org.mlodzirazem.panel.services.panelapi.elections.BallotMode;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionKind;
import org.mlodzirazem.panel.services.panelapi.elections.ElectionResult;
import org.mlodzirazem.panel.services.panelapi.elections.ParityGroup;
import org.mlodzirazem.panel.services.panelapi.elections.ResultEntry;
import org.mlodzirazem.panel.services.panelapi.elections.ResultOutcome;
import org.mlodzirazem.panel.services.panelapi.elections.ResultStatus;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ElectionProtocolPdfTest {
    private static ElectionResult result(ResultStatus status, BallotMode mode) {
        return new ElectionResult(status, 7, 1, 1, 9, 5, 0, 1, 3, 4, true,
            List.of(new ResultEntry(11, 21, "Zażółć Gęśląjaźń", 2, ParityGroup.FEMALE, ResultOutcome.ELECTED,
                mode == BallotMode.ACCEPTANCE ? 2 : null, mode == BallotMode.ACCEPTANCE ? 1 : null,
                mode == BallotMode.ACCEPTANCE ? 0 : null)),
            List.of(),
            status == ResultStatus.APPROVED ? Instant.parse("2026-12-08T15:00:00Z") : null,
            status == ResultStatus.APPROVED ? "KKW/2/2026" : null,
            status == ResultStatus.APPROVED ? LocalDate.of(2026, 12, 9) : null,
            mode);
    }

    private static String text(ElectionResult result) throws Exception {
        return text(result, null);
    }

    private static String text(ElectionResult result, Instant credentialsVerifiedAt) throws Exception {
        byte[] pdf = ElectionProtocolPdf.render(new ElectionProtocolPdf.Data(7, "Wybory do KSK", ElectionKind.BODY,
            "KKW/1/2026", "Krajowa Komisja Wyborcza", "Krajowy Sąd Koleżeński",
            Instant.parse("2026-12-08T14:00:00Z"), Instant.parse("2026-12-08T14:30:00Z"), LocalDate.of(2026, 12, 8),
            null, true, result, "https://wybory.example.org", "abc123", "fp", Instant.parse("2026-12-08T16:00:00Z"),
            credentialsVerifiedAt));

        assertThat(new String(pdf, 0, 5, java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("%PDF-");

        PdfReader reader = new PdfReader(pdf);
        StringBuilder text = new StringBuilder();
        PdfTextExtractor extractor = new PdfTextExtractor(reader);
        for (int page = 1; page <= reader.getNumberOfPages(); page++) {
            text.append(extractor.getTextFromPage(page)).append('\n');
        }
        return text.toString();
    }

    @Test
    void approvedProtocolShowsTheResultInPolish() throws Exception {
        String text = text(result(ResultStatus.APPROVED, BallotMode.PLURALITY));

        assertThat(text).contains("Wybory do KSK", "wybrany(-a)", "KKW/2/2026", "75,0%", "16:00",
            "https://wybory.example.org/elections/abc123/").doesNotContain("PROJEKT");
    }

    @Test
    void protocolStatesThatTheCredentialsStayedSecretOnlyWhenVerified() throws Exception {
        ElectionResult result = result(ResultStatus.APPROVED, BallotMode.PLURALITY);

        assertThat(text(result, Instant.parse("2026-12-08T12:15:00Z")).replaceAll("\\s+", " "))
            .contains("nikt nie pobrał ich części prywatnej").contains("13:15");
        assertThat(text(result)).doesNotContain("części prywatnej");
    }

    @Test
    void computedResultIsADraft() throws Exception {
        String text = text(result(ResultStatus.COMPUTED, BallotMode.ACCEPTANCE));

        assertThat(text).contains("PROJEKT", "Przeciw", "wynik niezatwierdzony");
    }

    @Test
    void turnoutHandlesAnEmptyRoll() {
        assertThat(ElectionProtocolPdf.turnout(0, 0)).isEqualTo("—");
        assertThat(ElectionProtocolPdf.turnout(1, 3)).isEqualTo("33,3%");
    }
}
