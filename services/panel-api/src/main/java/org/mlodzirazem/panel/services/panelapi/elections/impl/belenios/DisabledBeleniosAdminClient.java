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
package org.mlodzirazem.panel.services.panelapi.elections.impl.belenios;

import org.mlodzirazem.panel.services.panelapi.core.error.RuleViolationException;

import java.lang.reflect.Proxy;

final class DisabledBeleniosAdminClient {
    static final String CODE = "BELENIOS_DISABLED";

    private DisabledBeleniosAdminClient() {
    }

    static BeleniosAdminClient create() {
        return (BeleniosAdminClient) Proxy.newProxyInstance(
            BeleniosAdminClient.class.getClassLoader(),
            new Class<?>[]{BeleniosAdminClient.class},
            (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return switch (method.getName()) {
                        case "toString" -> "DisabledBeleniosAdminClient";
                        case "hashCode" -> System.identityHashCode(proxy);
                        case "equals" -> proxy == args[0];
                        default -> null;
                    };
                }

                throw new RuleViolationException(CODE, "Belenios integration is disabled");
            }
        );
    }
}
