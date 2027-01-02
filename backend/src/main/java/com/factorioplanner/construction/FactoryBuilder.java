package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.ElectricPole;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Lays a planned factory out on the game's grid. Items enter from the north and leave in the south. The machines are
 * packed into blocks; only if belts cannot reach all of them that way, they stand in rows with room for every belt.
 * With a main bus, areas packed the same way stand beside it. A factory too large for one blueprint becomes several
 * equal ones, so that the player pastes the same blueprint a few times.
 */
public final class FactoryBuilder {

    /** More buildings than this would freeze the game when pasting. */
    private static final int LARGEST_FACTORY = 60_000;
    /** Half of a city are tracks. It is pasted square by square, and two smaller cities would need more land and trains. */
    private static final int LARGEST_CITY = 120_000;
    /** About as many machines as fit in a blueprint of that size; with a main bus there are many more belts. */
    private static final int MOST_MACHINES = 4_500;
    private static final int MOST_MACHINES_ON_BUS = 1_700;
    private static final int MOST_MACHINES_IN_CITY = 1_800;
    private static final String ROOMY_LAYOUT_POLE = "medium-electric-pole";

    private final LayoutAnalyzer analyzer;

    public FactoryBuilder(LayoutAnalyzer analyzer) {
        this.analyzer = analyzer;
    }

    /**
     * The player's choice of electric poles.
     *
     * @param poleId    {@code null} for medium ones
     * @param qualityId {@code null} for normal quality
     */
    public record PoleChoice(String poleId, String qualityId) {

        public static final PoleChoice DEFAULT = new PoleChoice(null, null);
    }

    public ConstructedFactory build(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, PoleChoice poles, FactoryPart part,
                                    FactoryStyle style) {
        return build(dataset, plan, layout, poles, part, style, false);
    }

    public ConstructedFactory build(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, PoleChoice poles, FactoryPart part,
                                    FactoryStyle style, boolean includePower) {
        if (includePower && (part == FactoryPart.SMELTING || plan.power() == null || !plan.power().asksForPower())) {
            throw invalid("Nie można dołączyć elektrowni do tego eksportu. Wybierz jej źródło i moc oraz fabrykę zamiast samych pieców.");
        }
        LayoutAnalysis analysis = analyzer.analyze(dataset, plan, layout);
        PartsLine.Split split = PartsLine.split(layout);
        if (split.line() != null && hasNothingBut(dataset, plan, split, analysis, part)) {
            if (part == FactoryPart.ALL && !includePower) {
                ConstructedFactory alone = lineAlone(dataset, plan, split.line(), analysis, poles, style);
                if (alone != null) {
                    return alone;
                }
            }
            return build(dataset, plan, layout, analysis, new PartsLine.Split(layout, null), poles, part, style, includePower);
        }
        return build(dataset, plan, split.factory(), analysis, split, poles, part, style, includePower);
    }

    /** Whether there is no factory, only the line, perhaps with mines or a power plant that are built by hand. */
    private static boolean hasNothingBut(GameDataset dataset, ProductionPlan plan, PartsLine.Split split, LayoutAnalysis analysis, FactoryPart part) {
        if (split.factory().nodes().isEmpty()) {
            return true;
        }
        BuildTask rest = new PlanReader(dataset, plan, split.factory(), analysis, FactoryPart.ALL, 0).task();
        return part != FactoryPart.SMELTING && rest.tasks().isEmpty() && rest.laboratories().isEmpty();
    }

