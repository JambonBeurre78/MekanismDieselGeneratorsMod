package com.jambonbeurre78.mdg.client.model;

import com.google.gson.JsonArray;
import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.jambonbeurre78.mdg.conn.Conn;
import com.jambonbeurre78.mdg.conn.ConnectedBlockEntity;
import com.mojang.math.Transformation;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import net.neoforged.neoforge.common.util.ConcatenatedListView;
import net.neoforged.neoforge.common.util.TriState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The model of a pipe, cable or tube (loader "mekanismdieselgenerators:connected"): the multipart of the 1.5.0 block state
 * (same parts, same conditions, written by tools/sync_assets.py from pack/blockstates), whose side and core properties are
 * now read from the connections the block entity gives (ModelData CONN, Conn) and the other ones (glass, waterlogged) from
 * the block state. So it looks exactly as before with a handful of block states per block instead of thousands; the parts
 * chosen for each connections + state are cached (a few hundred at most in a world).
 * <pre>{"loader": "mekanismdieselgenerators:connected", "family": "pipe" | "cable" | "tube", "multipart": [...]}</pre>
 */
public final class ConnectedModel {
    private ConnectedModel() {}

    /** A multipart condition on the virtual properties. */
    interface Cond { boolean test(Function<String, String> props); }

    record Part(Cond when, ResourceLocation model, int x, int y, boolean uvlock) {}

    /** What the family calls a joined side, and whether a lone piece / a dead end lies along its side (cables). */
    record Family(String link, boolean lone) {
        static Family of(String name) {
            return switch (name) {
                case "cable" -> new Family("cable", true);
                case "tube" -> new Family("tube", false);
                default -> new Family("pipe", false);
            };
        }
    }

    // ------------------------------------------------------------------ loader

    public static final IGeometryLoader<?> LOADER = new IGeometryLoader<Geometry>() {
        @Override
        public Geometry read(JsonObject json, JsonDeserializationContext ctx) throws JsonParseException {
            Family fam = Family.of(json.has("family") ? json.get("family").getAsString() : "pipe");
            List<Part> parts = new ArrayList<>();
            for (JsonElement e : json.getAsJsonArray("multipart")) {
                JsonObject o = e.getAsJsonObject();
                Cond when = o.has("when") ? cond(o.getAsJsonObject("when")) : p -> true;
                JsonElement apply = o.get("apply");
                // (an array: vanilla picks one at random by weight; ours never have one, the first is taken)
                JsonObject a = apply.isJsonArray() ? apply.getAsJsonArray().get(0).getAsJsonObject() : apply.getAsJsonObject();
                parts.add(new Part(when, ResourceLocation.parse(a.get("model").getAsString()),
                        a.has("x") ? a.get("x").getAsInt() : 0, a.has("y") ? a.get("y").getAsInt() : 0,
                        a.has("uvlock") && a.get("uvlock").getAsBoolean()));
            }
            if (parts.isEmpty()) throw new JsonParseException("connected model without parts");
            return new Geometry(fam, parts);
        }
    };

