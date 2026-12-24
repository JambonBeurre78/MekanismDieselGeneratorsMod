package com.jambonbeurre78.mdg.power;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.Map;

/**
 * Both halves of a switchgear cabinet carry one (the lower one does the work, see {@link CabinetBlock}).
 * Cabinets are pass-throughs (no buffer): what comes in is passed on at once. Cabinets of the same facing side by side
 * (lower halves level) form a switchboard line-up with a common busbar, cut into sections by the ties: an incomer's
 * input (back) feeds its section through its main switch; every distribution cabinet of a section draws from the bus
 * (or from its own back input, which then feeds the whole section) and feeds its 4 feeders; an incomer's free sides
 * are outlets of the bus; a closed tie couples the sections on its two sides (or a section and its free side).
 * Feeder exits: feeder 1 upper half left, 2 upper half right (seen from the front), 3 lower half left, 4 lower half
 * right; where a cabinet of the line-up covers that side the feeder leaves by the top (1), the back of the upper half
 * (2), the bottom (3) or the back of the lower half (4), and that back face is then an exit, not an input. Exit faces
 * show an energy handler that gives nothing when pulled and takes nothing (cables connect, the cabinet pushes).
 * Protection: each feeder breaker trips when it carries more than its rating for {@link #TRIP_TICKS} ticks in a row,
 * a tie after {@link #TIE_TRIP_TICKS}, an incomer after {@link #INCOMER_TRIP_TICKS} (longer: a downstream fault trips
 * its own feeder first, selectivity); the lamp is orange meanwhile; tripped stays open until reset.
 */
public class PowerCabinetBlockEntity extends BlockEntity {
    public static final int WINDOW = 20, TRIP_TICKS = 60, TIE_TRIP_TICKS = 80, INCOMER_TRIP_TICKS = 100, LIVE_TICKS = 10, SYNC_TICKS = 10;
    /** Lamp states (block state LAMP_A / LAMP_B). */
    public static final int OPEN = 0, IDLE = 1, ON = 2, OVERLOAD = 3, TRIPPED = 4;
    public static final String[] STATE_KEYS = {"open", "idle", "on", "overload", "tripped"};
    /** Metering slot of what comes into a distribution cabinet (from the bus or its back). */
    public static final int IN = 4;
    /** GUI actions (CabinetActionPayload). */
    public static final int ACT_OPEN = 0, ACT_CLOSE = 1, ACT_RESET = 2, ACT_RATED = 3, ACT_NAME = 4, ACT_COUNT = 5, ACT_FACE = 6;
    /** Exit faces a feeder can take (the front is the door, the input is the back of the lower half unless a feeder uses it):
     * upper half left / right / top / back, lower half left / right / bottom / back. FACE_DEFAULT = the standard layout. */
    public static final int UL = 0, UR = 1, UT = 2, UB = 3, LL = 4, LR = 5, LD = 6, LB = 7, FACE_DEFAULT = 8;
    public static final int NAME_MAX = 24;

    private final int[] rated = new int[4];          // 0 = the config default (incomer / tie: slot 0)
    private final boolean[] open = new boolean[4];
    private final boolean[] tripped = new boolean[4];
    private final int[] overload = new int[4];       // ticks above the rating
    private final int[] trips = new int[4];
    private final String[] names = {"", "", "", ""};
    private final int[] faceSel = {FACE_DEFAULT, FACE_DEFAULT, FACE_DEFAULT, FACE_DEFAULT};   // chosen exit face of feeder n
    private int count = 4;                           // feeders in use (1..4)
    private final int[] thisTick = new int[5];
    private final int[][] window = new int[5][WINDOW];
    private final long[] windowSum = new long[5];
    private final int[] clientFlow = new int[5], clientRated = new int[4];
    private int wpos;
    private long lastInput = -1000;
    private boolean busy, entering, clientLive;
    private int viewers, syncTimer;

    private final Port input = new Port(null);
    private final Port fromLeft = new Port(true);
    private final Port fromRight = new Port(false);
    private final OutFace outFace = new OutFace();

