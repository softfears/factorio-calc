package com.factorioplanner.construction;

import com.factorioplanner.construction.PathFinder.Step;
import com.factorioplanner.construction.RouteJob.Leg;
import com.factorioplanner.construction.RoutingGrid.Kind;
import com.factorioplanner.construction.RoutingGrid.Piece;
import com.factorioplanner.construction.RoutingGrid.Route;
import com.factorioplanner.power.NuclearRecycling;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Connects placed blocks with belts and pipes. A route may push others away; they look for a new way, and tiles that
 * many routes want become dearer until everyone has found a place.
 */
final class BlockRouter {

    private static final double NEEDED_BY_PIN = 5;
    private static final double CONFLICT = 4;
    /** Belts that a seam has torn apart should fit in without moving many others, or there is no end to it. */
    private static final double CONFLICT_AFTER_SEAM = 12;
    /** How often to look for new ways after a seam, and how often more for each belt that it has torn apart. */
    private static final int SEARCHES_AFTER_SEAM = 10;
    private static final int SEARCHES_PER_TORN = 2;

    private final RoutingGrid grid;
    private final RouteBoard board;
    private final BeltRouter belts;
    private final PipeRouter pipes;
    private List<Block> blocks;
    private final Tile offset;
    private final List<BeltLine> lines;
    private final List<ItemNet> fluids;
    private final int pipeReach;
    private final int searchesPerEnd;

    BlockRouter(RoutingGrid grid, List<Block> blocks, Tile offset, List<BeltLine> lines, List<ItemNet> fluids, int pipeReach, int searchesPerEnd) {
        this(grid, blocks, offset, lines, fluids, pipeReach, searchesPerEnd, Map.of());
    }

    BlockRouter(RoutingGrid grid, List<Block> blocks, Tile offset, List<BeltLine> lines, List<ItemNet> fluids, int pipeReach, int searchesPerEnd,
                Map<Object, Integer> entrances) {
        this.searchesPerEnd = searchesPerEnd;
        this.grid = grid;
        this.blocks = blocks;
        this.lines = lines;
        this.fluids = fluids;
        this.offset = offset;
        this.pipeReach = pipeReach;
        this.board = new RouteBoard(grid, offset, entrances);
        this.belts = new BeltRouter(board);
        this.pipes = new PipeRouter(board, blocks, pipeReach);
        blocks.forEach(b -> grid.add(b, offset));
        for (ItemNet fluid : fluids) {
            board.jobs.add(new RouteJob(board.jobs.size() + 1, List.of(), fluid));
        }
        Set<BeltLine> followers = new HashSet<>();
        lines.stream().filter(l -> l.overflow != null).forEach(l -> followers.add(l.overflow));
        for (BeltLine line : lines) {
            if (!followers.contains(line)) {
                List<BeltLine> chain = new ArrayList<>();
                for (BeltLine l = line; l != null; l = l.overflow) {
                    chain.add(l);
                }
                board.jobs.add(new RouteJob(board.jobs.size() + 1, chain, null));
            }
        }
        for (BeltLine line : lines) {
            line.sources.forEach(p -> need(board.at(p.lane().end().next(p.lane().direction()))));
            line.users.forEach(p -> need(board.at(p.lane().start().next(p.lane().direction().opposite()))));
            line.users.stream().filter(p -> p.lane().line.isShared()).forEach(p -> {
                need(board.at(p.lane().start().next(Direction.NORTH)));
                need(board.at(p.lane().start().next(Direction.SOUTH)));
            });
        }
        board.jobs.stream().filter(j -> j.fluid != null)
                .forEach(j -> pipes.trunks(j.fluid).forEach(trunk -> pipes.tiles(trunk).forEach(t -> grid.addTrunk(t, j.number))));
    }

    private void need(int tile) {
        if (tile >= 0) {
            grid.price[tile] = NEEDED_BY_PIN;
        }
    }

    /**
     * @param isUseless whether nobody needs the result any more
     * @return whether everything is connected
     */
    boolean route(BooleanSupplier isUseless) {
        board.waiting.addAll(board.jobs);
        int ends = lines().mapToInt(l -> l.sources.size() + l.users.size() + 1).sum() + 3 * fluids();
        board.searches = ends * searchesPerEnd;
        return settle(isUseless, CONFLICT);
    }

