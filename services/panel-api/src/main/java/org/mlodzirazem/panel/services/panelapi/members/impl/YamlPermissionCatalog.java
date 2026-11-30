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

package org.mlodzirazem.panel.services.panelapi.members.impl;

import org.mlodzirazem.panel.services.panelapi.members.PermissionCatalog;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionScope;
import org.mlodzirazem.panel.services.panelapi.persistence.entity.permission.PermissionType;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads {@code permissions.yml}. A file that is malformed (unknown group or scope, missing text, duplicate code or
 * shortcut) stops the application with a message naming the entry; the comparison with the enums is
 * {@link PermissionCatalogValidator}.
 */
@Component
public class YamlPermissionCatalog implements PermissionCatalog {
    static final String RESOURCE = "permissions.yml";
    private static final Pattern SHORT = Pattern.compile("[a-z]+(\\.[a-z]+)+");

    private final List<Group> groups;
    private final List<Definition> definitions;
    private final Map<PermissionType, Definition> byCode = new EnumMap<>(PermissionType.class);

    public YamlPermissionCatalog() {
        this(open());
    }

    YamlPermissionCatalog(InputStream yaml) {
        Parsed parsed = parse(yaml);
        this.groups = parsed.groups();
        this.definitions = parsed.definitions();
        definitions.forEach(d -> byCode.put(d.code(), d));
    }

    /** Parses a catalogue without starting anything; throws {@link IllegalStateException} naming the broken entry. */
    static Parsed parse(InputStream yaml) {
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Object root = new Yaml(new SafeConstructor(options)).load(yaml);

        if (!(root instanceof Map<?, ?> map)) {
            throw broken("the file must be a map with 'groups' and 'permissions'");
        }

        List<Group> groups = new ArrayList<>();
        Set<String> groupCodes = new HashSet<>();

        for (Object item : list(map.get("groups"), "groups")) {
            Map<?, ?> g = entry(item, "groups");
            String code = string(g, "code", "a group");

            if (!groupCodes.add(code)) {
                throw broken("group " + code + " is defined twice");
            }

            groups.add(new Group(code, new Text(string(g, "pl", "group " + code), string(g, "en", "group " + code))));
        }

        List<Definition> definitions = new ArrayList<>();
        Set<PermissionType> seen = EnumSet.noneOf(PermissionType.class);
        Set<String> shorts = new HashSet<>();

        for (Object item : list(map.get("permissions"), "permissions")) {
            Map<?, ?> p = entry(item, "permissions");
            String codeName = string(p, "code", "a permission");
            PermissionType code;

            try {
                code = PermissionType.valueOf(codeName);
            } catch (IllegalArgumentException unknown) {
                throw broken("permission " + codeName + " is not a value of the PermissionType enum");
            }

            if (!seen.add(code)) {
                throw broken("permission " + codeName + " is defined twice");
            }

            String shortCode = string(p, "short", codeName);

            if (!SHORT.matcher(shortCode).matches() || !shorts.add(shortCode)) {
                throw broken("permission " + codeName + " has a malformed or repeated shortcut '" + shortCode + "'");
            }

            String group = string(p, "group", codeName);

            if (!groupCodes.contains(group)) {
                throw broken("permission " + codeName + " names the unknown group " + group);
            }

            Set<PermissionScope> scopes = EnumSet.noneOf(PermissionScope.class);

            for (Object scope : list(p.get("scopes"), codeName + ".scopes")) {
                try {
                    scopes.add(PermissionScope.valueOf(String.valueOf(scope)));
                } catch (IllegalArgumentException unknown) {
                    throw broken("permission " + codeName + " names the unknown scope " + scope);
                }
            }

            if (scopes.isEmpty()) {
                throw broken("permission " + codeName + " allows no scope");
            }

            if (!(p.get("sensitive") instanceof Boolean sensitive)) {
                throw broken("permission " + codeName + " needs sensitive: true or false");
            }

            definitions.add(new Definition(code, shortCode, group, text(p.get("name"), codeName + ".name"),
                text(p.get("description"), codeName + ".description"), Set.copyOf(scopes), sensitive));
        }

        return new Parsed(List.copyOf(groups), List.copyOf(definitions));
    }

    record Parsed(List<Group> groups, List<Definition> definitions) {
    }

    private static InputStream open() {
        try {
            return new ClassPathResource(RESOURCE).getInputStream();
        } catch (IOException e) {
            throw broken("the file " + RESOURCE + " cannot be read from the classpath");
        }
    }

    private static Text text(Object value, String where) {
        if (!(value instanceof Map<?, ?> m)) {
            throw broken(where + " needs pl and en text");
        }

        return new Text(string(m, "pl", where), string(m, "en", where));
    }

    private static List<?> list(Object value, String where) {
        if (!(value instanceof List<?> l)) {
            throw broken(where + " must be a list");
        }

        return l;
    }

    private static Map<?, ?> entry(Object value, String where) {
        if (!(value instanceof Map<?, ?> m)) {
            throw broken("an entry of " + where + " must be a map");
        }

        return new LinkedHashMap<>(m);
    }

    private static String string(Map<?, ?> map, String key, String where) {
        Object value = map.get(key);

        if (!(value instanceof String s) || s.isBlank()) {
            throw broken(where + " needs a non-empty '" + key + "'");
        }

        return s;
    }

    private static IllegalStateException broken(String reason) {
        return new IllegalStateException("The permission catalogue (" + RESOURCE + ") is broken: " + reason);
    }

    @Override
    public List<Group> groups() {
        return groups;
    }

    @Override
    public List<Definition> all() {
        return definitions;
    }

    @Override
    public Optional<Definition> find(PermissionType permission) {
        return Optional.ofNullable(byCode.get(permission));
    }
}
