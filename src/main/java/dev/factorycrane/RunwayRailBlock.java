package dev.factorycrane;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

final class RunwayRailBlock extends Block implements IWrenchable {
    static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
    private static final VoxelShape X_SHAPE = box(0, 4.5, 4, 16, 11.5, 12);
    private static final VoxelShape Z_SHAPE = box(4, 4.5, 0, 12, 11.5, 16);

    RunwayRailBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        var level = context.getLevel();
        var pos = context.getClickedPos();
        var support = level.getBlockState(pos.relative(face.getOpposite()));
        Direction.Axis axis;
        if (face.getAxis().isHorizontal()) {
            if (support.is(this)) {
                axis = support.getValue(AXIS);
            } else if (support.is(FactoryCrane.CONTROLLER.get())) {
                axis = face.getAxis();
            } else {
                // Mount parallel to the wall, even when the player faces straight into it.
                axis = face.getClockWise().getAxis();
            }
        } else {
            boolean joinsX = joins(context, Direction.EAST) || joins(context, Direction.WEST);
            boolean joinsZ = joins(context, Direction.NORTH) || joins(context, Direction.SOUTH);
            axis = joinsX == joinsZ ? context.getHorizontalDirection().getAxis()
                : joinsX ? Direction.Axis.X : Direction.Axis.Z;
        }
        return defaultBlockState().setValue(AXIS, axis);
    }

    private boolean joins(BlockPlaceContext context, Direction direction) {
        var neighbor = context.getLevel().getBlockState(context.getClickedPos().relative(direction));
        return neighbor.is(this) && neighbor.getValue(AXIS) == direction.getAxis()
            || neighbor.is(FactoryCrane.CONTROLLER.get())
                && neighbor.getValue(CraneControllerBlock.SHAFT_FACE) != direction.getOpposite();
    }

    @Override
    public BlockState getRotatedBlockState(BlockState state, Direction face) {
        return rotate(state, Rotation.CLOCKWISE_90);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        if (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90) {
            return state.setValue(AXIS, state.getValue(AXIS) == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X);
        }
        return state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(AXIS) == Direction.Axis.X ? X_SHAPE : Z_SHAPE;
    }
}