    /** @param layout without the line of building parts */
    private static ConstructedFactory build(GameDataset dataset, ProductionPlan planned, FactoryLayout layout, LayoutAnalysis analysis, PartsLine.Split split,
                                            PoleChoice poles, FactoryPart part, FactoryStyle style, boolean includePower) {
        Orientation orientation = Orientation.of(planned, style);
        int turns = orientation.turns();
        ProductionPlan plan = orientation.beforeTurns(planned);
        RowDesigner designer = new RowDesigner(dataset, new LogisticsCalculator(dataset, plan.logistics()));
        boolean nuclear = includePower && plan.power().sourceId().equals("nuclear");
        Set<String> fuelNodes = nuclear ? NuclearDistrict.nodes(layout) : Set.of();
        Predicate<String> main = id -> !fuelNodes.contains(id);
        BuildTask fuel = null;
        if (nuclear) {
            PlanReader fuelReader = new PlanReader(dataset, plan, layout, analysis, part, turns, fuelNodes::contains);
            fuelReader.addMachines(designer);
            fuel = fuelReader.task();
            checkDataset(dataset, fuel.nets());
        }
        Centre centre = null;
        boolean isCity = style == FactoryStyle.CITY_BLOCKS;
        if (isCity && dataset.content().gameVersion().startsWith("1.")) {
            throw invalid("City blocks działają od Factorio 2.0, bo starsza gra ma inne tory. Wybierz zwartą fabrykę albo main bus.");
        }
        if (plan.smelting().isCentre() && !isCity && part != FactoryPart.WITHOUT_SMELTING) {
            BuildTask rest = new PlanReader(dataset, plan, layout, analysis, FactoryPart.WITHOUT_SMELTING, turns, main).task();
            BuildTask furnaces = new PlanReader(dataset, plan, layout, analysis, FactoryPart.SMELTING, turns, main).task();
            if (!rest.tasks().isEmpty() && !furnaces.tasks().isEmpty()) {
                centre = new Centre(furnaces, orientation.centre(), part == FactoryPart.SMELTING);
            }
        }
        PlanReader reader = new PlanReader(dataset, plan, layout, analysis, centre == null ? part : FactoryPart.WITHOUT_SMELTING, turns, main);
        if (style == FactoryStyle.MAIN_BUS) {
            reader.addSpareForSimplePacks();
        }
        reader.addMachines(designer);
        if (style == FactoryStyle.MAIN_BUS) {
            reader.addFurnaces();
        }
        BuildTask whole = reader.task();
        if (part == FactoryPart.ALL) {
            fuel = NuclearDistrict.localIron(dataset, plan, layout, fuelNodes, fuel, whole, centre == null ? null : centre.furnaces());
        }
        if (turns == 1) {
            fuel = NuclearDistrict.localSulfur(dataset, plan, layout, fuelNodes, fuel, whole);
        }
        if (whole.tasks().isEmpty() && part == FactoryPart.SMELTING) {
            throw invalid("Na schemacie nie ma pieców, więc nie ma osobnego blueprintu przepalania.");
        }
        boolean withRecycler = !isCity && "SPACE_AGE".equals(dataset.content().variant()) && whole.omissions().stream().anyMatch(RecyclingLine::supported);
        if (!withRecycler && whole.tasks().isEmpty() && whole.laboratories().isEmpty() && !includePower && part == FactoryPart.WITHOUT_SMELTING) {
            throw invalid("Poza piecami nie ma tu maszyn, które da się ułożyć. Wybierz same piece.");
        }
        if (!withRecycler && whole.tasks().isEmpty() && whole.laboratories().isEmpty() && !includePower) {
            throw invalid("Na schemacie nie ma maszyn, które da się ułożyć. Kopalnie, pompy, elektrownie i receptury z bardzo wieloma składnikami stawia się w grze ręcznie.");
        }
        checkDataset(dataset, whole.nets());
        if (centre != null) {
            checkDataset(dataset, centre.furnaces().nets());
        }
        boolean hasOtherPoles = isCity && poles.poleId() != null && !poles.poleId().equals(ROOMY_LAYOUT_POLE);
        Pole pole = pole(dataset, hasOtherPoles ? PoleChoice.DEFAULT : poles);
        int machines = whole.machines() + (centre == null ? 0 : centre.furnaces().machines()) + (fuel == null ? 0 : fuel.machines());
        boolean fitsLine = true;
        // Several blocks with laboratories share the packs of a city.
        int copies = Math.max(isCity ? 1 : whole.partsForPacks(), Math.ceilDiv(machines, switch (style) {
            case COMPACT -> MOST_MACHINES;
            case MAIN_BUS -> MOST_MACHINES_ON_BUS;
            case CITY_BLOCKS -> MOST_MACHINES_IN_CITY;
        }));
        if (withRecycler) {
            var belt = new LogisticsCalculator(dataset, plan.logistics()).defaultBelt();
            var recycling = whole.omissions().stream().filter(RecyclingLine::supported)
                    .map(Omission::nodeId).collect(Collectors.toSet());
            int lines = analysis.nodes().stream().filter(n -> recycling.contains(n.id()))
                    .mapToInt(n -> RecyclingLine.requiredCopies(n, belt)).max().orElse(1);
            copies = Math.max(copies, lines);
        }
        while (true) {
            BuildTask share = whole.divided(copies);
            // It would come with every copy, although the player needs it once.
            boolean hasLine = split.line() != null && part != FactoryPart.SMELTING && copies == 1 && fitsLine;
            BuildTask fuelShare = fuel == null ? null : fuel.divided(copies).reinforced(plan.reinforcement());
            Order order = new Order(dataset, plan, analysis, designer, pole,
                    hasLine ? new PartsLineBuilder(dataset, plan, analysis, pole).build(split.line(), turns == 1) : null,
                    split, part, turns, includePower, fuelShare);
            // A city adds spare machines of its own first.
            BuildTask reinforced = isCity ? share : (style == FactoryStyle.MAIN_BUS ? RushSupply.onBus(share) : share).reinforced(plan.reinforcement());
            ConstructedFactory factory = build(order, reinforced, centre == null ? null : centre.divided(copies), poles, style);
            int size = factory.entities().size();
            int largest = isCity ? LARGEST_CITY : LARGEST_FACTORY;
            if (size <= largest) {
                for (int turn = 0; turn < turns; turn++) {
                    factory = factory.turned();
                }
                return Signs.add(dataset, factory);
            }
            if (hasLine) {
                fitsLine = false;
                continue;
            }
            if (machines <= copies) {
                throw invalid("Ta fabryka ma ponad " + largest + " budynków, za dużo na jeden blueprint. Podziel plan na części.");
            }
            copies = Math.max(copies + 1, (int) Math.ceil((double) copies * size / largest));
        }
    }

