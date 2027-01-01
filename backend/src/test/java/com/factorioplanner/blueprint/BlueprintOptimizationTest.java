package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintContent.EntityCount;
import com.factorioplanner.blueprint.BlueprintContent.MachineGroup;
import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.CheckedBlueprint;
import com.factorioplanner.blueprint.BlueprintPress.ExportRequest;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.production.BusDirection;
import com.factorioplanner.production.Compactness;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.Smelting;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

class BlueprintOptimizationTest {
    private static final ProductionPlan PLAN = plan(VANILLA_2).perMinute("automation-science-pack", 30).build();
    private static final MachineGroup FURNACE = new MachineGroup("f", "electric-furnace", null, "iron-plate", 8, null);

    private static ExportRequest request(ProductionPlan p, FactoryPart part, FactoryStyle style, boolean power) {
        return new ExportRequest(p, ExportedGames.layout(VANILLA_2, p, style == FactoryStyle.MAIN_BUS ? LayoutArrangement.MAIN_BUS : LayoutArrangement.CHAIN), "Optimization",
                null, part, style, power, true);
    }

    private static CheckedBlueprint blueprint(String name, int width, int copies, List<MachineGroup> machines,
                                              List<EntityCount> others, List<String> warnings, ConnectionCheck.State state) {
        var content = new BlueprintContent(0, name, List.of(), width, 100, machines, null, others, List.of(), List.of());
        return new CheckedBlueprint(new ExportedBlueprint(name, null, content, List.of(), List.of(), warnings,
                copies, null, null, null, null, List.of()), new ConnectionCheck(state, 8, List.of(), 0, 0));
    }

    private static CheckedBlueprint sized(String name, int width, int copies) {
        return blueprint(name, width, copies, List.of(FURNACE), List.of(), List.of(), ConnectionCheck.State.FINE);
    }

    @Test
    void comparesTotalAreaAcrossCopiesAndBoundsTheExpensiveShapeSearch() {
        var calls = new ArrayList<ProductionPlan>();
        var winner = BlueprintOptimization.choose(VANILLA_2, request(PLAN, FactoryPart.ALL, FactoryStyle.COMPACT, false), r -> {
            calls.add(r.plan());
            if (r.plan().logistics().compactness() == Compactness.TIGHTEST) return sized("tighter", 24, 2);
            return switch (r.plan().smelting()) {
                case CENTRE_WEST -> sized("west", 30, 2);
                case CENTRE_EAST -> sized("east", 25, 3);
                case CENTRE_NORTH -> sized("north", 80, 1);
                default -> sized("original", 90, 1);
            };
        });
        assertThat(calls).extracting(ProductionPlan::smelting).containsExactly(Smelting.CENTRE_NORTH, Smelting.CENTRE_WEST, Smelting.CENTRE_EAST);
        // Repeated factories still occupy the land of every copy. The west layout wins at 6000 tiles.
        assertThat(winner.blueprint().text()).isEqualTo("west");
        assertThat(winner.layoutSearch().smelting()).isEqualTo(Smelting.CENTRE_WEST);
        assertThat(winner.layoutSearch().tried()).isEqualTo(3); // no expensive shape search for several copies
    }

    @Test
    void triesAnotherCentreIfThePreferredOneCannotBeRouted() {
        var calls = new ArrayList<ProductionPlan>();
        var winner = BlueprintOptimization.choose(VANILLA_2, request(PLAN, FactoryPart.ALL, FactoryStyle.COMPACT, false), r -> {
            calls.add(r.plan());
            if (r.plan().smelting() == Smelting.CENTRE_NORTH) throw new InvalidRequestException("no room", List.of());
            return sized(r.plan().smelting().name(), 50, 2);
        });
        assertThat(calls).extracting(ProductionPlan::smelting).containsExactly(Smelting.CENTRE_NORTH, Smelting.CENTRE_WEST, Smelting.CENTRE_EAST);
        assertThat(winner.layoutSearch().smelting()).isEqualTo(Smelting.CENTRE_WEST);
        assertThat(winner.layoutSearch().skipped()).isOne();
    }

    @Test
    void selectsTighterVerifiedGeometryWithoutChangingThePlan() {
        var chosen = BlueprintOptimization.choose(VANILLA_2, request(PLAN, FactoryPart.ALL, FactoryStyle.COMPACT, false),
                r -> r.plan().logistics().compactness() == Compactness.TIGHTEST ? sized("tightest", 45, 1) : sized("original", 90, 1));
        assertThat(chosen.blueprint().text()).isEqualTo("tightest");
        assertThat(chosen.layoutSearch().compactness()).isEqualTo(Compactness.TIGHTEST);
        assertThat(PLAN.logistics().compactness()).isEqualTo(Compactness.TIGHT);
    }

