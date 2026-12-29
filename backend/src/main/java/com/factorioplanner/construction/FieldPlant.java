package com.factorioplanner.construction;

import com.factorioplanner.power.Accumulator;
import com.factorioplanner.power.Daylight;
import com.factorioplanner.recipe.RecipeKind;

import java.util.ArrayList;
import java.util.List;

/**
 * Rows of solar panels and rows of accumulators, mixed in the proportion that the planet needs. Poles stand in the rows
 * of accumulators. A field for lightning has only accumulators and one collector in its middle.
 */
final class FieldPlant implements PlantKind {

    private static final int PANEL = 3;
    private static final int STORE = 2;
    /** Buildings in one unit. A blueprint with more of them is slow to paste. */
    private static final int MOST_BUILDINGS = 6000;
    /** Without it the last minute before dawn was dark in the game. */
    private static final double SPARE = 1.03;
    /** One night brings much more lightning than another. */
    private static final double STORM_SPARE = 1.35;
    /** The storm looks for a collector this far beyond the collector's own reach. */
    private static final int SEARCHED = 10;

    private record Row(int top, int height, boolean isStore) {

        int bottom() {
            return top + height;
        }
    }

    private final PlantData data;
    private final Pole pole;
    private final RecipeKind kind;
    private final String source;
    private final double each;
    /** Radius around a collector in which lightning strikes nothing else. */
    private final int reach;
    private final Accumulator accumulator;
    /** Tiles from one pole to the next in the same row. */
    private final int step;
    private final int panelsPerStep;
    private final int storesPerStep;
    /** Rows of panels that poles above and below reach together. */
    private final int panelRowsBetween;

    FieldPlant(PlantData data, RecipeKind kind, Pole pole) {
        this.data = data;
        this.pole = pole;
        this.kind = kind;
        this.source = kind == RecipeKind.SOLAR ? "solar-panel" : data.source().recipes().get("electricity").replace("generate:", "");
        this.accumulator = data.dataset().content().accumulator();
        this.reach = source.equals("lightning-rod") ? 15 : 25;
        // The dataset spreads collectors as far as they attract lightning. Here they also protect everything between them.
        double share = pitch() * pitch() / (2.0 * (reach + SEARCHED) * (reach + SEARCHED));
        this.each = data.generatorWatts(source) * (kind == RecipeKind.SOLAR ? Daylight.solarShare(data.planet()) : share);
        this.step = pole.size() == 1 ? 9 : 18;
        this.panelsPerStep = step / PANEL;
        this.storesPerStep = (step - pole.size()) / STORE;
        this.panelRowsBetween = pole.size() == 1 ? 2 : 5;
    }

    private int accumulators(double watts) {
        return Daylight.accumulators(kind, data.planet(), watts, accumulator);
    }

    @Override
    public double mostWatts() {
        if (kind == RecipeKind.LIGHTNING) {
            return each / STORM_SPARE;
        }
        double sample = 1000 * each;
        return sample / SPARE * MOST_BUILDINGS / (1000 + accumulators(sample));
    }

    @Override
    public PlantUnit unit(double watts) {
        PlantUnit unit = new PlantUnit();
        if (kind == RecipeKind.LIGHTNING) {
            unit.watts = each / STORM_SPARE;
            field(unit, 0, accumulators(each), true);
            return unit;
        }
        int panels = (int) Math.ceil(watts * SPARE / each - 1e-9);
        unit.watts = panels * each / SPARE;
        field(unit, panels, accumulators(watts * SPARE), false);
        return unit;
    }