    /**
     * What stays the same for all steps of building one blueprint.
     *
     * @param line of building parts; {@code null} when this blueprint has none
     */
    private record Order(GameDataset dataset, ProductionPlan plan, LayoutAnalysis analysis, RowDesigner designer, Pole pole, PartsLine line,
                         PartsLine.Split split, FactoryPart part, int turns, boolean includePower, BuildTask fuel) {

        boolean lacksLine() {
            return line == null && split.line() != null && part != FactoryPart.SMELTING;
        }

        /** Chests of the factory itself. Those of the line stand at the line. */
        List<ProductionTarget> targets() {
            Set<String> parts = split.products();
            return plan.targets().stream().filter(t -> !parts.contains(t.itemId())).toList();
        }

        int pipeReach() {
            return dataset.content().pipeline().undergroundDistance();
        }

        LogisticsCalculator logistics() {
            return new LogisticsCalculator(dataset, plan.logistics());
        }
    }

    /** @return {@code null} when it is not possible in one blueprint, so that an ordinary factory should be tried */
    private static ConstructedFactory lineAlone(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, LayoutAnalysis analysis, PoleChoice poles, FactoryStyle style) {
        boolean leftFrontage = Orientation.of(plan, style).turns() == 1;
        Pole pole = pole(dataset, poles);
        PartsLine line;
        try {
            line = new PartsLineBuilder(dataset, plan, analysis, pole).build(layout, leftFrontage);
        } catch (InvalidRequestException e) {
            return null;
        }
        if (line == null || line.line().site().entities().size() > LARGEST_FACTORY) {
            return null;
        }
        ConstructedFactory factory = new FactoryOutfitter(dataset, pole, plan).finish(line.line(), line.omissions(), new ArrayList<>(line.warnings()), 1, null);
        return Signs.add(dataset, leftFrontage ? factory.turned() : factory);
    }

    /**
     * Furnaces that stand beside the factory instead of in it.
     *
     * @param side    before the factory is turned
     * @param isAlone whether the blueprint has only them
     */
    private record Centre(BuildTask furnaces, Edge side, boolean isAlone) {

        Centre divided(int parts) {
            return new Centre(furnaces.divided(parts), side, isAlone);
        }
    }