    @Test
    void refusesLostProductionFaultsWarningsAndLostPowerEquipment() {
        List<EntityCount> plant = List.of(new EntityCount("nuclear-reactor", 1), new EntityCount("steam-turbine", 8));
        var original = blueprint("original", 90, 1, List.of(FURNACE), plant, List.of(), ConnectionCheck.State.FINE);
        assertThat(BlueprintOptimization.preserves(original, sized("lost plant", 5, 1), true)).isFalse();
        assertThat(BlueprintOptimization.preserves(original, blueprint("broken", 5, 1, List.of(FURNACE),
                plant, List.of(), ConnectionCheck.State.FAULTY), true)).isFalse();
        assertThat(BlueprintOptimization.preserves(original, blueprint("lost recipe", 5, 1, List.of(),
                plant, List.of(), ConnectionCheck.State.FINE), true)).isFalse();
        assertThat(BlueprintOptimization.preserves(original, blueprint("warning", 5, 1, List.of(FURNACE),
                plant, List.of("new warning"), ConnectionCheck.State.FINE), true)).isFalse();
        assertThat(BlueprintOptimization.preserves(original, blueprint("valid", 5, 1, List.of(FURNACE),
                plant, List.of(), ConnectionCheck.State.FINE), true)).isTrue();
    }

    @Test
    void keepsDirectionAndRespectsSplitAndCityLayouts() {
        var horizontal = PLAN.withLogistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL));
        assertThat(BlueprintOptimization.smeltingPlans(request(horizontal, FactoryPart.ALL, FactoryStyle.MAIN_BUS, false)))
                .extracting(ProductionPlan::smelting).containsExactly(Smelting.CENTRE_NORTH, Smelting.CENTRE_SOUTH);
        assertThat(BlueprintOptimization.smeltingPlans(request(horizontal.withSmelting(Smelting.CENTRE_EAST), FactoryPart.ALL, FactoryStyle.MAIN_BUS, false)))
                .isEmpty();
        for (ExportRequest unchanged : List.of(request(PLAN, FactoryPart.SMELTING, FactoryStyle.COMPACT, false),
                request(PLAN, FactoryPart.WITHOUT_SMELTING, FactoryStyle.COMPACT, false),
                request(PLAN, FactoryPart.ALL, FactoryStyle.CITY_BLOCKS, false),
                request(PLAN.withSmelting(Smelting.SEPARATE), FactoryPart.ALL, FactoryStyle.COMPACT, false))) {
            var result = BlueprintOptimization.choose(VANILLA_2, unchanged, r -> sized("original", 90, 1));
            assertThat(result.layoutSearch().tried()).isOne();
            assertThat(result.layoutSearch().smelting()).isEqualTo(unchanged.plan().smelting());
        }
    }

    @Test
    void fullExportCanBeCheckedAndReadAfterRealGeometrySearch() {
        var request = request(PLAN, FactoryPart.ALL, FactoryStyle.COMPACT, false);
        var exporter = ExportedGames.exporter();
        var result = BlueprintOptimization.choose(VANILLA_2, request, r -> {
            var b = exporter.export(VANILLA_2, r.plan(), r.layout(), r.name(), r.poles(), r.part(), r.style(), r.includePower());
            return new CheckedBlueprint(b, ConnectionCheck.of(VANILLA_2, r.plan(), b, ExportedGames.json(b)));
        });
        assertThat(result.layoutSearch().tried()).isGreaterThan(1);
        assertThat(result.layoutSearch().smelting()).isNotEqualTo(Smelting.INCLUDED);
        assertThat(result.check().state()).isEqualTo(ConnectionCheck.State.FINE);
        assertThat(result.blueprint().text()).startsWith("0");
    }

    @Test
    void legacyHorizontalNuclearFactoryExportsWithAnExternalSmeltingCentre() {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, 20.0, true, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build();
        var request = request(plan, FactoryPart.ALL, FactoryStyle.MAIN_BUS, true);
        var exporter = ExportedGames.exporter();
        var result = BlueprintOptimization.choose(VANILLA_2, request, r -> {
            var b = exporter.export(VANILLA_2, r.plan(), r.layout(), r.name(), r.poles(), r.part(), r.style(), r.includePower());
            return new CheckedBlueprint(b, ConnectionCheck.of(VANILLA_2, r.plan(), b, ExportedGames.json(b)));
        });
        assertThat(result.layoutSearch().smelting()).isIn(Smelting.CENTRE_WEST, Smelting.CENTRE_NORTH, Smelting.CENTRE_SOUTH);
        assertThat(ExportedGames.json(result.blueprint()).path("entities").valueStream().filter(e -> e.path("name").asText().equals("nuclear-reactor")).count()).isOne();
        assertThat(result.blueprint().ports()).noneMatch(p -> p.isInput() && p.itemId().equals("uranium-235"));
        assertThat(result.blueprint().omissions()).noneMatch(o -> o.reason() == com.factorioplanner.construction.ConstructedFactory.Reason.POWER_PLANT);
        // Static simulation deliberately stops at the circuit-controlled catalyst buffer.
        // The real-game regression below covers the actual uranium transport.
        assertThat(result.check().state()).isEqualTo(ConnectionCheck.State.UNKNOWN);
        assertThat(result.check().diagnostic()).contains("Wewnętrzny bufor skrzyni");
    }

}
