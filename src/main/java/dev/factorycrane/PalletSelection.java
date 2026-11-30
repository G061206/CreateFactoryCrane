package dev.factorycrane;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Queue;
import java.util.Set;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

final class PalletSelection extends GluedCargo.Selection {
    private final Set<BlockPos> deck = new HashSet<>();

    @Override
    protected boolean addToInitialFrontier(Level level, BlockPos start, Direction forced, Queue<BlockPos> frontier) {
        var pending = new ArrayDeque<BlockPos>();
        pending.add(start);
        deck.add(start);
        int limit = AllConfigs.server().kinetics.maxBlocksMoved.get();
        while (!pending.isEmpty()) {
            var tile = pending.remove();
            for (var direction : Direction.Plane.HORIZONTAL) {
                var neighbor = tile.relative(direction);
                if (!level.hasChunkAt(neighbor)) return false;
                if (level.getBlockState(neighbor).is(FactoryCrane.PALLET.get()) && deck.add(neighbor)) {
                    if (deck.size() > limit) return false;
                    pending.add(neighbor);
                }
            }
        }
        frontier.addAll(deck);
        return true;
    }

    @Override
    protected boolean moveBlock(Level level, Direction forced, Queue<BlockPos> frontier, Set<BlockPos> visited)
            throws AssemblyException {
        var next = frontier.element();
        if (!level.hasChunkAt(next)) return false;
        if (!level.isEmptyBlock(next)) {
            // Also check parts reached by Create through glue, chests, vaults or other attachments.
            var floor = next.atY(anchor.getY());
            if (!deck.contains(floor) || next.getY() < floor.getY()) return false;
            for (var direction : Direction.Plane.HORIZONTAL)
                if (!level.hasChunkAt(next.relative(direction))) return false;
        }
        if (!super.moveBlock(level, forced, frontier, visited)) return false;
        if (blocks.containsKey(next.subtract(anchor))) {
            var above = next.above();
            if (!visited.contains(above) && !level.isEmptyBlock(above)) frontier.add(above);
        } else if (!level.isEmptyBlock(next)) {
            // A non-movable or replaceable part cannot be left behind inside a claimed stack.
            return false;
        }
        return true;
    }
}
