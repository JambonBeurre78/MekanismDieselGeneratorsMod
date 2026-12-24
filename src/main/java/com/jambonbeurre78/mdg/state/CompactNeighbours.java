package com.jambonbeurre78.mdg.state;

import com.google.common.collect.ForwardingTable;
import com.google.common.collect.HashBasedTable;
import com.google.common.collect.ImmutableTable;
import com.google.common.collect.Table;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.Collection;
import java.util.Map;

/**
 * The neighbour table of a block state of the mod ({@code StateHolder.neighbours}, read by {@code setValue} /
 * {@code trySetValue}), without the table. Vanilla gives every state an {@code ArrayTable} of all its properties x all
 * their values: with the {@code cell} property of the machines (up to 1 687 values) that is cells^2 entries per block,
 * ~3.5 GB of heap for the whole mod. Here a state only keeps its index in a dense array of the block's states, shared by
 * all of them (mixed radix over the properties), and {@code get(property, value)} is index arithmetic. Same answers as
 * vanilla's table (null for the state's own value or an unknown one), so ids, saves and behaviour do not change.
 * <p>
 * Installed by {@code mixin.StateHolderMixin} for the mod's blocks only; not when FerriteCore is present (it replaces
 * the whole lookup with its own compact map and redirects {@code setValue}), nor with {@code -Dmdg.vanillaStateTables=true}.
 * The rest of the {@link Table} API (rarely used: copies by other mods) is served by a table built on demand.
 */
public final class CompactNeighbours<S> extends ForwardingTable<Property<?>, Comparable<?>, S> {
    public static final boolean FERRITECORE = isLoaded("ferritecore");
    public static final boolean ENABLED = !FERRITECORE && !Boolean.getBoolean("mdg.vanillaStateTables");
    private static final String PACKAGE = "com.jambonbeurre78.mdg.";
    /** The layout of the block whose states are being built (StateDefinition calls populateNeighbours for each in a row). */
    private static final ThreadLocal<Layout<?>> LAST = new ThreadLocal<>();

    private final Layout<S> layout;
    private final int index;

    private CompactNeighbours(Layout<S> layout, int index) {
        this.layout = layout;
        this.index = index;
    }

    /** Whether the states of this owner (a Block, a Fluid...) get the compact lookup. */
    public static boolean applies(Object owner) {
        return ENABLED && owner instanceof Block && owner.getClass().getName().startsWith(PACKAGE);
    }

    /** The lookup of the state with these values, among all the states of its block (the map StateDefinition passes). */
    @SuppressWarnings("unchecked")
    public static <S> Table<Property<?>, Comparable<?>, S> create(Map<Property<?>, Comparable<?>> values,
                                                                  Map<Map<Property<?>, Comparable<?>>, S> all) {
        Layout<?> last = LAST.get();
        Layout<S> layout;
        if (last != null && last.source == all) layout = (Layout<S>) last;
        else {
            layout = new Layout<>(values.keySet(), all);
            LAST.set(layout);
        }
        return new CompactNeighbours<>(layout, layout.index(values));
    }

    private static boolean isLoaded(String mod) {
        try {
            var list = net.neoforged.fml.loading.LoadingModList.get();
            return list != null && list.getModFileById(mod) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------------- the fast path

    @Override
    public S get(Object row, Object column) {
        int p = layout.prop(row);
        if (p < 0) return null;
        int o = layout.ord[p].getInt(column);
        if (o < 0) return null;
        int own = index / layout.stride[p] % layout.radix[p];
        if (o == own) return null;
        return layout.states[index + (o - own) * layout.stride[p]];
    }

    @Override
    public boolean contains(Object row, Object column) {
        return get(row, column) != null;
    }

    @Override
    public boolean containsRow(Object row) {
        int p = layout.prop(row);
        return p >= 0 && layout.radix[p] > 1;
    }

    @Override
    public int size() {
        int n = 0;
        for (int r : layout.radix) n += r - 1;
        return n;
    }

    @Override
    public boolean isEmpty() {
        return size() == 0;
    }

    /** The full table, as vanilla's (only for callers that walk it). */
    @Override
    protected Table<Property<?>, Comparable<?>, S> delegate() {
        Table<Property<?>, Comparable<?>, S> t = HashBasedTable.create();
        for (int p = 0; p < layout.props.length; p++)
            for (Comparable<?> v : layout.props[p].getPossibleValues()) {
                S s = get(layout.props[p], v);
                if (s != null) t.put(layout.props[p], v, s);
            }
        return ImmutableTable.copyOf(t);
    }

    @Override
    public String toString() {
        return "CompactNeighbours[" + index + "/" + layout.states.length + "]";
    }

    /** The states of one block in a dense array, index = sum of value ordinal x stride over the properties. */
    private static final class Layout<S> {
        final Object source;
        final Property<?>[] props;
        final Object2IntOpenHashMap<Object>[] ord;
        final int[] radix, stride;
        final S[] states;

        @SuppressWarnings("unchecked")
        Layout(Collection<Property<?>> properties, Map<Map<Property<?>, Comparable<?>>, S> all) {
            this.source = all;
            props = properties.toArray(new Property<?>[0]);
            ord = new Object2IntOpenHashMap[props.length];
            radix = new int[props.length];
            stride = new int[props.length];
            int total = 1;
            for (int p = 0; p < props.length; p++) {
                Object2IntOpenHashMap<Object> m = new Object2IntOpenHashMap<>();
                m.defaultReturnValue(-1);
                for (Comparable<?> v : props[p].getPossibleValues()) m.put(v, m.size());
                ord[p] = m;
                radix[p] = m.size();
                stride[p] = total;
                total = Math.multiplyExact(total, radix[p]);
            }
            if (total != all.size())
                throw new IllegalStateException("state count " + all.size() + " != product of the property values " + total);
            states = (S[]) new Object[total];
            for (Map.Entry<Map<Property<?>, Comparable<?>>, S> e : all.entrySet()) {
                int i = index(e.getKey());
                if (states[i] != null) throw new IllegalStateException("two states at " + i + ": " + e.getKey());
                states[i] = e.getValue();
            }
        }

        int index(Map<Property<?>, Comparable<?>> values) {
            if (values.size() != props.length) throw new IllegalStateException("properties differ: " + values.keySet());
            int i = 0;
            for (int p = 0; p < props.length; p++) {
                int o = ord[p].getInt(values.get(props[p]));
                if (o < 0) throw new IllegalStateException("value " + values.get(props[p]) + " of " + props[p] + " unknown");
                i += o * stride[p];
            }
            return i;
        }

        int prop(Object property) {
            for (int p = 0; p < props.length; p++) if (props[p] == property) return p;
            for (int p = 0; p < props.length; p++) if (props[p].equals(property)) return p;
            return -1;
        }
    }
}
