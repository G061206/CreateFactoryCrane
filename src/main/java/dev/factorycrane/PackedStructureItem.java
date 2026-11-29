package dev.factorycrane;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;

final class PackedStructureItem extends Item {
    PackedStructureItem(Properties properties) { super(properties); }

    static ItemStack pack(GluedCargo cargo) {
        var stack = new ItemStack(FactoryCrane.PACKED_STRUCTURE.get());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(cargo.write(false)));
        return stack;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        var player = context.getPlayer();
        if (player == null || !player.mayBuild()) return InteractionResult.PASS;
        if (!(context.getLevel() instanceof ServerLevel level)) return InteractionResult.SUCCESS;
        var stack = context.getItemInHand();
        var cargo = GluedCargo.read(stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(), level.registryAccess());
        if (cargo == null) return InteractionResult.FAIL;
        var hook = context.getClickedPos().above(1 - cargo.min().getY());
        for (var offset : cargo.blocks().keySet()) {
            var pos = hook.offset(offset);
            if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, context.getClickedFace(), stack)) return InteractionResult.FAIL;
        }
        if (!cargo.place(level, hook)) {
            player.displayClientMessage(Component.translatable("message.factorycrane.unpack_space"), true);
            return InteractionResult.FAIL;
        }
        stack.shrink(1);
        return InteractionResult.CONSUME;
    }
}