    private Stream<BeltLine> lines() {
        return board.jobs.stream().flatMap(j -> j.lines.stream());
    }

    private int fluids() {
        return (int) board.jobs.stream().filter(j -> j.fluid != null).count();
    }

    /**
     * Goes on until nothing waits for a way or there are no searches left.
     *
     * @param conflict price of a tile that belongs to another route; it rises with time
     */
    private boolean settle(BooleanSupplier isUseless, double conflict) {
        while (!board.waiting.isEmpty()) {
            if (board.searches <= 0 || isUseless.getAsBoolean()) {
                return false;
            }
            RouteJob job = board.waiting.iterator().next();
            board.waiting.remove(job);
            board.finder.setConflictCost(conflict);
            if (!(job.fluid != null ? pipes.connect(job) : belts.connect(job))) {
                // Without room for the last branches the whole job has to run elsewhere.
                board.removeAll(job);
                board.waiting.add(job);
            }
            conflict = Math.min(60, conflict * 1.03);
        }
        return true;
    }

    // --- squeezing -------------------------------------------------------------------------------

    RoutingGrid grid() {
        return grid;
    }

    List<Block> blocks() {
        return blocks;
    }

    /** Adds blocks that need no belts, on tiles that are free. */
    void add(List<Block> empty) {
        empty.forEach(b -> grid.add(b, offset));
        blocks = Stream.concat(blocks.stream(), empty.stream()).toList();
    }

    /** What lies on each tile. */
    SeamFinder.Use[] uses() {
        SeamFinder.Use[] uses = new SeamFinder.Use[grid.width * grid.height];
        for (int tile = 0; tile < uses.length; tile++) {
            uses[tile] = grid.owner[tile] == RoutingGrid.FREE ? SeamFinder.Use.EMPTY : SeamFinder.Use.OTHER;
        }
        for (RouteJob job : board.jobs) {
            Stream<Step> steps = job.fluid != null ? job.pipePaths.stream().flatMap(p -> p.steps().stream())
                    : job.legs.stream().flatMap(l -> l.section.steps.stream()).filter(s -> !job.isSplit(s.tile()));
            steps.filter(s -> !s.isUnderground() && s.entering() == s.leaving())
                    .forEach(s -> uses[s.tile()] = s.leaving().dx == 0 ? SeamFinder.Use.UPRIGHT : SeamFinder.Use.LEVEL);
        }
        return uses;
    }

    /**
     * The same factory without the tiles of a seam. Everything that the seam has not torn apart stays as it is.
     *
     * @return {@code null} if the rest could not be connected again; then nothing has changed
     */
    BlockRouter without(Seam seam) {
        int[] lefts = blocks.stream().mapToInt(b -> b.left).toArray();
        int[] tops = blocks.stream().mapToInt(b -> b.top).toArray();
        for (Block block : blocks) {
            Tile moved = seam.move(block.left + offset.x(), block.top + offset.y());
            block.left = moved.x() - offset.x();
            block.top = moved.y() - offset.y();
        }
        RoutingGrid smaller = new RoutingGrid(grid.width - (seam.isUpright() ? 1 : 0), grid.height - (seam.isUpright() ? 0 : 1));
        if (blocksFit(smaller)) {
            BlockRouter router = new BlockRouter(smaller, blocks, offset, lines, fluids, pipeReach, searchesPerEnd);
            SeamTransfer transfer = new SeamTransfer(grid, seam, router.board, router.belts, router.pipes);
            int torn = 0;
            for (int i = 0; i < board.jobs.size(); i++) {
                torn += transfer.takeOver(board.jobs.get(i), router.board.jobs.get(i));
            }
            int most = waitingAtMost(router.board.waiting.size());
            router.board.searches = SEARCHES_AFTER_SEAM + SEARCHES_PER_TORN * torn;
            if (router.settle(() -> router.board.waiting.size() > most, CONFLICT_AFTER_SEAM)) {
                return router;
            }
        }
        for (int i = 0; i < lefts.length; i++) {
            blocks.get(i).left = lefts[i];
            blocks.get(i).top = tops[i];
        }
        return null;
    }

