package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

record CraneRoute(CraneRunway runway, BlockPos pickup, BlockPos landingCell, int cargoHeight, int palletRise) {
    CraneRoute(CraneRunway runway, BlockPos pickup, BlockPos landingCell, int cargoHeight) {
        this(runway, pickup, landingCell, cargoHeight, 0);
    }

    BlockPos selectedPickup() {
        return pickup.below(palletRise);
    }
    BlockPos dropoff() {
        return landingCell.above(cargoHeight - 1);
    }
    BlockPos next(BlockPos current, boolean returning) {
        BlockPos end = legEnd(current, returning);
        return current.offset(Integer.compare(end.getX(), current.getX()), Integer.compare(end.getY(), current.getY()),
            Integer.compare(end.getZ(), current.getZ()));
    }

    BlockPos legEnd(BlockPos current, boolean returning) {
        BlockPos target = returning ? pickup : dropoff();
        int dx = Integer.compare(target.getX(), current.getX());
        int dz = Integer.compare(target.getZ(), current.getZ());
        if (current.getY() < runway.base().getY() - 2 && (dx != 0 || dz != 0)) {
            return current.atY(runway.base().getY() - 2);
        }
        // Reverse the horizontal leg order so the empty hook retraces the cleared route.
        boolean zFirst = (runway.forward().getAxis() == Direction.Axis.Z) != returning;
        if (zFirst && dz != 0)
            return new BlockPos(current.getX(), current.getY(), target.getZ());
        if (dx != 0) return new BlockPos(target.getX(), current.getY(), current.getZ());
        if (dz != 0) return new BlockPos(current.getX(), current.getY(), target.getZ());
        return target;
    }
}
