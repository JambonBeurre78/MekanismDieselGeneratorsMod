package com.jambonbeurre78.mdg.mechanic;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.Maintenance;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import com.jambonbeurre78.mdg.registry.ModItems;
import com.jambonbeurre78.mdg.workstation.WorkstationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Workbench of the mechanic villager: a chest of its own (18 slots, an item handler for hoppers and pipes) and the
 * brain of the villager's job. Every couple of seconds it looks for the villager whose job site it is, then for an
 * engine within the configured radius (chunks that are loaded only) with a broken part or low oil; the villager walks
 * there, works for a few seconds (faster at higher levels) and gives the engine the part or oil can through
 * {@link GensetControllerBlockEntity#service}, the same path as a player. The part comes from the stock here first, then
 * from containers next to the workbench. Without it the villager only goes and shakes its head, and the workbench
 * remembers what is missing. Engines that were switched on start again by themselves once repaired.
 */
public class MechanicWorkbenchBlockEntity extends WorkstationBlockEntity<MechanicWorkbenchBlockEntity.Task> {
    /** What the mechanic lacked at its last visit (shown to players who open the workbench), null when nothing. */
    @Nullable private Item missing;

    public MechanicWorkbenchBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.MECHANIC_WORKBENCH.get(), pos, state);
    }

    @Nullable
    public Item missing() { return missing; }

    @Override
    protected List<ItemStack> defaultStock() { return ModVillagers.defaultStock(); }

    @Override
    protected String nameKey() { return "block.mekanismdieselgenerators.mechanic_workbench"; }

    @Override
    protected VillagerProfession profession() { return ModVillagers.MECHANIC.get(); }

    @Override
    protected int radius() { return Config.MECHANIC_RADIUS.get(); }

    @Override
    protected int[] workTicks() { return ModVillagers.MECHANIC_WORK_TICKS; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.saveAdditional(tag, lookup);
        if (missing != null) tag.putString("missing", BuiltInRegistries.ITEM.getKey(missing).toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
        super.loadAdditional(tag, lookup);
        missing = null;
        if (tag.contains("missing")) {
            ResourceLocation id = ResourceLocation.tryParse(tag.getString("missing"));
            if (id != null) missing = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
        }
    }

    // ------------------------------------------------------------------ the job
    public enum Kind { PART, OIL }

    public record Task(GensetControllerBlockEntity engine, Kind kind) {
        Item item() { return kind == Kind.PART ? engine.maintenance().broken().item() : ModItems.ENGINE_OIL.get(); }
    }

    @Override
    protected BlockPos pos(Task task) { return task.engine().getBlockPos(); }

    @Override
    protected Vec3 center(Task task) { return task.engine().engineCenter(); }

    @Override
    protected Object key(Task task) { return task.item(); }

    @Override
    protected boolean isBlocked(Task task) {
        Item item = task.item();
        return !hasStock(s -> s.is(item));
    }

    @Override
    protected void onBlocked(Task task) {
        missing = task.item();
        setChanged();
    }

    @Override
    protected void onIdle() {
        if (missing != null) { missing = null; setChanged(); }
    }

    @Override
    protected void workSound(ServerLevel sl, Villager v, int stroke) {
        sl.playSound(null, v.blockPosition(), stroke % 2 == 0 ? SoundEvents.ANVIL_PLACE : SoundEvents.IRON_GOLEM_REPAIR,
                SoundSource.NEUTRAL, 0.6f, 1.2f);
    }

    @Override
    protected boolean perform(ServerLevel sl, Task task, Villager v) {
        int cans = task.kind() == Kind.OIL ? 4 : 1;      // top the sump up to a reasonable level in one visit
        boolean done = false;
        for (int i = 0; i < cans; i++) {
            Item item = task.item();
            ItemStack one = take(s -> s.is(item), true);
            if (one.isEmpty() || !task.engine().service(one)) break;
            take(s -> s.is(item), false);
            done = true;
            if (task.kind() == Kind.OIL && task.engine().maintenance().oilWithLoop() >= 0.5) break;
        }
        if (done) {
            sl.playSound(null, v.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.6f, 1.4f);
            if (missing != null) { missing = null; setChanged(); }
        } else {
            missing = task.item();
            setChanged();
            v.playSound(SoundEvents.VILLAGER_NO, 1.0f, v.getVoicePitch());
        }
        return done;
    }

    /** Engines of the loaded chunks within the radius: a broken part first, then low oil; the nearest of each. */
    @Nullable
    @Override
    protected Task findTask(ServerLevel sl) {
        int r = radius();
        double r2 = (double) r * r;
        Task part = null, oil = null;
        double partD = Double.MAX_VALUE, oilD = Double.MAX_VALUE;
        for (int cx = (worldPosition.getX() - r) >> 4; cx <= (worldPosition.getX() + r) >> 4; cx++) {
            for (int cz = (worldPosition.getZ() - r) >> 4; cz <= (worldPosition.getZ() + r) >> 4; cz++) {
                LevelChunk chunk = sl.getChunkSource().getChunkNow(cx, cz);       // never loads a chunk
                if (chunk == null) continue;
                for (var be : new ArrayList<>(chunk.getBlockEntities().values())) {
                    if (!(be instanceof GensetControllerBlockEntity g) || g.isRemoved()) continue;
                    double d = g.getBlockPos().distSqr(worldPosition);
                    if (d > r2) continue;
                    Maintenance m = g.maintenance();
                    if (m.broken() != null) {
                        if (d < partD) { partD = d; part = new Task(g, Kind.PART); }
                    } else if (m.oilWithLoop() < Maintenance.WARN_OIL && d < oilD) {
                        oilD = d;
                        oil = new Task(g, Kind.OIL);
                    }
                }
            }
        }
        return part != null ? part : oil;
    }

    @Nullable
    @Override
    protected Task taskAt(ServerLevel sl, BlockPos pos) {
        if (!sl.hasChunkAt(pos) || !(sl.getBlockEntity(pos) instanceof GensetControllerBlockEntity g) || g.isRemoved()) return null;
        Maintenance m = g.maintenance();
        if (m.broken() != null) return new Task(g, Kind.PART);
        return m.oilWithLoop() < Maintenance.WARN_OIL + 0.3 ? new Task(g, Kind.OIL) : null;
    }
}
