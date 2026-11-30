package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class FreightPalletBlock extends Block {
    private static final VoxelShape SHAPE = Shapes.or(box(0, 12, 0, 16, 16, 16),
        box(0, 0, 0, 3, 12, 16), box(6.5, 0, 0, 9.5, 12, 16), box(13, 0, 0, 16, 12, 16));

    FreightPalletBlock(Properties properties) { super(properties); }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