    private static ConstructedFactory build(Order order, BuildTask task, Centre centre, PoleChoice poles,
                                            FactoryStyle style) {
        if (task.tasks().isEmpty() && (style != FactoryStyle.CITY_BLOCKS || order.includePower())) {
            return finish(order, task, centre, new CompactBuilder.Result(new BuildingSite(), List.of(), List.of(), Set.of()));
        }
        if (style == FactoryStyle.MAIN_BUS) {
            CompactBuilder.Result bus = new BusDesigner(order.designer(), task.tasks().values(), task.nets(), packs(order.dataset()), order.pole(),
                    order.pipeReach(), order.plan().logistics(), factory -> FactoryPress.press(order.dataset(), factory)).build();
            if (bus == null) {
                throw invalid("Tej fabryki nie da się ustawić przy main busie z wybranymi słupami. Wybierz słupy o większym zasięgu albo zwartą fabrykę.");
            }
            LaboratoryField.Attached pressed = FactoryPress.press(order.dataset(), new LaboratoryField.Attached(bus, null), order.pole(), order.plan());
            LaboratoryField.Attached attached = attached(order, task, pressed.factory());
            // Where the player has put the laboratories, they stay.
            boolean isMovable = attached.block() != null && !task.laboratories().place().hasOwnPlace();
            return finish(order, task, centre, pressed.factory(),
                    isMovable ? FactoryPress.press(order.dataset(), attached, order.pole(), order.plan()) : attached);
        }
        if (style == FactoryStyle.CITY_BLOCKS) {
            return city(order, task, poles);
        }
        CompactBuilder.Result compact = new CompactBuilder(order.designer(), task.tasks().values(), task.nets(), order.pole(),
                order.pipeReach(), CompactBuilder.NARROWEST, order.plan().logistics().compactness(),
                robotNeeds(order.dataset(), order.pole(), order.plan().robots())).build();
        if (compact != null) {
            return finish(order, task, centre, compact);
        }
        if (poles.poleId() != null && !poles.poleId().equals(ROOMY_LAYOUT_POLE)) {
            throw invalid("Tej fabryki nie da się ułożyć ciasno, a luźny układ działa tylko ze średnimi słupami. Wybierz średnie słupy.");
        }
        return finish(order, task, centre, new RoomyLayout(order.designer(), order.pole(), order.pipeReach()).build(task));
    }

    /** The city with the smallest area, or the one with blocks of the size that the player wants. */
    private static ConstructedFactory city(Order order, BuildTask task, PoleChoice poles) {
        Integer wished = order.plan().logistics().cityBlockSize();
        Reinforcement reinforcement = order.plan().reinforcement() == null ? Reinforcement.NONE : order.plan().reinforcement();
        LogisticsCalculator logistics = order.logistics();
        CompactBuilder.Result city = (wished == null ? CityBuilder.SIZES : List.of(wished)).parallelStream()
                .map(size -> new CityBuilder(order.dataset(), order.designer(), logistics, order.pole(), size).build(task, reinforcement)).filter(Objects::nonNull)
                .min(Comparator.comparingLong(found -> Area.around(found.site().entities()).tileCount())).orElse(null);
        if (city == null) {
            throw invalid(wished == null ? "Tej fabryki nie da się podzielić na city blocks. Wybierz zwartą fabrykę albo main bus."
                    : "Ta fabryka nie mieści się w blokach " + wished + " na " + wished + ". Wybierz większe bloki.");
        }
        List<String> known = poles.poleId() == null || poles.poleId().equals(ROOMY_LAYOUT_POLE) ? List.of()
                : List.of("City blocks zawsze mają średnie słupy w blokach i duże wzdłuż torów. Wybrane słupy tu nie pasują.");
        return finish(order, task, new LaboratoryField.Attached(city, null), known);
    }

    private static RobotNeeds robotNeeds(GameDataset dataset, Pole pole, RobotNetwork robots) {
        if (robots == null || !robots.carriesItems()) {
            return null;
        }
        return new RobotNeeds(dataset.content().roboport(), result -> {
            if (robots != RobotNetwork.WORKSHOP) {
                return 0;
            }
            try {
                return new ItemOffers(dataset, result.site().copy(), pole).build(result.ports()).size();
            } catch (InvalidRequestException e) {
                return 0;
            }
        });
    }

