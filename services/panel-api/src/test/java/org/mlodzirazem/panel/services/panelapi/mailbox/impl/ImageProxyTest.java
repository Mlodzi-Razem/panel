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

package org.mlodzirazem.panel.services.panelapi.mailbox.impl;

import com.github.tomakehurst.wiremock.WireMockServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageContent;

import java.net.InetAddress;
import java.net.http.HttpClient;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.options;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageProxyTest {
    private static final WireMockServer SERVER = new WireMockServer(options().dynamicPort());

    private final ImageProxy strict = new ImageProxy("test-key");
    private final ImageProxy loopbackOnly = new ImageProxy("test-key", InetAddress::isLoopbackAddress,
        HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build());

    @BeforeAll
    static void start() {
        SERVER.start();
    }

    @AfterAll
    static void stop() {
        SERVER.stop();
    }

    @BeforeEach
    void reset() {
        SERVER.resetAll();
    }

    private String url(String path) {
        return "http://localhost:" + SERVER.port() + path;
    }

    private void expectKind(ImageProxy proxy, String url, String signature, MailboxException.Kind kind) {
        assertThatThrownBy(() -> proxy.fetch(url, signature)).isInstanceOfSatisfying(MailboxException.class,
            e -> assertThat(e.getKind()).isEqualTo(kind));
    }

    @Test
    void servesASignedImage() {
        SERVER.stubFor(get(urlPathEqualTo("/p.png")).willReturn(aResponse().withHeader("Content-Type", "image/png")
            .withBody(new byte[]{1, 2, 3})));
        String target = url("/p.png");

        ImageContent content = loopbackOnly.fetch(target, loopbackOnly.sign(target));

        assertThat(content.contentType()).isEqualTo("image/png");
        assertThat(content.data()).containsExactly(1, 2, 3);
    }

    @Test
    void rewrittenUrlCarriesTheSignature() {
        String rewritten = strict.rewrite("https://example.org/a b.png");

        assertThat(rewritten).startsWith("/mailbox/image?u=https%3A%2F%2Fexample.org%2Fa+b.png&s=" + strict.sign("https://example.org/a b.png"));
    }

    @Test
    void rejectsAWrongSignature() {
        expectKind(loopbackOnly, url("/p.png"), "AAAA", MailboxException.Kind.FORBIDDEN);
        expectKind(loopbackOnly, url("/p.png"), null, MailboxException.Kind.FORBIDDEN);
        expectKind(loopbackOnly, null, "x", MailboxException.Kind.FORBIDDEN);
        assertThat(SERVER.getAllServeEvents()).isEmpty();
    }

    @Test
    void signaturesFromAnotherKeyAreRejected() {
        ImageProxy other = new ImageProxy("other-key");
        String target = url("/p.png");

        expectKind(loopbackOnly, target, other.sign(target), MailboxException.Kind.FORBIDDEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "http://127.0.0.1/x.png",
        "http://localhost/x.png",
        "http://127.1/x.png",
        "http://2130706433/x.png",
        "http://0.0.0.0/x.png",
        "http://10.1.2.3/x.png",
        "http://172.16.0.1/x.png",
        "http://192.168.1.1/x.png",
        "http://169.254.169.254/latest/meta-data",
        "http://100.64.0.1/x.png",
        "http://[::1]/x.png",
        "http://[fd00::1]/x.png",
        "http://[fe80::1]/x.png",
        "http://[::ffff:127.0.0.1]/x.png",
        "http://[::ffff:10.0.0.1]/x.png",
        "http://user:pass@example.org/x.png",
        "file:///etc/passwd",
        "ftp://example.org/x.png",
        "gopher://example.org/x",
        "jar:file:///tmp/x.jar!/y",
        "javascript:alert(1)",
        "//example.org/x.png",
        "not a url"
    })
    void blocksInternalTargetsAndOtherSchemes(String target) {
        assertThatThrownBy(() -> strict.fetch(target, strict.sign(target)))
            .isInstanceOfSatisfying(MailboxException.class,
                e -> assertThat(e.getKind()).isEqualTo(MailboxException.Kind.FORBIDDEN));
    }

    @Test
    void redirectsToInternalAddressesAreBlocked() {
        SERVER.stubFor(get(urlPathEqualTo("/r")).willReturn(aResponse().withStatus(302)
            .withHeader("Location", "http://169.254.169.254/latest/meta-data")));
        String target = url("/r");

        expectKind(loopbackOnly, target, loopbackOnly.sign(target), MailboxException.Kind.FORBIDDEN);
    }

    @Test
    void redirectsBetweenAllowedHostsAreFollowedWithALimit() {
        SERVER.stubFor(get(urlPathEqualTo("/loop")).willReturn(aResponse().withStatus(302).withHeader("Location", "/loop")));
        String target = url("/loop");

        expectKind(loopbackOnly, target, loopbackOnly.sign(target), MailboxException.Kind.UPSTREAM);
    }

    @Test
    void rejectsNonImagesAndSvg() {
        SERVER.stubFor(get(urlPathEqualTo("/h")).willReturn(aResponse().withHeader("Content-Type", "text/html").withBody("<script>")));
        SERVER.stubFor(get(urlPathEqualTo("/s")).willReturn(aResponse().withHeader("Content-Type", "image/svg+xml").withBody("<svg/>")));

        expectKind(loopbackOnly, url("/h"), loopbackOnly.sign(url("/h")), MailboxException.Kind.INVALID);
        expectKind(loopbackOnly, url("/s"), loopbackOnly.sign(url("/s")), MailboxException.Kind.INVALID);
    }

    @Test
    void rejectsImagesOverFiveMegabytes() {
        SERVER.stubFor(get(urlPathEqualTo("/big")).willReturn(aResponse().withHeader("Content-Type", "image/jpeg")
            .withBody(new byte[ImageProxy.MAX_BYTES + 1])));
        String target = url("/big");

        expectKind(loopbackOnly, target, loopbackOnly.sign(target), MailboxException.Kind.TOO_LARGE);
    }

    @Test
    void sendsNoCookiesOrReferer() {
        SERVER.stubFor(get(urlPathEqualTo("/p.png")).willReturn(aResponse().withHeader("Content-Type", "image/png").withBody(new byte[]{1})));
        String target = url("/p.png");

        loopbackOnly.fetch(target, loopbackOnly.sign(target));

        var request = SERVER.getAllServeEvents().getFirst().getRequest();
        assertThat(request.containsHeader("Cookie")).isFalse();
        assertThat(request.containsHeader("Referer")).isFalse();
        assertThat(request.containsHeader("Authorization")).isFalse();
    }
}
