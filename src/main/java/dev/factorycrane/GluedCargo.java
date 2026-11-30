package dev.factorycrane;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import org.apache.commons.lang3.tuple.Pair;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.StructureTransform;
import com.simibubi.create.content.contraptions.bearing.WindmillBearingBlockEntity;
import com.simibubi.create.content.contraptions.data.ContraptionPickupLimiting;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.contraptions.pulley.PulleyContraption;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;

public final class GluedCargo implements CargoShape {
    private final Map<BlockPos, BlockState> blocks;
    private final BlockPos min, max;
    private CompoundTag visual;
    private CompoundTag structure;
    private Selection selection;
    private final int palletRise;

    private GluedCargo(Map<BlockPos, BlockState> blocks, CompoundTag visual, int palletRise) {
        this.blocks = Map.copyOf(blocks);
        this.visual = visual;
        this.palletRise = palletRise;
        this.min = blocks.keySet().stream().reduce(BlockPos.ZERO, BlockPos::min);
        this.max = blocks.keySet().stream().reduce(BlockPos.ZERO, BlockPos::max);
    }

    static boolean hasGlue(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || level.isEmptyBlock(pos)) return false;
        for (var glue : level.getEntitiesOfClass(SuperGlueEntity.class, new AABB(pos).inflate(16))) {
            if (!glue.contains(pos)) continue;
            for (Direction direction : Direction.values()) {
                var neighbor = pos.relative(direction);
                if (glue.contains(neighbor) && (!level.hasChunkAt(neighbor) || !level.isEmptyBlock(neighbor))) return true;
            }
        }
        return false;
    }

    static GluedCargo inspect(ServerLevel level, BlockPos hook) {
        boolean pallet = level.getBlockState(hook).is(FactoryCrane.PALLET.get());
        Selection selection = pallet ? new PalletSelection() : new Selection();
        try {
            if (!selection.searchMovedStructure(level, hook, null)) return null;
        } catch (AssemblyException e) {
            return null;
        }
        var parts = selection.getBlocks();
        if (!parts.containsKey(BlockPos.ZERO) || (!pallet && parts.size() < 2)) return null;
        int top = parts.keySet().stream().mapToInt(BlockPos::getY).max().orElseThrow();
        if (!pallet && top != 0) return null;
        var states = new HashMap<BlockPos, BlockState>();
        parts.forEach((offset, info) -> states.put(offset.below(top), info.state()));
        var cargo = new GluedCargo(states, null, top);
        cargo.selection = selection;
        return cargo;
    }

    // Run Create's connectivity search without mounting inventories or starting movement actors.
    // Only capture block entity data once the crane has checked the whole trip.
    static class Selection extends PulleyContraption {
        private final Set<SuperGlueEntity> foundGlue = new HashSet<>();
        private final Set<BlockPos> checkedContainers = new HashSet<>();
        @Override protected boolean isAnchoringBlockAt(BlockPos pos) { return false; }
        @Override public boolean canBeStabilized(Direction facing, BlockPos localPos) { return false; }
        @Override protected boolean movementAllowed(BlockState state, Level world, BlockPos pos) {
            return state.getBlock() instanceof FreightContainerBlock || super.movementAllowed(state, world, pos);
        }

        @Override protected boolean addToInitialFrontier(Level world, BlockPos pos, Direction direction, Queue<BlockPos> frontier) {
            if (frontier.isEmpty()) frontier.add(pos);
            return true;
        }

        @Override
        protected boolean moveBlock(Level world, Direction forced, Queue<BlockPos> frontier, Set<BlockPos> visited)
                throws AssemblyException {
            BlockPos next = frontier.peek();
            if (next != null && world.isLoaded(next) && !world.isEmptyBlock(next)) {
                var state = world.getBlockState(next);
                if (state.getBlock() instanceof FreightContainerBlock container) {
                    var origin = FreightContainerBlock.origin(next, state);
                    if (checkedContainers.add(origin)) {
                        for (var part : container.parts(origin, state)) {
                            if (!world.hasChunkAt(part.pos()) || world.getBlockState(part.pos()) != part.state()) return false;
                            if (!visited.contains(part.pos())) frontier.add(part.pos());
                        }
                        if (!(world.getBlockEntity(origin) instanceof FreightContainerEntity)) return false;
                    }
                }
                if (world.getBlockEntity(next) instanceof WindmillBearingBlockEntity windmill && windmill.isRunning()) return false;
                for (var direction : Direction.values()) {
                    var adjacent = next.relative(direction);
                    if (!world.isLoaded(adjacent)) {
                        if (SuperGlueEntity.isGlued(world, next, direction, foundGlue)) return false;
                        continue;
                    }
                    var neighbor = world.getBlockState(adjacent);
                    if (!neighbor.isAir() && !movementAllowed(neighbor, world, adjacent)
                        && SuperGlueEntity.isGlued(world, next, direction, foundGlue)) return false;
                }
            }
            return super.moveBlock(world, forced, frontier, visited);
        }

        @Override protected Pair<StructureBlockInfo, BlockEntity> capture(Level world, BlockPos pos) {
            return Pair.of(new StructureBlockInfo(pos, world.getBlockState(pos), null), null);
        }
        @Override protected void addBlock(Level level, BlockPos pos, Pair<StructureBlockInfo, BlockEntity> pair) {
            BlockPos offset = pos.subtract(anchor);
            blocks.put(offset, new StructureBlockInfo(offset, pair.getKey().state(), null));
        }
        void snapshot(ServerLevel level) {
            var offsets = List.copyOf(blocks.keySet());
            blocks.clear();
            for (var offset : offsets) {
                var pos = anchor.offset(offset);
                super.addBlock(level, pos, super.capture(level, pos));
            }
            actors.clear(); // This is suspended cargo; it does not operate as a moving machine.
            getStorage().initialize();
        }
    }

    boolean detach(ServerLevel level) {
        selection.snapshot(level);
        if (ContraptionPickupLimiting.isTooLargeForPickup(selection.writeNBT(level.registryAccess(), false))) return false;
        selection.removeBlocksFromWorld(level, BlockPos.ZERO);
        structure = selection.writeNBT(level.registryAccess(), false);
        selection = null;
        return true;
    }

    public Map<BlockPos, BlockState> blocks() { return blocks; }
    int palletRise() { return palletRise; }
    public BlockPos min() { return min; }
    public BlockPos max() { return max; }
    public boolean contains(BlockPos offset) { return blocks.containsKey(offset); }

    public boolean clear(ServerLevel level, BlockPos hook, BlockPos ignoreSource) {
        var pos = new BlockPos.MutableBlockPos();
        for (var offset : blocks.keySet()) {
            pos.setWithOffset(hook, offset);
            if (!level.isInWorldBounds(pos) || !level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)) return false;
            if (ignoreSource != null && contains(pos.subtract(ignoreSource))) continue;
            if (!level.isEmptyBlock(pos)) return false;
        }
        return true;
    }

    boolean place(ServerLevel level, BlockPos hook) {
        if (structure == null || !clear(level, hook, null)) return false;
        var contraption = new PulleyContraption();
        contraption.readNBT(level, structure.copy(), false);
        contraption.addBlocksToWorld(level, new StructureTransform(hook.below(palletRise), 0, 0, 0));
        return true;
    }

    private static CompoundTag encodeVisual(Map<BlockPos, BlockState> blocks) {
        var tag = new CompoundTag();
        var palette = new ListTag();
        var ids = new HashMap<BlockState, Integer>();
        long[] positions = new long[blocks.size()];
        int[] states = new int[positions.length];
        int i = 0;
        for (var part : blocks.entrySet()) {
            positions[i] = part.getKey().asLong();
            states[i++] = ids.computeIfAbsent(part.getValue(), state -> {
                palette.add(NbtUtils.writeBlockState(state));
                return palette.size() - 1;
            });
        }
        tag.put("Palette", palette);
        tag.putLongArray("Positions", positions);
        tag.putIntArray("States", states);
        return tag;
    }

    CompoundTag write(boolean clientPacket) {
        var tag = new CompoundTag();
        if (visual == null) visual = encodeVisual(blocks);
        tag.put("Visual", visual);
        if (palletRise > 0) tag.putInt("PalletRise", palletRise);
        if (!clientPacket) tag.put("Structure", structure);
        return tag;
    }

    static GluedCargo read(CompoundTag tag, HolderLookup.Provider registries) {
        var visual = tag.getCompound("Visual");
        var palette = new ArrayList<BlockState>();
        var lookup = registries.lookupOrThrow(Registries.BLOCK);
        for (var entry : visual.getList("Palette", Tag.TAG_COMPOUND))
            palette.add(NbtUtils.readBlockState(lookup, (CompoundTag) entry));
        var positions = visual.getLongArray("Positions");
        var states = visual.getIntArray("States");
        if (positions.length != states.length || positions.length == 0) return null;
        var blocks = new HashMap<BlockPos, BlockState>();
        for (int i = 0; i < positions.length; i++) {
            if (states[i] < 0 || states[i] >= palette.size()) return null;
            blocks.put(BlockPos.of(positions[i]), palette.get(states[i]));
        }
        var cargo = new GluedCargo(blocks, visual, tag.getInt("PalletRise"));
        if (tag.contains("Structure", Tag.TAG_COMPOUND)) cargo.structure = tag.getCompound("Structure");
        return cargo;
    }
}
