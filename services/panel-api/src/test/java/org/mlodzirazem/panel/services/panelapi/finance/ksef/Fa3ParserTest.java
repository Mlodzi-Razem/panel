/*
 * Copyright (C) 2025 Stowarzyszenie Młodzi Razem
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

package org.mlodzirazem.panel.services.panelapi.finance.ksef;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Invented invoice: made-up NIPs and names, not a real document. */
class Fa3ParserTest {
    static final String XML = """
        <?xml version="1.0" encoding="UTF-8"?>
        <Faktura xmlns="http://crd.gov.pl/wzor/2025/06/25/13775/">
          <Naglowek><KodFormularza>FA</KodFormularza></Naglowek>
          <Podmiot1><DaneIdentyfikacyjne><NIP>1234563218</NIP><Nazwa>Dostawca Testowy sp. z o.o.</Nazwa>
          </DaneIdentyfikacyjne></Podmiot1>
          <Podmiot2><DaneIdentyfikacyjne><NIP>5260001246</NIP><Nazwa>Nabywca Testowy</Nazwa>
          </DaneIdentyfikacyjne></Podmiot2>
          <Fa>
            <KodWaluty>PLN</KodWaluty>
            <P_1>2026-10-15</P_1>
            <P_2>FV/10/2026</P_2>
            <P_13_1>100.00</P_13_1>
            <P_14_1>23.00</P_14_1>
            <P_13_2>50.00</P_13_2>
            <P_14_2>4.00</P_14_2>
            <P_14_1W>99.99</P_14_1W>
            <P_15>177.00</P_15>
            <RodzajFaktury>VAT</RodzajFaktury>
          </Fa>
        </Faktura>
        """;

    @Test
    void readsTheFieldsTheBooksNeed() {
        ParsedInvoice invoice = new Fa3Parser().parse(XML);

        assertThat(invoice.documentType()).isEqualTo("INVOICE");
        assertThat(invoice.number()).isEqualTo("FV/10/2026");
        assertThat(invoice.issueDate()).hasToString("2026-10-15");
        assertThat(invoice.sellerNip()).isEqualTo("1234563218");
        assertThat(invoice.buyerNip()).isEqualTo("5260001246");
        assertThat(invoice.netAmount()).isEqualByComparingTo("150.00");
        assertThat(invoice.vatAmount()).isEqualByComparingTo("27.00");
        assertThat(invoice.grossAmount()).isEqualByComparingTo("177.00");
        assertThat(invoice.currency()).isEqualTo("PLN");
    }

    @Test
    void correctiveInvoiceIsRecognised() {
        ParsedInvoice invoice = new Fa3Parser().parse(XML.replace("<RodzajFaktury>VAT", "<RodzajFaktury>KOR"));

        assertThat(invoice.documentType()).isEqualTo("CORRECTIVE_INVOICE");
    }

    @Test
    void doctypeAndGarbageAreRefused() {
        String xxe = "<?xml version=\"1.0\"?><!DOCTYPE Faktura [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
            + "<Faktura><Fa><P_2>&x;</P_2></Fa></Faktura>";

        assertThatThrownBy(() -> new Fa3Parser().parse(xxe)).isInstanceOf(Fa3Parser.InvalidInvoiceException.class);
        assertThatThrownBy(() -> new Fa3Parser().parse("not xml")).isInstanceOf(Fa3Parser.InvalidInvoiceException.class);
        assertThatThrownBy(() -> new Fa3Parser().parse("<Faktura><Fa/></Faktura>"))
            .isInstanceOf(Fa3Parser.InvalidInvoiceException.class);
    }
}
