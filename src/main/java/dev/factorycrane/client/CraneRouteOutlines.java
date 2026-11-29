package dev.factorycrane.client;

import com.simibubi.create.content.kinetics.mechanicalArm.ArmInteractionPoint.Mode;
import dev.factorycrane.CraneControllerEntity;
import dev.factorycrane.FactoryCrane;
import net.createmod.catnip.outliner.Outliner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = FactoryCrane.ID, value = Dist.CLIENT)
public final class CraneRouteOutlines {
    private enum Point { CONTROLLER, PICKUP, DROPOFF }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var client = Minecraft.getInstance();
        var player = client.player;
        var level = client.level;
        BlockPos selected = null, pickup = null, dropoff = null;
        if (player != null && level != null) {
            var stack = player.getMainHandItem().is(FactoryCrane.CONSOLE.get()) ? player.getMainHandItem() : player.getOffhandItem();
            if (stack.is(FactoryCrane.CONSOLE.get())) {
                var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
                var controller = BlockPos.of(data.getLong("Controller"));
                if (data.contains("Controller", Tag.TAG_LONG) && level.dimension().location().toString().equals(data.getString("Dimension"))
                    && level.hasChunkAt(controller) && level.getBlockEntity(controller) instanceof CraneControllerEntity crane) {
                    selected = controller;
                    if (data.getBoolean("RouteSaved") || !data.contains("OppositeRail")) {
                        pickup = crane.pickupPoint();
                        dropoff = crane.landingSupport();
                    } else if (data.contains("Pickup", Tag.TAG_LONG)) {
                        pickup = BlockPos.of(data.getLong("Pickup"));
                        // Older consoles stored only Pickup, including after saving their route.
                        if (!data.contains("RouteSaved") && pickup.equals(crane.pickupPoint())) dropoff = crane.landingSupport();
                    }
                }
            }
        }
        outline(level, Point.CONTROLLER, selected, 0x84e36b);
        outline(level, Point.PICKUP, pickup, Mode.TAKE.getColor());
        outline(level, Point.DROPOFF, dropoff, Mode.DEPOSIT.getColor());
    }

    private static void outline(ClientLevel level, Point key, BlockPos pos, int color) {
        var outliner = Outliner.getInstance();
        if (level == null || pos == null || !level.hasChunkAt(pos)) {
            outliner.remove(key);
            return;
        }
        var shape = level.getBlockState(pos).getShape(level, pos);
        var box = shape.isEmpty() ? new AABB(pos) : shape.bounds().move(pos);
        outliner.showAABB(key, box).colored(color).lineWidth(1 / 16f);
    }
}
