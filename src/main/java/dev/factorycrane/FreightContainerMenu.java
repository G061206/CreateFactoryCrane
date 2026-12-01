package dev.factorycrane;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.item.ItemStack;

public final class FreightContainerMenu extends ChestMenu {
    private static final int PAGE_SIZE = 54;
    private final DataSlot page = addDataSlot(DataSlot.standalone());
    private final DataSlot pageCount = addDataSlot(DataSlot.standalone());

    FreightContainerMenu(int id, Inventory player) {
        this(id, player, new SimpleContainer(PAGE_SIZE));
    }

    FreightContainerMenu(int id, Inventory player, FreightContainerEntity storage) {
        this(id, player, new PageView(storage));
        pageCount.set(storage.getContainerSize() / PAGE_SIZE);
    }

    private FreightContainerMenu(int id, Inventory player, Container view) {
        super(FactoryCrane.FREIGHT_MENU.get(), id, player, view, PAGE_SIZE / 9);
        pageCount.set(1);
    }

    public int page() { return page.get(); }
    public int pageCount() { return pageCount.get(); }

    @Override public boolean clickMenuButton(Player player, int index) {
        if (!(getContainer() instanceof PageView view) || !stillValid(player)
            || index < 0 || index >= pageCount() || index == page()) return false;
        view.offset = index * PAGE_SIZE;
        page.set(index);
        broadcastFullState();
        return true;
    }

    // The server exposes one page per viewer. The client receives just those 54 slots.
    private static final class PageView implements Container {
        private final Container storage;
        private int offset;

        PageView(Container storage) { this.storage = storage; }
        @Override public int getContainerSize() { return PAGE_SIZE; }
        @Override public ItemStack getItem(int slot) { return storage.getItem(offset + slot); }
        @Override public ItemStack removeItem(int slot, int count) { return storage.removeItem(offset + slot, count); }
        @Override public ItemStack removeItemNoUpdate(int slot) { return storage.removeItemNoUpdate(offset + slot); }
        @Override public void setItem(int slot, ItemStack stack) { storage.setItem(offset + slot, stack); }
        @Override public void setChanged() { storage.setChanged(); }
        @Override public boolean stillValid(Player player) { return storage.stillValid(player); }

        @Override public boolean isEmpty() {
            for (int i = 0; i < PAGE_SIZE; i++)
                if (!getItem(i).isEmpty()) return false;
            return true;
        }

        @Override public void clearContent() {
            for (int i = 0; i < PAGE_SIZE; i++) setItem(i, ItemStack.EMPTY);
        }
    }
}
