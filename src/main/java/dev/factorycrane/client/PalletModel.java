package dev.factorycrane.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import dev.factorycrane.FactoryCrane;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

final class PalletModel extends BakedModelWrapper<BakedModel> {
    private static final ModelProperty<Integer> CONNECTIONS = new ModelProperty<>();
    private static final ModelData[] DATA = new ModelData[16];
    private final List<List<BakedQuad>> variants = new ArrayList<>(16);

    static {
        for (int mask = 0; mask < DATA.length; mask++)
            DATA[mask] = ModelData.builder().with(CONNECTIONS, mask).build();
    }

    PalletModel(BakedModel model, BlockState state) {
        super(model);
        var random = RandomSource.create(0);
        // The model groups each metal strip by its outward cullface. Keep exposed strips
        // with the deck quads so an unrelated solid neighbour cannot hide the top trim.
        for (int mask = 0; mask < DATA.length; mask++) {
            var quads = new ArrayList<>(model.getQuads(state, null, random));
            for (var direction : Direction.Plane.HORIZONTAL)
                if ((mask & bit(direction)) == 0) quads.addAll(model.getQuads(state, direction, random));
            for (var corner : model.getQuads(state, Direction.UP, random)) {
                // Corner trim occupies its own square and is drawn once if either edge is exposed.
                var vertices = corner.getVertices();
                var x = Float.intBitsToFloat(vertices[0]);
                var z = Float.intBitsToFloat(vertices[2]);
                int edges = bit(x < .5f ? Direction.WEST : Direction.EAST)
                    | bit(z < .5f ? Direction.NORTH : Direction.SOUTH);
                if ((mask & edges) != edges) quads.add(corner);
            }
            variants.add(List.copyOf(quads));
        }
    }

    private static int bit(Direction direction) { return 1 << direction.get2DDataValue(); }

    static ModelData connections(BlockPos pos, Function<BlockPos, BlockState> states) {
        int mask = 0;
        for (var direction : Direction.Plane.HORIZONTAL) {
            var neighbor = states.apply(pos.relative(direction));
            if (neighbor != null && neighbor.is(FactoryCrane.PALLET.get())) mask |= bit(direction);
        }
        return DATA[mask];
    }

    @Override public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
        return connections(pos, level::getBlockState);
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType type) {
        if (side != null) return List.of();
        var mask = data.get(CONNECTIONS);
        return variants.get(mask == null ? 0 : mask);
    }
}
