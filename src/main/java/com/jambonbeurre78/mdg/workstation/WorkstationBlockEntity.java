package com.jambonbeurre78.mdg.workstation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.wrapper.InvWrapper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * Workstation of a villager profession: a chest of its own (18 slots, an item handler for hoppers and pipes) and the brain
 * of the villager's job. Every couple of seconds it looks for the villager whose job site it is, then for a task
 * ({@code T}, found by the subclass within a radius, loaded chunks only); the villager walks there, works for a few seconds
 * (faster at higher levels) and the subclass carries the task out. A task the villager cannot do (nothing to do it with)
 * only makes it shake its head, and the subclass remembers why. The stock is this chest first, then the containers next to it.
 */
public abstract class WorkstationBlockEntity<T> extends RandomizableContainerBlockEntity {
    public static final int SLOTS = 18;

    private enum Phase { IDLE, WALK, WORK }

    private NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private final InvWrapper stock = new InvWrapper(this);

    // the job in progress (not saved: the villager just looks again after a reload)
    private Phase phase = Phase.IDLE;
    @Nullable private BlockPos target;
    @Nullable private Object key;
    private boolean blocked;
    private int timer, duration;
    private long retryAt;

    protected WorkstationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public IItemHandler stock() { return stock; }

    public boolean busy() { return phase != Phase.IDLE; }

    // ------------------------------------------------------------------ what a profession provides
    protected abstract VillagerProfession profession();

    protected abstract int radius();

    /** Ticks of work at each villager level (novice .. master). */
    protected abstract int[] workTicks();

    protected abstract String nameKey();

    /** The task to do next within the radius (tasks the villager can do first), or null. */
    @Nullable
    protected abstract T findTask(ServerLevel sl);

    /** The same job again at its place, as it is now, or null once there is nothing left to do. */
    @Nullable
    protected abstract T taskAt(ServerLevel sl, BlockPos pos);

    protected abstract BlockPos pos(T task);

    protected abstract Vec3 center(T task);

    /** Identity of the job: when it changes while the villager walks, the job is dropped and looked for again. */
    protected abstract Object key(T task);

    /** Whether the villager cannot do the task (no part, no room, a cause that is still there). */
    protected abstract boolean isBlocked(T task);

    /** The villager arrived but cannot work: remember why. */
    protected abstract void onBlocked(T task);

    /** The work is done; true when it succeeded (otherwise the villager shakes its head and waits longer). */
    protected abstract boolean perform(ServerLevel sl, T task, Villager v);

    /** Nothing to do any more: forget what was missing. */
    protected abstract void onIdle();

    /** Sound of one stroke of work (every half second). */
    protected abstract void workSound(ServerLevel sl, Villager v, int stroke);

    protected List<ItemStack> defaultStock() { return List.of(); }

