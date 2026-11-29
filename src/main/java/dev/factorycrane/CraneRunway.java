package dev.factorycrane;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public record CraneRunway(BlockPos base, Direction forward, int span) {
    public static final int RANGE = 32;
    private static final int MAX_SPAN = 64;
    private static final int LIFT = 16;

    static CraneRunway fromOtherRail(BlockPos base, Direction forward, BlockPos opposite) {
        Direction cross = forward.getClockWise();
        int span = distance(base, opposite, cross);
        if (base.getY() != opposite.getY() || distance(base, opposite, forward) != 0
            || !validSpan(span)) return null;
        return new CraneRunway(base.immutable(), forward, span);
    }

    static boolean validSpan(int span) {
        int width = Math.abs(span);
        return width >= 2 && width <= MAX_SPAN;
    }

    boolean containsCargo(BlockPos position) {
        int cross = distance(base, position, forward.getClockWise());
        int along = lengthAt(position);
        int depth = base.getY() - position.getY();
        return along >= 0 && along < RANGE && depth >= 3 && depth <= LIFT
            && cross > Math.min(0, span) && cross < Math.max(0, span);
    }

    int lengthAt(BlockPos position) {
        return distance(base, position, forward);
    }

    public BlockPos at(int along, int across) {
        return base.relative(forward, along).relative(forward.getClockWise(), across);
    }

    public BlockPos bridgeStart(BlockPos position) {
        return at(lengthAt(position), 0);
    }

    public BlockPos bridgeEnd(BlockPos position) {
        return at(lengthAt(position), span);
    }

    public BlockPos farCorner() {
        return at(RANGE - 1, span);
    }

    private static int distance(BlockPos from, BlockPos to, Direction direction) {
        return (to.getX() - from.getX()) * direction.getStepX()
            + (to.getZ() - from.getZ()) * direction.getStepZ();
    }
}
