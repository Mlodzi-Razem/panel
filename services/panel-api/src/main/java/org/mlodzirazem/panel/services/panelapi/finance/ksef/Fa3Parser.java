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

import org.jspecify.annotations.Nullable;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

/**
 * Reads an FA(3) structured invoice with the JDK parser only. Element names are matched by local name, so the
 * namespace of the schema version does not matter; DOCTYPE is refused (no XXE, no entity expansion).
 * <ul>
 * <li>number = {@code Fa/P_2}, issue date = {@code Fa/P_1}, currency = {@code Fa/KodWaluty};</li>
 * <li>seller = {@code Podmiot1}, buyer = {@code Podmiot2} (NIP from {@code DaneIdentyfikacyjne/NIP});</li>
 * <li>gross = {@code Fa/P_15}; net = sum of {@code P_13_1..P_13_11}; VAT = sum of {@code P_14_1..P_14_5}
 * (the {@code *W} fields are PLN conversions of a foreign-currency VAT and are not added);</li>
 * <li>{@code RodzajFaktury} KOR, KOR_ZAL, KOR_ROZ give a corrective invoice, anything else an invoice.</li>
 * </ul>
 */
public final class Fa3Parser {
    private static final Pattern NET = Pattern.compile("P_13_(?:[1-9]|10|11)");
    private static final Pattern VAT = Pattern.compile("P_14_[1-5]");
    private static final Pattern NIP = Pattern.compile("\\d{10}");

    public static final class InvalidInvoiceException extends RuntimeException {
        public InvalidInvoiceException(String message) {
            super(message);
        }
    }

    public ParsedInvoice parse(String xml) {
        Document document = read(xml);
        Element root = document.getDocumentElement();

        if (!"Faktura".equals(root.getLocalName())) {
            throw new InvalidInvoiceException("The root element is not Faktura");
        }

        Element fa = child(root, "Fa");

        if (fa == null) {
            throw new InvalidInvoiceException("The invoice has no Fa element");
        }

        String number = text(fa, "P_2");

        if (number == null) {
            throw new InvalidInvoiceException("The invoice has no number (P_2)");
        }

        String kind = text(fa, "RodzajFaktury");
        String type = kind != null && kind.startsWith("KOR") ? "CORRECTIVE_INVOICE" : "INVOICE";

        BigDecimal net = null;
        BigDecimal vat = null;

        for (Node n = fa.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e) {
                String name = e.getLocalName();

                if (NET.matcher(name).matches()) {
                    net = add(net, amount(e.getTextContent()));
                } else if (VAT.matcher(name).matches()) {
                    vat = add(vat, amount(e.getTextContent()));
                }
            }
        }

        String currency = text(fa, "KodWaluty");

        return new ParsedInvoice(type, number, date(text(fa, "P_1")), name(child(root, "Podmiot1")),
            nip(child(root, "Podmiot1")), nip(child(root, "Podmiot2")), net, vat, amount(text(fa, "P_15")),
            currency == null ? "PLN" : currency);
    }

    private static Document read(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);

            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new InvalidInvoiceException("The invoice XML cannot be read");
        }
    }

    private static @Nullable Element child(Element parent, String localName) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element e && localName.equals(e.getLocalName())) {
                return e;
            }
        }

        return null;
    }

    private static @Nullable String text(@Nullable Element parent, String localName) {
        Element e = parent == null ? null : child(parent, localName);
        String value = e == null ? null : e.getTextContent().strip();

        return value == null || value.isEmpty() ? null : value;
    }

    private static @Nullable String name(@Nullable Element party) {
        Element id = party == null ? null : child(party, "DaneIdentyfikacyjne");
        return text(id, "Nazwa");
    }

    private static @Nullable String nip(@Nullable Element party) {
        Element id = party == null ? null : child(party, "DaneIdentyfikacyjne");
        String nip = text(id, "NIP");

        return nip != null && NIP.matcher(nip).matches() ? nip : null;
    }

    private static @Nullable LocalDate date(@Nullable String raw) {
        try {
            return raw == null ? null : LocalDate.parse(raw);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static @Nullable BigDecimal amount(@Nullable String raw) {
        try {
            return raw == null || raw.isBlank() ? null : new BigDecimal(raw.strip()).setScale(2,
                java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new InvalidInvoiceException("An amount of the invoice is not a number");
        }
    }

    private static @Nullable BigDecimal add(@Nullable BigDecimal sum, @Nullable BigDecimal part) {
        return part == null ? sum : sum == null ? part : sum.add(part);
    }
}
