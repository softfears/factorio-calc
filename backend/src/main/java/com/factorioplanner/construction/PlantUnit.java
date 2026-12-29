package com.factorioplanner.construction;

import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.PlacedEntity.PoleKind;
import com.factorioplanner.machine.Machine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** A part of a power plant that works on its own. Larger plants are several equal ones. */
final class PlantUnit {

    static final String HEAT_PIPE = "heat-pipe";
    /** Tiles before the end of a belt or pipe that poles leave alone, so that the player can continue it. */
    private static final int WAY_OUT = 3;
    /** Neither gives nor takes electricity. */
    private static final Set<String> WITHOUT_WIRES = Set.of(BuildingSite.PIPE, BuildingSite.UNDERGROUND_PIPE, HEAT_PIPE, "steel-chest", "burner-inserter",
            "boiler", "heat-exchanger", "heating-tower", "nuclear-reactor");

    final BuildingSite site = new BuildingSite();
    final List<Port> ports = new ArrayList<>();
    /** Items per second that the player puts into chests. */
    final Map<String, Double> chests = new LinkedHashMap<>();
    /** What it gives before its own use. */
    double watts;
    double ownWatts;

    void place(String name, int left, int top, int width, int height, Direction direction) {
        site.add(new PlacedEntity(name, left, top, width, height, direction, PlacedEntity.PLAIN));
    }

    void small(String name, int x, int y, Direction direction) {
        place(name, x, y, 1, 1, direction);
    }

    /** @param direction where its front looks */
    void machine(Machine machine, int left, int top, Direction direction) {
        boolean isUpright = direction == Direction.NORTH || direction == Direction.SOUTH;
        place(machine.id(), left, top, machine.size().get(isUpright ? 0 : 1), machine.size().get(isUpright ? 1 : 0), direction);
    }

    /** Pipes from one tile to another in the same row or column, both included. Tiles that already have a pipe keep it. */
    void pipes(int fromX, int fromY, int toX, int toY) {
        line(BuildingSite.PIPE, fromX, fromY, toX, toY);
    }

    void heatPipes(int fromX, int fromY, int toX, int toY) {
        line(HEAT_PIPE, fromX, fromY, toX, toY);
    }

    private void line(String name, int fromX, int fromY, int toX, int toY) {
        for (int y = Math.min(fromY, toY); y <= Math.max(fromY, toY); y++) {
            for (int x = Math.min(fromX, toX); x <= Math.max(fromX, toX); x++) {
                if (site.at(new Tile(x, y)).filter(e -> e.name().equals(name)).isEmpty()) {
                    small(name, x, y, Direction.NORTH);
                }
            }
        }
    }

    /** Generators behind one another that pass their steam on. @param nearest row next to what makes the steam */
    void generators(Machine generator, int left, int nearest, boolean isUp, int count) {
        int length = generator.size().get(1);
        for (int i = 0; i < count; i++) {
            machine(generator, left, isUp ? nearest - (i + 1) * length + 1 : nearest + i * length, Direction.NORTH);
        }
    }

    void port(String itemId, double perSecond, int x, int y, Edge edge) {
        ports.add(new Port(itemId, true, perSecond, x, y, edge));
    }

    /**
     * @param kept tiles that stay free
     * @return whether everything electric is powered
     */
    boolean addPoles(Pole pole, Collection<Tile> kept) {
        site.reserve(kept);
        ports.forEach(p -> site.reserve(IntStream.rangeClosed(1, WAY_OUT).mapToObj(p::ahead).filter(site::isFree).toList()));
        boolean isPowered = new FieldPoles(site, pole).cover(electric(site.entities()));
        return isPowered && new PowerGrid(site, pole).connect();
    }

    static List<PlacedEntity> electric(List<PlacedEntity> entities) {
        return entities.stream().filter(e -> !(e.details() instanceof PoleKind) && !WITHOUT_WIRES.contains(e.name()) && !e.name().endsWith("belt")).toList();
    }
}
