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

package org.mlodzirazem.panel.services.panelapi.persistence.entity.body;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TBodyRepository extends JpaRepository<TBody, Long> {
    Optional<TBody> findByCode(String code);

    @Query("select b from TBody b join fetch b.bodyTemplate t where t.kind = :kind order by b.name")
    List<TBody> findAllByKind(@Param("kind") BodyKind kind);

    /**
     * Statute 2026 keeps one organ of a kind in the whole country and one per district
     * (PLAN-WORKFLOW.md, A3), so the existence checks below answer the kinds with limits;
     * local circles, teams and districts themselves are unlimited.
     */
    @Query("select case when count(b) > 0 then true else false end from TBody b where b.bodyTemplate.kind = :kind")
    boolean existsByKind(@Param("kind") BodyKind kind);

    @Query("select case when count(b) > 0 then true else false end"
        + " from TBody b where b.bodyTemplate.kind = :kind and b.parentBody.id = :parentId")
    boolean existsByKindAndParent(@Param("kind") BodyKind kind, @Param("parentId") long parentId);

    @Query("select case when count(b) > 0 then true else false end from TBody b where b.bodyTemplate.id = :templateId")
    boolean existsByTemplate(@Param("templateId") long templateId);

    @Query("select case when count(b) > 0 then true else false end"
        + " from TBody b where b.bodyTemplate.id = :templateId and b.parentBody.id = :parentId")
    boolean existsByTemplateAndParent(@Param("templateId") long templateId, @Param("parentId") long parentId);

    @Query("select b from TBody b where b.bodyTemplate.kind = :kind and b.parentBody.id = :parentId order by b.id")
    List<TBody> findByKindAndParent(@Param("kind") BodyKind kind, @Param("parentId") long parentId);

    long countByParentBodyId(Long parentId);

    long countByBodyTemplateId(Long templateId);

    /**
     * The body of the given kind installed under the parent body, e.g. the Zarząd Okręgu of a
     * district. Districts seed exactly one board each; first match is enough for the caller.
     */
    @Query("select b from TBody b where b.parentBody.id = :parentId and b.bodyTemplate.kind = :kind"
        + " order by b.id")
    List<TBody> findAllByParentBodyIdAndKind(@Param("parentId") long parentId, @Param("kind") BodyKind kind);

    @Query("select b from TBody b left join fetch b.bodyTemplate order by b.name")
    List<TBody> findAllWithTemplate();
}
