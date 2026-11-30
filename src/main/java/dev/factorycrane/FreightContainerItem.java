package dev.factorycrane;

import java.util.LinkedHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;

final class FreightContainerItem extends BlockItem {
    FreightContainerItem(FreightContainerBlock block, Properties properties) { super(block, properties); }

    @Override protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
        var container = (FreightContainerBlock) getBlock();
        var level = context.getLevel();
        var origin = context.getClickedPos();
        var player = context.getPlayer();
        var collision = player == null ? CollisionContext.empty() : CollisionContext.of(player);
        var footprint = container.parts(origin, state);
        var originals = new LinkedHashMap<BlockPos, BlockState>();
        for (var tile : footprint) {
            var pos = tile.pos();
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || (player != null && (!level.mayInteract(player, pos)
                    || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand())))
                || !level.getBlockState(pos).canBeReplaced() || !level.isUnobstructed(tile.state(), pos, collision)) {
                if (!level.isClientSide && player != null)
                    player.displayClientMessage(Component.translatable("message.factorycrane.freight_container_space"), true);
                return false;
            }
            originals.put(pos, level.getBlockState(pos));
        }
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        for (var tile : footprint) {
            if (level.setBlock(tile.pos(), tile.state(), flags)) continue;
            for (var placed : footprint) {
                if (placed == tile) break;
                level.setBlock(placed.pos(), originals.get(placed.pos()), flags | Block.UPDATE_MOVE_BY_PISTON);
            }
            return false;
        }
        for (var tile : footprint) {
            level.updateNeighborsAt(tile.pos(), container);
            tile.state().updateNeighbourShapes(level, tile.pos(), Block.UPDATE_ALL);
        }
        return true;
    }
}
