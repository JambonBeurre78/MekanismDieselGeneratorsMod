package com.jambonbeurre78.mdg.cooling;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Variable size cooling tower (natural draught, like a power plant hyperboloid).
 * <p>
 * Structure, checked from the block behind the controller:
 * - every level is a closed ring of shell blocks (casing, valves, controller) around an inner
 *   space of air or fill blocks; any shape, the ring may narrow and widen from level to level;
 * - the first inner level (the controller level) stands on a closed floor (the basin);
 * - the top is open: the first level whose ring is not closed is the mouth.
 * The blocks keep their texture: nothing is replaced on formation.
 * <p>
 * Work: hot water in (input valves) -> water out (output valves), flow from the inner volume and
 * height plus the fill blocks, 0.5 % lost as vapour (add water through an input valve).
 */
public class CoolingTowerControllerBlockEntity extends BlockEntity {
    private static final int CHECK_INTERVAL = 100;
    private static final int MIN_LEVELS = 3;

    // structure (server)
    private boolean formed;
    private final Set<BlockPos> valves = new HashSet<>();
    private int volume, levels, fills, baseArea, louvers;
    private String error = "message.mekanismdieselgenerators.tower.unchecked";
    private int checkTimer = CHECK_INTERVAL;
    @Nullable private BlockPos errorPos;

    // synced for the plume
    private double plumeX, plumeY, plumeZ, plumeRadius;
    private float activity;

    private double flowNow;
    private int viewers;
    private int viewerTimer;
    // client copies for the screen
    private double guiMaxFlow;
    private String guiError = "";
    private double evapDebt;

    private final FluidTank hot = new FluidTank(8000, s -> s.is(ModFluids.HOT_WATER_TAG)) {
        @Override protected void onContentsChanged() { setChanged(); }
    };
    private final FluidTank cold = new FluidTank(8000, s -> s.is(FluidTags.WATER) && !s.is(ModFluids.HOT_WATER_TAG)) {
        @Override protected void onContentsChanged() { setChanged(); }
    };

