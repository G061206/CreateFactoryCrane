package dev.factorycrane;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.IControlContraption;
import com.simibubi.create.content.logistics.vault.ItemVaultBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ChunkPos;
import java.util.UUID;

public final class CraneControllerEntity extends KineticBlockEntity implements IControlContraption {
    private static final TagKey<Block> LIFTABLE = TagKey.create(Registries.BLOCK,
        ResourceLocation.fromNamespaceAndPath(FactoryCrane.ID, "liftable_blocks"));
    private CraneRoute route;
    private ParkedBridge parked;
    private BlockPos position;
    private BlockState cargo = Blocks.AIR.defaultBlockState();
    private CompoundTag cargoData;
    private VaultCargo vaultCargo;
    private GluedCargo gluedCargo;
    private boolean returning;
    private boolean lastSignal;
    public static final int MAX_INTERVAL_SECONDS = 3600;
    public static final int DEFAULT_INTERVAL_SECONDS = 60;
    private int intervalSeconds = DEFAULT_INTERVAL_SECONDS;
    private long firstDepartureTick = -1;
    private float stepProgress;
    private Motion motion;
    private UUID bridgeId;
    private ControlledContraptionEntity bridge;
    private UUID cargoEntityId;
    private ControlledContraptionEntity cargoEntity;

    private record ParkedBridge(CraneRunway runway, int lastRail) {
        Vec3 hook() {
            var first = runway.base().below(2);
            var last = runway.at(lastRail, runway.span()).below(2);
            return Vec3.atLowerCornerOf(first).lerp(Vec3.atLowerCornerOf(last), .5);
        }
    }

    // A straight run ends at a turn or station. Progress and rate are measured in blocks.
    private record Motion(BlockPos from, BlockPos to, float progress, float rate, long tick) {
        float distance(long now, float partialTick) {
            return Mth.clamp(progress + rate * Math.max(0, (now - tick) + partialTick), 0, from.distManhattan(to));
        }
    }

    public CraneControllerEntity(BlockPos pos, BlockState state) {
        super(FactoryCrane.CRANE.get(), pos, state);
    }

    Direction shaftFace() {
        return getBlockState().getValue(CraneControllerBlock.SHAFT_FACE);
    }

    CraneRunway findRunway(ServerLevel level, BlockPos opposite) {
        if (!level.hasChunkAt(opposite)) return null;
        BlockState rail = level.getBlockState(opposite);
        if (!rail.is(FactoryCrane.RAIL.get())) return null;

        Direction.Axis axis = rail.getValue(RunwayRailBlock.AXIS);
        Direction shaft = shaftFace();
        if (shaft.getAxis() == axis && isRail(level, worldPosition.relative(shaft), axis)) return null;

        // Prefer the old direction when both ends connect or the near rail is still being built.
        Direction forward = shaft.getAxis() == axis ? shaft.getOpposite() : Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
        if (!isRail(level, worldPosition.relative(forward), axis)) {
            Direction reverse = forward.getOpposite();
            if (isRail(level, worldPosition.relative(reverse), axis)
                || (shaft.getAxis() != axis && isRail(level, opposite.relative(reverse), axis)))
                forward = reverse;
        }
        return CraneRunway.fromOtherRail(worldPosition, forward, opposite);
    }

    Component assemble(ServerLevel level, BlockPos opposite) {
        if (isWorking()) return message("busy");
        var runway = findRunway(level, opposite);
        if (runway == null || !isRail(level, runway.at(1, 0), runway.forward().getAxis()))
            return message("rail_invalid");

        Direction.Axis axis = runway.forward().getAxis();
        int last = 0;
        while (last + 1 < CraneRunway.RANGE && isRail(level, runway.at(last + 1, 0), axis)
            && isRail(level, runway.at(last + 1, runway.span()), axis)) {
            last++;
        }
        if (!BridgeContraption.beamClear(level, runway, last * .5, last * .5))
            return Component.translatable("message.factorycrane.guideway_invalid", runway.at(last / 2, 0).toShortString());
        if (route != null && !runway.equals(route.runway())) {
            route = null;
            position = null;
        }
        parked = new ParkedBridge(runway, last);
        motion = null;
        stepProgress = 0;
        sync();
        return null;
    }

