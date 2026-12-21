package com.zurrtum.create.infrastructure.polymer;

import eu.pb4.polymer.blocks.api.BlockModelType;
import eu.pb4.polymer.blocks.api.PolymerBlockResourceUtils;
import java.util.EnumMap;
import java.util.Map;

/** Snapshot each shared pool before Create's first request, including collision carriers. */
public final class PolymerLeafBudget {
    private static final int SHARE = Math.clamp(Integer.getInteger("createpoly.leafSharePercent", 50), 0, 100);
    private static final Map<BlockModelType, Integer> FLOORS = new EnumMap<>(BlockModelType.class);

    private PolymerLeafBudget() {}

    public static boolean allows(BlockModelType type) {
        return switch (type) {
            case LEAVES, LEAVES_WATERLOGGED, BIOME_COLORED_LEAVES, BIOME_COLORED_LEAVES_WATERLOGGED -> {
                int left = PolymerBlockResourceUtils.getBlocksLeft(type);
                int floor = FLOORS.computeIfAbsent(type, ignored -> left - left * SHARE / 100);
                yield left > floor;
            }
            default -> true;
        };
    }
}