    private void field(PlantUnit unit, int panels, int stores, boolean hasCollector) {
        double area = panels * PANEL * PANEL + (stores + (hasCollector ? 1 : 0)) * STORE * STORE;
        int steps = (int) Math.max(1, Math.round(Math.sqrt(area) / step));
        int panelRows = (panels + steps * panelsPerStep - 1) / (steps * panelsPerStep);
        int storeRows = (stores + (hasCollector ? 1 : 0) + steps * storesPerStep - 1) / (steps * storesPerStep);
        List<Row> rows = rows(panelRows, storeRows);
        int middle = storeRows / 2;
        int panelsLeft = panels;
        int storesLeft = stores;
        int storeRow = 0;
        for (Row row : rows) {
            if (!row.isStore()) {
                for (int i = 0; i < steps * panelsPerStep && panelsLeft > 0; i++, panelsLeft--) {
                    unit.place("solar-panel", i * PANEL, row.top(), PANEL, PANEL, Direction.NORTH);
                }
                continue;
            }
            for (int s = 0; s < steps; s++) {
                for (int i = 0; i < storesPerStep; i++) {
                    int x = s * step + i * STORE + (i * STORE < beforePole() ? 0 : pole.size());
                    if (hasCollector && storeRow == middle && s == steps / 2 && i == (steps % 2 == 0 ? 0 : storesPerStep / 2)) {
                        unit.machine(data.machine(source), x, row.top(), Direction.NORTH);
                    } else if (storesLeft > 0) {
                        unit.place("accumulator", x, row.top(), STORE, STORE, Direction.NORTH);
                        storesLeft--;
                    }
                }
            }
            storeRow++;
        }
        for (Row row : poleRows(rows)) {
            for (int s = 0; s < steps; s++) {
                unit.site.add(pole.at(new Tile(s * step + beforePole(), row.top())));
            }
        }
    }

    /** Poles stand in the middle, from where they reach both ends of the step. */
    private int beforePole() {
        return (step - pole.size()) / 2;
    }

    /** From top to bottom. There may be more rows for poles than accumulators fill. */
    private List<Row> rows(int panelRows, int storeRows) {
        int least = panelRows == 0 ? storeRows : Math.max(storeRows, (int) Math.ceil(panelRows / (double) panelRowsBetween));
        List<Row> rows = new ArrayList<>();
        int top = 0;
        int panels = 0;
        for (int i = 0; i < least; i++) {
            // Panels are spread evenly, and the first and the last rows have half as many beside them.
            int before = (int) Math.floor((i + 0.5) * panelRows / least);
            while (panels < before) {
                rows.add(new Row(top, PANEL, false));
                top += PANEL;
                panels++;
            }
            int height = i < storeRows ? STORE : pole.size();
            rows.add(new Row(top, height, true));
            top += height;
        }
        while (panels < panelRows) {
            rows.add(new Row(top, PANEL, false));
            top += PANEL;
            panels++;
        }
        return rows;
    }

    /** As few rows of poles as reach everything. */
    private List<Row> poleRows(List<Row> rows) {
        List<Row> stores = rows.stream().filter(Row::isStore).toList();
        List<Row> chosen = new ArrayList<>();
        int from = 0;
        while (from < stores.size()) {
            int best = from;
            for (int i = from; i < stores.size() && reaches(rows, chosen.isEmpty() ? null : chosen.getLast(), stores.get(i)); i++) {
                best = i;
            }
            chosen.add(stores.get(best));
            from = best + 1;
            if (reaches(rows, chosen.getLast(), null)) {
                break;
            }
        }
        return chosen;
    }

    /** Whether everything between two rows of poles has power; {@code null} stands for the edge of the field. */
    private boolean reaches(List<Row> rows, Row above, Row below) {
        if (above != null && below != null && below.top() - above.top() > pole.wireReach()) {
            return false;
        }
        return rows.stream().filter(r -> (above == null || r.top() > above.top()) && (below == null || r.top() < below.top()))
                .allMatch(r -> above != null && r.top() < centre(above) + pole.supplyDistance()
                        || below != null && r.bottom() > centre(below) - pole.supplyDistance());
    }

    private double centre(Row row) {
        return row.top() + pole.size() / 2.0;
    }

    /** Collectors in a grid whose circles leave no gap. */
    @Override
    public int pitch() {
        if (kind != RecipeKind.LIGHTNING) {
            return 0;
        }
        return (int) (Math.sqrt(2) * reach);
    }

    /** Lightning strikes at random, so one collector may wait long for it. In the game 9 rods and 2 collectors were enough. */
    @Override
    public int leastUnits() {
        return kind != RecipeKind.LIGHTNING ? 1 : source.equals("lightning-rod") ? 9 : 2;
    }

    @Override
    public boolean hasPoles() {
        return true;
    }

    @Override
    public boolean isField() {
        return true;
    }

    @Override
    public boolean startsAlone() {
        return true;
    }
}