    /** More than that means that each new way tears others apart. */
    private static int waitingAtMost(int torn) {
        return torn + torn / 2 + 2;
    }

    /** Whether there is a free tile around every block. */
    private boolean blocksFit(RoutingGrid smaller) {
        List<Area> areas = blocks.stream().map(b -> b.ground().moved(offset.x(), offset.y())).toList();
        for (int i = 0; i < areas.size(); i++) {
            Area a = areas.get(i);
            if (a.x() < 1 || a.y() < 1 || a.right() >= smaller.width || a.bottom() >= smaller.height) {
                return false;
            }
            for (Area b : areas.subList(i + 1, areas.size())) {
                if (a.isWithinOneTileOf(b)) {
                    return false;
                }
            }
        }
        return true;
    }

    // --- result ----------------------------------------------------------------------------------

    /** @param site where the blocks already stand */
    List<ConstructedFactory.Port> build(BuildingSite site) {
        return build(site, false);
    }

    /**
     * @param site      where the blocks already stand
     * @param isPrecise whether each input tells what its own belt has to bring, instead of an equal share for all
     */
    List<ConstructedFactory.Port> build(BuildingSite site, boolean isPrecise) {
        List<ConstructedFactory.Port> ports = new ArrayList<>();
        for (RouteJob job : board.jobs) {
            ItemNet net = job.net();
            Set<Integer> splitters = new HashSet<>();
            for (Leg leg : job.legs) {
                Stream.of(leg.start, leg.end).filter(Objects::nonNull).forEach(joint -> {
                    splitters.add(joint.step().tile());
                    String preferred = !leg.isLeftover || joint == leg.end ? null : joint.isBesideLeft() ? "right" : "left";
                    String input = null;
                    if (joint == leg.end) {
                        // For recovered uranium, do not park the first few items on the unused half of a merge.
                        if (net.item.equals(NuclearRecycling.RECOVERED)) {
                            preferred = joint.isBesideLeft() ? "right" : "left";
                        }
                        Leg main = job.main(leg.line);
                        if (leg.source != null && leg.source.isRecoveredUranium()) {
                            input = joint.isBesideLeft() ? "left" : "right";
                        } else if (main != null && main.source != null && main.source.isRecoveredUranium()) {
                            input = joint.isBesideLeft() ? "right" : "left";
                        }
                    }
                    site.prioritySplitter(net.belt, board.place(joint.step().tile()), board.place(joint.beside()),
                            joint.step().leaving(), new PlacedEntity.SplitterPriority(input, preferred));
                });
            }
            for (Route route : job.routes().toList()) {
                route.pieces.stream().filter(p -> !splitters.contains(p.tile())).forEach(p -> build(site, p));
                route.inputs.forEach(t -> ports.add(new ConstructedFactory.Port(net.item, true, isPrecise && net.belt != null ? job.needed(route)
                        : net.supply / edges(net, r -> r.inputs), board.place(t).x(), board.place(t).y())));
                route.outputs.forEach(t -> ports.add(new ConstructedFactory.Port(net.item, false, net.delivery / edges(net, r -> r.outputs), board.place(t).x(), board.place(t).y())));
            }
        }
        return ports;
    }

    /** @return how many belts or pipes bring the item of a net in or take it out */
    private long edges(ItemNet net, Function<Route, List<Integer>> ends) {
        return board.jobs.stream().filter(j -> j.net() == net)
                .flatMap(RouteJob::routes).mapToLong(r -> ends.apply(r).size()).sum();
    }

    private void build(BuildingSite site, Piece piece) {
        Tile tile = board.place(piece.tile());
        switch (piece.kind()) {
            case BELT -> site.beltTile(piece.belt(), tile, piece.direction());
            case BELT_ENTRANCE, BELT_EXIT -> site.add(piece.belt().undergroundId(), tile, piece.direction(),
                    new PlacedEntity.UndergroundEnd(piece.kind() == Kind.BELT_ENTRANCE));
            case PIPE -> site.pipe(tile);
            case UNDERGROUND_PIPE -> site.add(BuildingSite.UNDERGROUND_PIPE, tile, piece.direction(), PlacedEntity.PLAIN);
        }
    }
}
