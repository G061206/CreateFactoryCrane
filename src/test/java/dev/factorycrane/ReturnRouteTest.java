package dev.factorycrane;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public final class ReturnRouteTest {
    public static void main(String[] args) {
        var base = new BlockPos(0, 80, 0);
        for (Direction forward : Direction.Plane.HORIZONTAL) {
            for (int side : new int[] {-1, 1}) {
                var runway = new CraneRunway(base, forward, side * 5);
                var pickup = runway.at(1, side).below(4);
                var landing = runway.at(5, side * 4).below(4);
                var oldReturnCorner = runway.at(3, side * 4).below(2);
                for (int height : new int[] {1, 2}) {
                    var standard = new CraneRoute(runway, pickup, landing, height);
                    var lower = standard.lowerForHeadroom();
                    if (lower.travelDepth() != (height == 1 ? 4 : 3))
                        throw new AssertionError("Travel height crosses a loading station: " + lower);
                    for (var route : List.of(standard, lower)) {
                        var outbound = trace(route, false);
                        var inbound = trace(route, true);
                        if (!inbound.equals(outbound.reversed()) || inbound.contains(oldReturnCorner))
                            throw new AssertionError("Unexpected return path for " + route + ": " + inbound);
                    }
                }
            }
        }
    }

    private static List<BlockPos> trace(CraneRoute route, boolean returning) {
        var path = new ArrayList<BlockPos>();
        BlockPos pos = returning ? route.dropoff() : route.pickup();
        BlockPos end = returning ? route.pickup() : route.dropoff();
        path.add(pos);
        while (!pos.equals(end)) {
            var next = route.next(pos, returning);
            if (pos.distManhattan(next) != 1 || path.contains(next)) throw new AssertionError(path);
            path.add(next);
            pos = next;
        }
        return path;
    }
}
