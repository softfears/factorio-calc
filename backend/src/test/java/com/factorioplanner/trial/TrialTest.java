package com.factorioplanner.trial;

import com.factorioplanner.blueprint.BlueprintExporter.ExportedBlueprint;
import com.factorioplanner.blueprint.BlueprintExporter.Stock;
import com.factorioplanner.blueprint.ExportedGames;
import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.DesignedPace;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.support.Plans;
import com.factorioplanner.trial.TrialController.TrialRequest;
import com.factorioplanner.trial.TrialStatus.Product;
import com.factorioplanner.trial.TrialStatus.ProductKind;
import com.factorioplanner.trial.TrialStatus.Report;
import com.factorioplanner.trial.TrialStatus.Stage;
import com.factorioplanner.world.GameVersion;
import com.factorioplanner.world.WorldAssessor;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;

import static com.factorioplanner.support.Datasets.SPACE_AGE;
import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class TrialTest {

    private static final String RED = "automation-science-pack";
    private static final String GREEN = "logistic-science-pack";
    private static final Port ORE = new Port("iron-ore", true, 10, 3, 0, Edge.NORTH);

    private static Port output(String item, double perSecond) {
        return new Port(item, false, perSecond, 5, 20, Edge.SOUTH);
    }

    private static TrialCase trial(GameDataset dataset, Plans plan, List<Port> ports, List<Stock> stocks, int copies, boolean hasLaboratories, Supply supply) {
        ProductionPlan built = plan.build();
        return new TrialCase(dataset, new TrialRequest(built, "0abc", ports, stocks, copies, hasLaboratories, supply),
                new ProductionCalculator(new DesignedPace()).calculate(dataset, built));
    }

    @Test
    void theFactoryIsJudgedByItsTargetsAndNotByWhatIsLeftOver() {
        TrialCase trial = trial(VANILLA_2, plan(VANILLA_2).perMinute(RED, 60), List.of(ORE, output(RED, 0.6), output(RED, 0.4), output("stone", 1)), List.of(), 1, false, Supply.FULL);

        assertThat(trial.goals()).containsExactly(new Product(RED, ProductKind.MADE, 1, 0));
        assertThat(trial.inputs()).containsExactly("iron-ore");
    }

    @Test
    void furnacesAloneAreJudgedByTheirPlates() {
        TrialCase trial = trial(VANILLA_2, plan(VANILLA_2).perMinute(RED, 60), List.of(ORE, output("iron-plate", 2)), List.of(), 1, false, Supply.FULL);

        assertThat(trial.goals()).extracting(Product::itemId).containsExactly("iron-plate");
    }

    @Test
    void laboratoriesAreJudgedByThePacksThatOneBlueprintUses() {
        TrialCase trial = trial(VANILLA_2, plan(VANILLA_2).perMinute("laboratories:30:automation+logistic", 120), List.of(ORE), List.of(), 2, true, Supply.FULL);

        assertThat(trial.goals()).extracting(Product::itemId).containsExactlyInAnyOrder(RED, GREEN);
        assertThat(trial.goals()).allSatisfy(g -> {
            assertThat(g.kind()).isEqualTo(ProductKind.RESEARCHED);
            assertThat(g.planned()).isCloseTo(1, within(1e-6));
        });
        assertThat(trial.lua(10, true)).contains("[\"cycle\"]=30").contains("[\"totalTicks\"]=36000");
    }

    @Test
    void chestsShareThePlannedAmount() {
        TrialCase trial = trial(VANILLA_2, plan(VANILLA_2).stocked("pipe", 60, 100), List.of(ORE),
                List.of(new Stock("pipe", 100, 7, 8), new Stock("pipe", 100, 9, 8)), 1, false, Supply.FULL);

        assertThat(trial.goals()).containsExactly(new Product("pipe", ProductKind.MADE, 1, 0));
        assertThat(trial.lua(10, true)).contains("[\"rate\"]=0.5");
    }

    @Test
    void suppliesAreGivenAsChosen() {
        Plans plan = plan(VANILLA_2).perMinute(RED, 60);
        List<Port> ports = List.of(ORE, output(RED, 1));

        assertThat(trial(VANILLA_2, plan, ports, List.of(), 1, false, Supply.REDUCED).lua(10, true)).contains("[\"rate\"]=7.0,[\"limited\"]=true,[\"oneSide\"]=false");
        assertThat(trial(VANILLA_2, plan, ports, List.of(), 1, false, Supply.ONE_LANE).lua(10, true)).contains("[\"limited\"]=false,[\"oneSide\"]=true");
    }

    @Test
    void researchOfThePlayerIsSetInTheGame() {
        TrialCase trial = trial(SPACE_AGE, plan(SPACE_AGE).perMinute(RED, 60).research("low-density-structure-productivity", 3).research("lab-research-speed", 2),
                List.of(ORE, output(RED, 1)), List.of(), 1, false, Supply.FULL);

        assertThat(trial.lua(10, true)).contains("[\"labSpeed\"]=0.5").containsPattern("\\[\"casting-low-density-structure\"]=0\\.30*");
    }

    @Test
    void theGameStartsWithItemsOnTheBeltsThatTheyReach() {
        ProductionPlan plan = plan(VANILLA_2).machine("crafting", "assembling-machine-2").perMinute(RED, 30).build();
        ExportedBlueprint exported = ExportedGames.compact(VANILLA_2, plan);

        assertThat(started(plan, exported.text(), exported.ports())).contains("\"iron-ore\"]={", "\"iron-gear-wheel\"]={", "\"" + RED + "\"]={");
        // Without copper no pack is made, so none may lie on a belt.
        assertThat(started(plan, exported.text(), exported.ports().stream().filter(p -> !p.itemId().equals("copper-ore")).toList()))
                .contains("\"iron-gear-wheel\"]={").doesNotContain("\"copper-plate\"]={", "\"" + RED + "\"]={");
        assertThat(started(plan, "0abc", exported.ports())).isEqualTo("{}");
    }

    private static String started(ProductionPlan plan, String text, List<Port> ports) {
        String lua = new TrialCase(VANILLA_2, new TrialRequest(plan, text, ports, List.of(), 1, false, Supply.FULL),
                new ProductionCalculator(new DesignedPace()).calculate(VANILLA_2, plan)).lua(10, true);
        return lua.substring(lua.indexOf("[\"belts\"]=") + 10, lua.lastIndexOf('}'));
    }

    /** Text of the player must not become a program. */
    @Test
    void quotesAreEscaped() {
        assertThat(LuaTable.write(List.of("a\"..os.exit()..\"\\\n", 1, true))).isEqualTo("{\"a\\\"..os.exit()..\\\"\\\\\\010\",1,true}");
    }

    @Test
    void theLastMeasurementCounts() throws Exception {
        TrialCase trial = trial(VANILLA_2, plan(VANILLA_2).perMinute(RED, 60), List.of(ORE, output(RED, 1)), List.of(), 1, false, Supply.FULL);
        ObjectMapper json = new ObjectMapper();
        List<JsonNode> windows = Stream.of(0.5, 1.01)
                .map(made -> (JsonNode) json.createObjectNode().set("moved", json.createObjectNode().put("out:" + RED, made))).toList();

        assertThat(TrialRunner.measured(trial, windows)).containsExactly(new Product(RED, ProductKind.MADE, 1, 1.01));
    }

    @Test
    void buildingsThatDidNotFitAreReported() throws Exception {
        TrialCase trial = trial(VANILLA_2, plan(VANILLA_2).perMinute(RED, 60), List.of(ORE, output(RED, 1)), List.of(), 1, false, Supply.FULL);

        Report report = TrialRunner.report(trial, new ObjectMapper().readTree("{\"failed\": {\"pipe\": 2}, \"lostPorts\": 1}"), new ObjectMapper().readTree("{\"short\": {\"iron-gear-wheel\": 150}}"), false, null, true, GameVersion.find("2.1.28").orElseThrow(), null);

        assertThat(report.notBuilt()).containsEntry("pipe", 2);
        assertThat(report.lostPorts()).isEqualTo(1);
        // A pack takes one gear.
        assertThat(report.shortItems()).containsEntry("iron-gear-wheel", 0.5);
    }

    @Test
    void sustainedTrialSettingsDoNotPreloadTheBelts() {
        TrialCase trial = trial(VANILLA_2, plan(VANILLA_2).perMinute(RED, 60), List.of(ORE, output(RED, 1)),
                List.of(), 1, false, Supply.FULL);
        assertThat(trial.lua(20, false, 3)).contains("[\"requiredWindows\"]=3", "[\"belts\"]={}");
        assertThat(trial.lua(20, false)).contains("[\"requiredWindows\"]=1");
    }

    /** Calibrate the native test fixture independently of any factory construction or recipe. */
    @ParameterizedTest
    @CsvSource({"transport-belt, 15", "fast-transport-belt, 30", "express-transport-belt, 45"})
    @EnabledIfEnvironmentVariable(named = "FACTORIO_EXECUTABLE", matches = ".+")
    void unlimitedInputCanFillBothBeltLanes(String belt, int capacity) throws Exception {
        double rate = capacity * 0.98;
        var blueprint = new ObjectMapper().createObjectNode();
        var body = blueprint.putObject("blueprint");
        body.put("item", "blueprint").put("version", (2L << 48) | (1L << 32) | (28L << 16));
        var entities = body.putArray("entities");
        for (int y = 0; y < 16; y++) {
            var entity = entities.addObject().put("entity_number", y + 1).put("name", belt).put("direction", 8);
            entity.putObject("position").put("x", 0.5).put("y", y + 0.5);
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DeflaterOutputStream packed = new DeflaterOutputStream(bytes)) {
            packed.write(blueprint.toString().getBytes(StandardCharsets.UTF_8));
        }
        var plan = plan(VANILLA_2).perSecond("iron-plate", rate).build();
        var request = new TrialRequest(plan, "0" + Base64.getEncoder().encodeToString(bytes.toByteArray()),
                List.of(new Port("iron-plate", true, rate, 0, 0, Edge.NORTH),
                        new Port("iron-plate", false, rate, 0, 15, Edge.SOUTH)), List.of(), 1, false, Supply.FULL);
        TrialCase trial = new TrialCase(VANILLA_2, request, new ProductionCalculator(new DesignedPace()).calculate(VANILLA_2, plan));
        TrialStatus status = new TrialRunner(new TrialProperties(20, Duration.ofMinutes(3), 1), new WorldAssessor())
                .runCold(Path.of(System.getenv("FACTORIO_EXECUTABLE")), VANILLA_2, trial,
                        new TrialStatus(UUID.randomUUID(), Stage.WAITING, 0, 20, trial.goals(), null, null), 3, s -> { });
        assertThat(status.report().notBuilt()).isEmpty();
        assertThat(status.report().lostPorts()).isZero();
        assertThat(status.report().works()).as(status.toString()).isTrue();
        assertThat(status.minutes()).isGreaterThanOrEqualTo(15);
        assertThat(status.products().getFirst().measured()).isGreaterThanOrEqualTo(rate * 0.99);
    }

    /** Needs an installed game, so it is skipped without {@code FACTORIO_EXECUTABLE}. */
    @ParameterizedTest
    @CsvSource({"30, 0, 6, 0", "30, 30, 6, 5", "60, 60, 11, 10"})
    @EnabledIfEnvironmentVariable(named = "FACTORIO_EXECUTABLE", matches = ".+")
    void aBlueprintIsPlayedInTheRealGame(int red, int green, int redMachines, int greenMachines) throws Exception {
        Plans targets = plan(VANILLA_2).machine("crafting", "assembling-machine-2").perMinute(RED, red);
        ProductionPlan plan = green == 0 ? targets.build() : targets.perMinute(GREEN, green).build();
        ExportedBlueprint exported = ExportedGames.compact(VANILLA_2, plan);
        var machines = exported.content().machines();
        assertThat(machines.stream().filter(m -> RED.equals(m.recipeId())).mapToInt(m -> m.count()).sum()).isEqualTo(redMachines);
        assertThat(machines.stream().filter(m -> GREEN.equals(m.recipeId())).mapToInt(m -> m.count()).sum()).isEqualTo(greenMachines);
        TrialCase trial = new TrialCase(VANILLA_2, new TrialRequest(plan, exported.text(), exported.ports(), exported.stocks(), 1, false, Supply.FULL),
                new ProductionCalculator(new DesignedPace()).calculate(VANILLA_2, plan));

        TrialStatus status = new TrialRunner(new TrialProperties(60, Duration.ofMinutes(5), 9), new WorldAssessor()).run(Path.of(System.getenv("FACTORIO_EXECUTABLE")),
                VANILLA_2, trial, new TrialStatus(UUID.randomUUID(), Stage.WAITING, 0, 60, trial.goals(), null, null), true, s -> { });

        assertThat(status.report().works()).as(status.toString()).isTrue();
        assertThat(status.report().startMinutes()).isBetween(5, 60);
        assertThat(status.report().notBuilt()).isEmpty();
        assertThat(status.report().lostPorts()).isZero();
    }
}
