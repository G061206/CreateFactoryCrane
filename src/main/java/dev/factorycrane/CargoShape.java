package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public interface CargoShape {
    BlockPos min();
    BlockPos max();
    boolean contains(BlockPos offset);
    boolean clear(ServerLevel level, BlockPos hook, BlockPos ignoreSource);

    default boolean fits(CraneRunway runway, BlockPos hook) {
        return runway.containsCargo(hook.offset(min())) && runway.containsCargo(hook.offset(max()));
    }
}
