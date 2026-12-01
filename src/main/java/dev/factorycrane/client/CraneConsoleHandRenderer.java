package dev.factorycrane.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.factorycrane.FactoryCrane;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHandEvent;

@EventBusSubscriber(modid = FactoryCrane.ID, value = Dist.CLIENT)
public final class CraneConsoleHandRenderer {
    private CraneConsoleHandRenderer() {}

    @SubscribeEvent
    public static void renderHand(RenderHandEvent event) {
        var stack = event.getItemStack();
        if (!stack.is(FactoryCrane.CONSOLE.get())) return;

        var minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || player.isScoping() || player.isInvisible()
            || !(minecraft.getEntityRenderDispatcher().getRenderer(player) instanceof PlayerRenderer renderer)) return;

        var arm = event.getHand() == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean left = arm == HumanoidArm.LEFT;
        int side = left ? -1 : 1;
        var context = left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        var itemRenderer = minecraft.getItemRenderer();
        var model = itemRenderer.getModel(stack, minecraft.level, player, player.getId() + context.ordinal());
        var pose = event.getPoseStack();
        var buffer = event.getMultiBufferSource();
        int light = event.getPackedLight();
        event.setCanceled(true);

        pose.pushPose();
        try {
            moveHand(pose, side, event.getEquipProgress(), event.getSwingProgress());
            pose.pushPose();
            try {
                model.getTransforms().getTransform(context).apply(left, pose);
                boolean slim = player.getSkin().model() == PlayerSkin.Model.SLIM;
                grip(pose, side, slim);
                if (left) renderer.renderLeftHand(pose, buffer, light, player);
                else renderer.renderRightHand(pose, buffer, light, player);
            } finally {
                pose.popPose();
            }
            itemRenderer.render(stack, context, left, pose, buffer, light, OverlayTexture.NO_OVERLAY, model);
        } finally {
            pose.popPose();
        }
    }

    private static void moveHand(PoseStack pose, int side, float equip, float swing) {
        // Keep the equip transition and a short swing in the same pose as the grip.
        float angle = Mth.sqrt(swing) * Mth.PI;
        float sweep = Mth.sin(angle);
        pose.translate(side * (.56f - .12f * sweep), -.52f - .6f * equip + .055f * Mth.sin(2 * angle),
            -.72f - .07f * Mth.sin(swing * Mth.PI));
        pose.mulPose(Axis.YP.rotationDegrees(-10 * side * Mth.sin(swing * swing * Mth.PI)));
        pose.mulPose(Axis.ZP.rotationDegrees(-7 * side * sweep));
        pose.mulPose(Axis.XP.rotationDegrees(-21 * sweep));
    }

    private static void grip(PoseStack pose, int side, boolean slim) {
        // Hold the lower rubber grip, with the wrist trailing down and out of the frame.
        pose.translate(side * 4.7f / 16, -3.2f / 16, .65f / 16);
        pose.mulPose(Axis.ZP.rotationDegrees(57 * side));
        pose.mulPose(Axis.XP.rotationDegrees(-24));
        pose.scale(1.45f, 1.45f, 1.45f);
        // Place the end of the player's own arm model at the grip in model coordinates.
        pose.translate(side * (slim ? 5.5f : 6) / 16, (slim ? -11.9f : -11.4f) / 16, 0);
    }
}
