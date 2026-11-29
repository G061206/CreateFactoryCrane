package dev.factorycrane;

import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.content.kinetics.base.IRotate;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;

final class CraneControllerBlock extends KineticBlock implements IBE<CraneControllerEntity> {
    static final DirectionProperty SHAFT_FACE = BlockStateProperties.HORIZONTAL_FACING;

    CraneControllerBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(SHAFT_FACE, Direction.WEST));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SHAFT_FACE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var level = context.getLevel();
        var clickedFace = context.getClickedFace();
        var intake = context.getHorizontalDirection().getOpposite();
        if (clickedFace.getAxis().isHorizontal()) {
            var neighbor = context.getClickedPos().relative(clickedFace.getOpposite());
            var state = level.getBlockState(neighbor);
            if (state.getBlock() instanceof IRotate kinetic
                && kinetic.hasShaftTowards(level, neighbor, state, clickedFace)) {
                intake = clickedFace.getOpposite();
            }
        }
        return defaultBlockState().setValue(SHAFT_FACE, intake);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(SHAFT_FACE, rotation.rotate(state.getValue(SHAFT_FACE)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(SHAFT_FACE, mirror.mirror(state.getValue(SHAFT_FACE)));
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(SHAFT_FACE).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(SHAFT_FACE);
    }

    @Override
    protected boolean areStatesKineticallyEquivalent(BlockState oldState, BlockState newState) {
        return super.areStatesKineticallyEquivalent(oldState, newState)
            && oldState.getValue(SHAFT_FACE) == newState.getValue(SHAFT_FACE);
    }

    @Override
    public Class<CraneControllerEntity> getBlockEntityClass() {
        return CraneControllerEntity.class;
    }

    @Override
    public BlockEntityType<CraneControllerEntity> getBlockEntityType() {
        return FactoryCrane.CRANE.get();
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                               Player player, InteractionHand hand, BlockHitResult hit) {
        return stack.isEmpty() && !player.getOffhandItem().is(FactoryCrane.CONSOLE.get())
            ? ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION
            : ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof CraneControllerEntity) {
            serverPlayer.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new CraneMenu(id, inventory, pos),
                getName()), pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!state.is(replacement.getBlock()) && level instanceof ServerLevel server
            && level.getBlockEntity(pos) instanceof CraneControllerEntity crane) {
            crane.removeBridge();
            crane.recoverCargo(server);
        }
        super.onRemove(state, level, pos, replacement, moving);
    }
}
