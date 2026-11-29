package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.item.ItemStack;

public final class CraneMenu extends AbstractContainerMenu {
    public static final int START_TRIP = 0;
    public static final int TIMER_OFF = 1;
    public static final int TIMER_INTERVAL_BASE = 2;
    private final BlockPos controller;
    private final ContainerLevelAccess access;

    CraneMenu(int id, Inventory inventory, BlockPos controller) {
        super(FactoryCrane.CRANE_MENU.get(), id);
        this.controller = controller.immutable();
        this.access = ContainerLevelAccess.create(inventory.player.level(), this.controller);
    }

    public BlockPos controller() {
        return controller;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, FactoryCrane.CONTROLLER.get());
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (!(player instanceof ServerPlayer serverPlayer)
            || !player.mayBuild() || !stillValid(player)) return false;
        var level = serverPlayer.serverLevel();
        if (!(level.getBlockEntity(controller) instanceof CraneControllerEntity crane)) return false;
        if (button == TIMER_OFF) {
            crane.setTimer(level, 0);
            return true;
        }
        if (button > TIMER_INTERVAL_BASE && button <= TIMER_INTERVAL_BASE + CraneControllerEntity.MAX_INTERVAL_SECONDS) {
            crane.setTimer(level, button - TIMER_INTERVAL_BASE);
            return true;
        }
        if (button != START_TRIP) return false;
        boolean wasIdle = !crane.isWorking();
        var result = crane.requestTrip(level);
        if (wasIdle && crane.isWorking()) serverPlayer.closeContainer();
        player.displayClientMessage(result, true);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }
}
