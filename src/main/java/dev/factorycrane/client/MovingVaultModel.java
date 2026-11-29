package dev.factorycrane.client;

import java.util.ArrayList;
import java.util.List;
import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.foundation.utility.worldWrappers.WrappedBlockAndTintGetter;
import dev.factorycrane.VaultCargo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

final class MovingVaultModel {
    private record Tile(BlockPos offset, ModelData data) {}
    private final BlockPos min, max;
    private final BakedModel model;
    private final BlockState state;
    private final List<Tile> tiles = new ArrayList<>();

    MovingVaultModel(BlockAndTintGetter level, VaultCargo shape, BlockState state, BakedModel model) {
        this.min = shape.min();
        this.max = shape.max();
        this.model = model;
        this.state = state;
        // Create's connected textures compare the controller of the two adjacent vault blocks.
        var root = AllBlockEntityTypes.ITEM_VAULT.get().create(min, state);
        var view = new WrappedBlockAndTintGetter(level) {
            @Override public BlockState getBlockState(BlockPos pos) { return shape.contains(pos) ? state : Blocks.AIR.defaultBlockState(); }
            @Override public BlockEntity getBlockEntity(BlockPos pos) { return shape.contains(pos) ? root : null; }
        };
        for (var pos : BlockPos.betweenClosed(min, max)) {
            if (pos.getX() != min.getX() && pos.getX() != max.getX() && pos.getY() != min.getY()
                && pos.getY() != max.getY() && pos.getZ() != min.getZ() && pos.getZ() != max.getZ()) continue;
            tiles.add(new Tile(pos.immutable(), model.getModelData(view, pos, state, ModelData.EMPTY)));
        }
    }

    boolean matches(VaultCargo shape, BlockState cargo, BakedModel baked) {
        return min.equals(shape.min()) && max.equals(shape.max()) && state == cargo && model == baked;
    }

    void draw(BlockRenderDispatcher blocks, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        for (var tile : tiles) {
            pose.pushPose();
            pose.translate(tile.offset.getX(), tile.offset.getY(), tile.offset.getZ());
            blocks.renderSingleBlock(state, pose, buffers, light, overlay, tile.data, null);
            pose.popPose();
        }
    }
}
