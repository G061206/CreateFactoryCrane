package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

record CraneRoute(CraneRunway runway, BlockPos pickup, BlockPos landingCell, int cargoHeight, int palletRise,
                  float headDrop, int travelDepth) {
    static final int DEFAULT_TRAVEL_DEPTH = 2;

    CraneRoute(CraneRunway runway, BlockPos pickup, BlockPos landingCell, int cargoHeight) {
        this(runway, pickup, landingCell, cargoHeight, 0, 0);
    }

    CraneRoute(CraneRunway runway, BlockPos pickup, BlockPos landingCell, int cargoHeight, int palletRise, float headDrop) {
        this(runway, pickup, landingCell, cargoHeight, palletRise, headDrop, DEFAULT_TRAVEL_DEPTH);
    }

    // The trajectory follows the highest cargo for bridge clearance. The shoe follows
    // the highest carried surface in the selected column, which can be much lower.
    CraneRoute withPalletContact(Level level, BlockPos loadTop, GluedCargo cargo) {
        if (palletRise == 0) return this;
        float drop = palletRise;
        for (int depth = 0; depth <= palletRise; depth++) {
            var pos = loadTop.below(depth);
            var state = cargo == null ? level.getBlockState(pos) : cargo.blocks().get(BlockPos.ZERO.below(depth));
            if (state == null || state.isAir()) continue;
            var shape = state.getShape(level, pos);
            double height = shape.isEmpty() ? 1 : Math.clamp(shape.max(Direction.Axis.Y), 0, 1);
            drop = depth + (float) (1 - height);
            break;
        }
        return new CraneRoute(runway, pickup, landingCell, cargoHeight, palletRise, drop, travelDepth);
    }

    CraneRoute lowerForHeadroom() {
        int depth = Math.min(4, runway.base().getY() - Math.max(pickup.getY(), dropoff().getY()));
        return depth <= travelDepth ? this : new CraneRoute(runway, pickup, landingCell, cargoHeight, palletRise, headDrop, depth);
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
        int travelY = runway.base().getY() - travelDepth;
        if (current.getY() < travelY && (dx != 0 || dz != 0)) {
            return current.atY(travelY);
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
