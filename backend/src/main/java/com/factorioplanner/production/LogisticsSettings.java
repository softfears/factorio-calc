package com.factorioplanner.production;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * Chosen infrastructure; {@code null} ids mean the slowest belt and the basic inserter of the dataset.
 *
 * @param bestInserterId the fastest inserter that the player has. An exported factory uses faster ones than the chosen one
 *                       where those cannot keep up, but none better than this; {@code null} for no limit
 * @param busSide        matters only for a factory with a main bus; {@code null} means both sides
 * @param compactness    how much empty space an exported factory may have; {@code null} means {@link Compactness#TIGHT}
 * @param packBlockStyle matters only for science packs at a main bus; {@code null} means {@link PackBlockStyle#PUZZLE}
 * @param busDirection   matters only for a factory with a main bus; {@code null} means {@link BusDirection#VERTICAL}
 * @param cityBlockSize  side of a city block in tiles: 96, 128 or 160; {@code null} for the one that takes the least land
 * @param cityBlocks     whether the player wants to export the factory as a city; {@code null} means no
 */
public record LogisticsSettings(
        String beltId,
        @Min(1) @Max(16) Integer beltStackSize,
        String inserterId,
        @Min(0) @Max(100) Integer inserterCapacityLevel,
        BusSide busSide,
        Compactness compactness,
        PackBlockStyle packBlockStyle,
        BusDirection busDirection,
        String bestInserterId,
        @Min(96) @Max(160) Integer cityBlockSize,
        Boolean cityBlocks) {

    public static final LogisticsSettings DEFAULT = new LogisticsSettings(null, null, null, null, null, null, null, null);

    public LogisticsSettings(String beltId, Integer beltStackSize, String inserterId, Integer inserterCapacityLevel, BusSide busSide, Compactness compactness,
                             PackBlockStyle packBlockStyle, BusDirection busDirection) {
        this(beltId, beltStackSize, inserterId, inserterCapacityLevel, busSide, compactness, packBlockStyle, busDirection, null);
    }

    public LogisticsSettings(String beltId, Integer beltStackSize, String inserterId, Integer inserterCapacityLevel, BusSide busSide, Compactness compactness,
                             PackBlockStyle packBlockStyle, BusDirection busDirection, String bestInserterId) {
        this(beltId, beltStackSize, inserterId, inserterCapacityLevel, busSide, compactness, packBlockStyle, busDirection, bestInserterId, null, null);
    }

    public LogisticsSettings {
        beltStackSize = beltStackSize == null ? 1 : beltStackSize;
        inserterCapacityLevel = inserterCapacityLevel == null ? 0 : inserterCapacityLevel;
        busSide = busSide == null ? BusSide.BOTH : busSide;
        compactness = compactness == null ? Compactness.TIGHT : compactness;
        packBlockStyle = packBlockStyle == null ? PackBlockStyle.PUZZLE : packBlockStyle;
        // Tracks and the map's chunks need multiples of 32.
        cityBlockSize = cityBlockSize == null ? null : Math.ceilDiv(cityBlockSize, 32) * 32;
        busDirection = busDirection == null ? BusDirection.VERTICAL : busDirection;
    }

    public LogisticsSettings withBusSide(BusSide side) {
        return new LogisticsSettings(beltId, beltStackSize, inserterId, inserterCapacityLevel, side, compactness, packBlockStyle, busDirection, bestInserterId, cityBlockSize, cityBlocks);
    }

    public LogisticsSettings withCompactness(Compactness changed) {
        return new LogisticsSettings(beltId, beltStackSize, inserterId, inserterCapacityLevel, busSide, changed, packBlockStyle, busDirection, bestInserterId, cityBlockSize, cityBlocks);
    }

    public LogisticsSettings withCityBlockSize(Integer blockSize) {
        return new LogisticsSettings(beltId, beltStackSize, inserterId, inserterCapacityLevel, busSide, compactness, packBlockStyle, busDirection, bestInserterId, blockSize, cityBlocks);
    }
}
