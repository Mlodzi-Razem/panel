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

package org.mlodzirazem.panel.services.panelapi.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The production jar is not compiled with {@code -parameters}: every request parameter must name itself, or the
 * endpoint fails at runtime with "Name for argument of type [...] not specified" (seen on stage, 2026-11-30).
 */
class RequestParameterNamesTest {

    @Test
    void everyBoundRequestParameterHasAnExplicitName() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> unnamed = new ArrayList<>();

        for (var candidate : scanner.findCandidateComponents("org.mlodzirazem.panel.services.panelapi")) {
            Class<?> type = ClassUtils.forName(candidate.getBeanClassName(), getClass().getClassLoader());

            for (Method method : type.getDeclaredMethods()) {
                for (Parameter parameter : method.getParameters()) {
                    if (!named(parameter)) {
                        unnamed.add(type.getSimpleName() + "#" + method.getName());
                    }
                }
            }
        }

        assertThat(unnamed).as("request parameters without an explicit name").isEmpty();
    }

    private static boolean named(Parameter parameter) {
        RequestParam param = parameter.getAnnotation(RequestParam.class);
        if (param != null) {
            return !param.name().isEmpty() || !param.value().isEmpty() || java.util.Map.class.isAssignableFrom(parameter.getType());
        }
        PathVariable path = parameter.getAnnotation(PathVariable.class);
        if (path != null) {
            return !path.name().isEmpty() || !path.value().isEmpty() || java.util.Map.class.isAssignableFrom(parameter.getType());
        }
        RequestHeader header = parameter.getAnnotation(RequestHeader.class);
        if (header != null) {
            return !header.name().isEmpty() || !header.value().isEmpty() || java.util.Map.class.isAssignableFrom(parameter.getType())
                || org.springframework.http.HttpHeaders.class.isAssignableFrom(parameter.getType());
        }
        return true;
    }
}
