package com.factorioplanner.project;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.common.NotFoundException;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.project.ProjectService.Draft;
import com.factorioplanner.support.Datasets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");
    private static final ProductionPlan PLAN = plan(Datasets.VANILLA_2).perMinute("iron-plate", 60).build();

    @Mock
    private ProjectRepository projects;
    @Mock
    private DatasetRegistry datasets;
    private ProjectService service;

    @BeforeEach
    void setUp() {
        service = new ProjectService(projects, datasets, new LayoutAnalyzer(), Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(datasets.all()).thenReturn(List.of(Datasets.VANILLA_2));
        lenient().when(datasets.get(Datasets.VANILLA_2.id())).thenReturn(Datasets.VANILLA_2);
        lenient().when(projects.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private static Draft draft(String name, ProductionPlan plan) {
        return new Draft(name, null, plan, null, null, null);
    }

    @Test
    void createFillsDefaults() {
        Project project = service.create(draft("  Stal  ", PLAN));

        assertThat(project.name()).isEqualTo("Stal");
        assertThat(project.description()).isEmpty();
        assertThat(project.settings()).isEqualTo(ProjectSettings.DEFAULT);
        assertThat(project.createdAt()).isEqualTo(NOW);
    }

    @Test
    void refusesPlansTheEngineCouldNotCalculate() {
        assertThatThrownBy(() -> service.create(draft("x", plan(Datasets.VANILLA_2).perMinute("nothing", 1).build())))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> service.create(draft("x", plan(Datasets.SPACE_AGE).build())))
                .isInstanceOf(InvalidRequestException.class);
        verify(projects, never()).save(any());
    }

    @Test
    void copyOfALongNameStaysWithinTheLimit() {
        UUID id = UUID.randomUUID();
        when(projects.find(id)).thenReturn(Optional.of(new Project(id, "a".repeat(120), "opis", PLAN, null, List.of(),
                ProjectSettings.DEFAULT, 3, NOW, NOW)));

        Project copy = service.duplicate(id);

        assertThat(copy.id()).isNotEqualTo(id);
        assertThat(copy.name()).hasSize(120).endsWith(" (kopia)");
        assertThat(copy.plan()).isEqualTo(PLAN);
    }

    @Test
    void missingProjectIsNotFound() {
        assertThatThrownBy(() -> service.delete(UUID.randomUUID())).isInstanceOf(NotFoundException.class);
        verify(projects, never()).delete(any());
    }
}