    /** A fresh workstation of a village or structure (or set a loot table with setLootTable). */
    public void fillDefaultStock() {
        for (ItemStack s : defaultStock()) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).isEmpty()) { items.set(i, s.copy()); break; }
            }
        }
        setChanged();
    }

    // ------------------------------------------------------------------ container
    @Override
    protected Component getDefaultName() { return Component.translatable(nameKey()); }

    @Override
    protected NonNullList<ItemStack> getItems() { return items; }

    @Override
    protected void setItems(NonNullList<ItemStack> list) { items = list; }

    @Override
    protected AbstractContainerMenu createMenu(int id, Inventory inv) { return new ChestMenu(MenuType.GENERIC_9x2, id, inv, this, 2); }

    @Override
    public int getContainerSize() { return SLOTS; }

    // ------------------------------------------------------------------ the job
    public void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        long t = sl.getGameTime();
        if (phase == Phase.IDLE) {
            if (t % 40 != 0 || t < retryAt) return;
            Villager v = findVillager(sl);
            if (t % 200 == 0)
            if (v == null) return;
            T task = findTask(sl);
            if (task == null) {
                onIdle();
                return;
            }
            target = pos(task);
            key = key(task);
            blocked = isBlocked(task);
            phase = Phase.WALK;
            timer = 0;
            return;
        }
        Villager v = findVillager(sl);
        T task = target == null ? null : taskAt(sl, target);
        if (v == null || task == null || !key(task).equals(key)) {
            stop(0);
            return;
        }
        Vec3 center = center(task);
        if (phase == Phase.WALK) {
            if (++timer > 600) { stop(400); return; }
            if (timer % 10 == 1) v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(target, 0.6f, 2));
            if (v.position().distanceToSqr(center) > 64.0) return;
            v.getNavigation().stop();
            if (blocked) {
                // nothing to do it with: shake the head, remember why, try again later
                v.playSound(SoundEvents.VILLAGER_NO, 1.0f, v.getVoicePitch());
                onBlocked(task);
                stop(600);
                return;
            }
            phase = Phase.WORK;
            timer = 0;
            int[] ticks = workTicks();
            int lvl = Math.max(1, Math.min(ticks.length, v.getVillagerData().getLevel()));
            duration = ticks[lvl - 1];
            return;
        }
        // working
        if (v.position().distanceToSqr(center) > 144.0) { stop(0); return; }
        timer++;
        if (timer % 10 == 5) {
            v.getNavigation().stop();
            v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
            v.getLookControl().setLookAt(center.x, center.y, center.z);
            v.swing(InteractionHand.MAIN_HAND);
            workSound(sl, v, timer / 10);
        }
        if (timer < duration) return;
        stop(perform(sl, task, v) ? 0 : 600);
    }

    private void stop(int cooldown) {
        phase = Phase.IDLE;
        target = null;
        key = null;
        timer = 0;
        if (level != null) retryAt = level.getGameTime() + cooldown;
    }

    @Nullable
    protected Villager findVillager(ServerLevel sl) {
        GlobalPos me = GlobalPos.of(sl.dimension(), worldPosition);
        double r = radius() + 16;
        VillagerProfession prof = profession();
        List<Villager> list = sl.getEntitiesOfClass(Villager.class, new AABB(worldPosition).inflate(r),
                v -> v.isAlive() && !v.isSleeping() && v.getVillagerData().getProfession() == prof
                        && v.getBrain().getMemory(MemoryModuleType.JOB_SITE).map(me::equals).orElse(false));
        return list.isEmpty() ? null : list.get(0);
    }

    // ------------------------------------------------------------------ stock: this chest first, then the containers next to it
    protected List<IItemHandler> sources() {
        List<IItemHandler> list = new ArrayList<>();
        list.add(stock);
        if (level == null) return list;
        for (Direction d : Direction.values()) {
            BlockPos p = worldPosition.relative(d);
            if (!level.hasChunkAt(p)) continue;
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, p, d.getOpposite());
            if (h != null) list.add(h);
        }
        return list;
    }

    protected boolean hasStock(Predicate<ItemStack> filter) { return !take(filter, true).isEmpty(); }

    /** One item matching the filter from the stock (simulated or not). */
    protected ItemStack take(Predicate<ItemStack> filter, boolean simulate) {
        for (IItemHandler h : sources()) {
            for (int i = 0; i < h.getSlots(); i++) {
                if (!filter.test(h.getStackInSlot(i))) continue;
                ItemStack got = h.extractItem(i, 1, simulate);
                if (!got.isEmpty()) return got;
            }
        }
        return ItemStack.EMPTY;
    }

    /** Puts items into the stock, then the containers next to it; returns what did not fit. */
    protected ItemStack store(ItemStack stack, boolean simulate) {
        ItemStack rest = stack;
        for (IItemHandler h : sources()) {
            rest = ItemHandlerHelper.insertItemStacked(h, rest, simulate);
            if (rest.isEmpty()) break;
        }
        return rest;
    }
}