    Component program(ServerLevel level, BlockPos opposite, BlockPos pickup, BlockPos dropoff) {
        if (isWorking()) return message("busy");
        var runway = findRunway(level, opposite);
        if (runway == null || (parked != null && !runway.equals(parked.runway())) || pickup.equals(dropoff)
            || !runway.containsCargo(pickup) || !runway.containsCargo(dropoff)
            || !isClear(level, dropoff)) {
            return message("route_invalid");
        }
        var load = inspectPickup(level, pickup, false);
        var error = pickupError(load);
        if (error != null) return error;
        int end = Math.max(runway.lengthAt(pickup), runway.lengthAt(dropoff));
        for (int along = 0; along <= end; along++) {
            if (!hasGuideway(level, runway, Math.max(0, along - 1), along)) {
                return Component.translatable("message.factorycrane.guideway_invalid",
                    runway.at(along, 0).toShortString());
            }
        }
        var planned = load.route(level, runway, pickup, dropoff);
        if (!load.fits(level, planned)) return load.spaceError();
        route = planned;
        parked = null;
        position = route.pickup();
        stepProgress = 0;
        motion = null;
        sync();
        return null;
    }

    Component requestTrip(ServerLevel level) {
        if (route == null) return message("not_programmed");
        if (isWorking()) return message("busy");
        if (!isClear(level, route.landingCell())) return message("dropoff_busy");
        if (getSpeed() == 0) return Component.translatable("message.factorycrane.no_power",
            Component.translatable("direction.factorycrane." + shaftFace().getName()));
        var selected = route.selectedPickup();
        var pickup = inspectPickup(level, selected, true);
        var error = pickupError(pickup);
        if (error != null) return error;
        var load = level.getBlockState(selected);
        var shape = pickup.shape();
        var trip = pickup.route(level, route.runway(), selected, route.landingCell());
        if (!pickup.fits(level, trip)) return pickup.spaceError();
        var lower = trip.lowerForHeadroom();
        error = checkTripClearance(level, lower, shape);
        if (error == null) trip = lower;
        else if (lower != trip) error = checkTripClearance(level, trip, shape);
        if (error != null) return error;

        if (shape instanceof GluedCargo structure) {
            if (!structure.detach(level)) return message("structure_large");
            gluedCargo = structure;
            cargo = load;
        } else if (shape instanceof VaultCargo vault) {
            if (!vault.detach(level, trip.pickup(), load)) return message("pickup_invalid");
            vaultCargo = vault;
            cargo = load;
        } else if (!takeSingleBlock(level, selected, load)) {
            return message("pickup_invalid");
        }
        route = trip;
        parked = null;
        position = route.pickup();
        stepProgress = 0;
        sync();
        updateCargoEntity();
        if (vaultCargo != null) vaultCargo.notifyNeighbors(level, position);
        return message("started");
    }

    private Component checkTripClearance(ServerLevel level, CraneRoute trip, CargoShape shape) {
        var clearance = new PathClearance(level, trip, shape, trip.pickup());
        if (!clearance.canMoveTo(trip.pickup(), true)) return message("path_blocked");
        BlockPos destination = trip.dropoff();
        for (BlockPos cursor = trip.pickup(); !cursor.equals(destination); ) {
            cursor = trip.next(cursor, false);
            if (!clearance.canMoveTo(cursor, false))
                return Component.translatable("message.factorycrane.path_blocked_at", cursor.toShortString());
        }
        return null;
    }

    private boolean takeSingleBlock(ServerLevel level, BlockPos selected, BlockState load) {
        cargo = load;
        var storage = level.getBlockEntity(selected);
        if (storage != null) {
            cargoData = storage.saveWithoutMetadata(level.registryAccess());
            // Detach before onRemove so the container cannot spill the inventory we are carrying.
            level.removeBlockEntity(selected);
        }
        if (!level.setBlock(selected, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)) {
            if (storage != null) {
                storage.clearRemoved();
                level.setBlockEntity(storage);
            }
            cargo = Blocks.AIR.defaultBlockState();
            cargoData = null;
            return false;
        }
        return true;
    }

    @Override
    public float calculateStressApplied() {
        lastStressApplied = 4;
        return lastStressApplied;
    }

