package com.jambonbeurre78.mdg.itemtube;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * One cell of item tube: the wrench setting of each side, the stacks travelling through it (each with the way planned by
 * the network and its progress across the cell: 0 at the side it came in by, 1 at the side it leaves by), the glass.
 * Server: pulls from the inventories on its pull sides (straight into the destination when no tube with glass is on the
 * way, else as stacks in transit), moves its stacks on (a full next tube or a full inventory holds
 * them back: nothing is lost) and delivers. Client: only what is needed to draw the items behind the glass.
 */
public class ItemTubeBlockEntity extends com.jambonbeurre78.mdg.conn.ConnectedBlockEntity {
    public enum Mode { NORMAL, PULL, OFF }

    /** A stack on its way. */
    static final class Item {
        ItemStack stack;
        Direction in;           // side of this cell it came in by
        Direction[] path;       // exit out of each cell from this one on
        int idx;
        float progress;
        long stamp = -1;        // game tick it arrived: it moves from the next one
        @Nullable BlockPos source;
    }

    private final Mode[] modes = new Mode[6];
    private final List<Item> items = new ArrayList<>();
    private ItemStack glass = ItemStack.EMPTY;
    private int syncTimer;
    private boolean sending;
    /** Which of the destinations that take a stack is next (round robin; kept here, a rebuilt network would start again). */
    private int turn;

    /** Client copy of the first stacks (see ItemTubeRenderer). */
    public record Seen(ItemStack stack, Direction in, Direction out, float progress, long at) {}
    public List<Seen> seen = List.of();
    public float seenRate = 0.1f;

    /** As 1.5.0: its sides taken again from what is round it at its first tick after each load. */
    @Override
    protected boolean reshapeOnLoad() { return true; }

