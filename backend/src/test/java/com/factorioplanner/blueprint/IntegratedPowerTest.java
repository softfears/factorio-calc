package com.factorioplanner.blueprint;

import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Reason;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.construction.FactoryBuilder;
import com.factorioplanner.construction.PlacedEntity;
import com.factorioplanner.factory.LayoutAnalyzer;
import java.util.List;
import java.util.Set;
import com.factorioplanner.production.PowerSettings;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.LogisticsSettings;
import com.factorioplanner.production.BusDirection;
import com.fasterxml.jackson.databind.JsonNode;
import com.factorioplanner.production.ProductionPlan;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;

// These focused integrated power layouts are also run by the normal PR checks.
class IntegratedPowerTest {

    private static ProductionPlan science(String source, double extraMw) {
        return plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings(source, null, true, extraMw, true, false)).build();
    }

    private static BlueprintExporter.ExportedBlueprint export(ProductionPlan plan, boolean includePower) {
        return ExportedGames.exporter().export(VANILLA_2, plan, ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.CHAIN),
                "Integrated", PoleChoice.DEFAULT, FactoryPart.ALL, FactoryStyle.COMPACT, includePower);
    }

    private static long count(BlueprintExporter.ExportedBlueprint blueprint, String name) {
        return blueprint.content().drawing().stream().filter(e -> e.name().equals(name)).count();
    }

    private static void assertRecycling(BlueprintExporter.ExportedBlueprint blueprint) {
        var entities = ExportedGames.json(blueprint).path("entities");
        assertThat(entities.valueStream().anyMatch(e -> e.path("recipe").asText().equals("nuclear-fuel-reprocessing"))).isTrue();
        assertThat(entities.valueStream().anyMatch(e -> e.path("name").asText().equals("splitter")
                && !e.path("input_priority").asText().isEmpty())).isTrue();
        assertThat(blueprint.ports()).noneMatch(p -> p.itemId().equals("uranium-fuel-cell") || p.itemId().equals("depleted-uranium-fuel-cell"));
        assertThat(blueprint.ports()).noneMatch(p -> !p.isInput() && Set.of("uranium-235", "uranium-238").contains(p.itemId()));
        assertLocalUraniumStorage(blueprint);
        assertThat(blueprint.warnings()).noneMatch(w -> w.contains("Nieprzetworzone ogniwa"));
    }

    private static double distance(JsonNode a, JsonNode b) {
        return Math.abs(a.path("position").path("x").asDouble() - b.path("position").path("x").asDouble())
                + Math.abs(a.path("position").path("y").asDouble() - b.path("position").path("y").asDouble());
    }

    private static void assertLocalUraniumStorage(BlueprintExporter.ExportedBlueprint blueprint) {
        var entities = ExportedGames.json(blueprint).path("entities");
        var signs = entities.valueStream().filter(e -> e.path("name").asText().equals("display-panel")
                && e.path("text").asText().equals("Magazyn nadwyżki [item=uranium-238]")).toList();
        var chests = entities.valueStream().filter(e -> e.path("name").asText().equals("steel-chest")).toList();
        var reactors = entities.valueStream().filter(e -> e.path("name").asText().equals("nuclear-reactor")).toList();
        assertThat(signs).isNotEmpty().allSatisfy(sign -> assertThat(chests).anyMatch(chest ->
                distance(sign, chest) <= 1.01 && reactors.stream().anyMatch(r -> distance(chest, r) <= 17)));
        assertThat(entities.valueStream().anyMatch(e -> e.path("text").asText().contains("Wyjście [item=uranium-238]"))).isFalse();
    }

    @Test
    void joinsReactorWithFuelProductionAndSharedWater() {
        var blueprint = export(science("nuclear", 0), true);
        assertThat(count(blueprint, "nuclear-reactor")).isEqualTo(1);
        assertThat(count(blueprint, "heat-exchanger")).isGreaterThanOrEqualTo(4);
        assertThat(count(blueprint, "heat-pipe")).isPositive();
        assertThat(count(blueprint, "steam-turbine")).isPositive();
        assertThat(count(blueprint, "steel-chest")).isPositive();
        assertRecycling(blueprint);
        assertThat(blueprint.ports().stream().filter(Port::isInput).filter(p -> p.itemId().equals("water"))).hasSize(1);
        assertThat(blueprint.omissions()).noneMatch(o -> o.reason() == Reason.POWER_PLANT);
        assertThat(ExportedGames.json(blueprint).path("wires").isEmpty()).isFalse();
    }

    @Test
    void includesColdStartPowerAndIndependentFuelControl() {
        var blueprint = export(science("nuclear", 0), true);
        assertThat(count(blueprint, "solar-panel")).isPositive();
        assertThat(count(blueprint, "accumulator")).isPositive();
        assertThat(count(blueprint, "decider-combinator")).isEqualTo(2);
        var json = ExportedGames.json(blueprint);
        assertFuelControls(json, 1, false);
        assertProtectedGrid(json);
        assertThat(export(science("nuclear", 0), false).content().drawing()).noneMatch(e -> e.name().equals("solar-panel") || e.name().equals("power-switch"));
    }

    @Test
    void bothReactorsHaveIndependentFuelControls() {
        assertFuelControls(ExportedGames.json(export(science("nuclear", 100), true)), 2, false);
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 300, 1000})
    void holdsEarlyCellsUntilEnrichmentIsReady(int mw) {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, (double) mw, true, true)).build();
        var blueprint = export(plan, true);
        assertThat(blueprint.warnings()).anyMatch(w -> w.contains("wszystkich turbin (" + count(blueprint, "steam-turbine") + ")"));
        assertFuelControls(ExportedGames.json(blueprint), mw == 100 ? 2 : mw == 300 ? 4 : 12, true);
    }

    private static void assertFuelControls(JsonNode blueprint, int expected, boolean gated) {
        var entities = blueprint.path("entities");
        var reactors = entities.valueStream().filter(e -> e.path("name").asText().equals("nuclear-reactor")).toList();
        assertThat(reactors).hasSize(expected);
        var gates = entities.valueStream().filter(e -> e.path("name").asText().endsWith("transport-belt")
                && e.path("control_behavior").path("circuit_condition").path("first_signal")
                .path("name").asText().equals("signal-S")).toList();
        assertThat(gates).hasSize(gated ? 1 : 0);
        for (var gate : gates) {
            var control = gate.path("control_behavior");
            assertThat(control.path("circuit_enabled").asBoolean()).isTrue();
            assertThat(control.path("circuit_condition").path("comparator").asText()).isEqualTo(">");
            assertThat(control.path("circuit_condition").required("constant").asInt()).isZero();
            assertStartSignal(blueprint, gate);
        }
        var controls = new java.util.HashSet<Integer>();
        var arms = new java.util.HashSet<Integer>();
        for (var reactor : reactors) {
            assertThat(reactor.path("control_behavior").path("read_temperature").asBoolean()).isTrue();
            assertThat(reactor.path("control_behavior").path("read_fuel").asBoolean()).isTrue();
            var decider = connectedInput(blueprint, reactor, 1);
            assertThat(controls.add(decider.path("entity_number").asInt())).as("unique decider").isTrue();
            assertThat(decider.path("name").asText()).isEqualTo("decider-combinator");
            var logic = decider.path("control_behavior").path("decider_conditions");
            var temperature = logic.path("conditions").path(0);
            var fuel = logic.path("conditions").path(1);
            assertThat(temperature.path("first_signal").path("name").asText()).isEqualTo("signal-T");
            assertThat(temperature.path("comparator").asText()).isEqualTo("<");
            assertThat(temperature.path("constant").asInt()).isEqualTo(800);
            assertThat(fuel.path("first_signal").path("name").asText()).isEqualTo("uranium-fuel-cell");
            assertThat(fuel.path("compare_type").asText()).isEqualTo("and");
            assertThat(fuel.path("comparator").asText()).isEqualTo("=");
            assertThat(fuel.required("constant").asInt()).isZero();

            var arm = connectedInput(blueprint, decider, 3);
            assertThat(arms.add(arm.path("entity_number").asInt())).as("unique inserter").isTrue();
            assertThat(arm.path("name").asText()).isEqualTo("inserter");
            assertThat(arm.path("override_stack_size").asInt()).isOne();
            var control = arm.path("control_behavior");
            assertThat(control.path("circuit_enabled").asBoolean()).isTrue();
            var condition = control.path("circuit_condition");
            var output = logic.path("outputs").path(0);
            assertThat(output.required("constant").asInt()).isOne();
            assertThat(condition.required("first_signal")).isEqualTo(output.required("signal"));
            assertThat(condition.path("comparator").asText()).isEqualTo(">");
            assertThat(condition.required("constant").asInt()).isZero();
            assertDropsInto(arm, reactor);
        }
    }

    private static void assertStartSignal(JsonNode blueprint, JsonNode gate) {
        var ids = new java.util.HashSet<Integer>();
        ids.add(gate.required("entity_number").asInt());
        int before;
        do {
            before = ids.size();
            for (var wire : blueprint.path("wires")) {
                if (wire.get(1).asInt() != 1 || wire.get(3).asInt() != 1) continue;
                int a = wire.get(0).asInt();
                int b = wire.get(2).asInt();
                if (ids.contains(a)) ids.add(b);
                if (ids.contains(b)) ids.add(a);
            }
        } while (ids.size() != before);
        var latch = blueprint.path("entities").valueStream().filter(e -> e.path("control_behavior")
                .path("decider_conditions").path("outputs").path(0).path("signal").path("name")
                .asText().equals("signal-S")).findFirst().orElseThrow();
        assertThat(blueprint.path("wires").valueStream().anyMatch(w ->
                w.get(0).asInt() == latch.required("entity_number").asInt() && w.get(1).asInt() == 3
                        && w.get(3).asInt() == 1 && ids.contains(w.get(2).asInt()))).isTrue();
    }

    private static void assertDropsInto(JsonNode arm, JsonNode reactor) {
        // Factorio encodes the pickup direction. The arm drops on the opposite tile.
        double x = arm.path("position").path("x").asDouble() - reactor.path("position").path("x").asDouble();
        double y = arm.path("position").path("y").asDouble() - reactor.path("position").path("y").asDouble();
        switch (arm.path("direction").asInt()) {
            case 0 -> y++;
            case 4 -> x--;
            case 8 -> y--;
            case 12 -> x++;
            default -> throw new AssertionError("Invalid inserter direction " + arm);
        }
        assertThat(Math.max(Math.abs(x), Math.abs(y))).as("drop within reactor %s", reactor)
                .isLessThanOrEqualTo(2);
    }

    private static JsonNode connectedInput(JsonNode blueprint, JsonNode source, int port) {
        int id = source.required("entity_number").asInt();
        var wires = blueprint.path("wires").valueStream()
                .filter(w -> w.get(0).asInt() == id && w.get(1).asInt() == port
                        || w.get(2).asInt() == id && w.get(3).asInt() == port).toList();
        assertThat(wires).as("entity %s connector %s", id, port).hasSize(1);
        var wire = wires.getFirst();
        int other = wire.get(0).asInt() == id ? 2 : 0;
        assertThat(wire.get(other + 1).asInt()).isOne();
        return blueprint.path("entities").valueStream()
                .filter(e -> e.path("entity_number").asInt() == wire.get(other).asInt()).findFirst().orElseThrow();
    }

    /** Opening the switch must split the exported copper graph, not merely remove one of several parallel paths. */
    private static void assertProtectedGrid(JsonNode blueprint) {
        var entities = blueprint.path("entities");
        var control = entities.valueStream().filter(e -> e.path("name").asText().equals("power-switch")).findFirst().orElseThrow();
        int id = control.path("entity_number").asInt();
        assertThat(control.path("switch_state").asBoolean()).isTrue();
        assertThat(control.path("control_behavior").path("circuit_enabled").asBoolean()).isTrue();
        assertThat(control.path("control_behavior").path("circuit_condition").path("first_signal").path("name").asText()).isEqualTo("signal-P");
        var copper = blueprint.path("wires").valueStream().filter(w -> w.get(1).asInt() >= 5 && w.get(3).asInt() >= 5).toList();
        var terminals = copper.stream().filter(w -> w.get(0).asInt() == id || w.get(2).asInt() == id).toList();
        assertThat(terminals).hasSize(2);
        assertThat(terminals.stream().map(w -> w.get(0).asInt() == id ? w.get(1).asInt() : w.get(3).asInt()).toList())
                .containsExactlyInAnyOrder(5, 6);
        int start = terminals.getFirst().get(0).asInt() == id ? terminals.getFirst().get(2).asInt() : terminals.getFirst().get(0).asInt();
        int other = terminals.getLast().get(0).asInt() == id ? terminals.getLast().get(2).asInt() : terminals.getLast().get(0).asInt();
        Set<Integer> main = new java.util.HashSet<>(Set.of(start));
        boolean changed;
        do {
            changed = false;
            for (var w : copper) {
                int a = w.get(0).asInt(), b = w.get(2).asInt();
                if (a == id || b == id) continue;
                if (main.contains(a)) changed |= main.add(b);
                if (main.contains(b)) changed |= main.add(a);
            }
        } while (changed);
        assertThat(main).doesNotContain(other);
        var sensor = entities.valueStream().filter(e -> e.path("name").asText().equals("accumulator")
                && e.path("control_behavior").path("output_signal").path("name").asText().equals("signal-A")).findFirst().orElseThrow();
        var latch = entities.valueStream().filter(e -> e.path("control_behavior").path("decider_conditions")
                .path("conditions").path(1).path("constant").asInt() == 85).findFirst().orElseThrow();
        assertThat(blueprint.path("wires").valueStream().anyMatch(w -> wire(w, sensor, 1, latch, 1))).isTrue();
        assertThat(blueprint.path("wires").valueStream().anyMatch(w -> wire(w, latch, 3, latch, 1))).isTrue();
        assertThat(blueprint.path("wires").valueStream().anyMatch(w -> wire(w, latch, 3, control, 1))).isTrue();
    }

    private static boolean wire(com.fasterxml.jackson.databind.JsonNode w, com.fasterxml.jackson.databind.JsonNode from, int connector,
                                com.fasterxml.jackson.databind.JsonNode to, int other) {
        return w.get(0).asInt() == from.path("entity_number").asInt() && w.get(1).asInt() == connector
                && w.get(2).asInt() == to.path("entity_number").asInt() && w.get(3).asInt() == other;
    }

    @Test
    void enrichesByDefaultAndProtectsTheFortyItemCatalystReserve() {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, 0.0, true)).build();
        var blueprint = export(plan, true);
        assertThat(ExportedGames.size(blueprint).getFirst()).isLessThan(200); // compact service corridors, including the protected solar reserve
        assertRecycling(blueprint);
        var json = ExportedGames.json(blueprint);
        var entities = json.path("entities");
        var centrifuges = entities.valueStream().filter(e -> e.path("recipe").asText().equals("kovarex-enrichment-process")).toList();
        assertThat(centrifuges).isNotEmpty().allMatch(e -> e.path("control_behavior").path("read_contents").asBoolean()
                && e.path("control_behavior").path("include_in_crafting").asBoolean());
        var commonFeeds = entities.valueStream().filter(e -> e.path("control_behavior").path("circuit_condition")
                .path("first_signal").path("name").asText().equals("uranium-238")).toList();
        assertThat(commonFeeds).hasSameSizeAs(centrifuges).allSatisfy(feed -> {
            var control = feed.path("control_behavior");
            assertThat(control.path("circuit_enabled").asBoolean()).isTrue();
            assertThat(control.path("circuit_condition").path("comparator").asText()).isEqualTo("<");
            assertThat(control.path("circuit_condition").path("constant").asInt()).isEqualTo(5);
            assertThat(feed.path("override_stack_size").asInt()).isOne();
            var buffer = connectedInput(json, feed, 1);
            assertThat(buffer.path("name").asText()).isEqualTo("steel-chest");
            assertThat(entities.valueStream().anyMatch(other -> other.path("name").asText().equals("steel-chest")
                    && json.path("wires").valueStream().anyMatch(w ->
                    wire(w, buffer, 1, other, 1) || wire(w, other, 1, buffer, 1)))).isTrue();
        });
        var surplus = entities.valueStream().filter(e -> e.path("control_behavior").path("circuit_condition")
                .path("first_signal").path("name").asText().equals("uranium-235")
                && e.path("control_behavior").path("circuit_condition").path("comparator").asText().equals(">")).toList();
        assertThat(surplus).hasSameSizeAs(centrifuges).allMatch(e -> e.path("override_stack_size").asInt() == 1
                && e.path("use_filters").asBoolean()
                && e.path("control_behavior").path("circuit_condition").path("constant").asInt() == 40
                && e.path("control_behavior").path("circuit_condition").path("comparator").asText().equals(">"));
        var seed = entities.valueStream().filter(e -> e.path("control_behavior").path("circuit_condition")
                .path("first_signal").path("name").asText().equals("uranium-235")
                && e.path("control_behavior").path("circuit_condition").path("comparator").asText().equals("<")).toList();
        assertThat(seed).hasSameSizeAs(centrifuges).allMatch(e -> e.path("use_filters").asBoolean()
                && e.path("control_behavior").path("circuit_condition").path("constant").asInt() == 40);
        var oreFeeds = entities.valueStream().filter(e -> e.path("name").asText().equals("fast-inserter"))
                .filter(e -> e.path("control_behavior").path("circuit_condition")
                .path("first_signal").path("name").asText().equals("signal-S")).toList();
        assertThat(oreFeeds).hasSize(16 * centrifuges.size()).allMatch(e -> e.path("control_behavior").path("circuit_condition").path("constant").asInt() == 0
                && e.path("control_behavior").path("circuit_condition").path("comparator").asText().equals("="));
        var latches = entities.valueStream().filter(e -> e.path("control_behavior").path("decider_conditions").path("outputs").path(0)
                .path("signal").path("name").asText().equals("signal-S")).toList();
        assertThat(latches).hasSameSizeAs(centrifuges).allSatisfy(e -> {
            var conditions = e.path("control_behavior").path("decider_conditions").path("conditions");
            assertThat(conditions.path(2).path("compare_type").asText()).isEqualTo("or");
            assertThat(conditions.path(2).path("constant").asInt()).isEqualTo(39);
            var common = conditions.path(3);
            assertThat(common.path("first_signal").path("name").asText()).isEqualTo("uranium-238");
            assertThat(common.path("compare_type").asText()).isEqualTo("and");
            assertThat(common.path("comparator").asText()).isEqualTo(">");
            assertThat(common.path("constant").asInt()).isEqualTo(4);
        }).allMatch(e -> {
            int id = e.path("entity_number").asInt();
            return json.path("wires").valueStream().anyMatch(w ->
                    w.get(0).asInt() == id && w.get(2).asInt() == id);
        });
        assertThat(entities.valueStream().filter(e -> e.path("recipe").asText().equals("uranium-processing")).count()).isGreaterThanOrEqualTo(16L * centrifuges.size());
        assertThat(entities.valueStream().filter(e -> e.path("filter").asText().equals("uranium-235")).toList()).hasSameSizeAs(centrifuges);
        assertThat(blueprint.ports()).anyMatch(p -> p.isInput() && p.itemId().equals("uranium-ore") && Math.abs(p.perSecond() - 40.0 / 3) < 1e-6);
        assertThat(blueprint.ports()).noneMatch(p -> p.itemId().equals("uranium-235") || p.isInput() && p.itemId().equals("uranium-238"));
        assertThat(blueprint.warnings()).anyMatch(w -> w.contains("40 szt. U-235"));
        var calculator = new com.factorioplanner.calculation.ProductionCalculator();
        var enriched = calculator.calculate(VANILLA_2, plan);
        var regular = calculator.calculate(VANILLA_2, science("nuclear", 0));
        assertThat(enriched.steps().stream().filter(x -> x.recipeId().equals("mine:uranium-ore")).findFirst().orElseThrow().craftsPerSecond())
                .isLessThan(regular.steps().stream().filter(x -> x.recipeId().equals("mine:uranium-ore")).findFirst().orElseThrow().craftsPerSecond());
    }

    @Test
    void routesKovarexAndFuelToEightReactors() {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, 800.0, true, true)).build();
        var blueprint = export(plan, true);
        assertThat(ExportedGames.size(blueprint).getFirst()).isLessThan(232); // previous 18-tile service corridors
        assertRecycling(blueprint);
        assertThat(blueprint.warnings()).filteredOn(w -> w.startsWith("Nadwyżki uranu"))
                .singleElement().asString().contains("przy reaktorach");
        assertFuelControls(ExportedGames.json(blueprint), 8, true);
        assertThat(blueprint.ports()).noneMatch(p -> p.itemId().equals("uranium-235") || p.isInput() && p.itemId().equals("uranium-238"));
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3, 4})
    void enrichmentCellsShareOneWestFacingSeedBank(int cells) {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, 0.0, true, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build()
                .withReinforcement(new com.factorioplanner.production.Reinforcement(java.util.Map.of("kovarex-enrichment-process", (double) cells - 1), null));
        var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS);
        var blueprint = ExportedGames.exporter().export(VANILLA_2, plan, layout, "Integrated", PoleChoice.DEFAULT,
                FactoryPart.ALL, FactoryStyle.MAIN_BUS, true);
        var entities = ExportedGames.json(blueprint).path("entities");
        assertThat(entities.valueStream().filter(e -> e.path("recipe").asText().equals("kovarex-enrichment-process")).count()).isEqualTo(cells);
        int seedMachines = cells >= 4 ? 12 : 16;
        assertThat(entities.valueStream().filter(e -> e.path("name").asText().equals("fast-inserter"))
                .filter(e -> e.path("control_behavior").path("circuit_condition")
                .path("first_signal").path("name").asText().equals("signal-S")).count()).isEqualTo(seedMachines);
        assertThat(blueprint.ports()).filteredOn(p -> p.isInput() && p.itemId().equals("uranium-ore") && Math.abs(p.perSecond() - seedMachines * 5.0 / 6) < 1e-6)
                .hasSize(1).allMatch(p -> p.edge() == Edge.WEST);
        assertThat(blueprint.ports()).noneMatch(p -> p.itemId().equals("uranium-235"));
        assertThat(blueprint.warnings()).anyMatch(w -> w.contains("jednego banku rozruchowego"));
        assertThat(blueprint.ports()).filteredOn(Port::isInput).allMatch(p -> p.edge() == Edge.WEST);
        assertRecycling(blueprint);
    }

    @Test
    void keepsIncidentalUraniumInsideADefendedHorizontalMainBus() {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, 0.0, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL))
                .defendedBy(new DefenceSettings(List.of("stone-wall", "gun-turret"), null, null)).build();
        var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS);
        var blueprint = ExportedGames.exporter().export(VANILLA_2, plan, layout, "Integrated", PoleChoice.DEFAULT,
                FactoryPart.ALL, FactoryStyle.MAIN_BUS, true);
        assertRecycling(blueprint);
        assertThat(blueprint.ports()).filteredOn(Port::isInput).allMatch(p -> p.edge() == Edge.WEST);
    }

    @Test
    void horizontalFactoryWithoutFurnacesDoesNotExportSulfurForItsOwnNuclearDistrict() {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                .perMinute("chemical-science-pack", 45)
                .poweredBy(new PowerSettings("nuclear", null, true, 300.0, true, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build();
        var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS);
        var factory = new FactoryBuilder(new LayoutAnalyzer()).build(VANILLA_2, plan, layout, PoleChoice.DEFAULT,
                FactoryPart.WITHOUT_SMELTING, FactoryStyle.MAIN_BUS, true);
        var acidPlant = factory.entities().stream().filter(e -> e.details() instanceof PlacedEntity.MachineWork w
                && w.recipeId().equals("sulfuric-acid")).findFirst().orElseThrow();
        int mainTop = factory.entities().stream().filter(e -> e.details() instanceof PlacedEntity.MachineWork w
                && w.recipeId().endsWith("science-pack")).mapToInt(PlacedEntity::top).min().orElseThrow();
        assertThat(factory.entities()).anyMatch(e -> e.details() instanceof PlacedEntity.MachineWork w
                && w.recipeId().equals("sulfur") && e.top() < mainTop);
        assertThat(factory.ports()).noneMatch(p -> p.itemId().equals("sulfur"));
        assertThat(factory.ports()).anyMatch(p -> p.isInput() && p.itemId().equals("petroleum-gas") && p.y() < mainTop);
        assertThat(factory.ports()).filteredOn(p -> !p.isInput() && p.itemId().equals("sulfuric-acid"))
                .hasSize(1).allMatch(p -> p.y() < mainTop && Math.abs(p.x() - acidPlant.left()) + Math.abs(p.y() - acidPlant.top()) < 50);
    }

    @Test
    void requestedSulfurStillHasAnOutputWhenNuclearFuelAlsoNeedsIt() {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("chemical-science-pack", 45)
                .perMinute("sulfur", 60).poweredBy(new PowerSettings("nuclear", null, true, 300.0, true, true))
                .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build();
        var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS);
        var factory = new FactoryBuilder(new LayoutAnalyzer()).build(VANILLA_2, plan, layout, PoleChoice.DEFAULT,
                FactoryPart.WITHOUT_SMELTING, FactoryStyle.MAIN_BUS, true);
        double output = factory.ports().stream().filter(p -> !p.isInput() && p.itemId().equals("sulfur"))
                .mapToDouble(Port::perSecond).sum();
        assertThat(output).isGreaterThanOrEqualTo(1.0 - 1e-6);
    }

    @Test
    void suppliesEightReactorsFromTheSameFrontageAsTheFuelDistrict() {
        for (boolean kovarex : List.of(false, true)) {
            var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                    .poweredBy(new PowerSettings("nuclear", null, true, 800.0, true, kovarex))
                    .logistics(new LogisticsSettings(null, null, null, null, null, null, null, BusDirection.HORIZONTAL)).build();
            var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS);
            var factory = new FactoryBuilder(new LayoutAnalyzer()).build(VANILLA_2, plan, layout, PoleChoice.DEFAULT,
                    FactoryPart.ALL, FactoryStyle.MAIN_BUS, true);
            var reactors = factory.entities().stream().filter(e -> e.name().equals("nuclear-reactor")).toList();
            assertThat(reactors).hasSize(8);
            int mainTop = factory.entities().stream().filter(e -> e.details() instanceof PlacedEntity.MachineWork w
                    && w.recipeId().endsWith("science-pack")).mapToInt(PlacedEntity::top).min().orElseThrow();
            var inputs = factory.ports().stream().filter(Port::isInput).toList();
            assertThat(inputs).allMatch(p -> p.edge() == Edge.WEST);
            var local = inputs.stream().filter(p -> p.y() < mainTop).toList();
            assertThat(local).extracting(Port::itemId).contains("uranium-ore", "iron-ore", "water");
            var water = local.stream().filter(p -> p.itemId().equals("water")).toList();
            // The fuel cycle can also need its own process water for sulfuric acid.
            assertThat(water).allMatch(p -> p.perSecond() <= 1200.0);
            assertThat(water).filteredOn(p -> p.perSecond() >= 650.0).hasSize(1);
            int rawFront = local.stream().filter(p -> p.itemId().equals("uranium-ore") || p.itemId().equals("iron-ore"))
                    .mapToInt(Port::x).min().orElseThrow();
            assertThat(water).allMatch(p -> p.x() <= rawFront + 8);
            assertThat(factory.ports()).noneMatch(p -> p.itemId().equals("uranium-fuel-cell") || p.itemId().equals("depleted-uranium-fuel-cell"));
        }
    }

    @Test
    void retainsUraniumOutputsWhenTheyAreRequestedOrNeededElsewhere() {
        for (String product : List.of("uranium-238", "uranium-rounds-magazine")) {
            var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45).perMinute("logistic-science-pack", 45)
                    .perMinute(product, 5)
                    .poweredBy(new PowerSettings("nuclear", null, true, 0.0, true)).build();
            var blueprint = export(plan, true);
            assertThat(blueprint.ports()).anyMatch(p -> !p.isInput() && p.itemId().equals("uranium-238"));
        }
    }

    @Test
    void suppliesBothRowsOfAFourReactorPlant() {
        var blueprint = export(science("nuclear", 300), true);
        assertFuelControls(ExportedGames.json(blueprint), 4, false);
        assertThat(count(blueprint, "decider-combinator")).isEqualTo(5);
        assertThat(count(blueprint, "steel-chest")).isPositive();
        assertThat(count(blueprint, "splitter")).isPositive();
        assertRecycling(blueprint);
    }

    @Test
    void routesFuelToSeveralReactorModules() {
        var blueprint = export(science("nuclear", 1000), true);
        assertFuelControls(ExportedGames.json(blueprint), 12, false);
        assertThat(count(blueprint, "decider-combinator")).isEqualTo(13);
        assertRecycling(blueprint);
    }

    /** The large power district is built apart in every style, including a main bus or city railway. */
    @Test
    void localizesUraniumOreFuelReprocessingAndReactors() {
        var plan = science("nuclear", 800);
        var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.CHAIN);
        var factory = new FactoryBuilder(new LayoutAnalyzer()).build(VANILLA_2, plan, layout,
                PoleChoice.DEFAULT, FactoryPart.ALL, FactoryStyle.COMPACT, true);
        assertDistrict(factory);
        assertThat(factory.entities()).filteredOn(e -> e.name().equals("nuclear-reactor")).hasSize(8);
    }

    @Test
    void keepsThePowerDistrictOffTheMainBusAndRailway() {
        var plan = science("nuclear", 0);
        var layout = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.MAIN_BUS);
        for (var style : List.of(FactoryStyle.MAIN_BUS, FactoryStyle.CITY_BLOCKS)) {
            var factory = new FactoryBuilder(new LayoutAnalyzer()).build(VANILLA_2, plan, layout,
                    PoleChoice.DEFAULT, FactoryPart.ALL, style, true);
            assertDistrict(factory);
        }
    }

    private static void assertDistrict(com.factorioplanner.construction.ConstructedFactory factory) {
        Set<String> nuclear = Set.of("uranium-processing", "uranium-fuel-cell", "nuclear-fuel-reprocessing");
        Set<String> packs = Set.of("automation-science-pack", "logistic-science-pack");
        var fuel = factory.entities().stream().filter(e -> e.details() instanceof PlacedEntity.MachineWork w
                && nuclear.contains(w.recipeId())).toList();
        var science = factory.entities().stream().filter(e -> e.details() instanceof PlacedEntity.MachineWork w
                && packs.contains(w.recipeId())).toList();
        assertThat(fuel.stream().map(e -> ((PlacedEntity.MachineWork) e.details()).recipeId()).distinct().toList()).containsAll(nuclear);
        assertThat(science).isNotEmpty();
        // These plans have the default orientation, so the district is east of every science machine.
        int edge = science.stream().mapToInt(e -> e.left() + e.width()).max().orElseThrow();
        assertThat(fuel).allMatch(e -> e.left() > edge);
        assertThat(factory.entities()).filteredOn(e -> e.name().equals("nuclear-reactor")).isNotEmpty().allMatch(e -> e.left() > edge);
        assertThat(factory.ports()).filteredOn(p -> p.isInput() && p.itemId().equals("uranium-ore"))
                .isNotEmpty().allMatch(p -> p.x() > edge);
        assertThat(factory.ports()).noneMatch(p -> p.itemId().equals("uranium-fuel-cell")
                || p.itemId().equals("depleted-uranium-fuel-cell") || p.isInput() && p.itemId().equals("iron-plate"));
        assertThat(factory.ports()).anyMatch(p -> p.isInput() && p.itemId().equals("iron-ore") && p.x() > edge);
    }

    @Test
    void sharesCoalDeliveryWithSteamPlant() {
        var blueprint = export(science("steam", 0), true);
        assertThat(count(blueprint, "boiler")).isPositive();
        assertThat(count(blueprint, "steam-engine")).isPositive();
        assertThat(blueprint.ports().stream().filter(Port::isInput).filter(p -> p.itemId().equals("coal"))).hasSize(1);
    }

    @Test
    void includesSolarPanelsAndAccumulatorsAndAllowsOptOut() {
        ProductionPlan plan = science("solar", 0);
        var with = export(plan, true);
        assertThat(count(with, "solar-panel")).isPositive();
        assertThat(count(with, "accumulator")).isPositive();
        var without = export(plan, false);
        assertThat(count(without, "solar-panel")).isZero();
        assertThat(without.omissions()).anyMatch(o -> o.reason() == Reason.POWER_PLANT);
    }
}
