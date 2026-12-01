package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

final class FreightContainerEntity extends BaseContainerBlockEntity {
    private static final int VANILLA_COMPONENT_LIMIT = 256;
    private NonNullList<ItemStack> items;

    FreightContainerEntity(BlockPos pos, BlockState state) {
        super(FactoryCrane.FREIGHT_INVENTORY.get(), pos, state);
        items = NonNullList.withSize(((FreightContainerBlock) state.getBlock()).slots(state), ItemStack.EMPTY);
    }

    @Override public int getContainerSize() { return items.size(); }
    @Override protected NonNullList<ItemStack> getItems() { return items; }
    @Override protected void setItems(NonNullList<ItemStack> items) { this.items = items; }
    @Override protected Component getDefaultName() { return getBlockState().getBlock().getName(); }

    @Override protected AbstractContainerMenu createMenu(int id, Inventory player) {
        return getContainerSize() == 54 ? ChestMenu.sixRows(id, player, this) : new FreightContainerMenu(id, player, this);
    }

    @Override public boolean stillValid(Player player) {
        if (super.stillValid(player)) return true;
        if (level == null || level.getBlockEntity(worldPosition) != this) return false;
        var state = getBlockState();
        var block = (FreightContainerBlock) state.getBlock();
        for (var part : block.parts(worldPosition, state))
            if (player.distanceToSqr(Vec3.atCenterOf(part.pos())) <= 64) return true;
        return false;
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items = NonNullList.withSize(getContainerSize(), ItemStack.EMPTY);
        var stored = tag.getList("Items", Tag.TAG_COMPOUND);
        for (int i = 0; i < stored.size(); i++) {
            var entry = stored.getCompound(i);
            // Existing worlds used unsigned byte slots. Int slots cover the full inventory.
            int slot = entry.contains("Slot", Tag.TAG_BYTE) ? Byte.toUnsignedInt(entry.getByte("Slot")) : entry.getInt("Slot");
            if (slot >= 0 && slot < items.size()) items.set(slot, ItemStack.parseOptional(registries, entry));
        }
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        var stored = new ListTag();
        for (int slot = 0; slot < items.size(); slot++) {
            var stack = items.get(slot);
            if (stack.isEmpty()) continue;
            var entry = (CompoundTag) stack.save(registries);
            entry.putInt("Slot", slot);
            stored.add(entry);
        }
        tag.put("Items", stored);
    }

    // Large inventories stay in block-entity NBT on copied block items.
    @Override protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        if (getContainerSize() <= VANILLA_COMPONENT_LIMIT) super.collectImplicitComponents(builder);
    }

    @Override public void removeComponentsFromTag(CompoundTag tag) {
        if (getContainerSize() <= VANILLA_COMPONENT_LIMIT) super.removeComponentsFromTag(tag);
    }

    @Override protected void applyImplicitComponents(DataComponentInput input) {
        if (getContainerSize() <= VANILLA_COMPONENT_LIMIT || input.get(DataComponents.CONTAINER) != null) {
            super.applyImplicitComponents(input);
        } else if (input.get(DataComponents.CUSTOM_NAME) != null || input.get(DataComponents.LOCK) != null) {
            var stored = items;
            items = NonNullList.withSize(stored.size(), ItemStack.EMPTY);
            try {
                super.applyImplicitComponents(input);
            } finally {
                items = stored;
            }
        }
    }
}
