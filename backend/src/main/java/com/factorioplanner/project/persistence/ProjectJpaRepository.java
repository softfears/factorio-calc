package com.factorioplanner.project.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

interface ProjectJpaRepository extends JpaRepository<ProjectEntity, UUID> {

    interface SummaryRow {

        UUID getId();

        String getName();

        String getDescription();

        String getDatasetId();

        /** As JSON. */
        String getTargets();

        Instant getUpdatedAt();
    }

    /** The targets are taken out by the database, so that the drawings beside them are not read. */
    @Query(nativeQuery = true, value = """
            select id as "id", name as "name", description as "description", dataset_id as "datasetId", updated_at as "updatedAt",
                   cast(jsonb_path_query_array(plan, '$.targets[*]')
                        || jsonb_path_query_array(other_factories, '$[*].plan.targets[*]') as text) as "targets"
            from project order by updated_at desc""")
    List<SummaryRow> summaries();
}
