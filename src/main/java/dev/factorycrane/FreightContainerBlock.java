package dev.factorycrane;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

final class FreightContainerBlock extends Block implements EntityBlock {
    private static final IntegerProperty PART = IntegerProperty.create("part", 0, 15);
    private static final BooleanProperty FLAT = BooleanProperty.create("flat");
    private static final BooleanProperty EXTENDED = BooleanProperty.create("extended");
    private static final int REMOVE_PART = Block.UPDATE_ALL | Block.UPDATE_MOVE_BY_PISTON;
    private final int width;
    private final int length;

    record Part(BlockPos pos, BlockState state) {}

    FreightContainerBlock(int width, int length, Properties properties) {
        super(properties);
        this.width = width;
        this.length = length;
        // Old saves may omit orientation and length. Keep their original footprint.
        registerDefaultState(defaultBlockState().setValue(PART, 0).setValue(FLAT, false)
            .setValue(EXTENDED, false)
            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, FLAT, EXTENDED, BlockStateProperties.HORIZONTAL_FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FLAT, true)
            .setValue(EXTENDED, width == 2)
            .setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, rotation.rotate(facing(state)));
    }

    private static Direction facing(BlockState state) {
        return state.getValue(BlockStateProperties.HORIZONTAL_FACING);
    }

    private static BlockPos partOffset(BlockState state) {
        int part = state.getValue(PART);
        var front = facing(state);
        int crossSection = (part >> 1) & 1;
        int longitudinal = part >> 2;
        boolean flat = state.getValue(FLAT);
        return BlockPos.ZERO.relative(front.getClockWise(), part & 1)
            .relative(front.getOpposite(), flat ? longitudinal : crossSection)
            .above(flat ? crossSection : longitudinal);
    }

    static BlockPos origin(BlockPos pos, BlockState state) {
        return pos.subtract(partOffset(state));
    }

    boolean isRoof(BlockState state) {
        int part = state.getValue(PART);
        return state.getValue(FLAT) ? ((part >> 1) & 1) == width - 1 : (part >> 2) == length(state) - 1;
    }

    private int length(BlockState state) {
        return width == 2 && state.getValue(FLAT) && state.getValue(EXTENDED) ? length + 1 : length;
    }

    int slots(BlockState state) {
        return 27 * width * width * length(state);
    }

    List<Part> parts(BlockPos origin, BlockState state) {
        int length = length(state);
        var parts = new ArrayList<Part>(width * width * length);
        for (int along = 0; along < length; along++) {
            for (int across = 0; across < width; across++) {
                for (int x = 0; x < width; x++) {
                    var tile = state.setValue(PART, x + 2 * across + 4 * along);
                    parts.add(new Part(origin.offset(partOffset(tile)), tile));
                }
            }
        }
        return parts;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(PART) == 0 ? new FreightContainerEntity(pos, state) : null;
    }

    @Override protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        var origin = origin(pos, state);
        return level.hasChunkAt(origin) && level.getBlockState(origin) == state.setValue(PART, 0)
            && level.getBlockEntity(origin) instanceof FreightContainerEntity inventory ? inventory : null;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                                        Player player, BlockHitResult hit) {
        var menu = getMenuProvider(state, level, pos);
        if (menu == null) return InteractionResult.PASS;
        if (!level.isClientSide) player.openMenu(menu);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (player.isCreative() && level instanceof ServerLevel server) removeContainer(server, pos, state, false);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
        if (!moving && !replacement.is(this) && level instanceof ServerLevel server)
            removeContainer(server, pos, state, true);
        super.onRemove(state, level, pos, replacement, moving);
    }

    private void removeContainer(ServerLevel level, BlockPos pos, BlockState state, boolean dropBox) {
        var origin = origin(pos, state);
        if (level.getBlockEntity(origin) instanceof FreightContainerEntity inventory
            && inventory.getBlockState() == state.setValue(PART, 0)) {
            Containers.dropContents(level, pos, inventory);
            level.removeBlockEntity(origin);
            if (dropBox) popResource(level, pos, new ItemStack(this));
        }
        for (var tile : parts(origin, state)) {
            if (!tile.pos().equals(pos) && level.getBlockState(tile.pos()) == tile.state())
                level.setBlock(tile.pos(), Blocks.AIR.defaultBlockState(), REMOVE_PART);
        }
    }
}