    private static ConstructedFactory finish(Order order, BuildTask task, Centre centre, CompactBuilder.Result factory) {
        return finish(order, task, centre, factory, attached(order, task, factory));
    }

    /** @param bare the factory before it got laboratories */
    private static ConstructedFactory finish(Order order, BuildTask task, Centre centre, CompactBuilder.Result bare, LaboratoryField.Attached attached) {
        if (centre == null) {
            return finish(order, task, attached, order.plan().smelting().isCentre() ? apart(order.plan()) : List.of());
        }
        BuildTask furnaces = centre.furnaces();
        BuildTask both = new BuildTask(task.tasks(), Stream.concat(task.nets().stream(), furnaces.nets().stream()).toList(), task.laboratories(),
                Stream.concat(task.omissions().stream(), furnaces.omissions().stream()).toList(), task.copies());
        SmeltingCentre builder = new SmeltingCentre(order.designer(), order.pole(), order.pipeReach(), furnaces, task, order.plan().reinforcement());
        SmeltingCentre.Attached joined = builder.attach(attached.factory(), centre.side());
        ConstructedFactory.LaboratoryBlock block = attached.block();
        CompactBuilder.Result whole = joined == null ? null : joined.whole();
        if (joined != null && !joined.isJoined() && !centre.isAlone() && block != null && !task.laboratories().place().hasOwnPlace()) {
            // Laboratories above the factory are in the way of its plates, so they go above both.
            SmeltingCentre.Attached first = builder.attach(bare, centre.side());
            if (first != null && first.isJoined()) {
                LaboratoryField.Attached above = withLaboratories(order, both, first.whole());
                joined = first;
                whole = above.factory();
                block = above.block();
            }
        }
        if (joined == null) {
            throw invalid("Wybrane słupy nie dosięgną centrum przepalania. Wybierz słupy o większym zasięgu albo inne położenie centrum przepalania.");
        }
        List<String> warnings = joined.isJoined() ? List.of()
                : List.of("Taśm i rur z centrum przepalania nie da się tu poprowadzić automatycznie. Połącz w grze jego wyjścia z wejściami fabryki.");
        if (centre.isAlone()) {
            return finish(order, furnaces, new LaboratoryField.Attached(joined.alone(), null),
                    Stream.concat(warnings.stream(), apart(order.plan()).stream()).toList());
        }
        return finish(order, both, new LaboratoryField.Attached(whole, block), warnings);
    }

    /** Warnings about a factory and its smelting centre in blueprints of their own. */
    private static List<String> apart(ProductionPlan plan) {
        return plan.defence() == null || plan.defence().buildingIds().isEmpty() ? List.of()
                : List.of("Obrona otacza każdy z tych dwóch blueprintów osobno, więc taśmy z pieców nie trafią same w wejścia fabryki. "
                        + "Żeby jedna obrona objęła wszystko, wybierz „Cała fabryka”.");
    }

