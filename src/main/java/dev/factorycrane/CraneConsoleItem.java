package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = FactoryCrane.ID)
final class CraneConsoleItem extends Item {
    CraneConsoleItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult onItemUseFirst(ItemStack stack, UseOnContext context) {
        if (context.getPlayer() != null && context.getPlayer().isShiftKeyDown())
            return dispatch(context.getPlayer(), context.getHand());
        if (context.getLevel().getBlockState(context.getClickedPos()).is(FactoryCrane.CONTROLLER.get()))
            return useOn(context);
        // Selection on a top face takes priority over the cargo block's own interaction.
        if (stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains("OppositeRail")
            && (context.getClickedFace() == Direction.UP || context.getLevel().getBlockEntity(context.getClickedPos()) instanceof Container
                || context.getLevel().getBlockState(context.getClickedPos()).getBlock() instanceof FreightContainerBlock))
            return useOn(context);
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.mayBuild()) return InteractionResult.PASS;
        if (player.isShiftKeyDown()) return dispatch(player, context.getHand());
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;

        BlockPos pos = context.getClickedPos();
        var stack = context.getItemInHand();
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        String dimension = level.dimension().location().toString();
        if (level.getBlockEntity(pos) instanceof CraneControllerEntity selected) {
            data.putLong("Controller", pos.asLong());
            data.putString("Dimension", dimension);
            data.remove("Pickup");
            var runway = selected.visualRunway();
            if (runway == null) data.remove("OppositeRail");
            else data.putLong("OppositeRail", runway.at(0, runway.span()).asLong());
            data.putBoolean("RouteSaved", selected.pickupPoint() != null);
            CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
            player.displayClientMessage(Component.translatable("message.factorycrane.controller_selected",
                pos.toShortString(), Component.translatable("message.factorycrane." +
                    (runway == null ? "select_rail" : "select_new_pickup"))), true);
            return InteractionResult.CONSUME;
        }

        var crane = boundController(level, data);
        if (crane == null) {
            message(player, "select_controller");
            return InteractionResult.CONSUME;
        }

        if (!data.contains("OppositeRail", Tag.TAG_LONG)
            || (pos.getY() == crane.getBlockPos().getY() && level.getBlockState(pos).is(FactoryCrane.RAIL.get()))) {
            var error = crane.assemble(level, pos);
            if (error != null) {
                player.displayClientMessage(error, true);
            } else {
                data.putLong("OppositeRail", pos.asLong());
                data.remove("Pickup");
                data.remove("RouteSaved");
                CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
                message(player, "select_pickup");
            }
            return InteractionResult.CONSUME;
        }

        BlockPos oppositeRail = BlockPos.of(data.getLong("OppositeRail"));
        var runway = crane.findRunway(level, oppositeRail);
        if (runway == null || (crane.visualRunway() != null && !runway.equals(crane.visualRunway()))) {
            data.remove("OppositeRail");
            data.remove("Pickup");
            data.remove("RouteSaved");
            CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
            message(player, "rail_invalid");
            return InteractionResult.CONSUME;
        }
        BlockPos pickup = data.contains("Pickup", Tag.TAG_LONG) ? BlockPos.of(data.getLong("Pickup")) : null;
        // Older consoles kept the pickup even after saving; the oldest had no RouteSaved flag.
        boolean saved = data.contains("RouteSaved") ? data.getBoolean("RouteSaved")
            : pickup != null && pickup.equals(crane.pickupPoint());
        boolean selectingPickup = pickup == null || saved;
        if (context.getClickedFace() != Direction.UP
            && !(selectingPickup && level.getBlockState(pos).is(FactoryCrane.PALLET.get()))) {
            message(player, "select_top");
            return InteractionResult.CONSUME;
        }
        if (selectingPickup) {
            // A covered pallet can be selected through the stack resting on that tile.
            for (var cursor = pos; runway.containsCargo(cursor) && !level.isEmptyBlock(cursor); cursor = cursor.below()) {
                if (level.getBlockState(cursor).is(FactoryCrane.PALLET.get())) {
                    pos = cursor;
                    break;
                }
            }
            var error = runway.containsCargo(pos) ? CraneControllerEntity.pickupError(level, pos)
                : Component.translatable("message.factorycrane.pickup_invalid");
            if (error == null) {
                data.putLong("Pickup", pos.asLong());
                data.putBoolean("RouteSaved", false);
                CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
                message(player, "select_dropoff");
            } else {
                player.displayClientMessage(error, true);
            }
        } else {
            var error = crane.program(level, oppositeRail, pickup, pos.above());
            if (error == null) {
                data.remove("Pickup");
                data.putBoolean("RouteSaved", true);
                CustomData.set(DataComponents.CUSTOM_DATA, stack, data);
                message(player, "route_ready");
            } else {
                player.displayClientMessage(error, true);
            }
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (!player.isShiftKeyDown()) return super.use(level, player, hand);
        return new InteractionResultHolder<>(dispatch(player, hand), player.getItemInHand(hand));
    }

    @SubscribeEvent
    public static void onEntityClick(PlayerInteractEvent.EntityInteractSpecific event) {
        var player = event.getEntity();
        if (player.isShiftKeyDown() && player.mayBuild() && event.getItemStack().is(FactoryCrane.CONSOLE.get())) {
            event.setCancellationResult(dispatch(player, event.getHand()));
            event.setCanceled(true);
        }
    }

    @Override
    public int getUseDuration(ItemStack stack, LivingEntity entity) {
        return Integer.MAX_VALUE;
    }

    private static InteractionResult dispatch(Player player, InteractionHand hand) {
        if (!player.mayBuild()) return InteractionResult.PASS;
        if (!player.isUsingItem()) {
            // Vanilla ends this use on button release, including when the dispatch attempt fails.
            player.startUsingItem(hand);
            if (player.level() instanceof ServerLevel server) {
                var data = player.getItemInHand(hand).getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
                var crane = boundController(server, data.copyTag());
                if (crane == null) message(player, "select_controller");
                else player.displayClientMessage(crane.requestTrip(server), true);
            }
        }
        return InteractionResult.sidedSuccess(player.level().isClientSide);
    }

    private static CraneControllerEntity boundController(ServerLevel level, CompoundTag data) {
        if (!data.contains("Controller", Tag.TAG_LONG)
            || !data.getString("Dimension").equals(level.dimension().location().toString())) return null;
        var pos = BlockPos.of(data.getLong("Controller"));
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof CraneControllerEntity crane ? crane : null;
    }

    private static void message(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.factorycrane." + key), true);
    }
}
