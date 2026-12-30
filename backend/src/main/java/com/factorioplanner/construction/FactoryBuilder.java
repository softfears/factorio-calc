package com.factorioplanner.construction;

import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.construction.ConstructedFactory.BuiltDefence;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Omission;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.ConstructedFactory.RobotService;
import com.factorioplanner.construction.ConstructedFactory.RobotSupplies;
import com.factorioplanner.construction.ConstructedFactory.SparePart;
import com.factorioplanner.factory.FactoryLayout;
import com.factorioplanner.factory.LayoutAnalysis;
import com.factorioplanner.factory.LayoutAnalyzer;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Item;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.LogisticsCalculator;
import com.factorioplanner.power.ElectricPole;
import com.factorioplanner.production.DefenceSettings;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.Reinforcement;
import com.factorioplanner.production.RobotNetwork;
import com.factorioplanner.recipe.Ingredient;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    private static final int EDGE = 4;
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
        LayoutAnalysis analysis = analyzer.analyze(dataset, plan, layout);
        PartsLine.Split split = PartsLine.split(layout);
        if (split.line() != null && hasNothingBut(dataset, plan, split, analysis, part)) {
            if (part == FactoryPart.ALL) {
                ConstructedFactory alone = lineAlone(dataset, plan, split.line(), analysis, poles);
                if (alone != null) {
                    return alone;
                }
            }
            return build(dataset, plan, layout, analysis, new PartsLine.Split(layout, null), poles, part, style);
        }
        return build(dataset, plan, split.factory(), analysis, split, poles, part, style);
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
                                            PoleChoice poles, FactoryPart part, FactoryStyle style) {
        Orientation orientation = Orientation.of(planned, style);
        int turns = orientation.turns();
        ProductionPlan plan = orientation.beforeTurns(planned);
        RowDesigner designer = new RowDesigner(dataset, new LogisticsCalculator(dataset, plan.logistics()));
        Centre centre = null;
        boolean isCity = style == FactoryStyle.CITY_BLOCKS;
        if (isCity && dataset.content().gameVersion().startsWith("1.")) {
            throw invalid("City blocks działają od Factorio 2.0, bo starsza gra ma inne tory. Wybierz zwartą fabrykę albo main bus.");
        }
        if (plan.smelting().isCentre() && !isCity && part != FactoryPart.WITHOUT_SMELTING) {
            BuildTask rest = new PlanReader(dataset, plan, layout, analysis, FactoryPart.WITHOUT_SMELTING, turns).task();
            BuildTask furnaces = new PlanReader(dataset, plan, layout, analysis, FactoryPart.SMELTING, turns).task();
            if (!rest.tasks().isEmpty() && !furnaces.tasks().isEmpty()) {
                centre = new Centre(furnaces, orientation.centre(), part == FactoryPart.SMELTING);
            }
        }
        PlanReader reader = new PlanReader(dataset, plan, layout, analysis, centre == null ? part : FactoryPart.WITHOUT_SMELTING, turns);
        if (style == FactoryStyle.MAIN_BUS) {
            reader.addSpareForSimplePacks();
        }
        reader.addMachines(designer);
        if (style == FactoryStyle.MAIN_BUS) {
            reader.addFurnaces();
        }
        BuildTask whole = reader.task();
        if (whole.tasks().isEmpty() && part == FactoryPart.SMELTING) {
            throw invalid("Na schemacie nie ma pieców, więc nie ma osobnego blueprintu przepalania.");
        }
        if (whole.tasks().isEmpty() && whole.laboratories().isEmpty() && part == FactoryPart.WITHOUT_SMELTING) {
            throw invalid("Poza piecami nie ma tu maszyn, które da się ułożyć. Wybierz same piece.");
        }
        if (whole.tasks().isEmpty() && whole.laboratories().isEmpty()) {
            throw invalid("Na schemacie nie ma maszyn, które da się ułożyć. Kopalnie, pompy, elektrownie i receptury z bardzo wieloma składnikami stawia się w grze ręcznie.");
        }
        checkDataset(dataset, whole.nets());
        if (centre != null) {
            checkDataset(dataset, centre.furnaces().nets());
        }
        boolean hasOtherPoles = isCity && poles.poleId() != null && !poles.poleId().equals(ROOMY_LAYOUT_POLE);
        Pole pole = pole(dataset, hasOtherPoles ? PoleChoice.DEFAULT : poles);
        int machines = whole.machines() + (centre == null ? 0 : centre.furnaces().machines());
        boolean fitsLine = true;
        // Several blocks with laboratories share the packs of a city.
        int copies = Math.max(isCity ? 1 : whole.partsForPacks(), Math.ceilDiv(machines, switch (style) {
            case COMPACT -> MOST_MACHINES;
            case MAIN_BUS -> MOST_MACHINES_ON_BUS;
            case CITY_BLOCKS -> MOST_MACHINES_IN_CITY;
        }));
        while (true) {
            BuildTask share = whole.divided(copies);
            // It would come with every copy, although the player needs it once.
            boolean hasLine = split.line() != null && part != FactoryPart.SMELTING && copies == 1 && fitsLine;
            Extras extras = new Extras(plan, hasLine ? partsLine(dataset, plan, split.line(), analysis, pole) : null, split, part, turns);
            // A city adds spare machines of its own first.
            BuildTask reinforced = isCity ? share : (style == FactoryStyle.MAIN_BUS ? RushSupply.onBus(share) : share).reinforced(plan.reinforcement());
            ConstructedFactory factory = build(dataset, reinforced, centre == null ? null : centre.divided(copies), analysis, designer, pole, poles, style, extras);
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
            if (whole.machines() <= copies) {
                throw invalid("Ta fabryka ma ponad " + largest + " budynków, za dużo na jeden blueprint. Podziel plan na części.");
            }
            copies = Math.max(copies + 1, (int) Math.ceil((double) copies * size / largest));
        }
    }

    /** @param line of building parts; {@code null} when this blueprint has none */
    private record Extras(ProductionPlan plan, PartsLine line, PartsLine.Split split, FactoryPart part, int turns) {

        boolean lacksLine() {
            return line == null && split.line() != null && part != FactoryPart.SMELTING;
        }

        /** Chests of the factory itself. Those of the line stand at the line. */
        List<ProductionTarget> targets() {
            Set<String> parts = split.products();
            return plan.targets().stream().filter(t -> !parts.contains(t.itemId())).toList();
        }
    }

    /** @return {@code null} when it is not possible in one blueprint, so that an ordinary factory should be tried */
    private static ConstructedFactory lineAlone(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, LayoutAnalysis analysis, PoleChoice poles) {
        Pole pole = pole(dataset, poles);
        PartsLine line;
        try {
            line = partsLine(dataset, plan, layout, analysis, pole);
        } catch (InvalidRequestException e) {
            return null;
        }
        if (line == null || line.line().site().entities().size() > LARGEST_FACTORY) {
            return null;
        }
        return Signs.add(dataset, surrounded(dataset, line.line(), pole, plan, line.omissions(), new ArrayList<>(line.warnings()), 1, null));
    }

    /**
     * The line keeps its furnaces whatever part of the factory is built, and it is always packed tightly. A section that is
     * too large to arrange at once is made of equal parts, which count as sections here.
     */
    private static PartsLine partsLine(GameDataset dataset, ProductionPlan plan, FactoryLayout layout, LayoutAnalysis analysis, Pole pole) {
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, plan.logistics());
        RowDesigner designer = new RowDesigner(dataset, logistics);
        List<CompactBuilder.Result> sections = new ArrayList<>();
        List<Omission> omissions = new ArrayList<>();
        Set<String> warnings = new LinkedHashSet<>();
        for (FactoryLayout drawing : PartsLine.sections(layout)) {
            PlanReader reader = new PlanReader(dataset, plan, drawing, analysis, FactoryPart.ALL, 0);
            reader.addMachines(designer);
            BuildTask task = reader.task().reinforced(plan.reinforcement());
            omissions.addAll(task.omissions());
            if (task.tasks().isEmpty()) {
                continue;
            }
            checkDataset(dataset, task.nets());
            CompactBuilder builder = new CompactBuilder(designer, task.tasks().values(), task.nets(), pole,
                    dataset.content().pipeline().undergroundDistance(), CompactBuilder.NARROWEST, plan.logistics().compactness(), null);
            int parts = builder.modules();
            CompactBuilder.Result bare = builder.part(parts);
            if (bare == null) {
                throw invalid("Linii części nie da się ułożyć z wybranymi słupami. Wybierz średnie słupy albo mniej rodzajów części.");
            }
            List<String> notes = new BuildWarnings(dataset, bare.stations(), task.nets(), bare.scarce()).listSupplies();
            crackLast(dataset, bare, pole, notes);
            List<ProductionTarget> stocks = plan.targets().stream()
                    .map(t -> t.stock() == null ? t : new ProductionTarget(t.itemId(), t.amount(), t.unit(), Math.ceilDiv(t.stock(), parts), t.nonstop())).toList();
            List<Port> ports = new StockChests(dataset, bare.site(), pole, new InserterChooser(dataset, logistics)).build(bare.ports(), stocks, notes);
            warnings.addAll(notes);
            sections.addAll(Collections.nCopies(parts, new CompactBuilder.Result(bare.site(), ports, bare.stations(), bare.scarce())));
        }
        if (sections.isEmpty()) {
            return null;
        }
        CompactBuilder.Result block = new SectionPacker(dataset, pole).pack(sections);
        if (block == null) {
            throw invalid("Wybrane słupy nie połączą sekcji linii części. Wybierz słupy o większym zasięgu.");
        }
        return new PartsLine(block, omissions, new ArrayList<>(warnings));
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

    private static ConstructedFactory build(GameDataset dataset, BuildTask task, Centre centre, LayoutAnalysis analysis, RowDesigner designer, Pole pole, PoleChoice poles,
                                            FactoryStyle style, Extras extras) {
        if (task.tasks().isEmpty() && style != FactoryStyle.CITY_BLOCKS) {
            return finish(dataset, task, centre, analysis, designer, pole, new CompactBuilder.Result(new BuildingSite(), List.of(), List.of(), Set.of()), extras);
        }
        if (style == FactoryStyle.MAIN_BUS) {
            CompactBuilder.Result bus = new BusDesigner(designer, task.tasks().values(), task.nets(), packs(dataset), pole,
                    dataset.content().pipeline().undergroundDistance(), extras.plan().logistics(), factory -> FactoryPress.press(dataset, factory)).build();
            if (bus == null) {
                throw invalid("Tej fabryki nie da się ustawić przy main busie z wybranymi słupami. Wybierz słupy o większym zasięgu albo zwartą fabrykę.");
            }
            LaboratoryField.Attached pressed = FactoryPress.press(dataset, new LaboratoryField.Attached(bus, null), pole, extras.plan());
            LaboratoryField.Attached attached = attached(dataset, task, designer, pole, pressed.factory());
            // Where the player has put the laboratories, they stay.
            boolean isMovable = attached.block() != null && !task.laboratories().place().hasOwnPlace();
            return finish(dataset, task, centre, analysis, designer, pole, pressed.factory(),
                    isMovable ? FactoryPress.press(dataset, attached, pole, extras.plan()) : attached, extras);
        }
        if (style == FactoryStyle.CITY_BLOCKS) {
            return city(dataset, task, analysis, designer, pole, poles, extras);
        }
        CompactBuilder.Result compact = new CompactBuilder(designer, task.tasks().values(), task.nets(), pole,
                dataset.content().pipeline().undergroundDistance(), CompactBuilder.NARROWEST, extras.plan().logistics().compactness(),
                robotNeeds(dataset, pole, extras.plan().robots())).build();
        if (compact != null) {
            return finish(dataset, task, centre, analysis, designer, pole, compact, extras);
        }
        if (poles.poleId() != null && !poles.poleId().equals(ROOMY_LAYOUT_POLE)) {
            throw invalid("Tej fabryki nie da się ułożyć ciasno, a luźny układ działa tylko ze średnimi słupami. Wybierz średnie słupy.");
        }
        return buildRows(dataset, task, centre, analysis, designer, pole, extras);
    }

    /** The city with the smallest area, or the one with blocks of the size that the player wants. */
    private static ConstructedFactory city(GameDataset dataset, BuildTask task, LayoutAnalysis analysis, RowDesigner designer, Pole pole, PoleChoice poles, Extras extras) {
        Integer wished = extras.plan().logistics().cityBlockSize();
        Reinforcement reinforcement = extras.plan().reinforcement() == null ? Reinforcement.NONE : extras.plan().reinforcement();
        LogisticsCalculator logistics = new LogisticsCalculator(dataset, extras.plan().logistics());
        CompactBuilder.Result city = (wished == null ? CityBuilder.SIZES : List.of(wished)).parallelStream()
                .map(size -> new CityBuilder(dataset, designer, logistics, pole, size).build(task, reinforcement)).filter(Objects::nonNull)
                .min(Comparator.comparingLong(found -> Area.around(found.site().entities()).tiles().count())).orElse(null);
        if (city == null) {
            throw invalid(wished == null ? "Tej fabryki nie da się podzielić na city blocks. Wybierz zwartą fabrykę albo main bus."
                    : "Ta fabryka nie mieści się w blokach " + wished + " na " + wished + ". Wybierz większe bloki.");
        }
        List<String> known = poles.poleId() == null || poles.poleId().equals(ROOMY_LAYOUT_POLE) ? List.of()
                : List.of("City blocks zawsze mają średnie słupy w blokach i duże wzdłuż torów. Wybrane słupy tu nie pasują.");
        return finish(dataset, task, analysis, pole, new LaboratoryField.Attached(city, null), known, extras);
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

    private static ConstructedFactory finish(GameDataset dataset, BuildTask task, Centre centre, LayoutAnalysis analysis, RowDesigner designer, Pole pole,
                                             CompactBuilder.Result factory, Extras extras) {
        return finish(dataset, task, centre, analysis, designer, pole, factory, attached(dataset, task, designer, pole, factory), extras);
    }

    /** @param bare the factory before it got laboratories */
    private static ConstructedFactory finish(GameDataset dataset, BuildTask task, Centre centre, LayoutAnalysis analysis, RowDesigner designer, Pole pole,
                                             CompactBuilder.Result bare, LaboratoryField.Attached attached, Extras extras) {
        if (centre == null) {
            return finish(dataset, task, analysis, pole, attached, extras.plan().smelting().isCentre() ? apart(extras.plan()) : List.of(), extras);
        }
        BuildTask furnaces = centre.furnaces();
        BuildTask both = new BuildTask(task.tasks(), Stream.concat(task.nets().stream(), furnaces.nets().stream()).toList(), task.laboratories(),
                Stream.concat(task.omissions().stream(), furnaces.omissions().stream()).toList(), task.copies());
        SmeltingCentre builder = new SmeltingCentre(designer, pole, dataset.content().pipeline().undergroundDistance(), furnaces, task, extras.plan().reinforcement());
        SmeltingCentre.Attached joined = builder.attach(attached.factory(), centre.side());
        ConstructedFactory.LaboratoryBlock block = attached.block();
        CompactBuilder.Result whole = joined == null ? null : joined.whole();
        if (joined != null && !joined.isJoined() && !centre.isAlone() && block != null && !task.laboratories().place().hasOwnPlace()) {
            // Laboratories above the factory are in the way of its plates, so they go above both.
            SmeltingCentre.Attached first = builder.attach(bare, centre.side());
            if (first != null && first.isJoined()) {
                LaboratoryField.Attached above = withLaboratories(dataset, both, designer, pole, first.whole());
                joined = first;
                whole = above.factory();
                block = above.block();
            }
        }
        if (joined == null) {
            throw invalid("Wybrane słupy nie dosięgną centrum przepalania. Wybierz słupy o większym zasięgu albo piece razem z fabryką.");
        }
        List<String> warnings = joined.isJoined() ? List.of()
                : List.of("Taśm i rur z centrum przepalania nie da się tu poprowadzić automatycznie. Połącz w grze jego wyjścia z wejściami fabryki.");
        if (centre.isAlone()) {
            return finish(dataset, furnaces, analysis, pole, new LaboratoryField.Attached(joined.alone(), null),
                    Stream.concat(warnings.stream(), apart(extras.plan()).stream()).toList(), extras);
        }
        return finish(dataset, both, analysis, pole, new LaboratoryField.Attached(whole, block), warnings, extras);
    }

    /** Warnings about a factory and its smelting centre in blueprints of their own. */
    private static List<String> apart(ProductionPlan plan) {
        return plan.defence() == null || plan.defence().buildingIds().isEmpty() ? List.of()
                : List.of("Obrona otacza każdy z tych dwóch blueprintów osobno, więc taśmy z pieców nie trafią same w wejścia fabryki. "
                        + "Żeby jedna obrona objęła wszystko, wybierz „Cała fabryka”.");
    }

    private static ConstructedFactory finish(GameDataset dataset, BuildTask task, LayoutAnalysis analysis, Pole pole, LaboratoryField.Attached attached,
                                             List<String> known, Extras extras) {
        CompactBuilder.Result bare = attached.factory();
        List<String> warnings = new BuildWarnings(dataset, bare.stations(), task.nets(), bare.scarce()).list(analysis);
        crackLast(dataset, bare, pole, warnings);
        warnings.addAll(known);
        InserterChooser inserters = new InserterChooser(dataset, new LogisticsCalculator(dataset, extras.plan().logistics()));
        CompactBuilder.Result result = new CompactBuilder.Result(bare.site(),
                new StockChests(dataset, bare.site(), pole, inserters).build(bare.ports(), extras.targets(), warnings), bare.stations(), bare.scarce());
        List<Omission> omissions = new ArrayList<>(task.omissions());
        if (extras.line() != null) {
            result = extras.line().beside(dataset, result, extras.plan().partsLineSide(), extras.turns(), pole, warnings);
            warnings.addAll(extras.line().warnings());
            omissions.addAll(extras.line().omissions());
        } else if (extras.lacksLine()) {
            warnings.add("Linii części nie ma w tym blueprincie, bo fabryka jest na to za duża. "
                    + "Wybierz linię w „Co przenieść” i wklej ją osobno, raz.");
        }
        return surrounded(dataset, result, pole, extras.plan(), omissions, warnings, task.copies(), attached.block());
    }

    /** Pipes of a main bus are laid from area to area, so a pump finds its place only when they are there. */
    private static void crackLast(GameDataset dataset, CompactBuilder.Result factory, Pole pole, List<String> warnings) {
        if (!new CrackingLast(factory, pole, dataset.content().pipeline().undergroundDistance(), dataset.content().defaults().conversionRecipes()).build()) {
            warnings.add("Krakowanie ropy bierze olej z tej samej rury co inne maszyny, a na pompę nie ma tu miejsca. Gdy zabraknie smaru, "
                    + "wstaw pompę w rurę, która prowadzi tylko do jego zakładu.");
        }
    }

    /** Everything that is built around machines: the workshop for robots, the defence and roboports. */
    private static ConstructedFactory surrounded(GameDataset dataset, CompactBuilder.Result result, Pole pole, ProductionPlan plan, List<Omission> omissions,
                                                 List<String> warnings, int copies, ConstructedFactory.LaboratoryBlock laboratories) {
        RobotSupplies supplies = null;
        if (plan.robots() == RobotNetwork.WORKSHOP) {
            // What has to be in stock depends on the defence and the roboports, so those are tried out first.
            List<SparePart> parts = surround(dataset, result.site().copy(), result, pole, plan, null, new ArrayList<>()).robots().spareParts();
            List<String> offers = new ItemOffers(dataset, result.site(), pole).build(result.ports());
            supplies = new Workshop(dataset, result.site(), pole, plan.planetId(), offers).build(parts, result.ports());
        }
        Surroundings around = surround(dataset, result.site(), result, pole, plan, supplies, warnings);
        return new ConstructedFactory(List.copyOf(result.site().entities()), new PowerGrid(result.site(), pole).wires(), around.ports(),
                List.copyOf(omissions), List.copyOf(warnings), copies, laboratories, around.defence(), around.robots(), result.site().signalWires());
    }

    /** @param ports of the factory, from now on outside the defence */
    private record Surroundings(List<Port> ports, BuiltDefence defence, RobotService robots) {
    }

    private static Surroundings surround(GameDataset dataset, BuildingSite site, CompactBuilder.Result factory, Pole pole, ProductionPlan plan, RobotSupplies supplies,
                                         List<String> warnings) {
        DefenceSettings defence = plan.defence();
        DefenceRing.Result defended = defence == null || defence.buildingIds().isEmpty() ? new DefenceRing.Result(factory.ports(), null, List.of())
                : new DefenceRing(dataset, defence, site, pole, plan.robots().carriesItems()).build(factory.ports());
        warnings.addAll(defended.warnings());
        List<Port> ports = defended.ports().stream().sorted(Comparator.comparing(Port::isInput).reversed().thenComparingInt(Port::x)).toList();
        dividePipes(dataset, site, factory, ports, pole, warnings);
        RobotService robots = plan.robots() == RobotNetwork.NONE ? null
                : new RobotStation(dataset, plan.robots(), site, pole).build(ports, defended.defence(), supplies, warnings);
        return new Surroundings(ports, defended.defence(), robots);
    }

    /** Before 2.0 a pipe only gets slower with its length. */
    private static void dividePipes(GameDataset dataset, BuildingSite site, CompactBuilder.Result factory, List<Port> ports, Pole pole, List<String> warnings) {
        if (dataset.content().gameVersion().startsWith("1.")) {
            return;
        }
        LongPipes pipes = new LongPipes(site, factory.stations(), ports, pole, dataset.content().pipeline().undergroundDistance());
        if (!pipes.build()) {
            warnings.add("Jedna z rur ma ponad " + LongPipes.LONGEST + " kratek bez pompy, a na pompę nie ma tu miejsca. W grze taka rura stoi. "
                    + "Wstaw w nią pompę albo wybierz inne ułożenie fabryki.");
        }
        if (pipes.isSlowed()) {
            warnings.add("Jedną z długich rur płynie więcej, niż przepuszcza jej pompa (1200/s). Doprowadź ten płyn także z drugiej strony fabryki "
                    + "albo podziel plan na dwie fabryki.");
        }
    }

    /** Everything that technologies need, in the order of the game. */
    private static List<String> packs(GameDataset dataset) {
        Set<String> used = dataset.content().recipes().stream().filter(r -> r.kind() == RecipeKind.RESEARCH).flatMap(r -> r.ingredients().stream())
                .map(Ingredient::item).collect(Collectors.toSet());
        return dataset.content().items().stream().map(Item::id).filter(used::contains).toList();
    }

    private static LaboratoryField.Attached attached(GameDataset dataset, BuildTask task, RowDesigner designer, Pole pole, CompactBuilder.Result factory) {
        return task.laboratories().isEmpty() ? new LaboratoryField.Attached(factory, null) : withLaboratories(dataset, task, designer, pole, factory);
    }

    private static LaboratoryField.Attached withLaboratories(GameDataset dataset, BuildTask task, RowDesigner designer, Pole pole,
                                                             CompactBuilder.Result factory) {
        LaboratoryField.Attached result = LaboratoryField.attach(dataset, factory, item -> task.nets().stream().filter(n -> n.item.equals(item)).map(n -> n.belt)
                .filter(Objects::nonNull).max(Comparator.comparingDouble(Belt::itemsPerSecond)).orElse(null),
                task.laboratories(), designer.inserters(), pole, dataset.content().pipeline().undergroundDistance());
        if (result == null) {
            throw invalid("Wybrane słupy nie dosięgną wszystkich laboratoriów i ich podajników. Wybierz średnie słupy albo stacje.");
        }
        return result;
    }

    /** The roomy layout, in which every belt is sure to find its place. */
    private static ConstructedFactory buildRows(GameDataset dataset, BuildTask task, Centre centre, LayoutAnalysis analysis, RowDesigner designer, Pole pole,
                                                Extras extras) {
        List<MachineRow> rows = new RowPlanner(task.tasks(), task.nets()).rows(designer);
        List<ItemNet> solids = task.nets().stream().filter(n -> n.belt != null).toList();
        TrackPlanner tracks = new TrackPlanner(rows, designer);
        tracks.plan(solids);

        BuildingSite site = new BuildingSite();
        Map<ItemNet, Integer> bands = placeRows(rows, solids, tracks);
        int north = Math.min(rows.getFirst().top() + rows.getFirst().design().top(),
                Math.min(rows.getFirst().entries().min().orElse(0), bands.values().stream().min(Comparator.naturalOrder()).orElse(0))) - EDGE;
        int south = Math.max(rows.getLast().top() + rows.getLast().design().bottom(), lastEntry(rows)) + EDGE;

        RowBuilder builder = new RowBuilder(site, pole);
        rows.forEach(builder::build);
        BeltChannel belts = new BeltChannel(site, north, south, bands);
        solids.forEach(n -> belts.add(n, tracks.isLoop(n)));
        belts.assignColumns();
        belts.build();
        int right = rows.stream().mapToInt(MachineRow::right).max().orElseThrow();
        PipeChannel pipes = new PipeChannel(site, right + 2, north, south, dataset.content().pipeline().undergroundDistance());
        task.nets().stream().filter(n -> n.belt == null).forEach(n -> pipes.add(n, rows));
        pipes.build();
        PowerGrid power = new PowerGrid(site, pole);
        power.connectRows(rows);

        List<Port> ports = new ArrayList<>(belts.ports());
        ports.addAll(pipes.ports());
        return finish(dataset, task, centre, analysis, designer, pole,
                new CompactBuilder.Result(site, ports, BuildWarnings.stations(rows), BuildWarnings.scarce(task.nets())), extras);
    }

    /** @return first free row of the band by net, for nets that need one */
    private static Map<ItemNet, Integer> placeRows(List<MachineRow> rows, List<ItemNet> solids, TrackPlanner tracks) {
        Map<ItemNet, Integer> bands = new HashMap<>();
        int lastEntry = 0;
        int lastBody = 0;
        Set<ItemNet> open = new LinkedHashSet<>(solids);
        for (MachineRow row : rows) {
            int band = 0;
            for (ItemNet net : List.copyOf(open)) {
                boolean isLoop = tracks.isLoop(net);
                // A loop is brought up above everything that belongs to it, other nets only need room above their users.
                if (net.consumers.contains(row.task.nodeId()) || isLoop && net.producers.contains(row.task.nodeId())) {
                    open.remove(net);
                    int height = BeltChannel.bandHeight(net, isLoop);
                    if (height > 0) {
                        bands.put(net, lastEntry + 2);
                        band = Math.max(band, height);
                    }
                }
            }
            RowDesign design = row.design();
            int top = lastBody + 2 - design.top();
            if (design.entries().findAny().isPresent()) {
                top = Math.max(top, lastEntry + RowBelt.ENTRY_SPACING + band - design.entries().min().orElseThrow());
            }
            row.setTop(top);
            lastBody = top + design.bottom();
            lastEntry = Math.max(lastEntry, row.entries().max().orElse(lastEntry));
        }
        return bands;
    }

    private static int lastEntry(List<MachineRow> rows) {
        return rows.stream().flatMapToInt(MachineRow::entries).max().orElse(0);
    }

    private static Pole pole(GameDataset dataset, PoleChoice choice) {
        String id = choice.poleId() == null ? ROOMY_LAYOUT_POLE : choice.poleId();
        ElectricPole kind = dataset.content().electricPoles().stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> invalid("Ten zestaw danych nie opisuje wybranego słupa, więc nie da się ułożyć fabryki."));
        return Pole.create(kind, dataset.findQuality(choice.qualityId())
                .orElseThrow(() -> invalid("Ten zestaw danych nie ma wybranej jakości słupów.")));
    }

    private static void checkDataset(GameDataset dataset, List<ItemNet> nets) {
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