    @Override
    public void tick() {
        super.tick();
        if (level != null && level.isClientSide) {
            updateBridge();
            updateCargoEntity();
            dev.factorycrane.client.CraneRunningSound.update(this);
            return;
        }
        if (!(level instanceof ServerLevel server)) return;
        tickTrip(server);
        if (!isRemoved()) {
            updateBridge();
            updateCargoEntity();
        }
    }

    private void tickTrip(ServerLevel server) {
        // Older saves tracked the top of the load but did not store the shoe's contact height.
        if (route != null && route.headDrop() < 0) {
            var reference = gluedCargo != null ? position : returning ? route.dropoff() : route.pickup();
            if (server.hasChunkAt(reference)) {
                route = route.withPalletContact(server, reference, gluedCargo);
                sync();
            }
        }
        boolean signal = server.hasNeighborSignal(worldPosition);
        boolean pulse = signal && !lastSignal;
        if (signal != lastSignal) {
            lastSignal = signal;
            setChanged();
        }
        long now = server.getGameTime();
        boolean scheduled = timerEnabled() && !isWorking() && now >= firstDepartureTick
            && (now - firstDepartureTick) % (20L * intervalSeconds) == 0;
        if ((pulse || scheduled) && route != null && !isWorking()) requestTrip(server);

        if (route == null || !isWorking()) return;
        float rate = Math.min(1, Math.abs(getSpeed()) / 160f);

        BlockPos target = returning ? route.pickup() : route.dropoff();
        var clearance = new PathClearance(server, route, cargoShape(), null);
        if (position.equals(target)) {
            if (rate == 0) return;
            stepProgress += rate;
            setChanged();
            if (stepProgress < 1) return;
            stepProgress = 0;
            motion = null;
            if (returning) {
                returning = false;
                if (timerEnabled()) firstDepartureTick = now + 20L * intervalSeconds;
                sync();
            } else if (clearance.canMoveTo(target, false) && (gluedCargo != null || cargo.canSurvive(server, target))
                       && unload(server, target)) {
                returning = true;
                sync();
            }
            return;
        }
        BlockPos next = route.next(position, returning);
        // The empty hook starts above the block it just dropped off.
        if (rate > 0 && (!clearance.canMoveTo(position, returning && position.equals(route.dropoff()))
            || !clearance.canMoveTo(next, returning && next.equals(route.pickup())))) {
            rate = 0;
        }
        BlockPos end = route.legEnd(position, returning);
        float remaining = position.distManhattan(end) - stepProgress;
        boolean sameLeg = motion != null && motion.to().equals(end);
        float acceleration = Math.min(.12f, rate / 4);
        float previousRate = sameLeg ? motion.rate() : 0;
        rate = Math.min(rate, previousRate + acceleration);
        rate = Math.min(rate, (float) Math.sqrt(2 * acceleration * remaining));
        rate = Math.min(rate, remaining);

        // A tick may cross a block boundary. Check the extra cell before spending that distance.
        if (stepProgress + rate > 1 && !next.equals(end)) {
            BlockPos following = route.next(next, returning);
            if (!clearance.canMoveTo(following, returning && following.equals(route.pickup())))
                rate = 1 - stepProgress;
        }
        long tick = server.getGameTime();
        if (!sameLeg || motion.rate() != rate
            || Math.abs(motion.distance(tick, 0) - motion.from().distManhattan(position) - stepProgress) > .0001f) {
            motion = new Motion(position, end, stepProgress, rate, tick);
            sendData();
        }
        if (rate == 0) return;
        stepProgress += rate;
        if (stepProgress >= 1 - .000001f) {
            stepProgress = Math.max(0, stepProgress - 1);
            position = next;
        }
        setChanged();
    }

    // One read-only pass: a dispatch preflight or one movement tick, never across world changes.
    private final class PathClearance {
        private final ServerLevel level;
        private final CraneRunway runway;
        private final int contactDepth;
        private final CargoShape shape;
        private final BlockPos source;
        private int checkedAlong = Integer.MIN_VALUE;

        PathClearance(ServerLevel level, CraneRoute trip, CargoShape shape, BlockPos source) {
            this.level = level;
            this.runway = trip.runway();
            this.contactDepth = Math.max(0, (int) trip.headDrop());
            this.shape = shape;
            this.source = source;
        }

