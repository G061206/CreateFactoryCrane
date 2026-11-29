package dev.factorycrane;

import com.simibubi.create.api.contraption.ContraptionType;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.TranslatingContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class BridgeContraption extends TranslatingContraption {
    private static final double RAIL_OFFSET_Y = -.5;
    @Override public ContraptionType getType() { return FactoryCrane.BRIDGE_TYPE.get(); }

    public static Direction across(CraneRunway runway) {
        var cross = runway.forward().getClockWise();
        return runway.span() > 0 ? cross : cross.getOpposite();
    }

    public static Vec3 origin(CraneRunway runway, Vec3 hook) {
        var base = runway.base();
        boolean runsAlongX = runway.forward().getAxis() == Direction.Axis.X;
        return new Vec3(runsAlongX ? hook.x : base.getX(), base.getY() + RAIL_OFFSET_Y, runsAlongX ? base.getZ() : hook.z);
    }

    // Inner segments fill the span between the trucks. The trucks themselves straddle the guide rails.
    static boolean beamClear(Level level, CraneRunway runway, double from, double to) {
        var cross = across(runway);
        var forward = runway.forward();
        int span = Math.abs(runway.span());
        BlockPos first = runway.base().relative(cross);
        var segment = segment(cross, 1, span).getCollisionShape(level, first).bounds();
        var swept = segment.move(first.getX() + from * forward.getStepX(), first.getY() + RAIL_OFFSET_Y,
                first.getZ() + from * forward.getStepZ())
            .expandTowards((span - 2) * cross.getStepX(), 0, (span - 2) * cross.getStepZ())
            .expandTowards((to - from) * forward.getStepX(), 0, (to - from) * forward.getStepZ());
        return !level.getBlockCollisions(null, swept).iterator().hasNext();
    }

    public static BlockState segment(Direction cross, int index, int span) {
        if (index == 0 || index == span)
            return FactoryCrane.BRIDGE_END.get().defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,
                index == 0 ? cross : cross.getOpposite());
        return FactoryCrane.RAIL.get().defaultBlockState().setValue(RunwayRailBlock.AXIS, cross.getAxis());
    }

    @Override public boolean assemble(Level level, BlockPos controller) {
        if (!(level.getBlockEntity(controller) instanceof CraneControllerEntity crane)) return false;
        var runway = crane.visualRunway();
        if (runway == null) return false;
        anchor = controller;
        int span = Math.abs(runway.span());
        var cross = across(runway);
        for (int i = 0; i <= span; i++) {
            var pos = BlockPos.ZERO.relative(cross, i);
            blocks.put(pos, new StructureBlockInfo(pos, segment(cross, i, span), null));
        }
        bounds = new AABB(BlockPos.ZERO).minmax(new AABB(BlockPos.ZERO.relative(cross, span))).expandTowards(0, .125, 0);
        return true;
    }

    boolean matches(CraneRunway runway) {
        var first = blocks.get(BlockPos.ZERO);
        return first != null && blocks.size() == Math.abs(runway.span()) + 1
            && first.state() == segment(across(runway), 0, Math.abs(runway.span()));
    }

    // These blocks are supplied by the controller. Disassembly must not place free rails in the world.
    @Override public void addBlocksToWorld(Level world, StructureTransform transform) {}
}
