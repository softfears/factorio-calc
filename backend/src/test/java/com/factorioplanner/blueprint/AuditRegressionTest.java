package com.factorioplanner.blueprint;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory;
import com.factorioplanner.construction.ConstructedFactory.Wire;
import com.factorioplanner.construction.Direction;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.construction.PlacedEntity;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.factory.LayoutArrangement;
import com.factorioplanner.factory.LayoutEdge;
import com.factorioplanner.factory.LayoutNode;
import com.factorioplanner.factory.NodeType;
import com.factorioplanner.production.PowerSettings;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.InflaterInputStream;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditRegressionTest {

    @Test
    void duplicateEdgesCannotCountTheSameSupplyTwice() {
        var nodes = List.of(
                new LayoutNode("s", NodeType.SOURCE, null, "iron-plate", null, null, 1.0, 0, 0),
                new LayoutNode("a", NodeType.SINK, null, "iron-plate", null, null, 1.0, 0, 0),
                new LayoutNode("b", NodeType.SINK, null, "iron-plate", null, null, 1.0, 0, 0));
        var layout = new FactoryLayout(nodes, List.of(
                new LayoutEdge("dup", "s", "a", "iron-plate", null, 1),
                new LayoutEdge("dup", "s", "b", "iron-plate", null, 1)));

        assertThatThrownBy(() -> new LayoutAnalyzer().analyze(VANILLA_2,
                plan(VANILLA_2).perMinute("iron-plate", 60).build(), layout))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void bookPreservesBothSwitchTerminals() throws Exception {
        int boundary = BlueprintCut.SIZE;
        var entities = List.of(
                new PlacedEntity("medium-electric-pole", 0, 0, 1, 1, Direction.NORTH, new PlacedEntity.Plain()),
                new PlacedEntity("medium-electric-pole", boundary - 3, 0, 1, 1, Direction.NORTH, new PlacedEntity.Plain()),
                new PlacedEntity("power-switch", boundary - 1, 0, 2, 2, Direction.NORTH, new PlacedEntity.StartupPowerSwitch()),
                new PlacedEntity("medium-electric-pole", boundary + 2, 0, 1, 1, Direction.NORTH, new PlacedEntity.Plain()));
        var factory = new ConstructedFactory(entities, List.of(new Wire(1, 2, 5, 5), new Wire(3, 2, 5, 6)),
                List.of(), List.of(), List.of(), 1, null, null, null, List.of());
        var cut = BlueprintCut.of(factory, entities);
        assertThat(cut.squares()).hasSize(2);
        var text = new BlueprintWriter().writeBook(factory, null,
                new BlueprintWriter.Title("2.0.60", "Test", "", List.of()), cut);

        try (var in = new InflaterInputStream(new ByteArrayInputStream(Base64.getDecoder().decode(text.substring(1))))) {
            var json = new ObjectMapper().readTree(in);
            int wires = 0;
            for (var page : json.path("blueprint_book").path("blueprints")) {
                wires += page.path("blueprint").path("wires").size();
            }
            assertThat(wires).isEqualTo(factory.wires().size());
        }
    }

    @Test
    void powerGrowsWithTheNumberOfMachinesActuallyDrawn() {
        var plan = plan(VANILLA_2).perMinute("automation-science-pack", 45)
                .poweredBy(PowerSettings.of("solar")).build();
        var original = ExportedGames.layout(VANILLA_2, plan, LayoutArrangement.CHAIN);
        var enlarged = new FactoryLayout(original.nodes().stream().map(n ->
                n.type() == NodeType.MACHINES && "automation-science-pack".equals(n.recipeId())
                        ? new LayoutNode(n.id(), n.type(), n.recipeId(), n.itemId(), n.machineCount() * 6,
                                n.setup(), n.ratePerSecond(), n.beltId(), n.lines(), n.lock(), n.builtCount(), n.x(), n.y())
                        : n).toList(), original.edges(), original.groups());
        var analyzer = new LayoutAnalyzer();
        List<Long> panels = new ArrayList<>();
        for (var layout : List.of(original, enlarged)) {
            var bp = ExportedGames.exporter().export(VANILLA_2, plan, layout, "Audit", PoleChoice.DEFAULT,
                    FactoryPart.ALL, FactoryStyle.COMPACT, true);
            panels.add(bp.content().drawing().stream().filter(e -> e.name().equals("solar-panel")).count());
        }
        assertThat(analyzer.analyze(VANILLA_2, plan, enlarged).peakElectricWatts())
                .isGreaterThan(analyzer.analyze(VANILLA_2, plan, original).peakElectricWatts());
        assertThat(panels.get(1)).isGreaterThan(panels.get(0));
    }
}
