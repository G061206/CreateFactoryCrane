package dev.factorycrane;

import java.util.Collection;
import java.util.List;

import com.simibubi.create.api.contraption.ContraptionType;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.TranslatingContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;

public final class CargoContraption extends TranslatingContraption {
    @Override public ContraptionType getType() { return FactoryCrane.CARGO_TYPE.get(); }

    @Override public boolean assemble(Level level, BlockPos controller) {
        if (!(level.getBlockEntity(controller) instanceof CraneControllerEntity crane) || crane.cargo().isAir())
            return false;
        anchor = controller;
        if (crane.gluedCargo() != null) {
            crane.gluedCargo().blocks().forEach(this::addCollider);
        } else if (crane.vaultCargo() != null) {
            for (var pos : BlockPos.betweenClosed(crane.vaultCargo().min(), crane.vaultCargo().max()))
                addCollider(pos.immutable(), crane.cargo());
        } else {
            addCollider(BlockPos.ZERO, crane.cargo());
        }
        var shape = crane.cargoShape();
        bounds = shape == null ? new AABB(BlockPos.ZERO)
            : new AABB(shape.min()).minmax(new AABB(shape.max()));
        return true;
    }

    private void addCollider(BlockPos offset, BlockState state) {
        blocks.put(offset, new StructureBlockInfo(offset, state, null));
    }

    // The controller already renders the cargo and owns the inventory and disassembly.
    @Override public RenderedBlocks getRenderedBlocks() {
        return new RenderedBlocks(pos -> Blocks.AIR.defaultBlockState(), List.of());
    }

    @Override public Collection<BlockEntity> getRenderedBEs() { return List.of(); }
    @Override public void addBlocksToWorld(Level level, StructureTransform transform) {}
}