    public PowerCabinetBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.POWER_CABINET.get(), pos, state);
    }

    public CabinetBlock.Kind kind() { return ((CabinetBlock) getBlockState().getBlock()).kind; }

    private boolean isLower() { return getBlockState().getValue(CabinetBlock.HALF) == DoubleBlockHalf.LOWER; }

    public Direction facing() { return getBlockState().getValue(CabinetBlock.FACING); }

    /** Left and right seen from the front. */
    public Direction left() { return facing().getClockWise(); }
    public Direction right() { return facing().getCounterClockWise(); }

    /** The block entity that does the work (the lower half's). */
    @Nullable
    public PowerCabinetBlockEntity main() {
        if (level == null) return null;
        if (isLower()) return this;
        return level.getBlockEntity(worldPosition.below()) instanceof PowerCabinetBlockEntity m ? m : null;
    }

    public boolean closed() { return getBlockState().getValue(CabinetBlock.CLOSED); }

    private boolean feeder() { return kind() == CabinetBlock.Kind.FEEDER; }

    public int ratedOf(int n) {
        if (level != null && level.isClientSide && clientRated[n] > 0) return clientRated[n];
        return rated[n] > 0 ? rated[n] : feeder() ? Config.POWER_FEEDER_RATED.get() : Config.POWER_INCOMER_RATED.get();
    }

    /** FE/t through feeder n (incomer / tie: 0 = through the switch; IN = into a distribution cabinet), 1 s average. */
    public double flow(int n) {
        if (level != null && level.isClientSide) return clientFlow[n];
        return windowSum[n] / (double) WINDOW;
    }

    public boolean isOpen(int n) { return open[n]; }

    public boolean isTripped(int n) { return tripped[n]; }

    public int trips(int n) { return trips[n]; }

    public String name(int n) { return names[n]; }

    public boolean live() {
        if (level != null && level.isClientSide) return clientLive;
        return level != null && level.getGameTime() - lastInput <= LIVE_TICKS;
    }

    /** Lamp state of feeder n (0..3); incomer / tie: slot 0. */
    public int feederState(int n) {
        if (!feeder()) {
            if (tripped[0]) return TRIPPED;
            if (!closed()) return OPEN;
            if (overload[0] > 0) return OVERLOAD;
            return flow(0) > 0 || live() ? ON : IDLE;
        }
        if (n >= count || open[n]) return OPEN;
        if (tripped[n]) return TRIPPED;
        if (overload[n] > 0) return OVERLOAD;
        return live() ? ON : IDLE;
    }

    // ------------------------------------------------------------------------------------------ line-up
    /** The lower half of a cabinet of this line-up (same facing, lower halves level) at `lower`, or null. */
    @Nullable
    private static BlockState member(Level level, BlockPos lower, Direction facing) {
        if (!level.hasChunkAt(lower)) return null;
        BlockState s = level.getBlockState(lower);
        return s.getBlock() instanceof CabinetBlock && s.getValue(CabinetBlock.HALF) == DoubleBlockHalf.LOWER
                && s.getValue(CabinetBlock.FACING) == facing ? s : null;
    }

    /** Whether a cabinet of the line-up touches side d (left or right). */
    public boolean joined(Direction d) {
        return level != null && (d == left() || d == right()) && member(level, worldPosition.relative(d), facing()) != null;
    }

    /** Feeders in use (1..4); the others carry nothing and have no exit face. Incomer / tie: 1. */
    public int count() { return feeder() ? count : 1; }

    public boolean active(int n) { return n >= 0 && n < count(); }

    /** The standard face of feeder n: left / right of its half, or where a cabinet of the line-up covers that side the top (1),
     * the back of the upper half (2), the bottom (3) or the back of the lower half (4). */
    private int defaultFace(int n) {
        Direction side = (n & 1) == 0 ? left() : right();
        if (!joined(side)) return n == 0 ? UL : n == 1 ? UR : n == 2 ? LL : LR;
        return n == 0 ? UT : n == 2 ? LD : n == 1 ? UB : LB;
    }

    /** The face code (UL..LB) feeder n leaves by: the chosen one, or the standard one when none is chosen or the chosen side is covered. */
    public int faceCode(int n) {
        int c = faceSel[n];
        if (c < 0 || c >= FACE_DEFAULT || !faceFree(c)) return defaultFace(n);
        return c;
    }

    /** Whether a face code can be an exit of this cabinet (a side against the line-up cannot). */
    public boolean faceFree(int code) {
        return switch (code) {
            case UL, LL -> !joined(left());
            case UR, LR -> !joined(right());
            default -> code >= 0 && code < FACE_DEFAULT;
        };
    }

    /** Face by which feeder n leaves (see the class comment). */
    public Direction exitFace(int n) {
        return switch (faceCode(n)) {
            case UL, LL -> left();
            case UR, LR -> right();
            case UT -> Direction.UP;
            case LD -> Direction.DOWN;
            default -> facing().getOpposite();
        };
    }

    /** Half feeder n leaves from (0, 1: upper). */
    public BlockPos exitHalf(int n) { return faceCode(n) < LL ? worldPosition.above() : worldPosition; }

    /** The feeder (0..3) that uses face code `code`, -1 when it is free. */
    public int feederAt(int code) {
        for (int n = 0; n < count(); n++) if (faceCode(n) == code) return n;
        return -1;
    }

    /** Sends feeder n out by `code` (FACE_DEFAULT: the standard face). Refused when the face is covered or another feeder uses it. */
    public boolean setFace(int n, int code) {
        if (!feeder() || n < 0 || n > 3 || code < 0 || code > FACE_DEFAULT) return false;
        if (code != FACE_DEFAULT) {
            if (!faceFree(code)) return false;
            int other = feederAt(code);
            if (other >= 0 && other != n) return false;
        } else {
            int def = defaultFace(n), other = feederAt(def);
            if (other >= 0 && other != n) return false;
        }
        faceSel[n] = code;
        setChanged();
        reconnect();
        return true;
    }

    /** Sets the number of feeders in use (1..4). */
    public boolean setCount(int c) {
        if (!feeder() || c < 1 || c > 4) return false;
        count = c;
        setChanged();
        syncStates();
        reconnect();
        return true;
    }

    /** The exits changed: capabilities are looked up again and the neighbours (cables) re-read the cabinet's faces. */
    private void reconnect() {
        if (level == null || level.isClientSide) return;
        for (BlockPos p : new BlockPos[]{worldPosition, worldPosition.above()}) {
            level.invalidateCapabilities(p);
            level.updateNeighborsAt(p, getBlockState().getBlock());
        }
    }

    // ------------------------------------------------------------------------------------------ energy
    /** What a cable (or anything else) sees on this face of the cabinet (either half): inputs take energy, exits give
     * none when pulled (the cabinet pushes), faces against the line-up and the rest have nothing. */
    @Nullable
    public IEnergyStorage energy(@Nullable Direction side) {
        PowerCabinetBlockEntity m = main();
        if (m == null || side == null) return null;
        return m.face(!isLower(), side);
    }

    @Nullable
    private IEnergyStorage face(boolean upper, Direction side) {
        Direction back = facing().getOpposite();
        switch (kind()) {
            case FEEDER -> {
                for (int n = 0; n < count; n++) if ((faceCode(n) < LL) == upper && exitFace(n) == side) return outFace;
                return side == back ? input : null;
            }
            case INCOMER -> {
                if (side == back) return input;
                return (side == left() || side == right()) && !joined(side) ? outFace : null;
            }
            case TIE -> {
                if (joined(side)) return null;
                return side == left() ? fromLeft : side == right() ? fromRight : null;
            }
            default -> { return null; }
        }
    }

    /** Something that takes FE (a feeder, an outlet, a tie to the next section). */
    private interface Taker { int give(int max, boolean simulate); }

    /** Shares max FE between the takers, evenly, what one does not take going to the others; returns what went. */
    private static int share(int max, boolean simulate, List<Taker> takers) {
        if (max <= 0 || takers.isEmpty()) return 0;
        int[] want = new int[takers.size()];
        int count = 0;
        for (int j = 0; j < want.length; j++) {
            want[j] = Math.max(0, takers.get(j).give(max, true));
            if (want[j] > 0) count++;
        }
        if (count == 0) return 0;
        int[] give = new int[want.length];
        int left = max, each = Math.max(1, max / count);
        for (int j = 0; j < want.length; j++) {
            give[j] = Math.min(want[j], Math.min(each, left));
            left -= give[j];
        }
        for (int j = 0; j < want.length && left > 0; j++) {
            int extra = Math.min(want[j] - give[j], left);
            give[j] += extra;
            left -= extra;
        }
        int total = 0;
        for (int j = 0; j < want.length; j++) {
            if (give[j] <= 0) continue;
            total += simulate ? give[j] : Math.max(0, Math.min(give[j], takers.get(j).give(give[j], false)));
        }
        return total;
    }

    /**
     * Pushes max FE into the bus section of the cabinet at `start` (a member that is not a tie): the cabinets side by
     * side up to a tie, a gap or one already on the way (`seen`). Shared between its distribution cabinets (their
     * feeders), its incomers' free sides and its closed ties (on to the other side).
     */
    private static int busPush(Level level, BlockPos start, Direction facing, int max, boolean simulate, Set<BlockPos> seen) {
        if (max <= 0) return 0;
        List<BlockPos> members = new ArrayList<>();
        List<Direction> tieSides = new ArrayList<>();
        List<BlockPos> ties = new ArrayList<>();
        members.add(start);
        for (Direction d : new Direction[]{facing.getClockWise(), facing.getCounterClockWise()}) {
            BlockPos p = start;
            for (int i = 0; i < 64; i++) {
                p = p.relative(d);
                if (seen.contains(p)) break;
                BlockState s = member(level, p, facing);
                if (s == null) break;
                if (((CabinetBlock) s.getBlock()).kind == CabinetBlock.Kind.TIE) {
                    ties.add(p);
                    tieSides.add(d.getOpposite());
                    break;
                }
                members.add(p);
            }
        }
        Set<BlockPos> path = new HashSet<>(seen);
        path.addAll(members);
        path.addAll(ties);
        List<Taker> takers = new ArrayList<>();
        for (BlockPos p : members) {
            if (!(level.getBlockEntity(p) instanceof PowerCabinetBlockEntity c)) continue;   // a gateway: only the bus
            switch (c.kind()) {
                case FEEDER -> takers.add(c::feed);
                case INCOMER -> takers.add((a, sim) -> c.push(a, sim, new int[]{0, 1, 2, 3}));
                default -> { }
            }
        }
        for (int i = 0; i < ties.size(); i++) {
            if (!(level.getBlockEntity(ties.get(i)) instanceof PowerCabinetBlockEntity t) || !t.passing()) continue;
            Direction other = tieSides.get(i).getOpposite();
            takers.add((a, sim) -> {
                int g = t.across(other, a, sim, path);
                if (!sim) t.meter(0, g);
                return g;
            });
        }
        return share(max, simulate, takers);
    }

    /** A distribution cabinet takes FE from its bus for its feeders. */
    private int feed(int max, boolean simulate) {
        int got = push(max, simulate, new int[]{0, 1, 2, 3});
        if (!simulate && level != null) {
            lastInput = level.getGameTime();
            meter(IN, got);
        }
        return got;
    }

    /** Incomer / tie: its main switch closed and not tripped. */
    private boolean passing() { return closed() && !tripped[0]; }

    /** A tie passes FE on toward side `to`: into the section there, or out of its free side. */
    private int across(Direction to, int max, boolean simulate, Set<BlockPos> seen) {
        if (level == null) return 0;
        if (joined(to)) {
            Set<BlockPos> path = new HashSet<>(seen);
            path.add(worldPosition);
            return busPush(level, worldPosition.relative(to), facing(), max, simulate, path);
        }
        return push(max, simulate, to == left() ? new int[]{0, 2} : new int[]{1, 3});
    }

    private void meter(int slot, int fe) { if (fe > 0) thisTick[slot] += fe; }

    private boolean passes(int out) { return !feeder() || (out < count && !open[out] && !tripped[out]); }

    /** Output number out: 0 upper left, 1 upper right, 2 lower left, 3 lower right (seen from the front). */
    @Nullable
    private IEnergyStorage target(int out) {
        if (level == null) return null;
        BlockPos half;
        Direction d;
        if (feeder()) {
            d = exitFace(out);
            half = exitHalf(out);
        } else {
            d = (out & 1) == 0 ? left() : right();
            if (joined(d)) return null;
            half = out < 2 ? worldPosition.above() : worldPosition;
        }
        BlockPos np = half.relative(d);
        if (!level.hasChunkAt(np)) return null;
        IEnergyStorage s = level.getCapability(Capabilities.EnergyStorage.BLOCK, np, d.getOpposite());
        return s != null && s.canReceive() ? s : null;
    }

    /** Pass max FE on to the given outputs (the closed ones with a taker), shared evenly; returns what went through. */
    private int push(int max, boolean simulate, int[] outs) {
        if (max <= 0 || busy) return 0;
        busy = true;
        try {
            List<Taker> takers = new ArrayList<>();
            for (int out : outs) {
                if (!passes(out)) continue;
                IEnergyStorage t = target(out);
                if (t == null) continue;
                takers.add((a, sim) -> {
                    int got = t.receiveEnergy(a, sim);
                    if (!sim && feeder()) meter(out, got);
                    return got;
                });
            }
            return share(max, simulate, takers);
        } finally {
            busy = false;
        }
    }

    /** An input face: the back (null side), or a free side of a tie (true: its left). */
    private final class Port implements IEnergyStorage {
        @Nullable private final Boolean tieLeft;

        Port(@Nullable Boolean tieLeft) { this.tieLeft = tieLeft; }

        @Override
        public int receiveEnergy(int max, boolean simulate) {
            if (level == null || entering) return 0;
            if (!simulate) lastInput = level.getGameTime();
            entering = true;
            try {
                int got;
                if (tieLeft != null || kind() == CabinetBlock.Kind.INCOMER) {
                    if (!passing()) return 0;
                    got = tieLeft != null ? across(tieLeft ? right() : left(), max, simulate, Set.of(worldPosition))
                            : busPush(level, worldPosition, facing(), max, simulate, Set.of());
                    if (!simulate) meter(0, got);
                } else {
                    got = busPush(level, worldPosition, facing(), max, simulate, Set.of());
                }
                return got;
            } finally {
                entering = false;
            }
        }

        @Override public int extractEnergy(int max, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return 0; }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return true; }
    }

    /** An exit face: cables see a source that gives nothing when pulled and takes nothing; the cabinet pushes into them. */
    private static final class OutFace implements IEnergyStorage {
        @Override public int receiveEnergy(int max, boolean simulate) { return 0; }
        @Override public int extractEnergy(int max, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return 0; }
        @Override public int getMaxEnergyStored() { return 0; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return false; }
    }

    // ------------------------------------------------------------------------------------------ tick
    void tick() {
        if (level == null) return;
        boolean feeder = feeder();
        int slots = feeder ? 4 : 1;
        int tripAfter = feeder ? TRIP_TICKS : kind() == CabinetBlock.Kind.TIE ? TIE_TRIP_TICKS : INCOMER_TRIP_TICKS;
        boolean changed = false;
        for (int n = 0; n < 5; n++) {
            int f = thisTick[n];
            thisTick[n] = 0;
            windowSum[n] += f - window[n][wpos];
            window[n][wpos] = f;
            if (n >= slots) continue;
            if (f > ratedOf(n)) {
                if (++overload[n] >= tripAfter) {
                    tripped[n] = true;
                    trips[n]++;
                    overload[n] = 0;
                    changed = true;
                    if (!feeder) setSwitch(false);
                }
            } else if (overload[n] > 0) {
                overload[n]--;
            }
        }
        wpos = (wpos + 1) % WINDOW;
        if (changed) setChanged();
        syncStates();
        if (viewers > 0 && ++syncTimer >= SYNC_TICKS) {
            syncTimer = 0;
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Block states of both halves follow the lamps (clients only, no neighbour update). */
    private void syncStates() {
        if (level == null || !feeder()) return;
        BlockState lo = getBlockState();
        BlockState nl = lo.setValue(CabinetBlock.LAMP_A, feederState(2)).setValue(CabinetBlock.LAMP_B, feederState(3));
        if (nl != lo) level.setBlock(worldPosition, nl, Block.UPDATE_CLIENTS);
        BlockPos up = worldPosition.above();
        BlockState us = level.getBlockState(up);
        if (us.is(lo.getBlock())) {
            BlockState nu = us.setValue(CabinetBlock.LAMP_A, feederState(0)).setValue(CabinetBlock.LAMP_B, feederState(1));
            if (nu != us) level.setBlock(up, nu, Block.UPDATE_CLIENTS);
        }
    }

    // ------------------------------------------------------------------------------------------ switching
    /** Main switch of an incomer or a tie; a tripped one does not close (reset it). */
    public void setClosed(boolean c) {
        if (c && tripped[0] && !feeder()) return;
        setSwitch(c);
    }

    private void setSwitch(boolean c) {
        if (level == null) return;
        for (BlockPos p : new BlockPos[]{worldPosition, worldPosition.above()}) {
            BlockState s = level.getBlockState(p);
            if (s.is(getBlockState().getBlock()) && s.getValue(CabinetBlock.CLOSED) != c)
                level.setBlock(p, s.setValue(CabinetBlock.CLOSED, c), Block.UPDATE_CLIENTS);
        }
    }

    public void setOpen(int n, boolean o) {
        if (open[n] == o) return;
        open[n] = o;
        overload[n] = 0;
        setChanged();
        syncStates();
    }

    /** Clears a trip and closes again (a feeder, or the switch of an incomer / tie). */
    public void reset(int n) {
        if (!feeder()) {
            tripped[0] = false;
            overload[0] = 0;
            setSwitch(true);
            setChanged();
            return;
        }
        if (!tripped[n] && !open[n]) return;
        tripped[n] = false;
        open[n] = false;
        overload[n] = 0;
        setChanged();
        syncStates();
    }

    public void setRated(int n, int fe) {
        rated[n] = Math.max(0, fe);
        setChanged();
    }

    public void setName(int n, String name) {
        String t = name == null ? "" : name.strip();
        names[n] = t.length() > NAME_MAX ? t.substring(0, NAME_MAX) : t;
        setChanged();
    }

    /** A GUI action (CabinetActionPayload, server side): slot = feeder 0..3 (incomer / tie: 0). */
    public void action(int action, int slot, int value, String text) {
        int n = feeder() ? Math.max(0, Math.min(3, slot)) : 0;
        switch (action) {
            case ACT_OPEN -> { if (feeder()) setOpen(n, true); else setClosed(false); }
            case ACT_CLOSE -> { if (feeder()) { if (!tripped[n]) setOpen(n, false); } else setClosed(true); }
            case ACT_RESET -> reset(n);
            case ACT_RATED -> setRated(n, value);
            case ACT_NAME -> setName(n, text);
            case ACT_COUNT -> setCount(value);
            case ACT_FACE -> setFace(n, value);
            default -> { }
        }
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public void addViewer() {
        viewers++;
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    public void removeViewer() { viewers = Math.max(0, viewers - 1); }

    /** Player click: a drawer of a feeder cabinet toggles its breaker (reset when tripped), the switch of an incomer or
     * tie toggles (reset when tripped); shift shows the state. y = the click height on the model (0..32 px). */
    public Component use(Direction face, double y, boolean sneak) {
        switch (kind()) {
            case FEEDER -> {
                if (face == facing() && !sneak) {
                    int n = 3 - Math.max(0, Math.min(3, (int) Math.floor((y - 4) / 6)));
                    if (tripped[n] || open[n]) reset(n); else setOpen(n, true);
                    return Component.translatable("message.mekanismdieselgenerators.feeder", n + 1,
                            Component.translatable("status.mekanismdieselgenerators.feeder." + STATE_KEYS[open[n] ? OPEN : ON]));
                }
                MutableComponent line = Component.empty();
                for (int n = 0; n < 4; n++) {
                    if (n > 0) line.append(" | ");
                    line.append(Component.translatable("message.mekanismdieselgenerators.feeder_line", n + 1,
                            Component.translatable("status.mekanismdieselgenerators.feeder." + STATE_KEYS[feederState(n)]),
                            String.format(java.util.Locale.ROOT, "%.0f", flow(n))));
                }
                return line;
            }
            default -> {
                if (face.getAxis().isVertical() || sneak) {
                    return Component.translatable("message.mekanismdieselgenerators.switch_status",
                            Component.translatable("status.mekanismdieselgenerators.switch." + (tripped[0] ? "tripped" : closed() ? "closed" : "open")),
                            String.format(java.util.Locale.ROOT, "%.0f", flow(0)));
                }
                if (tripped[0]) reset(0); else setClosed(!closed());
                return Component.translatable("message.mekanismdieselgenerators.switch",
                        Component.translatable("status.mekanismdieselgenerators.switch." + (closed() ? "closed" : "open")));
            }
        }
    }

    // ------------------------------------------------------------------------------------------ automation (api/MachineInfo)
    /** Signals: feeders F1_..F4_ CLOSED, TRIPPED, OVERLOAD, FE_T (1 s average), RATED, TRIPS; incomer / tie CLOSED,
     * TRIPPED, OVERLOAD, RATED, TRIPS and FE_T; LIVE. */
    public void signals(Map<String, Double> m) {
        m.put("LIVE", live() ? 1.0 : 0.0);
        if (feeder()) {
            double total = 0;
            for (int n = 0; n < 4; n++) {
                String k = "F" + (n + 1) + "_";
                m.put(k + "CLOSED", !open[n] && !tripped[n] ? 1.0 : 0.0);
                m.put(k + "TRIPPED", tripped[n] ? 1.0 : 0.0);
                m.put(k + "OVERLOAD", overload[n] > 0 && !tripped[n] ? 1.0 : 0.0);
                m.put(k + "FE_T", flow(n));
                m.put(k + "RATED", (double) ratedOf(n));
                m.put(k + "TRIPS", (double) trips[n]);
                m.put(k + "FACE", (double) faceCode(n));
                total += flow(n);
            }
            m.put("FEEDERS", (double) count);
            m.put("FE_T", total);
        } else {
            m.put("CLOSED", closed() ? 1.0 : 0.0);
            m.put("TRIPPED", tripped[0] ? 1.0 : 0.0);
            m.put("OVERLOAD", overload[0] > 0 && !tripped[0] ? 1.0 : 0.0);
            m.put("RATED", (double) ratedOf(0));
            m.put("TRIPS", (double) trips[0]);
            m.put("FE_T", flow(0));
        }
    }

    /** Commands: OPEN / CLOSE / RESET with the feeder number 1..4 (0 = all four), RATED1..RATED4 = FE/t, FEEDERS = number in use
     * (1..4), FACE1..FACE4 = exit face code (0 upper left, 1 upper right, 2 top, 3 upper back, 4 lower left, 5 lower right, 6 bottom,
     * 7 lower back, 8 standard); incomer and
     * tie: OPEN, CLOSE, RESET, RATED. False when the cabinet has no such command. */
    public boolean command(String key, double value) {
        if (feeder()) {
            if (key.length() == 6 && key.startsWith("RATED") && key.charAt(5) >= '1' && key.charAt(5) <= '4') {
                setRated(key.charAt(5) - '1', (int) Math.min(Integer.MAX_VALUE, Math.round(value)));
                return true;
            }
            if (key.equals("FEEDERS")) return setCount((int) Math.round(value)) || true;
            if (key.length() == 5 && key.startsWith("FACE") && key.charAt(4) >= '1' && key.charAt(4) <= '4') {
                setFace(key.charAt(4) - '1', (int) Math.round(value));
                return true;
            }
            if (!key.equals("OPEN") && !key.equals("CLOSE") && !key.equals("RESET")) return false;
            int v = (int) Math.round(value);
            if (v < 0 || v > 4) return true;
            for (int n = 0; n < 4; n++) {
                if (v != 0 && v != n + 1) continue;
                switch (key) {
                    case "OPEN" -> setOpen(n, true);
                    case "CLOSE" -> { if (!tripped[n]) setOpen(n, false); }
                    default -> reset(n);
                }
            }
            return true;
        }
        switch (key) {
            case "OPEN" -> setClosed(false);
            case "CLOSE" -> setClosed(true);
            case "RESET" -> reset(0);
            case "RATED" -> setRated(0, (int) Math.min(Integer.MAX_VALUE, Math.round(value)));
            default -> { return false; }
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------ saving
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        int o = 0, t = 0;
        for (int n = 0; n < 4; n++) {
            if (open[n]) o |= 1 << n;
            if (tripped[n]) t |= 1 << n;
            if (!names[n].isEmpty()) tag.putString("Name" + n, names[n]);
        }
        tag.putInt("Open", o);
        tag.putInt("Tripped", t);
        tag.putIntArray("Rated", rated);
        tag.putIntArray("Faces", faceSel);
        tag.putInt("Count", count);
        tag.putIntArray("Trips", trips);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        int o = tag.getInt("Open"), t = tag.getInt("Tripped");
        int[] r = tag.getIntArray("Rated"), tr = tag.getIntArray("Trips"), fs = tag.getIntArray("Faces");
        count = tag.contains("Count") ? Math.max(1, Math.min(4, tag.getInt("Count"))) : 4;
        for (int n = 0; n < 4; n++) {
            open[n] = (o >> n & 1) != 0;
            tripped[n] = (t >> n & 1) != 0;
            rated[n] = n < r.length ? r[n] : 0;
            trips[n] = n < tr.length ? tr[n] : 0;
            faceSel[n] = n < fs.length ? fs[n] : FACE_DEFAULT;
            names[n] = tag.getString("Name" + n);
        }
        // client copy of the live readings (update tag only)
        int[] f = tag.getIntArray("Flow"), ov = tag.getIntArray("Over");
        for (int n = 0; n < 5 && n < f.length; n++) clientFlow[n] = f[n];
        for (int n = 0; n < 4 && n < ov.length; n++) overload[n] = ov[n];
        clientLive = tag.getBoolean("Live");
        int[] rn = tag.getIntArray("RatedNow");
        for (int n = 0; n < 4 && n < rn.length; n++) clientRated[n] = rn[n];
    }

    /** What the GUI shows: the saved state plus the live readings. */
    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        CompoundTag tag = saveWithoutMetadata(lookup);
        int[] f = new int[5];
        for (int n = 0; n < 5; n++) f[n] = (int) Math.round(flow(n));
        tag.putIntArray("Flow", f);
        tag.putIntArray("Over", overload.clone());
        tag.putBoolean("Live", live());
        int[] r = new int[4];
        for (int n = 0; n < 4; n++) r[n] = ratedOf(n);
        tag.putIntArray("RatedNow", r);
        return tag;
    }

    @Override
    public net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    /** Server data for the Jade tooltip. */
    public void writeJade(CompoundTag d) {
        d.putString("Kind", kind().name());
        if (feeder()) {
            for (int n = 0; n < 4; n++) {
                d.putInt("State" + n, feederState(n));
                d.putInt("Flow" + n, (int) Math.round(flow(n)));
                d.putInt("Rated" + n, ratedOf(n));
            }
        } else {
            d.putBoolean("Closed", closed());
            d.putInt("Flow0", (int) Math.round(flow(0)));
        }
    }
}
