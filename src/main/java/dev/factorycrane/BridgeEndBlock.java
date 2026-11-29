package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Wheel truck and the half of the beam between the wheel centre and the first full segment. */
final class BridgeEndBlock extends Block {
    private static final VoxelShape TRUCK_X = Shapes.or(box(2, 0, 0, 14, 8, 16),
        box(1, 7, 1, 6, 17.25, 15), box(10, 7, 1, 15, 17.25, 15));
    private static final VoxelShape TRUCK_Z = Shapes.or(box(0, 0, 2, 16, 8, 14),
        box(1, 7, 1, 15, 17.25, 6), box(1, 7, 10, 15, 17.25, 15));
    private static final VoxelShape EAST = Shapes.or(TRUCK_X, box(8, 4.5, 4, 16, 11.5, 12));
    private static final VoxelShape WEST = Shapes.or(TRUCK_X, box(0, 4.5, 4, 8, 11.5, 12));
    private static final VoxelShape SOUTH = Shapes.or(TRUCK_Z, box(4, 4.5, 8, 12, 11.5, 16));
    private static final VoxelShape NORTH = Shapes.or(TRUCK_Z, box(4, 4.5, 0, 12, 11.5, 8));

    BridgeEndBlock(Properties properties) { super(properties); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
            case EAST -> EAST;
            case WEST -> WEST;
            case SOUTH -> SOUTH;
            default -> NORTH;
        };
    }
}
