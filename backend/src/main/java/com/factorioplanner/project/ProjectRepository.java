package com.factorioplanner.project;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage as the domain sees it. */
public interface ProjectRepository {

    /** From the last changed. */
    List<ProjectSummary> summaries();

    Optional<Project> find(UUID id);

    /** Creates or updates. An update of a stale version fails with a conflict. */
    Project save(Project project);

    void delete(UUID id);
}
