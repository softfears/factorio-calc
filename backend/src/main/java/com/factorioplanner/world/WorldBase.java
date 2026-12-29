package com.factorioplanner.world;

import com.factorioplanner.blueprint.BlueprintText;
import com.factorioplanner.blueprint.BlueprintText.Bounds;
import com.factorioplanner.blueprint.BlueprintText.Tile;
import com.factorioplanner.blueprint.BlueprintText.Written;
import com.factorioplanner.common.InvalidRequestException;
import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.item.Flooring;
import com.factorioplanner.item.Item;
import com.factorioplanner.world.BuildingSite.Site;
import com.factorioplanner.world.SurfaceState.Group;
import com.factorioplanner.world.WorldCensus.SeenBlueprint;
import com.factorioplanner.world.WorldCensus.Terrain;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** The factory of a world as something to build on: what it gives, its blueprint and the land around it. */
final class WorldBase {

    private static final Pattern PACK = Pattern.compile(".+-science-pack");
    private static final List<String> ASSEMBLERS = List.of("assembling-machine-3", "assembling-machine-2", "assembling-machine-1");
    /** Buildings that stand far from the factory or need no floor. */
    private static final Pattern UNPAVED = Pattern.compile(".*rail.*|train-stop|electric-pole|mining-drill|offshore-pump");
    /** Tiles paved around every building, which closes narrow passages. */
    private static final int PAVED_AROUND = 2;
    /** The game refuses a whole blueprint when it paves the shore on which an offshore pump should stand. */
    private static final int BARE_AROUND_PUMP = 3;
    /** Less than this per minute is not worth leading anywhere. */
    private static final double LEAST_SPARE = 1;

    /**
     * What the base has that an extension can use.
     *
     * @param packs        science packs that it makes or could make
     * @param spare        units per minute that machines with a full output would still make
     * @param laboratoriesPerMinute packs of each kind that all laboratories can use up; 0 without research
     * @param assemblerId  best assembling machine that the player has unlocked
     * @param hasBlueprint {@code false} for worlds read before blueprints were kept
     * @param hasTerrain   whether room beside the base can be found
     */
    record BaseSummary(List<PackOutput> packs, List<SpareItem> spare, int laboratories, double laboratoriesPerMinute, String assemblerId,
                       boolean hasBlueprint, boolean hasTerrain) {
    }

    /** @param perMinute what the base can give now: machines that wait for ingredients do not count */
    record PackOutput(String itemId, double perMinute, boolean isUnlocked) {
    }

    record SpareItem(String itemId, double perMinute) {
    }

    /**
     * @param text     everything in one blueprint
     * @param book     the same in squares; {@code null} when it fits in one
     * @param cutWires circuit wires that lead from one square to another
     */
    record BaseBlueprint(String text, String book, int size, List<BlueprintText.Part> parts, int buildings, int cutWires) {

        static BaseBlueprint of(Written written, int buildings) {
            return new BaseBlueprint(written.whole(), written.book(), BlueprintText.SQUARE, written.parts(), buildings, written.cutWires());
        }
    }

    /** @param x left edge on the map */
    record Placement(BaseBlueprint blueprint, int x, int y, int width, int height, boolean isFree, boolean isExplored) {
    }

    private final GameDataset dataset;
    private final WorldCensus census;
    private final int surface;
    private final Optional<SeenBlueprint> blueprint;
    private final Optional<Terrain> terrain;

    WorldBase(GameDataset dataset, WorldCensus census, int surface) {
        this.dataset = dataset;
        this.census = census;
        this.surface = surface;
        this.blueprint = census.blueprints().stream().filter(b -> b.surface() == surface).findFirst();
        this.terrain = census.terrains().stream().filter(t -> t.surface() == surface && !t.rows().isEmpty()).findFirst();
    }

    BaseSummary summary() {
        SurfaceState state = new SurfaceState(census, surface);
        Set<String> unlocked = new HashSet<>(census.research().recipes());
        List<PackOutput> packs = dataset.content().items().stream().map(Item::id).filter(id -> PACK.matcher(id).matches())
                .map(id -> new PackOutput(id, perMinute(state, id), unlocked.contains(id))).filter(p -> p.perMinute() > 0 || p.isUnlocked()).toList();
        List<Group> research = state.groups.stream().filter(g -> g.recipe() != null && g.isResearch()).toList();
        double cycles = research.stream().flatMap(g -> g.recipe().ingredients().stream().limit(1)
                .map(i -> g.sum(w -> w.crafts() * i.amount()))).mapToDouble(Double::doubleValue).sum();
        int laboratories = (int) state.workers.stream().filter(w -> w.seen().type().equals("lab")).count();
        return new BaseSummary(packs, spare(state), laboratories, cycles, assembler(census).orElse(null),
                blueprint.isPresent(), terrain.isPresent());
    }

    /** The best assembling machine that the player has unlocked. */
    static Optional<String> assembler(WorldCensus census) {
        return ASSEMBLERS.stream().filter(census.research().recipes()::contains).findFirst();
    }

    private static double perMinute(SurfaceState state, String item) {
        return state.producers(item).stream().mapToDouble(g -> g.sum(w -> w.makes(item) * (w.time().working() + w.time().blocked()))).sum();
    }

