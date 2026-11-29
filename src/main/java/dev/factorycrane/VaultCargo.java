package dev.factorycrane;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

// Bounds are relative to the clicked top block. Part data follows vanilla betweenClosed order.
public record VaultCargo(BlockPos min, BlockPos max, ListTag parts) implements CargoShape {
    private static final int MOVE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_MOVE_BY_PISTON;

    static VaultCargo inspect(ServerLevel level, BlockPos hook, boolean snapshot) {
        if (!(level.getBlockEntity(hook) instanceof ItemVaultBlockEntity selected) || !level.hasChunkAt(selected.getController()))
            return null;
        var root = selected.getControllerBE();
        if (root == null || !root.isController()) return null;
        int width = root.getWidth(), length = root.getHeight();
        if (width < 1 || width > root.getMaxWidth() || length < 1 || length > ItemVaultBlockEntity.getMaxLength(width)) return null;
        boolean alongX = root.getMainConnectionAxis() == Direction.Axis.X;
        BlockPos min = root.getBlockPos().subtract(hook);
        BlockPos max = min.offset((alongX ? length : width) - 1, width - 1, (alongX ? width : length) - 1);
        var vault = new VaultCargo(min, max, new ListTag());
        if (max.getY() != 0 || !vault.contains(BlockPos.ZERO)) return null;
        for (var pos : vault.cells(hook)) {
            if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof ItemVaultBlockEntity part)
                || !part.getController().equals(root.getBlockPos()) || part.getBlockState() != selected.getBlockState()) return null;
            if (snapshot) vault.parts.add(part.saveWithoutMetadata(level.registryAccess()));
        }
        return vault;
    }

    Iterable<BlockPos> cells(BlockPos hook) {
        return BlockPos.betweenClosed(hook.offset(min), hook.offset(max));
    }

    public boolean contains(BlockPos relative) {
        return relative.getX() >= min.getX() && relative.getX() <= max.getX()
            && relative.getY() >= min.getY() && relative.getY() <= max.getY()
            && relative.getZ() >= min.getZ() && relative.getZ() <= max.getZ();
    }

    public boolean clear(ServerLevel level, BlockPos top, BlockPos ignoreSource) {
        for (var pos : cells(top)) {
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos)) return false;
            if (ignoreSource != null && contains(pos.subtract(ignoreSource))) continue;
            if (!level.isEmptyBlock(pos)) return false;
        }
        return true;
    }

    boolean detach(ServerLevel level, BlockPos top, BlockState state) {
        int removed = 0;
        for (var pos : cells(top)) {
            var original = level.getBlockEntity(pos);
            level.removeBlockEntity(pos);
            if (!level.setBlock(pos, Blocks.AIR.defaultBlockState(), MOVE_FLAGS)) {
                original.clearRemoved();
                level.setBlockEntity(original);
                int i = 0;
                for (var previous : cells(top)) {
                    if (i == removed) break;
                    restorePart(level, top, previous, state, i++);
                }
                return false;
            }
            removed++;
        }
        return true;
    }

    private boolean restorePart(ServerLevel level, BlockPos top, BlockPos pos, BlockState state, int index) {
        if (!level.setBlock(pos, state, MOVE_FLAGS)) return false;
        var vault = (ItemVaultBlockEntity) level.getBlockEntity(pos);
        CompoundTag data = parts.getCompound(index).copy();
        data.remove("LastKnownPos");
        BlockPos origin = top.offset(min);
        if (!pos.equals(origin)) data.put("Controller", NbtUtils.writeBlockPos(origin));
        vault.loadWithComponents(data, level.registryAccess());
        return true;
    }

    boolean place(ServerLevel level, BlockPos top, BlockState state) {
        if (!clear(level, top, null)) return false;
        int placed = 0;
        for (var pos : cells(top)) {
            if (!restorePart(level, top, pos, state, placed)) {
                int i = 0;
                for (var previous : cells(top)) {
                    if (i++ == placed) break;
                    level.removeBlockEntity(previous);
                    level.setBlock(previous, Blocks.AIR.defaultBlockState(), MOVE_FLAGS);
                }
                return false;
            }
            placed++;
        }
        return true;
    }

    void notifyNeighbors(ServerLevel level, BlockPos top) {
        for (var pos : cells(top)) {
            var state = level.getBlockState(pos);
            level.updateNeighborsAt(pos, AllBlocks.ITEM_VAULT.get());
            level.updateNeighbourForOutputSignal(pos, AllBlocks.ITEM_VAULT.get());
            state.updateNeighbourShapes(level, pos, Block.UPDATE_ALL);
        }
    }

    void drop(ServerLevel level, BlockPos pos) {
        for (int i = 0; i < parts.size(); i++) {
            var inventory = new ItemStackHandler();
            inventory.deserializeNBT(level.registryAccess(), parts.getCompound(i).getCompound("Inventory"));
            for (int slot = 0; slot < inventory.getSlots(); slot++)
                Block.popResource(level, pos, inventory.getStackInSlot(slot));
        }
        var stack = new ItemStack(AllBlocks.ITEM_VAULT.get());
        for (int left = parts.size(); left > 0; left -= stack.getMaxStackSize())
            Block.popResource(level, pos, stack.copyWithCount(Math.min(left, stack.getMaxStackSize())));
    }

    CompoundTag write(boolean clientPacket) {
        var tag = new CompoundTag();
        tag.putLong("Min", min.asLong());
        tag.putLong("Max", max.asLong());
        if (!clientPacket) tag.put("Parts", parts);
        return tag;
    }

    static VaultCargo read(CompoundTag tag) {
        return new VaultCargo(BlockPos.of(tag.getLong("Min")), BlockPos.of(tag.getLong("Max")),
            tag.getList("Parts", Tag.TAG_COMPOUND));
    }
}