    public ItemTubeBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ITEM_TUBE.get(), pos, state);
        java.util.Arrays.fill(modes, Mode.NORMAL);
    }

    public Mode mode(Direction d) { return modes[d.get3DDataValue()]; }

    Mode cycle(Direction d) {
        Mode m = Mode.values()[(mode(d).ordinal() + 1) % Mode.values().length];
        modes[d.get3DDataValue()] = m;
        setChanged();
        return m;
    }

    public void setMode(Direction d, Mode m) {
        modes[d.get3DDataValue()] = m;
        setChanged();
    }

    void setGlass(ItemStack g) { glass = g; setChanged(); }

    ItemStack takeGlass() {
        ItemStack g = glass.isEmpty() ? new ItemStack(Items.GLASS) : glass;
        glass = ItemStack.EMPTY;
        setChanged();
        return g;
    }

    public int packetCount() { return items.size(); }

    public int itemCount() {
        int n = 0;
        for (Item i : items) n += i.stack.getCount();
        return n;
    }

    /** Puts a stack in this tube as if it came out of an inventory on `side` (a test or a device); false when full. */
    public boolean insert(ItemStack stack, Direction side) {
        if (level == null || items.size() >= Config.TUBE_CAPACITY.get()) return false;
        ItemTubeNetwork.Route r = ItemTubeNetwork.of(level, worldPosition).plan(level, worldPosition, side, stack, worldPosition.relative(side), turn++);
        if (r == null) return false;
        add(stack, side, r, worldPosition.relative(side));
        return true;
    }

    private void add(ItemStack stack, Direction in, ItemTubeNetwork.Route r, BlockPos source) {
        Item it = new Item();
        it.stack = stack;
        it.in = in;
        it.path = r.path();
        it.source = source;
        it.stamp = level.getGameTime();
        items.add(it);
        setChanged();
    }

    /** Drops what the tube carries and its glass (the tube is broken). */
    void dropContents() {
        if (level == null) return;
        for (Item i : items) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, i.stack);
        items.clear();
        if (!glass.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, glass);
        glass = ItemStack.EMPTY;
    }

    // ------------------------------------------------------------------ server tick

    void serverTick() {
        if (!(level instanceof ServerLevel sl)) return;
        long now = sl.getGameTime();
        // placed without its connections (a command, a structure without them): those of what is round it
        ensureConn();
        ItemTubeNetwork net = ItemTubeNetwork.of(level, worldPosition);
        boolean fast = net.fast(level);
        pull(net, now, fast);
        if (!items.isEmpty()) {
            net.markBusy(level);
            float step = 1f / (fast ? Config.TUBE_FAST_TICKS.get() : Config.TUBE_SLOW_TICKS.get());
            List<Item> order = new ArrayList<>(items);
            order.sort(Comparator.comparingDouble((Item i) -> -i.progress));
            for (Item it : order) {
                if (it.stamp == now || !items.contains(it)) continue;
                it.progress += step;
                if (it.progress >= 1f) advance(net, it, now);
            }
        }
        if (getBlockState().getValue(ItemTubeBlock.GLASS)) {
            if (++syncTimer >= 5) {
                syncTimer = 0;
                if (!items.isEmpty() || sending) syncVisual(sl);
            }
        }
    }

    /** Takes stacks out of the inventories on the pull sides. */
    private void pull(ItemTubeNetwork net, long now, boolean fast) {
        int interval = (fast ? Config.TUBE_FAST_INTERVAL : Config.TUBE_SLOW_INTERVAL).get();
        if (Math.floorMod(now + worldPosition.hashCode(), interval) != 0) return;
        int max = (fast ? Config.TUBE_FAST_PULL : Config.TUBE_SLOW_PULL).get();
        for (Direction d : Direction.values()) {
            if (items.size() >= Config.TUBE_CAPACITY.get()) return;
            if (com.jambonbeurre78.mdg.conn.Conn.get(conn(), d) != com.jambonbeurre78.mdg.conn.Conn.PULL) continue;
            IItemHandler src = ItemTubeNetwork.handler(level, worldPosition, d);
            if (src == null) continue;
            BlockPos from = worldPosition.relative(d);
            for (int slot = 0; slot < src.getSlots(); slot++) {
                ItemStack sim = src.extractItem(slot, max, true);
                if (sim.isEmpty()) continue;
                ItemTubeNetwork.Route r = net.plan(level, worldPosition, d, sim, from, turn);
                if (r == null) continue;
                IItemHandler dst = ItemTubeNetwork.handler(level, r.dest().relative(r.destSide()), r.destSide().getOpposite());
                int fit = sim.getCount();
                if (dst != null) fit = sim.getCount() - ItemHandlerHelper.insertItem(dst, sim, true).getCount();
                if (fit <= 0) continue;
                ItemStack got = src.extractItem(slot, Math.min(fit, sim.getCount()), false);
                if (got.isEmpty()) continue;
                if (dst != null && !hasGlass(r)) {
                    // opaque line: no transit, straight into the destination (the rate is the pull rate)
                    ItemStack rest = ItemHandlerHelper.insertItem(dst, got, false);
                    if (!rest.isEmpty()) rest = ItemHandlerHelper.insertItem(src, rest, false);
                    if (!rest.isEmpty()) Containers.dropItemStack(level, worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5, rest);
                    turn++;
                    net.markBusy(level);
                    break;
                }
                add(got, d, r, from);
                turn++;
                net.markBusy(level);
                break;
            }
        }
    }

    /** Whether a tube with glass is on the way: only then are the items shown (and simulated) crossing the cells. */
    private boolean hasGlass(ItemTubeNetwork.Route r) {
        BlockPos cur = worldPosition;
        for (Direction d : r.path()) {
            if (!level.hasChunkAt(cur)) return true;
            BlockState s = level.getBlockState(cur);
            if (s.getBlock() instanceof ItemTubeBlock && s.getValue(ItemTubeBlock.GLASS)) return true;
            cur = cur.relative(d);
        }
        return false;
    }

    private void advance(ItemTubeNetwork net, Item it, long now) {
        float over = it.progress - 1f;
        it.progress = 1f;
        Direction d = it.path[it.idx];
        ItemTubeBlock.Side side = ItemTubeBlock.side(conn(), d);
        if (it.idx == it.path.length - 1) {
            // the last tube: into the inventory
            IItemHandler h = side == ItemTubeBlock.Side.PORT ? ItemTubeNetwork.handler(level, worldPosition, d) : null;
            if (h != null) {
                ItemStack rest = ItemHandlerHelper.insertItem(h, it.stack, false);
                if (rest.isEmpty()) { items.remove(it); setChanged(); return; }
                if (rest.getCount() != it.stack.getCount()) { it.stack = rest; setChanged(); }
            }
            if (now % 5 == 0) replan(net, it);
            return;
        }
        if (side != ItemTubeBlock.Side.TUBE) { replan(net, it); return; }
        // across the inline devices (no room in them: they only add the time it takes) into the next tube
        BlockPos cur = worldPosition.relative(d);
        int idx = it.idx + 1, delay = 0;
        Direction dd = d;
        while (level.hasChunkAt(cur) && !(level.getBlockState(cur).getBlock() instanceof ItemTubeBlock)) {
            if (idx >= it.path.length || !(level.getBlockState(cur).getBlock() instanceof ItemTubeNode)) { replan(net, it); return; }
            delay++;
            dd = it.path[idx++];
            cur = cur.relative(dd);
        }
        if (!level.hasChunkAt(cur) || !(level.getBlockEntity(cur) instanceof ItemTubeBlockEntity next)) { replan(net, it); return; }
        if (next.items.size() >= Config.TUBE_CAPACITY.get()) return;        // backed up: wait
        items.remove(it);
        it.in = dd.getOpposite();
        it.idx = idx;
        it.progress = over - delay;
        it.stamp = now;
        next.items.add(it);
        next.setChanged();
        setChanged();
    }

    /** The way is no longer good (a destination full or gone, a tube taken out): a new one from here, else wait. */
    private void replan(ItemTubeNetwork net, Item it) {
        ItemTubeNetwork.Route r = net.plan(level, worldPosition, it.in, it.stack, it.source, turn++);
        if (r == null) return;
        it.path = r.path();
        it.idx = 0;
    }

    // ------------------------------------------------------------------ client sync (glass window)

    private void syncVisual(ServerLevel sl) {
        Packet<ClientGamePacketListener> p = ClientboundBlockEntityDataPacket.create(this);
        ChunkPos cp = new ChunkPos(worldPosition);
        for (ServerPlayer pl : sl.getChunkSource().chunkMap.getPlayers(cp, false)) pl.connection.send(p);
        sending = !items.isEmpty();       // one more update after the last item left, to empty the window
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        ListTag vis = new ListTag();
        for (int i = 0; i < items.size() && vis.size() < 3; i++) {
            Item it = items.get(i);
            CompoundTag c = new CompoundTag();
            c.put("Item", it.stack.copyWithCount(1).save(registries));
            c.putByte("In", (byte) it.in.get3DDataValue());
            c.putByte("Out", (byte) it.path[it.idx].get3DDataValue());
            c.putFloat("P", it.progress);
            vis.add(c);
        }
        tag.put("Vis", vis);
        tag.putFloat("Rate", level == null ? 0.1f : 1f / ItemTubeNetwork.of(level, worldPosition).ticksPerBlock(level));
        return tag;
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    // ------------------------------------------------------------------ save / load

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        byte[] b = new byte[6];
        for (int i = 0; i < 6; i++) b[i] = (byte) modes[i].ordinal();
        tag.putByteArray("Sides", b);
        if (!glass.isEmpty()) tag.put("Glass", glass.save(registries));
        ListTag list = new ListTag();
        for (Item it : items) {
            CompoundTag c = new CompoundTag();
            c.put("Stack", it.stack.save(registries));
            c.putByte("In", (byte) it.in.get3DDataValue());
            byte[] path = new byte[it.path.length];
            for (int i = 0; i < path.length; i++) path[i] = (byte) it.path[i].get3DDataValue();
            c.putByteArray("Path", path);
            c.putInt("Idx", it.idx);
            c.putFloat("P", it.progress);
            if (it.source != null) c.putLong("Source", it.source.asLong());
            list.add(c);
        }
        tag.put("Items", list);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        byte[] b = tag.getByteArray("Sides");
        for (int i = 0; i < 6 && i < b.length; i++) modes[i] = Mode.values()[Math.floorMod(b[i], Mode.values().length)];
        glass = tag.contains("Glass") ? ItemStack.parse(registries, tag.get("Glass")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
        items.clear();
        for (Tag t : tag.getList("Items", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            ItemStack s = ItemStack.parse(registries, c.get("Stack")).orElse(ItemStack.EMPTY);
            byte[] path = c.getByteArray("Path");
            if (s.isEmpty() || path.length == 0) continue;
            Item it = new Item();
            it.stack = s;
            it.in = Direction.from3DDataValue(c.getByte("In"));
            it.path = new Direction[path.length];
            for (int i = 0; i < path.length; i++) it.path[i] = Direction.from3DDataValue(path[i]);
            it.idx = Math.min(c.getInt("Idx"), path.length - 1);
            it.progress = c.getFloat("P");
            it.source = c.contains("Source") ? BlockPos.of(c.getLong("Source")) : null;
            items.add(it);
        }
        if (tag.contains("Vis")) {
            long now = level == null ? 0 : level.getGameTime();
            List<Seen> l = new ArrayList<>();
            for (Tag t : tag.getList("Vis", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                ItemStack s = ItemStack.parse(registries, c.get("Item")).orElse(ItemStack.EMPTY);
                if (!s.isEmpty()) l.add(new Seen(s, Direction.from3DDataValue(c.getByte("In")), Direction.from3DDataValue(c.getByte("Out")), c.getFloat("P"), now));
            }
            seen = l;
            seenRate = tag.getFloat("Rate");
        }
    }

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && !level.isClientSide) ItemTubeNetwork.invalidate(level);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        if (level != null && !level.isClientSide) ItemTubeNetwork.invalidate(level);
    }
}