    private List<SpareItem> spare(SurfaceState state) {
        Map<String, Double> spare = new HashMap<>();
        for (Group group : state.groups) {
            if (group.recipe() == null || group.recipeId().startsWith("mine:")) {
                continue;
            }
            group.recipe().products().stream().map(WorldCensus.Amount::name).distinct()
                    .forEach(item -> spare.merge(item, group.sum(w -> w.makes(item) * w.time().blocked()), Double::sum));
        }
        // Belts, inserters and the like are for the player, not for a factory.
        return spare.entrySet().stream().filter(e -> e.getValue() >= LEAST_SPARE && !PACK.matcher(e.getKey()).matches() && !state.consumers(e.getKey()).isEmpty())
                .filter(e -> dataset.findItem(e.getKey()).filter(Item::isSolid).isPresent())
                .map(e -> new SpareItem(e.getKey(), e.getValue())).sorted(Comparator.comparingDouble(SpareItem::perMinute).reversed()).toList();
    }

    /** @param flooringId what to pave the base with; {@code null} to leave the ground as it is */
    BaseBlueprint blueprint(String name, String flooringId) {
        BlueprintText base = text();
        return BaseBlueprint.of(BlueprintText.write(List.of(base), floor(flooringId), name, "Baza ze świata „" + name + "”.", false), base.entities());
    }

    /**
     * Puts a new factory beside the base.
     *
     * @param text     blueprint of the new factory
     * @param withBase whether to write the base as well
     * @param chosen   left upper corner; {@code null} for the nearest free place
     */
    Placement place(String name, String text, boolean withBase, String flooringId, WorldCensus.Place chosen) {
        BlueprintText factory = BlueprintText.read(text, 0, 0);
        Bounds bounds = factory.bounds();
        int width = bounds.right() - bounds.left();
        int height = bounds.bottom() - bounds.top();
        BuildingSite land = new BuildingSite(terrain.orElseThrow(() -> new InvalidRequestException(
                "Ten świat był wgrany, zanim program zaczął czytać teren. Wgraj go jeszcze raz.", List.of())));
        Site site = chosen == null ? land.nearest(width, height, BuildingSite.centre(census, surface))
                : land.at(width, height, (int) Math.round(chosen.x()), (int) Math.round(chosen.y()));
        if (site == null) {
            throw new InvalidRequestException("W pobliżu bazy nie ma tyle wolnego miejsca: " + width + " × " + height
                    + " pól bez wody, klifów, złóż i budynków. Wklej rozbudowę tam, gdzie chcesz, albo zmniejsz ją.", List.of());
        }
        BlueprintText moved = factory.at(site.x() - bounds.left(), site.y() - bounds.top());
        List<BlueprintText> pieces = withBase ? List.of(text(), moved) : List.of(moved);
        Written written = BlueprintText.write(pieces, withBase ? floor(flooringId) : List.of(), name,
                "Rozbudowa stanie obok bazy, w lewym górnym rogu " + site.x() + ", " + site.y() + ".", true);
        return new Placement(BaseBlueprint.of(written, pieces.stream().mapToInt(BlueprintText::entities).sum()), site.x(), site.y(), width, height,
                site.isFree(), site.isExplored());
    }

    private BlueprintText text() {
        SeenBlueprint seen = blueprint.orElseThrow(() -> new InvalidRequestException(
                "Ten świat był wgrany, zanim program zaczął zapisywać blueprinty baz. Wgraj go jeszcze raz.", List.of()));
        return BlueprintText.read(seen.text(), seen.x(), seen.y()).without(seen.vehicles());
    }

    private List<Tile> floor(String flooringId) {
        Optional<Flooring> flooring = dataset.findFlooring(flooringId);
        if (flooring.isEmpty() || census.surfaces().get(surface).platform()) {
            return List.of();
        }
        // Tiles in this set are not paved, or not paved again.
        Set<Long> known = new HashSet<>();
        for (double[] building : census.drawing()) {
            if ((int) building[0] == surface && census.names().get((int) building[1]).type().equals("offshore-pump")) {
                for (int y = (int) Math.floor(building[3]) - BARE_AROUND_PUMP; y < building[3] + building[5] + BARE_AROUND_PUMP; y++) {
                    for (int x = (int) Math.floor(building[2]) - BARE_AROUND_PUMP; x < building[2] + building[4] + BARE_AROUND_PUMP; x++) {
                        known.add(key(x, y));
                    }
                }
            }
        }
        List<Tile> tiles = new ArrayList<>();
        for (double[] building : census.drawing()) {
            if ((int) building[0] != surface || UNPAVED.matcher(census.names().get((int) building[1]).type()).matches()) {
                continue;
            }
            int left = (int) Math.floor(building[2]);
            int top = (int) Math.floor(building[3]);
            int right = (int) Math.ceil(building[2] + building[4]);
            int bottom = (int) Math.ceil(building[3] + building[5]);
            for (int y = top - PAVED_AROUND; y < bottom + PAVED_AROUND; y++) {
                for (int x = left - PAVED_AROUND; x < right + PAVED_AROUND; x++) {
                    boolean isUnder = x >= left && x < right && y >= top && y < bottom;
                    if ((isUnder || !isWater(x, y)) && known.add(key(x, y))) {
                        tiles.add(new Tile(flooring.get().tile(), x, y));
                    }
                }
            }
        }
        return tiles;
    }

    private static long key(int x, int y) {
        return (long) x << 32 ^ y & 0xffffffffL;
    }

    /** Whether there is any water in the same square of the terrain. */
    private boolean isWater(int x, int y) {
        return terrain.map(t -> {
            int row = Math.floorDiv(y - t.y(), t.cell());
            int column = Math.floorDiv(x - t.x(), t.cell());
            return row >= 0 && row < t.rows().size() && column >= 0 && column < t.rows().get(row).length() && t.rows().get(row).charAt(column) == 'w';
        }).orElse(false);
    }
}