        boolean canMoveTo(BlockPos hook, boolean allowOccupiedCargoCell) {
            int along = runway.lengthAt(hook);
            if (along != checkedAlong) {
                int from = checkedAlong == Integer.MIN_VALUE ? along : checkedAlong;
                if (!hasGuideway(level, runway, from, along)) return false;
                checkedAlong = along;
            }
            if (shape != null && !shape.clear(level, hook, source)) return false;
            var cell = hook.below(contactDepth).mutable();
            if (allowOccupiedCargoCell) cell.move(Direction.UP);
            for (; cell.getY() < worldPosition.getY() - 1; cell.move(Direction.UP)) {
                if (shape != null && source != null && shape.contains(cell.subtract(source))) continue;
                if (!isClear(level, cell)) return false;
            }
            return true;
        }
    }

    private boolean hasGuideway(ServerLevel level, CraneRunway runway, int from, int along) {
        Direction.Axis axis = runway.forward().getAxis();
        if (shaftFace() == runway.forward() || along < 0 || along >= CraneRunway.RANGE
            || (along != 0 && !isRail(level, runway.at(along, 0), axis))
            || !isRail(level, runway.at(along, runway.span()), axis)) {
            return false;
        }
        var cell = runway.at(along, 0).below().mutable();
        Direction cross = BridgeContraption.across(runway);
        int width = Math.abs(runway.span());
        for (int i = 0; i <= width; i++, cell.move(cross)) {
            if (!isClear(level, cell)) return false;
        }
        return BridgeContraption.beamClear(level, runway, from, along);
    }

