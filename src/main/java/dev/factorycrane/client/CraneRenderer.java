package dev.factorycrane.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.factorycrane.BridgeContraption;
import dev.factorycrane.CraneControllerEntity;
import dev.factorycrane.FactoryCrane;
import dev.factorycrane.GluedCargo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.ModelEvent;
import java.util.function.ToIntFunction;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.neoforged.neoforge.client.model.data.ModelData;

final class CraneRenderer implements BlockEntityRenderer<CraneControllerEntity> {
    // Model origins relative to the guide rail block, in sixteenths of a block.
    private static final float BRIDGE_Y = -8 / 16f;
    private static final float HOIST_Y = BRIDGE_Y - 3 / 16f;
    private enum Part {
        HOIST("hoist"), CABLE("cable"), LIFTING_HEAD("lifting_head");

        final ModelResourceLocation model;

        Part(String name) {
            model = ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(FactoryCrane.ID, "block/crane/" + name));
        }
    }

    static void registerModels(ModelEvent.RegisterAdditional event) {
        for (Part part : Part.values()) event.register(part.model);
    }

    private final BlockRenderDispatcher blocks;
    private final java.util.Map<CraneControllerEntity, MovingVaultModel> vaultModels = new java.util.WeakHashMap<>();
    private final Map<GluedCargo, Map<BlockPos, ModelData>> palletConnections = new WeakHashMap<>();

    CraneRenderer(BlockEntityRendererProvider.Context context) {
        blocks = context.getBlockRenderDispatcher();
    }

    @Override
    public void render(CraneControllerEntity crane, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        var level = crane.getLevel();
        if (level != null)
            renderAssembly(crane, partialTick, pose, buffers, pos -> LevelRenderer.getLightColor(level, pos), overlay, false);
    }

    void renderAssembly(CraneControllerEntity crane, float partialTick, PoseStack pose,
                        MultiBufferSource buffers, ToIntFunction<BlockPos> lightAt, int overlay, boolean preview) {
        var level = crane.getLevel();
        var runway = crane.visualRunway();
        var hook = crane.visualPosition(partialTick);
        if (level == null || runway == null || hook == null) return;

        BlockPos base = crane.getBlockPos();
        BlockPos position = BlockPos.containing(hook.x + .5, hook.y + .5, hook.z + .5);
        var cross = BridgeContraption.across(runway);
        boolean acrossZ = cross.getAxis() == Direction.Axis.Z;
        if (preview) {
            int span = Math.abs(runway.span());
            var origin = BridgeContraption.origin(runway, hook);
            int bridgeLight = lightAt.applyAsInt(base);
            pose.pushPose();
            pose.translate(origin.x - base.getX(), origin.y - base.getY(), origin.z - base.getZ());
            for (int i = 0; i <= span; i++) {
                blocks.renderSingleBlock(BridgeContraption.segment(cross, i, span), pose, buffers, bridgeLight, overlay);
                pose.translate(cross.getStepX(), 0, cross.getStepZ());
            }
            pose.popPose();
        }

        float x = (float) (hook.x - base.getX()) + .5f;
        float y = (float) (hook.y - base.getY());
        float z = (float) (hook.z - base.getZ()) + .5f;
        int hoistLight = lightAt.applyAsInt(position.atY(base.getY() - 1));
        draw(Part.HOIST, pose, buffers, hoistLight, overlay, x, HOIST_Y, z, acrossZ, 1);
        float contactY = y + 1 - crane.headDrop();
        int headLight = lightAt.applyAsInt(position.atY(base.getY() + (int) Math.floor(contactY)));
        draw(Part.LIFTING_HEAD, pose, buffers, headLight, overlay, x, contactY, z, acrossZ, .625f);
        float cableTop = HOIST_Y + 1 / 16f;
        float headTop = contactY + 5.5f / 16 * .625f;
        for (float bottom = headTop; bottom < cableTop; bottom += 1) {
            int cableLight = lightAt.applyAsInt(position.atY(base.getY() + (int) Math.floor(bottom)));
            draw(Part.CABLE, pose, buffers, cableLight, overlay, x, bottom, z, acrossZ, Math.min(1, cableTop - bottom));
        }
        if (!crane.cargo().isAir()) {
            pose.pushPose();
            pose.translate(x - .5f, y, z - .5f);
            var cargo = crane.cargo();
            var vault = crane.vaultCargo();
            if (crane.gluedCargo() != null) {
                var structure = crane.gluedCargo();
                var connections = palletConnections.computeIfAbsent(structure, load -> {
                    var data = new HashMap<BlockPos, ModelData>();
                    load.blocks().forEach((pos, state) -> {
                        if (state.is(FactoryCrane.PALLET.get()))
                            data.put(pos, PalletModel.connections(pos, load.blocks()::get));
                    });
                    return data;
                });
                structure.blocks().forEach((offset, state) -> {
                    pose.pushPose();
                    pose.translate(offset.getX(), offset.getY(), offset.getZ());
                    int blockLight = lightAt.applyAsInt(position.offset(offset));
                    var data = connections.get(offset);
                    if (data != null) blocks.renderSingleBlock(state, pose, buffers, blockLight, overlay, data, null);
                    else drawCargoBlock(state, pose, buffers, blockLight, overlay);
                    pose.popPose();
                });
            } else if (vault == null) {
                drawCargoBlock(cargo, pose, buffers, lightAt.applyAsInt(position), overlay);
            } else {
                var baked = blocks.getBlockModel(cargo);
                var model = vaultModels.get(crane);
                if (model == null || !model.matches(vault, cargo, baked)) {
                    model = new MovingVaultModel(level, vault, cargo, baked);
                    vaultModels.put(crane, model);
                }
                model.draw(blocks, pose, buffers, lightAt.applyAsInt(position), overlay);
            }
            pose.popPose();
        }
    }

    private void drawCargoBlock(BlockState state, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (state.getBlock() instanceof ChestBlock) {
            pose.translate(.5, .5, .5);
            pose.mulPose(Axis.YP.rotationDegrees(-state.getValue(ChestBlock.FACING).toYRot()));
            pose.translate(-.5, -.5, -.5);
        } else if (state.getBlock() instanceof ShulkerBoxBlock) {
            pose.translate(.5, .5, .5);
            pose.mulPose(state.getValue(ShulkerBoxBlock.FACING).getRotation());
            pose.translate(-.5, -.5, -.5);
        }
        blocks.renderSingleBlock(state, pose, buffers, light, overlay);
    }

    private void draw(Part part, PoseStack pose, MultiBufferSource buffers, int light, int overlay,
                      float x, float y, float z, boolean acrossZ, float height) {
        var model = Minecraft.getInstance().getModelManager().getModel(part.model);
        pose.pushPose();
        pose.translate(x, y, z);
        if (acrossZ) pose.mulPose(Axis.YP.rotationDegrees(90));
        pose.scale(1, height, 1);
        pose.translate(-.5, 0, -.5);
        blocks.getModelRenderer().renderModel(pose.last(), buffers.getBuffer(RenderType.solid()), null,
            model, 1, 1, 1, light, overlay);
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(CraneControllerEntity crane) {
        BlockPos base = crane.getBlockPos();
        var runway = crane.visualRunway();
        return runway == null ? new AABB(base)
            : new AABB(base).minmax(new AABB(runway.farCorner())).expandTowards(0, -16, 0);
    }

    @Override
    public boolean shouldRenderOffScreen(CraneControllerEntity crane) {
        // The visible end of the bridge can be several chunk sections away from its controller.
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
