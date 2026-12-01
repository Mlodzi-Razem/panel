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

import org.jspecify.annotations.Nullable;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxException;
import org.mlodzirazem.panel.services.panelapi.mailbox.MailboxModels.ImageContent;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Locale;
import java.util.function.Predicate;

final class ImageProxy {
    static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final int MAX_REDIRECTS = 3;
    private static final String HMAC = "HmacSHA256";

    private final byte[] key;
    private final Predicate<InetAddress> allowed;
    private final HttpClient client;

    ImageProxy(@Nullable String configuredKey) {
        this(configuredKey, ImageProxy::publicAddress, defaultClient());
    }

    ImageProxy(@Nullable String configuredKey, Predicate<InetAddress> allowed, HttpClient client) {
        this.key = configuredKey == null ? randomKey() : configuredKey.getBytes(StandardCharsets.UTF_8);
        this.allowed = allowed;
        this.client = client;
    }

    String rewrite(String url) {
        return "/mailbox/image?u=" + URLEncoder.encode(url, StandardCharsets.UTF_8) + "&s=" + sign(url);
    }

    String sign(String url) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(key, HMAC));

            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(url.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }

    ImageContent fetch(@Nullable String url, @Nullable String signature) {
        if (url == null || signature == null || !MessageDigest.isEqual(
            sign(url).getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
            throw new MailboxException(MailboxException.Kind.FORBIDDEN, "IMAGE_SIGNATURE_INVALID", "The image link is not valid");
        }

        URI current = parse(url);

        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            checkTarget(current);

            HttpResponse<InputStream> response = send(current);
            int status = response.statusCode();

            if (status >= 300 && status < 400) {
                closeQuietly(response.body());
                String location = response.headers().firstValue("Location").orElse(null);

                if (location == null) {
                    throw upstream();
                }

                current = parse(current.resolve(location).toString());

                continue;
            }

            if (status != 200) {
                closeQuietly(response.body());
                throw upstream();
            }

            return read(response);
        }

        throw upstream();
    }

    private ImageContent read(HttpResponse<InputStream> response) {
        String type = response.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
        String mime = type.contains(";") ? type.substring(0, type.indexOf(';')).strip() : type.strip();

        if (!mime.startsWith("image/") || mime.equals("image/svg+xml")) {
            closeQuietly(response.body());
            throw new MailboxException(MailboxException.Kind.INVALID, "IMAGE_TYPE_REJECTED", "Only raster images are served");
        }

        long declared = response.headers().firstValueAsLong("Content-Length").orElse(-1);

        if (declared > MAX_BYTES) {
            closeQuietly(response.body());
            throw tooLarge();
        }

        try (InputStream in = response.body()) {
            byte[] data = in.readNBytes(MAX_BYTES + 1);

            if (data.length > MAX_BYTES) {
                throw tooLarge();
            }

            return new ImageContent(mime, data);
        } catch (IOException e) {
            throw upstream();
        }
    }

    private HttpResponse<InputStream> send(URI target) {
        HttpRequest request = HttpRequest.newBuilder(target)
            .GET()
            .timeout(Duration.ofSeconds(10))
            .header("Accept", "image/*")
            .header("User-Agent", "Mozilla/5.0")
            .build();

        try {
            return client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            throw upstream();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw upstream();
        }
    }

    private void checkTarget(URI target) {
        String host = target.getHost();

        if (host == null || host.isBlank()) {
            throw blocked();
        }

        InetAddress[] addresses;

        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw blocked();
        }

        if (addresses.length == 0) {
            throw blocked();
        }

        for (InetAddress address : addresses) {
            if (!allowed.test(address)) {
                throw blocked();
            }
        }
    }

    private static URI parse(String url) {
        URI uri;

        try {
            uri = URI.create(url.strip());
        } catch (IllegalArgumentException e) {
            throw blocked();
        }

        String scheme = uri.getScheme();

        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
            || uri.getUserInfo() != null || uri.getHost() == null) {
            throw blocked();
        }

        return uri;
    }

    static boolean publicAddress(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
            || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }

        byte[] b = address.getAddress();

        if (b.length == 4) {
            int a = b[0] & 0xff;
            int c = b[1] & 0xff;

            return !(a == 0 || (a == 100 && c >= 64 && c <= 127) || (a == 192 && c == 0 && (b[2] & 0xff) == 0)
                || (a == 192 && c == 0 && (b[2] & 0xff) == 2) || (a == 198 && (c == 18 || c == 19))
                || (a == 198 && c == 51 && (b[2] & 0xff) == 100) || (a == 203 && c == 0 && (b[2] & 0xff) == 113)
                || a >= 240);
        }

        int first = b[0] & 0xff;

        return !((first & 0xfe) == 0xfc || (first == 0x20 && b[1] == 0x01 && b[2] == 0x0d && b[3] == (byte) 0xb8)
            || (first == 0x01 && b[1] == 0 && b[2] == 0 && b[3] == 0 && b[4] == 0 && b[5] == 0 && b[6] == 0 && b[7] == 0)
            || (first == 0x00 && b[1] == 0x64 && b[2] == (byte) 0xff && b[3] == (byte) 0x9b));
    }

    private static byte[] randomKey() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);

        return bytes;
    }

    private static HttpClient defaultClient() {
        return HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();
    }

    private static void closeQuietly(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
        }
    }

    private static MailboxException blocked() {
        return new MailboxException(MailboxException.Kind.FORBIDDEN, "IMAGE_TARGET_BLOCKED", "The image address is not allowed");
    }

    private static MailboxException tooLarge() {
        return new MailboxException(MailboxException.Kind.TOO_LARGE, "IMAGE_TOO_LARGE", "The image is too large");
    }

    private static MailboxException upstream() {
        return new MailboxException(MailboxException.Kind.UPSTREAM, "IMAGE_UNAVAILABLE", "The image cannot be loaded");
    }
}
