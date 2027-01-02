package com.factorioplanner.blueprint;

import com.factorioplanner.blueprint.BlueprintWriter.Ground;
import com.factorioplanner.blueprint.BlueprintWriter.Title;
import com.factorioplanner.construction.Area;
import com.factorioplanner.construction.ConstructedFactory;
import com.factorioplanner.construction.ConstructedFactory.BuiltDefence;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.LaboratoryBlock;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.RobotService;
import com.factorioplanner.construction.FactoryBuilder;
import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import com.factorioplanner.construction.FactoryPart;
import com.factorioplanner.construction.FactoryStyle;
import com.factorioplanner.construction.PlacedEntity;
import com.factorioplanner.construction.PlacedEntity.LaboratoryWork;
import com.factorioplanner.construction.PlacedEntity.StockChest;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Turns the plan of a factory into a blueprint for the game. */
public final class BlueprintExporter {

    private final FactoryBuilder builder;
    private final BlueprintWriter writer;
    private final BlueprintDecoder decoder;
    private final BlueprintImporter importer;

    public BlueprintExporter(FactoryBuilder builder, BlueprintWriter writer, BlueprintDecoder decoder, BlueprintImporter importer) {
        this.builder = builder;
        this.writer = writer;
        this.decoder = decoder;
        this.importer = importer;
    }

    /**
     * @param text      what the player pastes into the game
     * @param book      the same factory in squares; {@code null} when it fits in one
     * @param content   the same text read back, for the preview
     * @param ports     belts and pipes to connect; positions count from the corner of the preview
     * @param omissions machines that the player has to place
     * @param copies    how many times to paste it: a very large factory is several equal ones
     * @param flooring  ground under the whole factory; {@code null} when it stays bare
     * @param laboratories where they stand, counted like the ports; {@code null} without them
     * @param defence  what surrounds the factory; {@code null} when nothing does
     * @param robots    roboports and what to put into them, counted like the ports; {@code null} without them
     * @param stocks    chests with finished products, counted like the ports
     */
    public record ExportedBlueprint(String text, BlueprintBook book, BlueprintContent content, List<Port> ports, List<Omission> omissions, List<String> warnings,
                                    int copies, LaidFlooring flooring, LaboratoryBlock laboratories, BuiltDefence defence, RobotService robots,
                                    List<Stock> stocks) {
    }

    /** @param count how many of the item the chest takes */
    public record Stock(String itemId, int count, int x, int y) {
    }

    /**
     * Squares of a grid that are pasted one by one, because the game builds only on land that the player sees.
     *
     * @param text what the player pastes into the game
     * @param size side of a square in tiles
     * @param parts in the order of their numbers, which start at 1
     */
    public record BlueprintBook(String text, int size, List<BookPart> parts) {
    }

    /** Where a square lies, counted from 0. */
    public record BookPart(int column, int row) {
    }