    private static ConstructedFactory finish(Order order, BuildTask task, LaboratoryField.Attached attached,
                                             List<String> known) {
        CompactBuilder.Result bare = attached.factory();
        var stations = new ProductionBeacons(order.dataset(), bare.site(), order.pole()).fit(bare.stations(), bare.ports());
        List<String> warnings = new BuildWarnings(order.dataset(), stations, task.nets(), bare.scarce()).list(order.analysis());
        FactoryOutfitter outfitter = new FactoryOutfitter(order.dataset(), order.pole(), order.plan());
        outfitter.crackLast(bare, warnings);
        warnings.addAll(known);
        InserterChooser inserters = new InserterChooser(order.dataset(), order.logistics());
        CompactBuilder.Result result = new CompactBuilder.Result(bare.site(),
                new StockChests(order.dataset(), bare.site(), order.pole(), inserters).build(bare.ports(), order.targets(), warnings), bare.stations(), bare.scarce());
        List<Omission> omissions = new ArrayList<>(task.omissions());
        if (order.line() != null) {
            result = order.line().beside(order.dataset(), result, order.plan().partsLineSide(), order.turns(), order.pole(), warnings);
            warnings.addAll(order.line().warnings());
            omissions.addAll(order.line().omissions());
        } else if (order.lacksLine()) {
            warnings.add("Linii części nie ma w tym blueprincie, bo fabryka jest na to za duża. "
                    + "Wybierz linię w „Co przenieść” i wklej ją osobno, raz.");
        }
        if ("SPACE_AGE".equals(order.dataset().content().variant())) {
            result = new QualitySorting(order.dataset(), order.pole()).attach(result, warnings);
            for (Omission group : task.omissions()) {
                if (!RecyclingLine.supported(group)) continue;
                var state = order.analysis().nodes().stream().filter(n -> n.id().equals(group.nodeId())).findFirst().orElse(null);
                if (state == null) continue;
                var line = new RecyclingLine(order.dataset(), order.plan(), order.pole(), order.logistics().defaultBelt(), task.copies());
                var joined = line.attach(result, group, state, warnings);
                if (joined != null) {
                    result = joined;
                    omissions.remove(group);
                }
            }
            if (result.site().entities().isEmpty() && !order.includePower()) {
                throw invalid("Nie udało się podłączyć recyklerów. Sprawdź wsad i zasilanie lub skopiuj osobny blok z kalkulatora.");
            }
        }
        if (order.includePower()) {
            if (order.fuel() != null) {
                result = new NuclearDistrict(order.dataset(), order.plan(), order.pole(), order.designer(), order.pipeReach())
                        .attach(result, order.fuel(), warnings, order.turns() == 1);
                omissions.addAll(order.fuel().omissions());
            } else {
                result = new PowerAttachment(order.dataset(), order.plan(), order.pole()).attach(result, task.copies(), warnings);
            }
            omissions.removeIf(o -> o.reason() == ConstructedFactory.Reason.POWER_PLANT);
        }
        return outfitter.finish(result, omissions, warnings, task.copies(), attached.block());
    }

    /** Everything that technologies need, in the order of the game. */
    private static List<String> packs(GameDataset dataset) {
        Set<String> used = dataset.content().recipes().stream().filter(r -> r.kind() == RecipeKind.RESEARCH).flatMap(r -> r.ingredients().stream())
                .map(Ingredient::item).collect(Collectors.toSet());
        return dataset.content().items().stream().map(Item::id).filter(used::contains).toList();
    }

    private static LaboratoryField.Attached attached(Order order, BuildTask task, CompactBuilder.Result factory) {
        return task.laboratories().isEmpty() ? new LaboratoryField.Attached(factory, null) : withLaboratories(order, task, factory);
    }

    private static LaboratoryField.Attached withLaboratories(Order order, BuildTask task, CompactBuilder.Result factory) {
        LaboratoryField.Attached result = LaboratoryField.attach(order.dataset(), factory, item -> task.nets().stream().filter(n -> n.item.equals(item)).map(n -> n.belt)
                .filter(Objects::nonNull).max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElse(null),
                task.laboratories(), order.designer().inserters(), order.pole(), order.pipeReach());
        if (result == null) {
            throw invalid("Wybrane słupy nie dosięgną wszystkich laboratoriów i ich podajników. Wybierz średnie słupy albo stacje.");
        }
        return result;
    }

    private static Pole pole(GameDataset dataset, PoleChoice choice) {
        String id = choice.poleId() == null ? ROOMY_LAYOUT_POLE : choice.poleId();
        ElectricPole kind = dataset.content().electricPoles().stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> invalid("Ten zestaw danych nie opisuje wybranego słupa, więc nie da się ułożyć fabryki."));
        return Pole.create(kind, dataset.findQuality(choice.qualityId())
                .orElseThrow(() -> invalid("Ten zestaw danych nie ma wybranej jakości słupów.")));
    }

    static void checkDataset(GameDataset dataset, List<ItemNet> nets) {
        for (ItemNet net : nets) {
            if (net.belt != null && (net.belt.undergroundId() == null || net.belt.splitterId() == null)) {
                throw invalid("Zestaw danych nie opisuje podziemnej taśmy lub rozdzielacza dla: " + net.belt.name() + ".");
            }
            if (net.belt == null && dataset.content().pipeline().undergroundDistance() < 10) {
                throw invalid("Zestaw danych nie opisuje rur podziemnych, więc nie da się ułożyć fabryki.");
            }
        }
    }

    static InvalidRequestException invalid(String message) {
        return new InvalidRequestException(message, List.of());
    }
}