    private static boolean isRail(ServerLevel level, BlockPos pos, Direction.Axis axis) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState state = level.getBlockState(pos);
        return state.is(FactoryCrane.RAIL.get()) && state.getValue(RunwayRailBlock.AXIS) == axis;
    }

    static Component pickupError(ServerLevel level, BlockPos pos) {
        return pickupError(inspectPickup(level, pos, false));
    }

    private static Component pickupError(Pickup pickup) {
        if (pickup == null) return message("pickup_invalid");
        if (pickup.invalidPallet()) return message("pallet_invalid");
        if (pickup.shape() instanceof GluedCargo glued
            && glued.blocks().values().stream().anyMatch(state -> !state.getFluidState().isEmpty()))
            return message("drain_structure");
        return null;
    }

    private record Pickup(CargoShape shape, boolean invalidPallet) {
        Pickup(CargoShape shape) { this(shape, false); }
        CraneRoute route(ServerLevel level, CraneRunway runway, BlockPos selected, BlockPos landing) {
            int rise = shape instanceof GluedCargo structure ? structure.palletRise() : 0;
            var planned = new CraneRoute(runway, selected.above(rise).immutable(), landing.immutable(),
                shape == null ? 1 : 1 - shape.min().getY(), rise, 0);
            return shape instanceof GluedCargo structure ? planned.withPalletContact(level, planned.pickup(), structure) : planned;
        }
        boolean fits(ServerLevel level, CraneRoute route) {
            return shape == null || (shape.fits(route.runway(), route.pickup()) && shape.fits(route.runway(), route.dropoff())
                && shape.clear(level, route.dropoff(), route.pickup()));
        }
        Component spaceError() { return message(shape instanceof VaultCargo ? "vault_space" : "structure_space"); }
    }

    private static Pickup inspectPickup(ServerLevel level, BlockPos pos, boolean snapshot) {
        if (!level.hasChunkAt(pos)) return null;
        CargoShape shape;
        if (level.getBlockState(pos).is(FactoryCrane.PALLET.get())) {
            shape = GluedCargo.inspect(level, pos);
            return new Pickup(shape, shape == null);
        }
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof FreightContainerBlock container)
            shape = container.isRoof(state) ? GluedCargo.inspect(level, pos) : null;
        else if (GluedCargo.hasGlue(level, pos)) shape = GluedCargo.inspect(level, pos);
        else if (ItemVaultBlock.isVault(state)) shape = VaultCargo.inspect(level, pos, snapshot);
        else return canLiftSingle(level, pos) ? new Pickup(null) : null;
        return shape == null ? null : new Pickup(shape);
    }

    private static boolean canLiftSingle(ServerLevel level, BlockPos pos) {
        BlockState block = level.getBlockState(pos);
        if (block.hasBlockEntity()) {
            if (!block.getFluidState().isEmpty() || !(level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity storage))
                return false;
            if (block.is(Blocks.CHEST) || block.is(Blocks.TRAPPED_CHEST))
                return block.getValue(ChestBlock.TYPE) == ChestType.SINGLE && ChestBlockEntity.getOpenCount(level, pos) == 0;
            if (block.is(Blocks.BARREL)) return !block.getValue(BlockStateProperties.OPEN);
            return block.getBlock() instanceof ShulkerBoxBlock && storage instanceof ShulkerBoxBlockEntity box && box.isClosed();
        }
        return block.is(LIFTABLE) && block.getFluidState().isEmpty()
            && !block.is(BlockTags.CLIMBABLE) && !new ItemStack(block.getBlock()).isEmpty()
            && block.isCollisionShapeFullBlock(level, pos);
    }

    private static boolean isClear(ServerLevel level, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos) && level.isEmptyBlock(pos);
    }

    public boolean isWorking() {
        return returning || !cargo.isAir();
    }

    private void updateBridge() {
        var runway = visualRunway();
        var hook = visualPosition(1);
        if (bridge != null && !bridge.isAlive()) bridge = null;
        if (runway == null || hook == null) {
            if (level instanceof ServerLevel && bridge != null) removeBridge();
            return;
        }
        Vec3 target = BridgeContraption.origin(runway, hook);
        if (level instanceof ServerLevel server) {
            if (bridge == null && bridgeId != null && server.getEntity(bridgeId) instanceof ControlledContraptionEntity saved) {
                if (ownsStructure(saved)) attach(saved);
                else bridgeId = null; // A copied controller must not claim the original controller's entity.
            }
            if (bridge != null && !((BridgeContraption) bridge.getContraption()).matches(runway)) {
                removeBridge();
            }
            if (bridge == null) {
                // Entity sections load asynchronously. Look up the saved UUID before replacing a missing bridge.
                if (!server.areEntitiesLoaded(new ChunkPos(BlockPos.containing(target)).toLong())) return;
                var structure = new BridgeContraption();
                if (!structure.assemble(server, worldPosition)) return;
                var entity = ControlledContraptionEntity.create(server, this, structure);
                if (bridgeId != null) entity.setUUID(bridgeId);
                entity.setPos(target);
                entity.setOldPosAndRot();
                if (!server.addFreshEntity(entity)) return;
                bridge = entity;
                if (!entity.getUUID().equals(bridgeId)) {
                    bridgeId = entity.getUUID();
                    sync();
                }
            }
        }
        if (bridge != null) moveContraption(bridge, target);
    }

    private void updateCargoEntity() {
        if (cargoEntity != null && !cargoEntity.isAlive()) cargoEntity = null;
        if (cargo.isAir()) {
            if (level instanceof ServerLevel && cargoEntityId != null) removeCargoEntity();
            return;
        }
        var target = visualPosition(1);
        if (target == null) return;
        if (level instanceof ServerLevel server && cargoEntity == null) {
            if (cargoEntityId != null && server.getEntity(cargoEntityId) instanceof ControlledContraptionEntity saved)
                attach(saved);
            if (cargoEntity == null) {
                if (!server.areEntitiesLoaded(new ChunkPos(BlockPos.containing(target)).toLong())) return;
                var structure = new CargoContraption();
                if (!structure.assemble(server, worldPosition)) return;
                var entity = ControlledContraptionEntity.create(server, this, structure);
                entity.setPos(target);
                entity.setOldPosAndRot();
                if (!server.addFreshEntity(entity)) return;
                cargoEntity = entity;
                cargoEntityId = entity.getUUID();
                sync();
            }
        }
        if (cargoEntity != null) moveContraption(cargoEntity, target);
    }

    private static void moveContraption(ControlledContraptionEntity entity, Vec3 target) {
        Vec3 delta = target.subtract(entity.position());
        boolean repositioned = delta.lengthSqr() > 1.0001;
        entity.setContraptionMotion(repositioned ? Vec3.ZERO : delta);
        if (!delta.equals(Vec3.ZERO)) entity.setPos(target);
        if (repositioned) entity.setOldPosAndRot();
    }

    private void removeCargoEntity() {
        if (cargoEntity != null) cargoEntity.discard();
        else if (cargoEntityId != null && level instanceof ServerLevel server
            && server.getEntity(cargoEntityId) instanceof ControlledContraptionEntity saved && ownsCargo(saved)) saved.discard();
        cargoEntity = null;
        cargoEntityId = null;
        sync();
    }

    private boolean ownsCargo(ControlledContraptionEntity entity) {
        return entity.getContraption() instanceof CargoContraption structure && worldPosition.equals(structure.anchor);
    }

    void removeBridge() {
        if (bridge != null) bridge.discard();
        else if (bridgeId != null && level instanceof ServerLevel server
            && server.getEntity(bridgeId) instanceof ControlledContraptionEntity saved
            && ownsStructure(saved)) saved.discard();
        bridge = null;
        bridgeId = null;
    }

    private boolean ownsStructure(ControlledContraptionEntity entity) {
        return entity.getContraption() instanceof BridgeContraption structure && worldPosition.equals(structure.anchor);
    }

    @Override public boolean isAttachedTo(AbstractContraptionEntity entity) { return entity == bridge || entity == cargoEntity; }
    @Override public void attach(ControlledContraptionEntity entity) {
        if (ownsCargo(entity)) {
            if (!cargo.isAir() && entity.getUUID().equals(cargoEntityId)) cargoEntity = entity;
            else if (level instanceof ServerLevel) entity.discard();
            return;
        }
        if (!ownsStructure(entity)) return;
        if (entity.getUUID().equals(bridgeId)) bridge = entity;
        else if (level instanceof ServerLevel) entity.discard();
    }
    @Override public void onStall() { sendData(); }
    @Override public boolean isValid() { return !isRemoved(); }
    @Override public BlockPos getBlockPosition() { return worldPosition; }

    public int intervalSeconds() { return intervalSeconds; }
    public boolean timerEnabled() { return firstDepartureTick >= 0; }

    public int secondsUntilDeparture(long now) {
        if (!timerEnabled() || isWorking()) return 0;
        long period = 20L * intervalSeconds;
        long ticks = now < firstDepartureTick ? firstDepartureTick - now : period - (now - firstDepartureTick) % period;
        return (int) ((ticks + 19) / 20);
    }

    void setTimer(ServerLevel server, int seconds) {
        if (seconds < 0 || seconds > MAX_INTERVAL_SECONDS) return;
        if (seconds == 0) {
            if (!timerEnabled()) return;
            firstDepartureTick = -1;
        } else {
            if (timerEnabled() && seconds == intervalSeconds) return;
            intervalSeconds = seconds;
            firstDepartureTick = server.getGameTime() + 20L * seconds;
        }
        sync();
    }

    private boolean unload(ServerLevel level, BlockPos target) {
        var state = cargo;
        if (gluedCargo != null) {
            if (!gluedCargo.place(level, target)) return false;
            gluedCargo = null;
            cargo = Blocks.AIR.defaultBlockState();
            return true;
        }
        if (vaultCargo != null) {
            var vault = vaultCargo;
            if (!vault.place(level, target, state)) return false;
            vaultCargo = null;
            cargo = Blocks.AIR.defaultBlockState();
            returning = true;
            setChanged();
            vault.notifyNeighbors(level, target);
            return true;
        }
        if (cargoData == null) {
            if (!level.setBlock(target, state, Block.UPDATE_ALL)) return false;
            cargo = Blocks.AIR.defaultBlockState();
            return true;
        }
        // Notify redstone and adjacent inventories only after the filled container is in place.
        var restored = ((EntityBlock) state.getBlock()).newBlockEntity(target, state);
        if (restored == null) return false;
        restored.loadWithComponents(cargoData, level.registryAccess());
        if (!level.setBlock(target, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)) return false;
        level.setBlockEntity(restored);
        cargo = Blocks.AIR.defaultBlockState();
        cargoData = null;
        setChanged();
        restored.setChanged();
        level.updateNeighborsAt(target, state.getBlock());
        if (state.hasAnalogOutputSignal()) level.updateNeighbourForOutputSignal(target, state.getBlock());
        state.updateNeighbourShapes(level, target, Block.UPDATE_ALL);
        return true;
    }

    void recoverCargo(ServerLevel level) {
        if (cargo.isAir()) return;
        if (cargoEntityId != null) removeCargoEntity();
        if (gluedCargo != null) {
            var structure = gluedCargo;
            gluedCargo = null;
            cargo = Blocks.AIR.defaultBlockState();
            if (!structure.place(level, position) && !structure.place(level, route.pickup()))
                Block.popResource(level, worldPosition, PackedStructureItem.pack(structure));
            return;
        }
        if (vaultCargo != null) {
            var vault = vaultCargo;
            vaultCargo = null;
            cargo = Blocks.AIR.defaultBlockState();
            vault.drop(level, worldPosition);
            return;
        }
        var stack = new ItemStack(cargo.getBlock());
        if (cargoData != null && cargo.getBlock() instanceof EntityBlock block) {
            var storage = block.newBlockEntity(worldPosition, cargo);
            storage.loadWithComponents(cargoData, level.registryAccess());
            storage.saveToItem(stack, level.registryAccess());
        }
        cargo = Blocks.AIR.defaultBlockState();
        cargoData = null;
        Block.popResource(level, worldPosition, stack);
    }

    public BlockPos visualPosition() { return parked == null ? position : BlockPos.containing(parked.hook()); }
    public Vec3 visualPosition(float partialTick) {
        if (parked != null) return parked.hook();
        if (position == null) return null;
        if (motion != null && level != null)
            return Vec3.atLowerCornerOf(motion.from()).lerp(Vec3.atLowerCornerOf(motion.to()),
                motion.distance(level.getGameTime(), partialTick) / motion.from().distManhattan(motion.to()));
        var from = Vec3.atLowerCornerOf(position);
        if (stepProgress == 0 || !isWorking()) return from;
        return from.lerp(Vec3.atLowerCornerOf(route.next(position, returning)), stepProgress);
    }
    public CraneRunway visualRunway() {
        if (parked != null) return parked.runway();
        return route == null ? null : route.runway();
    }
    public BlockState cargo() { return cargo; }
    public float headDrop() { return parked != null || route == null ? 0 : Math.max(0, route.headDrop()); }
    public VaultCargo vaultCargo() { return vaultCargo; }
    public GluedCargo gluedCargo() { return gluedCargo; }
    public BlockPos pickupPoint() { return route == null ? null : route.selectedPickup(); }
    public BlockPos landingPoint() { return route == null ? null : route.landingCell(); }
    public BlockPos landingSupport() { return route == null ? null : route.landingCell().below(); }
    public CargoShape cargoShape() { return gluedCargo != null ? gluedCargo : vaultCargo; }

    public float travelRate() {
        if (motion == null || level == null || motion.distance(level.getGameTime(), 0) >= motion.from().distManhattan(motion.to())) return 0;
        return motion.rate();
    }

    public boolean isHoisting() {
        return motion != null && motion.from().getY() != motion.to().getY();
    }

    private void sync() {
        setChanged();
        sendData();
    }

    private static Component message(String key) {
        return Component.translatable("message.factorycrane." + key);
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (bridgeId != null) tag.putUUID("BridgeEntity", bridgeId);
        if (cargoEntityId != null) tag.putUUID("CargoEntity", cargoEntityId);
        tag.putInt("IntervalSeconds", intervalSeconds);
        if (timerEnabled()) tag.putLong("FirstDepartureTick", firstDepartureTick);
        if (parked != null) {
            tag.putString("ParkedForward", parked.runway().forward().getName());
            tag.putInt("ParkedSpan", parked.runway().span());
            tag.putInt("ParkedLastRail", parked.lastRail());
        }
        if (route != null) {
            tag.putLong("Pickup", route.pickup().asLong());
            tag.putLong("Dropoff", route.landingCell().asLong());
            tag.putInt("CargoHeight", route.cargoHeight());
            if (route.travelDepth() != CraneRoute.DEFAULT_TRAVEL_DEPTH) tag.putInt("TravelDepth", route.travelDepth());
            if (route.palletRise() > 0) {
                tag.putInt("PalletRise", route.palletRise());
                if (route.headDrop() >= 0) tag.putFloat("HeadDrop", route.headDrop());
            }
            tag.putLong("CranePosition", position.asLong());
            tag.putString("Forward", route.runway().forward().getName());
            tag.putInt("Span", route.runway().span());
            tag.putBoolean("Returning", returning);
            tag.putFloat("StepProgress", stepProgress);
            if (clientPacket && motion != null) {
                tag.putLong("MotionFrom", motion.from().asLong());
                tag.putLong("MotionTo", motion.to().asLong());
                tag.putFloat("MotionProgress", motion.progress());
                tag.putFloat("MotionRate", motion.rate());
                tag.putLong("MotionTick", motion.tick());
            }
            if (!cargo.isAir()) tag.put("Cargo", NbtUtils.writeBlockState(cargo));
            if (vaultCargo != null) tag.put("Vault", vaultCargo.write(clientPacket));
            if (gluedCargo != null) tag.put("GluedCargo", gluedCargo.write(clientPacket));
            if (!clientPacket && cargoData != null) tag.put("CargoData", cargoData.copy());
        }
        tag.putBoolean("LastSignal", lastSignal);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        bridgeId = tag.hasUUID("BridgeEntity") ? tag.getUUID("BridgeEntity") : null;
        if (bridge != null && !bridge.getUUID().equals(bridgeId)) bridge = null;
        cargoEntityId = tag.hasUUID("CargoEntity") ? tag.getUUID("CargoEntity") : null;
        if (cargoEntity != null && !cargoEntity.getUUID().equals(cargoEntityId)) cargoEntity = null;
        int savedSeconds = tag.getInt("IntervalSeconds");
        boolean validInterval = savedSeconds >= 1 && savedSeconds <= MAX_INTERVAL_SECONDS;
        intervalSeconds = validInterval ? savedSeconds : DEFAULT_INTERVAL_SECONDS;
        firstDepartureTick = validInterval && tag.contains("FirstDepartureTick", Tag.TAG_LONG)
            ? tag.getLong("FirstDepartureTick") : -1;
        parked = null;
        if (tag.contains("ParkedLastRail", Tag.TAG_INT)) {
            Direction forward = Direction.byName(tag.getString("ParkedForward"));
            int span = tag.getInt("ParkedSpan");
            int last = tag.getInt("ParkedLastRail");
            if (forward != null && forward.getAxis().isHorizontal() && CraneRunway.validSpan(span)
                && last >= 0 && last < CraneRunway.RANGE)
                parked = new ParkedBridge(new CraneRunway(worldPosition, forward, span), last);
        }
        if (tag.contains("Pickup", Tag.TAG_LONG)) {
            Direction forward = Direction.byName(tag.getString("Forward"));
            boolean legacy = forward == null || !forward.getAxis().isHorizontal();
            int span = legacy ? tag.getInt("OtherRail") - worldPosition.getZ() : tag.getInt("Span");
            var runway = new CraneRunway(worldPosition, legacy ? Direction.EAST : forward, span);
            route = new CraneRoute(runway, BlockPos.of(tag.getLong("Pickup")), BlockPos.of(tag.getLong("Dropoff")),
                Math.max(1, tag.getInt("CargoHeight")), tag.getInt("PalletRise"),
                tag.getInt("PalletRise") > 0 && !tag.contains("HeadDrop") ? -1 : tag.getFloat("HeadDrop"),
                tag.contains("TravelDepth") ? Mth.clamp(tag.getInt("TravelDepth"), 2, 4) : CraneRoute.DEFAULT_TRAVEL_DEPTH);
            position = BlockPos.of(tag.getLong("CranePosition"));
        } else {
            route = null;
            position = null;
        }
        returning = tag.getBoolean("Returning");
        stepProgress = tag.getFloat("StepProgress");
        motion = clientPacket && tag.contains("MotionFrom", Tag.TAG_LONG)
            ? new Motion(BlockPos.of(tag.getLong("MotionFrom")), BlockPos.of(tag.getLong("MotionTo")),
                tag.getFloat("MotionProgress"), tag.getFloat("MotionRate"), tag.getLong("MotionTick"))
            : null;
        lastSignal = tag.getBoolean("LastSignal");
        cargo = tag.contains("Cargo", Tag.TAG_COMPOUND)
            ? NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("Cargo"))
            : Blocks.AIR.defaultBlockState();
        cargoData = cargo.hasBlockEntity() && tag.contains("CargoData", Tag.TAG_COMPOUND) ? tag.getCompound("CargoData").copy() : null;
        vaultCargo = tag.contains("Vault", Tag.TAG_COMPOUND) ? VaultCargo.read(tag.getCompound("Vault")) : null;
        gluedCargo = tag.contains("GluedCargo", Tag.TAG_COMPOUND) ? GluedCargo.read(tag.getCompound("GluedCargo"), registries) : null;
    }
}