    public CoolingTowerControllerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TOWER_CONTROLLER.get(), pos, state);
    }

    public boolean isFormed() { return formed; }

    public boolean hasValve(BlockPos p) { return valves.contains(p); }

    // ------------------------------------------------------------------ structure check

    private boolean isShell(BlockState s) {
        return s.is(ModBlocks.COOLING_TOWER_CASING.get()) || s.is(ModBlocks.COOLING_TOWER_VALVE.get())
                || s.is(ModBlocks.COOLING_TOWER_CONTROLLER.get()) || s.is(ModBlocks.COOLING_TOWER_LOUVER.get());
    }

    private boolean isInner(BlockState s) {
        return s.isAir() || s.is(ModBlocks.COOLING_TOWER_FILL.get());
    }

    private enum Flood { CLOSED, OPEN, FOREIGN }

    /**
     * 2D flood fill of one level, from the seeds, bounded by shell blocks. Other blocks also stop
     * the flood; they are an error only if the level turns out closed (above the mouth, the flood
     * runs over the rim and may meet trees or buildings around: that level is just open).
     */
    private Flood floodLevel(List<BlockPos> seeds, Set<BlockPos> out, int maxHalf, BlockPos[] foreign) {
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        for (BlockPos s : seeds) if (out.add(s)) queue.add(s);
        int maxCells = (2 * maxHalf + 1) * (2 * maxHalf + 1);
        BlockPos firstForeign = null;
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            if (Math.abs(p.getX() - worldPosition.getX()) > 2 * maxHalf + 1
                    || Math.abs(p.getZ() - worldPosition.getZ()) > 2 * maxHalf + 1 || out.size() > maxCells) {
                return Flood.OPEN;
            }
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(d);
                if (out.contains(n)) continue;
                BlockState s = level.getBlockState(n);
                if (isShell(s)) continue;
                if (!isInner(s)) {
                    if (firstForeign == null) firstForeign = n;
                    continue;
                }
                out.add(n);
                queue.add(n);
            }
        }
        if (firstForeign != null) { foreign[0] = firstForeign; return Flood.FOREIGN; }
        return Flood.CLOSED;
    }

    /** Checks the structure; reports to the player if given. */
    public void validate(@Nullable Player player) {
        checkTimer = 0;
        boolean wasFormed = formed;
        Set<BlockPos> oldValves = new HashSet<>(valves);
        formed = false;
        valves.clear();
        volume = levels = fills = baseArea = louvers = 0;

        int maxHalf = Config.TOWER_MAX_RADIUS.get();
        int maxHeight = Config.TOWER_MAX_HEIGHT.get();
        Direction front = getBlockState().getValue(CoolingTowerControllerBlock.FACING);
        BlockPos seed = worldPosition.relative(front.getOpposite());
        BlockPos[] foreign = new BlockPos[1];
        error = null;

        if (!isInner(level.getBlockState(seed))) {
            error = "message.mekanismdieselgenerators.tower.no_inside";
        } else {
            List<BlockPos> seeds = List.of(seed);
            Set<BlockPos> layer = new HashSet<>();
            List<Set<BlockPos>> layers = new ArrayList<>();
            while (true) {
                layer = new HashSet<>();
                Flood f = floodLevel(seeds, layer, maxHalf, foreign);
                // above the first level, a level that is not closed by the shell alone is the mouth
                if (f == Flood.FOREIGN && layers.isEmpty()) { error = "message.mekanismdieselgenerators.tower.foreign"; break; }
                if (f == Flood.OPEN || f == Flood.FOREIGN) {
                    if (layers.isEmpty()) error = "message.mekanismdieselgenerators.tower.not_closed";
                    else if (layers.size() < MIN_LEVELS) error = "message.mekanismdieselgenerators.tower.too_low";
                    break;
                }
                layers.add(layer);
                if (layers.size() > maxHeight) { error = "message.mekanismdieselgenerators.tower.too_high"; break; }
                List<BlockPos> next = new ArrayList<>();
                for (BlockPos p : layer) {
                    BlockPos up = p.above();
                    BlockState s = level.getBlockState(up);
                    if (isInner(s)) next.add(up);
                    else if (!isShell(s)) { foreign[0] = up; error = "message.mekanismdieselgenerators.tower.foreign"; break; }
                }
                if (error != null) break;
                if (next.isEmpty()) { error = "message.mekanismdieselgenerators.tower.roof"; break; }
                seeds = next;
            }
            if (error == null) {
                // basin floor under the first level
                for (BlockPos p : layers.get(0)) {
                    BlockState below = level.getBlockState(p.below());
                    if (!isShell(below) || below.is(ModBlocks.COOLING_TOWER_CONTROLLER.get())) {
                        error = "message.mekanismdieselgenerators.tower.floor";
                        foreign[0] = p.below();
                        break;
                    }
                }
            }
            if (error == null) {
                levels = layers.size();
                baseArea = layers.get(0).size();
                double sx = 0, sz = 0;
                Set<BlockPos> top = layers.get(layers.size() - 1);
                Set<BlockPos> louverSet = new HashSet<>();
                for (Set<BlockPos> l : layers) {
                    for (BlockPos p : l) {
                        volume++;
                        if (level.getBlockState(p).is(ModBlocks.COOLING_TOWER_FILL.get())) fills++;
                        for (Direction d : Direction.values()) {
                            BlockPos n = p.relative(d);
                            BlockState ns = level.getBlockState(n);
                            if (ns.is(ModBlocks.COOLING_TOWER_VALVE.get())) valves.add(n.immutable());
                            else if (ns.is(ModBlocks.COOLING_TOWER_LOUVER.get())) louverSet.add(n.immutable());
                        }
                    }
                }
                louvers = louverSet.size();
                for (BlockPos p : top) { sx += p.getX(); sz += p.getZ(); }
                plumeX = sx / top.size() + 0.5;
                plumeZ = sz / top.size() + 0.5;
                plumeY = top.iterator().next().getY() + 1.0;
                plumeRadius = Math.sqrt(top.size() / Math.PI);
                formed = true;
            }
        }

        int capacity = Math.max(8000, volume * 100);
        hot.setCapacity(capacity);
        cold.setCapacity(capacity);
        for (BlockPos p : valves) {
            if (level.getBlockEntity(p) instanceof CoolingTowerValveBlockEntity v) v.link(worldPosition);
        }
        for (BlockPos p : oldValves) {
            if (!valves.contains(p) && level.getBlockEntity(p) instanceof CoolingTowerValveBlockEntity v) v.link(null);
        }
        if (formed != wasFormed || !oldValves.equals(valves)) {
            for (BlockPos p : oldValves) level.invalidateCapabilities(p);
            for (BlockPos p : valves) level.invalidateCapabilities(p);
            sync();
        }
        errorPos = formed ? null : foreign[0];
        updateLit();
        setChanged();
        if (player != null) {
            if (formed) {
                player.displayClientMessage(Component.translatable("message.mekanismdieselgenerators.tower.formed",
                        levels, volume, valves.size()), true);
            } else {
                player.displayClientMessage(errorComponent(foreign[0]), true);
            }
        }
    }

    private Component errorComponent(@Nullable BlockPos at) {
        String key = error == null ? "message.mekanismdieselgenerators.tower.unchecked" : error;
        return at == null ? Component.translatable(key)
                : Component.translatable(key + ".at", at.getX(), at.getY(), at.getZ());
    }

    // ------------------------------------------------------------------ work

    public double maxFlow() {
        if (!formed) return 0;
        double heightFactor = Math.min(1.0, levels / 16.0);
        // natural draught needs air inlets (louvers) around the base: one per 8 blocks of base area
        double draught = 0.25 + 0.75 * Math.min(1.0, louvers / Math.max(1.0, baseArea / 8.0));
        double f = (Config.TOWER_FLOW_PER_BLOCK.get() * volume * heightFactor + fills * Config.TOWER_FLOW_PER_FILL.get()) * draught;
        return Math.min(Config.TOWER_MAX_FLOW.get(), f);
    }

    public void addViewer() { viewers++; sync(); }

    public void removeViewer() { viewers = Math.max(0, viewers - 1); }

    public int levels() { return levels; }
    public int volume() { return volume; }
    public int baseArea() { return baseArea; }
    public int fills() { return fills; }
    public int louvers() { return louvers; }
    private int guiValveCount;
    public int valveCount() { return level != null && level.isClientSide ? guiValveCount : valves.size(); }
    public double flowNow() { return flowNow; }
    public double guiMaxFlow() { return guiMaxFlow; }
    public String errorKey() { return guiError; }
    public FluidTank hotTank() { return hot; }
    public FluidTank coldTank() { return cold; }

    public void serverTick() {
        if (viewers > 0 && ++viewerTimer >= 4) { viewerTimer = 0; sync(); }
        if (++checkTimer >= CHECK_INTERVAL) {
            // the scan reaches this far around the controller: never load (or generate) a chunk for it
            int r = 2 * Config.TOWER_MAX_RADIUS.get() + 3;
            if (level.hasChunksAt(worldPosition.offset(-r, 0, -r), worldPosition.offset(r, 0, r))) validate(null);
            else checkTimer = 0;
        }
        if (!formed) {
            flowNow = 0;
            updateActivity(0);
            return;
        }
        int flow = (int) Math.min(maxFlow(), hot.getFluidAmount());
        double keep = 1.0 - Config.TOWER_EVAPORATION.get();
        int room = cold.getCapacity() - cold.getFluidAmount();
        flow = (int) Math.min(flow, room / Math.max(0.01, keep));
        if (flow > 0) {
            hot.drain(flow, IFluidHandler.FluidAction.EXECUTE);
            evapDebt += flow * keep;
            int out = (int) evapDebt;
            evapDebt -= out;
            if (out > 0) cold.fill(new FluidStack(Fluids.WATER, out), IFluidHandler.FluidAction.EXECUTE);
        }
        flowNow = flow;
        pushOutputs();
        double max = maxFlow();
        updateActivity(max > 0 ? (float) Math.min(1.0, flow / max) : 0f);
    }

    private void updateActivity(float a) {
        float before = activity;
        activity += (a - activity) * 0.05f;
        if (activity < 0.01f && a == 0) activity = 0;
        if (Math.abs(activity - before) > 0.0f && level.getGameTime() % 40 == 0) sync();
        else if ((before == 0) != (activity == 0)) sync();
        updateLit();
    }

    /** The controller's screen (Mekanism evaporation controller animation) runs while the tower is formed. */
    private void updateLit() {
        BlockState bs = getBlockState();
        if (bs.getValue(CoolingTowerControllerBlock.ACTIVE) != formed) {
            level.setBlock(worldPosition, bs.setValue(CoolingTowerControllerBlock.ACTIVE, formed), 3);
        }
    }

    /** Output valves push the cooled water into the pipes around them. */
    private void pushOutputs() {
        if (cold.isEmpty()) return;
        for (BlockPos v : valves) {
            BlockState s = level.getBlockState(v);
            if (!s.is(ModBlocks.COOLING_TOWER_VALVE.get()) || !s.getValue(CoolingTowerValveBlock.OUTPUT)) continue;
            for (Direction d : Direction.values()) {
                BlockPos n = v.relative(d);
                BlockState ns = level.getBlockState(n);
                if (isShell(ns) || ns.isAir()) continue;
                IFluidHandler h = level.getCapability(Capabilities.FluidHandler.BLOCK, n, d.getOpposite());
                if (h == null) continue;
                FluidStack offer = cold.drain(Math.max(1, (int) Math.max(1000, maxFlow())), IFluidHandler.FluidAction.SIMULATE);
                if (offer.isEmpty()) return;
                int accepted = h.fill(offer, IFluidHandler.FluidAction.EXECUTE);
                if (accepted > 0) cold.drain(accepted, IFluidHandler.FluidAction.EXECUTE);
            }
        }
    }

    /** Input valves: hot water to be cooled, water as make-up. */
    public final IFluidHandler inputHandler = new IFluidHandler() {
        @Override public int getTanks() { return 2; }
        @Override public FluidStack getFluidInTank(int t) { return t == 0 ? hot.getFluid() : cold.getFluid(); }
        @Override public int getTankCapacity(int t) { return t == 0 ? hot.getCapacity() : cold.getCapacity(); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return t == 0 ? hot.isFluidValid(s) : cold.isFluidValid(s); }
        @Override public int fill(FluidStack s, FluidAction a) {
            if (hot.isFluidValid(s)) return hot.fill(s, a);
            if (cold.isFluidValid(s)) return cold.fill(s, a);
            return 0;
        }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return FluidStack.EMPTY; }
        @Override public FluidStack drain(int m, FluidAction a) { return FluidStack.EMPTY; }
    };

    /** Output valves: cooled water only. */
    public final IFluidHandler outputHandler = new IFluidHandler() {
        @Override public int getTanks() { return 1; }
        @Override public FluidStack getFluidInTank(int t) { return cold.getFluid(); }
        @Override public int getTankCapacity(int t) { return cold.getCapacity(); }
        @Override public boolean isFluidValid(int t, FluidStack s) { return false; }
        @Override public int fill(FluidStack s, FluidAction a) { return 0; }
        @Override public FluidStack drain(FluidStack s, FluidAction a) { return cold.drain(s, a); }
        @Override public FluidStack drain(int m, FluidAction a) { return cold.drain(m, a); }
    };

    public List<Component> statusLines() {
        String p = "status.mekanismdieselgenerators.tower.";
        List<Component> l = new ArrayList<>();
        if (!formed) {
            l.add(Component.translatable(p + "not_formed"));
            l.add(errorComponent(errorPos));
            return l;
        }
        l.add(Component.translatable(p + "formed", levels, volume, baseArea, fills, valves.size()));
        l.add(Component.translatable(p + "louvers", louvers, (int) Math.ceil(baseArea / 8.0)));
        l.add(Component.translatable(p + "flow", (int) flowNow, (int) maxFlow()));
        l.add(Component.translatable(p + "tanks", hot.getFluidAmount(), cold.getFluidAmount(), hot.getCapacity()));
        return l;
    }

    // ------------------------------------------------------------------ client: steam plume

    public void clientTick() {
        if (activity <= 0.01f || level == null) return;
        RandomSource r = level.random;
        int n = 1 + (int) (activity * Math.min(12, plumeRadius * 2));
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * plumeRadius * 0.9;
            double x = plumeX + Math.cos(a) * d, z = plumeZ + Math.sin(a) * d;
            double vy = 0.12 + 0.10 * activity + r.nextDouble() * 0.05;
            if (r.nextInt(3) == 0) {
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, x, plumeY, z,
                        (r.nextDouble() - 0.5) * 0.02, vy * 0.5, (r.nextDouble() - 0.5) * 0.02);
            } else {
                level.addAlwaysVisibleParticle(ParticleTypes.CLOUD, true, x, plumeY, z,
                        (r.nextDouble() - 0.5) * 0.03, vy, (r.nextDouble() - 0.5) * 0.03);
            }
        }
        if (level.getGameTime() % 40 == 0) {
            level.playLocalSound(worldPosition, SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS,
                    0.4f + 0.4f * activity, 0.7f, false);
        }
    }

    // ------------------------------------------------------------------ save / sync

    private void sync() {
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        writeSynced(tag);
        tag.put("hot", hot.writeToNBT(reg, new CompoundTag()));
        tag.put("cold", cold.writeToNBT(reg, new CompoundTag()));
        tag.putInt("capacity", hot.getCapacity());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        readSynced(tag);
        if (tag.contains("capacity")) {
            hot.setCapacity(tag.getInt("capacity"));
            cold.setCapacity(tag.getInt("capacity"));
        }
        if (tag.contains("hot")) hot.readFromNBT(reg, tag.getCompound("hot"));
        if (tag.contains("cold")) cold.readFromNBT(reg, tag.getCompound("cold"));
    }

    private void writeSynced(CompoundTag tag) {
        tag.putBoolean("formed", formed);
        tag.putInt("levels", levels);
        tag.putInt("volume", volume);
        tag.putInt("base", baseArea);
        tag.putInt("fills", fills);
        tag.putInt("louvers", louvers);
        tag.putInt("valveCount", valves.size());
        tag.putDouble("flow", flowNow);
        if (level != null && !level.isClientSide) {
            guiMaxFlow = maxFlow();
            guiError = formed ? "" : (error == null ? "" : error);
        }
        tag.putDouble("maxFlow", guiMaxFlow);
        tag.putString("error", guiError);
        if (level != null) {
            tag.put("hotGui", hot.writeToNBT(level.registryAccess(), new CompoundTag()));
            tag.put("coldGui", cold.writeToNBT(level.registryAccess(), new CompoundTag()));
            tag.putInt("capGui", hot.getCapacity());
        }
        tag.putDouble("px", plumeX);
        tag.putDouble("py", plumeY);
        tag.putDouble("pz", plumeZ);
        tag.putDouble("pr", plumeRadius);
        tag.putFloat("activity", activity);
    }

    private void readSynced(CompoundTag tag) {
        if (level != null && level.isClientSide) {
            formed = tag.getBoolean("formed");
            levels = tag.getInt("levels");
            volume = tag.getInt("volume");
            baseArea = tag.getInt("base");
            fills = tag.getInt("fills");
            louvers = tag.getInt("louvers");
            guiValveCount = tag.getInt("valveCount");
            flowNow = tag.getDouble("flow");
            guiMaxFlow = tag.getDouble("maxFlow");
            guiError = tag.getString("error");
            if (tag.contains("capGui")) { hot.setCapacity(tag.getInt("capGui")); cold.setCapacity(tag.getInt("capGui")); }
            if (tag.contains("hotGui")) hot.readFromNBT(level.registryAccess(), tag.getCompound("hotGui"));
            if (tag.contains("coldGui")) cold.readFromNBT(level.registryAccess(), tag.getCompound("coldGui"));
        }
        plumeX = tag.getDouble("px");
        plumeY = tag.getDouble("py");
        plumeZ = tag.getDouble("pz");
        plumeRadius = tag.getDouble("pr");
        activity = tag.getFloat("activity");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag tag = new CompoundTag();
        writeSynced(tag);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider reg) {
        readSynced(tag);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net, ClientboundBlockEntityDataPacket pkt, HolderLookup.Provider reg) {
        readSynced(pkt.getTag());
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
