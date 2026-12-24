package com.jambonbeurre78.mdg.operator;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.mechanic.ModVillagers;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.workstation.WorkstationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;

/**
 * Control desk of the refinery operator villager (see {@link WorkstationBlockEntity} for the job). Within the configured
 * radius (loaded chunks only) it looks after the process units, which all are {@link ProcessControllerBlockEntity}: first a
 * unit stopped by a full item output (coke, sulphur, sludge): the operator takes the items to the desk's stock, or to a
 * container next to it; then a motor that tripped: it resets the protection, the same call as the player's button or the
 * PLC's RESET, but only when the cause is gone (winding cooled, power in the buffer, not held off by redstone). Otherwise
 * it shakes its head and the desk remembers the cause, shown on right-click. It never makes items, fluids or energy.
 */
public class ControlDeskBlockEntity extends WorkstationBlockEntity<ControlDeskBlockEntity.Task> {
    public static final String CAUSE_KEY = "message.mekanismdieselgenerators.operator_cause.";

    /** What stopped the last visit (a cause id, shown to players who open the desk), null when nothing. */
    @Nullable private String missing;
    private String missingUnit = "";
    /** Testing: a smaller radius, so that the desks of tests standing side by side do not see each other's units. */
    public int radiusOverride;

    public ControlDeskBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CONTROL_DESK.get(), pos, state);
    }

    @Nullable
    public String missing() { return missing; }

    /** Translation key of the unit the cause belongs to. */
    public String missingUnit() { return missingUnit; }

    @Override
    protected String nameKey() { return "block.mekanismdieselgenerators.control_desk"; }

    @Override
    protected VillagerProfession profession() { return ModVillagers.OPERATOR.get(); }

    @Override
    protected int radius() { return radiusOverride > 0 ? radiusOverride : Config.OPERATOR_RADIUS.get(); }

    @Override
    protected int[] workTicks() { return ModVillagers.OPERATOR_WORK_TICKS; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        if (missing != null) {
            tag.putString("missing", missing);
            tag.putString("missingUnit", missingUnit);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        missing = tag.contains("missing") ? tag.getString("missing") : null;
        missingUnit = tag.getString("missingUnit");
    }

    // ------------------------------------------------------------------ the job
    public enum Kind { COLLECT, RESTART }

    /** A unit to look after; {@code cause} is why the operator cannot do it (null: it can). */
    public record Task(ProcessControllerBlockEntity unit, Kind kind, @Nullable String cause) {
        record Key(BlockPos pos, Kind kind, @Nullable String cause) {}

        Key key() { return new Key(unit.getBlockPos(), kind, cause); }
    }

    @Override
    protected BlockPos pos(Task task) { return task.unit().getBlockPos(); }

    @Override
    protected Vec3 center(Task task) { return Vec3.atCenterOf(task.unit().getBlockPos()); }

    @Override
    protected Object key(Task task) { return task.key(); }

    @Override
    protected boolean isBlocked(Task task) { return task.cause() != null; }

    @Override
    protected void onBlocked(Task task) { remember(task.unit(), task.cause()); }

    @Override
    protected void onIdle() {
        if (missing != null) { missing = null; setChanged(); }
    }

    private void remember(ProcessControllerBlockEntity unit, @Nullable String cause) {
        missing = cause;
        missingUnit = unit.getBlockState().getBlock().getDescriptionId();
        setChanged();
    }

    @Override
    protected void workSound(ServerLevel sl, Villager v, int stroke) {
        sl.playSound(null, v.blockPosition(), stroke % 2 == 0 ? SoundEvents.UI_BUTTON_CLICK.value() : SoundEvents.LEVER_CLICK,
                SoundSource.NEUTRAL, 0.6f, 1.2f);
    }

    @Override
    protected boolean perform(ServerLevel sl, Task task, Villager v) {
        ProcessControllerBlockEntity u = task.unit();
        boolean done;
        if (task.kind() == Kind.COLLECT) {
            done = collect(u);
            if (!done) remember(u, "stock_full");
        } else {
            u.resetTrip();                       // the player's path (button / PLC RESET); it refuses while the winding is hot
            done = !u.tripped();
            if (!done) remember(u, "hot");
        }
        if (done) {
            sl.playSound(null, v.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.NEUTRAL, 0.5f, 1.6f);
            if (missing != null) { missing = null; setChanged(); }
        } else {
            v.playSound(SoundEvents.VILLAGER_NO, 1.0f, v.getVoicePitch());
        }
        return done;
    }

    /** Takes what fits of the unit's item output into the stock (then the containers next to the desk). */
    private boolean collect(ProcessControllerBlockEntity u) {
        ItemStack have = u.refineryItem();
        if (have.isEmpty()) return true;
        int fit = have.getCount() - store(have.copy(), true).getCount();
        if (fit <= 0) return false;
        ItemStack got = u.refineryItems(outPort(u)).extractItem(0, fit, false);
        ItemStack rest = store(got, false);
        if (!rest.isEmpty() && level != null) {        // cannot happen after the simulation; nothing is lost silently
            net.minecraft.world.Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 1, worldPosition.getZ() + 0.5, rest);
        }
        return true;
    }

    private static int outPort(ProcessControllerBlockEntity u) {
        for (var sl : u.unit.slots()) if (!sl.input() && sl.isItem()) return sl.port();
        return -1;
    }

    /** Why a tripped motor cannot be restarted yet, or null when the cause is gone. */
    @Nullable
    private static String restartBlocker(ProcessControllerBlockEntity m) {
        if (m.windingC() >= ProcessControllerBlockEntity.RESET_C) return "hot";
        if (m.energy() <= 0) return "no_power";
        if (!m.motorEnabled()) return "redstone";
        return null;
    }

    @Nullable
    private Task taskFor(ProcessControllerBlockEntity p) {
        if (p.isRemoved() || p.getLevel() != level) return null;
        if (p.unit != null && p.refineryItemOutFull()) {
            ItemStack have = p.refineryItem();
            boolean room = store(have.copyWithCount(1), true).isEmpty();
            return new Task(p, Kind.COLLECT, room ? null : "stock_full");
        }
        if (p.type.isMotor() && p.tripped()) return new Task(p, Kind.RESTART, restartBlocker(p));
        return null;
    }

    /** Units of the loaded chunks within the radius: what the operator can do first (items before restarts), the nearest of each. */
    @Nullable
    @Override
    protected Task findTask(ServerLevel sl) {
        int r = radius();
        double r2 = (double) r * r;
        Task[] best = new Task[4];            // collect, restart, then the blocked ones
        double[] dist = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
        for (int cx = (worldPosition.getX() - r) >> 4; cx <= (worldPosition.getX() + r) >> 4; cx++) {
            for (int cz = (worldPosition.getZ() - r) >> 4; cz <= (worldPosition.getZ() + r) >> 4; cz++) {
                LevelChunk chunk = sl.getChunkSource().getChunkNow(cx, cz);       // never loads a chunk
                if (chunk == null) continue;
                for (var be : new ArrayList<>(chunk.getBlockEntities().values())) {
                    if (!(be instanceof ProcessControllerBlockEntity p)) continue;
                    double d = p.getBlockPos().distSqr(worldPosition);
                    if (d > r2) continue;
                    Task t = taskFor(p);
                    if (t == null) continue;
                    int slot = (t.cause() != null ? 2 : 0) + (t.kind() == Kind.COLLECT ? 0 : 1);
                    if (d < dist[slot]) { dist[slot] = d; best[slot] = t; }
                }
            }
        }
        for (Task t : best) if (t != null) { return t; }
        return null;
    }

    @Nullable
    @Override
    protected Task taskAt(ServerLevel sl, BlockPos pos) {
        if (!sl.hasChunkAt(pos) || !(sl.getBlockEntity(pos) instanceof ProcessControllerBlockEntity p)) return null;
        return taskFor(p);
    }
}
