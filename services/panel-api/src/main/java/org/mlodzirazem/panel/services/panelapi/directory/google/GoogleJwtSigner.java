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
package org.mlodzirazem.panel.services.panelapi.directory.google;

import com.nimbusds.jwt.JWTClaimsSet;

/**
 * Signs the OAuth 2.0 JWT bearer assertion (RFC 7523) as the Panel service account. Two ways: a PKCS#8 key held by the
 * deployment ({@link PrivateKeyJwtSigner}) or, without any key, Workload Identity Federation and the IAM Credentials
 * {@code signJwt} call ({@link WorkloadIdentityJwtSigner}). Failures are {@link GoogleDirectoryException}s with a code only.
 */
public interface GoogleJwtSigner {
    /** Everything this signer needs is present (it contacts nothing to answer). */
    boolean configured();

    /** The signed, serialized JWT with exactly these claims. */
    String sign(JWTClaimsSet claims);
}