    /** @param count items needed, one for every tile */
    public record LaidFlooring(String itemId, int count) {
    }

    ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, String name, PoleChoice poles, FactoryPart part,
                             FactoryStyle style) {
        return export(dataset, plan, layout, name, poles, part, style, false);
    }

    ExportedBlueprint export(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, String name, PoleChoice poles, FactoryPart part,
                             FactoryStyle style, boolean includePower) {
        ConstructedFactory factory = builder.build(dataset, plan, layout, poles, part, style, includePower);
        return write(dataset, factory, plan.flooringId(), name, icons(dataset, factory));
    }

    /** Writes a factory that has been laid out without a drawing. @param icons items shown on the blueprint */
    public ExportedBlueprint write(GameDataset dataset, ConstructedFactory factory, String name, List<String> icons) {
        return write(dataset, factory, null, name, icons);
    }

    private ExportedBlueprint write(GameDataset dataset, ConstructedFactory factory, String flooringId, String name, List<String> icons) {
        List<PlacedEntity> written = BlueprintWriter.known(factory, dataset.content().gameVersion());
        BlueprintPreflight.check(dataset, factory, written);
        int left = written.stream().mapToInt(e -> e.left()).min().orElse(0);
        int top = written.stream().mapToInt(e -> e.top()).min().orElse(0);
        // It ends at the outermost buildings, so the blueprint takes no more room than without it. A defence stands on bare ground.
        Area paved = factory.defence() == null ? new Area(left, top, written.stream().mapToInt(e -> e.left() + e.width()).max().orElse(0) - left,
                written.stream().mapToInt(e -> e.top() + e.height()).max().orElse(0) - top) : factory.defence().factory();
        Ground ground = dataset.findFlooring(flooringId)
                .map(f -> new Ground(f.tile(), paved.x(), paved.y(), paved.width(), paved.height())).orElse(null);
        Title title = new Title(dataset.content().gameVersion(), name, description(dataset, factory), icons, "SPACE_AGE".equals(dataset.content().variant()));
        String text = writer.write(factory, ground, title);
        BlueprintCut cut = BlueprintCut.of(factory, written);
        return new ExportedBlueprint(text, cut == null ? null : new BlueprintBook(writer.writeBook(factory, ground, title, cut), cut.size(),
                cut.squares().stream().map(s -> new BookPart(s.column(), s.row())).toList()),
                importer.read(dataset, decoder.decode(text)).getFirst(),
                factory.ports().stream().map(p -> p.moved(-left, -top)).toList(),
                factory.omissions(), factory.warnings(), factory.copies(),
                ground == null ? null : new LaidFlooring(flooringId, ground.width() * ground.height()),
                factory.block() == null ? null : factory.block().moved(-left, -top),
                factory.defence() == null ? null : factory.defence().moved(-left, -top),
                factory.robots() == null ? null : factory.robots().moved(-left, -top),
                stocks(factory).stream().map(s -> new Stock(s.itemId(), s.count(), s.x() - left, s.y() - top)).toList());
    }

    /** From north to south and from west to east. */
    private static List<Stock> stocks(ConstructedFactory factory) {
        return factory.entities().stream().filter(e -> e.details() instanceof StockChest)
                .map(e -> new Stock(((StockChest) e.details()).itemId(), ((StockChest) e.details()).count(), e.left(), e.top()))
                .sorted(Comparator.comparingInt(Stock::y).thenComparingInt(Stock::x)).toList();
    }

    /** What leaves the factory; when all of it stays in laboratories, these. */
    private static List<String> icons(GameDataset dataset, ConstructedFactory factory) {
        return Stream.concat(factory.entities().stream().filter(e -> e.details() instanceof LaboratoryWork).map(PlacedEntity::name),
                Stream.concat(stocks(factory).stream().map(Stock::itemId), factory.ports().stream().filter(p -> !p.isInput() && dataset.item(p.itemId()).isSolid()).map(Port::itemId))).distinct().toList();
    }

    private static String description(GameDataset dataset, ConstructedFactory factory) {
        List<Stock> stocks = stocks(factory);
        String chests = stocks.isEmpty() ? "" : "Skrzynie na gotowe części: "
                + stocks.stream().map(s -> dataset.item(s.itemId()).name()).distinct().collect(Collectors.joining(", ")) + ".";
        return Stream.concat(Stream.of(true, false).flatMap(isInput -> Stream.of(Edge.values()).map(edge -> factory.ports().stream()
                        .filter(p -> p.isInput() == isInput && p.edge() == edge)
                        .sorted(Comparator.comparingInt(isSideways(edge) ? Port::y : Port::x)).map(p -> dataset.item(p.itemId()).name())
                        .collect(Collectors.collectingAndThen(Collectors.joining(", "), names -> names.isEmpty() ? names
                                : (isInput ? "Wejścia " : "Wyjścia ") + edgeName(edge) + ": " + names + ".")))), Stream.of(chests))
                .filter(line -> !line.isEmpty()).collect(Collectors.joining("\n"));
    }

    private static boolean isSideways(Edge edge) {
        return edge == Edge.WEST || edge == Edge.EAST;
    }

    private static String edgeName(Edge edge) {
        return switch (edge) {
            case NORTH -> "u góry, od lewej";
            case SOUTH -> "u dołu, od lewej";
            case WEST -> "z lewej, od góry";
            case EAST -> "z prawej, od góry";
        };
    }
}
