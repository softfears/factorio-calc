package com.factorioplanner.project;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.Lists;
import com.factorioplanner.common.NotFoundException;
import com.factorioplanner.common.Violation;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.PlanValidator;
import com.factorioplanner.production.ProductionPlan;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class ProjectService {

    static final int NAME_LIMIT = 120;

    /** What the user can change in a project. */
    public record Draft(String name, String description, ProductionPlan plan, FactoryLayout layout,
                        List<PlanetFactory> otherFactories, ProjectSettings settings) {

        public Draft {
            otherFactories = Lists.copyOrEmpty(otherFactories);
        }
    }

    private final ProjectRepository projects;
    private final DatasetRegistry datasets;
    private final LayoutAnalyzer layouts;
    private final Clock clock;

    public ProjectService(ProjectRepository projects, DatasetRegistry datasets, LayoutAnalyzer layouts, Clock clock) {
        this.projects = projects;
        this.datasets = datasets;
        this.layouts = layouts;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<ProjectSummary> list() {
        return projects.summaries();
    }

    @Transactional(readOnly = true)
    public Project get(UUID id) {
        return projects.find(id).orElseThrow(() -> new NotFoundException("Nie ma takiego projektu: " + id));
    }

    @Transactional
    public Project create(Draft draft) {
        validate(draft);
        Instant now = now();
        return projects.save(new Project(UUID.randomUUID(), draft.name().trim(), text(draft.description()), draft.plan(),
                draft.layout(), draft.otherFactories(), settings(draft), 0, now, now));
    }

    /** @param version version the user was editing */
    @Transactional
    public Project update(UUID id, long version, Draft draft) {
        validate(draft);
        Project current = get(id);
        return projects.save(new Project(id, draft.name().trim(), text(draft.description()), draft.plan(), draft.layout(),
                draft.otherFactories(), settings(draft), version, current.createdAt(), now()));
    }

    @Transactional
    public Project duplicate(UUID id) {
        Project original = get(id);
        String suffix = " (kopia)";
        String name = original.name().substring(0, Math.min(original.name().length(), NAME_LIMIT - suffix.length())) + suffix;
        return create(new Draft(name, original.description(), original.plan(), original.layout(),
                original.otherFactories(), original.settings()));
    }

    @Transactional
    public void delete(UUID id) {
        get(id);
        projects.delete(id);
    }

    /** Refuses data that could not be calculated later, which matters most for imported files. */
    private void validate(Draft draft) {
        Set<String> planets = new HashSet<>();
        planets.add(draft.plan().planetId());
        validate(draft.plan(), draft.layout());
        for (PlanetFactory factory : draft.otherFactories()) {
            if (!factory.plan().datasetId().equals(draft.plan().datasetId()) || !planets.add(factory.plan().planetId())) {
                throw new InvalidRequestException("Projekt może mieć jedną fabrykę na planetę, wszystkie z tej samej wersji gry.",
                        List.of(new Violation("otherFactories", "Powtórzona lub obca fabryka: " + factory.plan().planetId())));
            }
            validate(factory.plan(), factory.layout());
        }
    }

    private void validate(ProductionPlan plan, FactoryLayout layout) {
        String datasetId = plan.datasetId();
        if (datasets.all().stream().noneMatch(d -> d.id().equals(datasetId))) {
            throw new InvalidRequestException("Projekt używa danych gry, których tu nie ma.",
                    List.of(new Violation("plan.datasetId", "Nieznany zestaw danych: " + datasetId)));
        }
        GameDataset dataset = datasets.get(datasetId);
        new PlanValidator(dataset).validate(plan);
        if (layout != null) {
            layouts.validate(dataset, plan, layout);
        }
    }

    private static ProjectSettings settings(Draft draft) {
        return draft.settings() == null ? ProjectSettings.DEFAULT : draft.settings();
    }

    private static String text(String description) {
        return description == null ? "" : description.trim();
    }

    /** PostgreSQL keeps microseconds; truncating keeps the returned and the stored value equal. */
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