    private static Cond cond(JsonObject o) {
        if (o.has("OR")) return any(o.getAsJsonArray("OR"), true);
        if (o.has("AND")) return any(o.getAsJsonArray("AND"), false);
        List<Cond> all = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            String key = e.getKey(), v = e.getValue().getAsString();
            boolean not = v.startsWith("!");
            List<String> values = List.of((not ? v.substring(1) : v).split("\\|"));
            all.add(p -> values.contains(p.apply(key)) != not);
        }
        return p -> {
            for (Cond c : all) if (!c.test(p)) return false;
            return true;
        };
    }

    private static Cond any(JsonArray arr, boolean or) {
        List<Cond> cs = new ArrayList<>();
        for (JsonElement e : arr) cs.add(cond(e.getAsJsonObject()));
        return p -> {
            for (Cond c : cs) if (c.test(p) == or) return or;
            return !or;
        };
    }

    // ------------------------------------------------------------------ unbaked

    record Geometry(Family family, List<Part> parts) implements IUnbakedGeometry<Geometry> {
        @Override
        public void resolveParents(Function<ResourceLocation, UnbakedModel> getter, IGeometryBakingContext context) {
            for (Part p : parts) getter.apply(p.model()).resolveParents(getter);
        }

        @Override
        public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites,
                               ModelState state, ItemOverrides overrides) {
            List<BakedModel> baked = new ArrayList<>();
            for (Part p : parts) {
                ModelState ms = p.x() == 0 && p.y() == 0 && !p.uvlock() ? state : new ModelState() {
                    @Override public Transformation getRotation() { return BlockModelRotation.by(p.x(), p.y()).getRotation(); }
                    @Override public boolean isUvLocked() { return p.uvlock(); }
                };
                baked.add(baker.bake(p.model(), ms, sprites));
            }
            return new Baked(family, parts, baked);
        }
    }

    // ------------------------------------------------------------------ baked

    static final class Baked implements IDynamicBakedModel {
        private final Family family;
        private final List<Part> parts;
        private final List<BakedModel> models;
        private final BakedModel first;
        /** Chosen parts by connections + state properties (key: conn, then the state's index among the block's states). */
        private final Map<Long, BitSet> chosen = new ConcurrentHashMap<>();

        Baked(Family family, List<Part> parts, List<BakedModel> models) {
            this.family = family;
            this.parts = parts;
            this.models = models;
            this.first = models.get(0);
        }

        private static int conn(ModelData data) {
            Integer c = data.get(ConnectedBlockEntity.CONN);
            return c == null ? 0 : c;
        }

        private BitSet select(BlockState state, int conn) {
            long key = (long) conn << 32 | state.getBlock().getStateDefinition().getPossibleStates().indexOf(state) & 0xFFFFFFFFL;
            BitSet b = chosen.get(key);
            if (b != null) return b;
            int core = Conn.core(conn, family.lone());
            Function<String, String> props = name -> {
                switch (name) {
                    case "core": return core == 1 ? "x" : core == 2 ? "y" : core == 3 ? "z" : "node";
                    case "down": return side(conn, Direction.DOWN);
                    case "up": return side(conn, Direction.UP);
                    case "north": return side(conn, Direction.NORTH);
                    case "south": return side(conn, Direction.SOUTH);
                    case "west": return side(conn, Direction.WEST);
                    case "east": return side(conn, Direction.EAST);
                    default:
                        Property<?> p = state.getBlock().getStateDefinition().getProperty(name);
                        return p == null ? null : name(p, state);
                }
            };
            b = new BitSet(parts.size());
            for (int i = 0; i < parts.size(); i++) if (parts.get(i).when().test(props)) b.set(i);
            chosen.put(key, b);
            return b;
        }

        private String side(int conn, Direction d) {
            return switch (Conn.get(conn, d)) {
                case Conn.LINK -> family.link();
                case Conn.PORT -> "port";
                case Conn.PULL -> "pull";
                default -> "none";
            };
        }

        private static <T extends Comparable<T>> String name(Property<T> p, BlockState s) { return p.getName(s.getValue(p)); }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource rand, ModelData data,
                                        @Nullable RenderType renderType) {
            if (state == null) return Collections.emptyList();
            BitSet b = select(state, conn(data));
            List<List<BakedQuad>> list = new ArrayList<>();
            long k = rand.nextLong();
            for (int i = b.nextSetBit(0); i >= 0; i = b.nextSetBit(i + 1)) {
                BakedModel m = models.get(i);
                if (renderType == null || m.getRenderTypes(state, rand, data).contains(renderType))
                    list.add(m.getQuads(state, side, RandomSource.create(k), data, renderType));
            }
            return ConcatenatedListView.of(list);
        }

        @Override
        public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
            BitSet b = select(state, conn(data));
            List<ChunkRenderTypeSet> sets = new ArrayList<>();
            for (int i = b.nextSetBit(0); i >= 0; i = b.nextSetBit(i + 1)) sets.add(models.get(i).getRenderTypes(state, rand, data));
            return ChunkRenderTypeSet.union(sets);
        }

        /** No connections given (a level that holds no block entity, as a schematic or a scene preview may): the sides that
         *  meet a block of the same kind are drawn joined. */
        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
            if (data.get(ConnectedBlockEntity.CONN) != null) return data;
            int c = 0;
            for (Direction d : Direction.values())
                if (level.getBlockState(pos.relative(d)).getBlock().getClass() == state.getBlock().getClass()) c = Conn.with(c, d, Conn.LINK);
            return data.derive().with(ConnectedBlockEntity.CONN, c).build();
        }

        @Override public boolean useAmbientOcclusion() { return first.useAmbientOcclusion(); }
        @Override public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) { return first.useAmbientOcclusion(state, data, renderType); }
        @Override public boolean isGui3d() { return first.isGui3d(); }
        @Override public boolean usesBlockLight() { return first.usesBlockLight(); }
        @Override public boolean isCustomRenderer() { return false; }
        @SuppressWarnings("deprecation")
        @Override public TextureAtlasSprite getParticleIcon() { return first.getParticleIcon(); }
        @Override public TextureAtlasSprite getParticleIcon(ModelData data) { return first.getParticleIcon(data); }
        @SuppressWarnings("deprecation")
        @Override public ItemTransforms getTransforms() { return first.getTransforms(); }
        @Override public ItemOverrides getOverrides() { return ItemOverrides.EMPTY; }
    }
}
