package com.jambonbeurre78.mdg.refinery;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.offshore.OffshoreMachines;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The machines of the refinery site (data/.../refinery/site.json, written with the templates by
 * pack/user_builds/tools/import_site.py from the user's hand-built refinery): every refinery unit formed in place with the W22 motors in its notches, the 5 MW motors of the recycle
 * compressors, the V16 power house, the cooling tower cells, the shaft pumps and air compressors with their motors.
 * Written as ready formed blocks, chunk by chunk (world generation) or at once (command, tests). Unpowered.
 * Also the cells that become Nordlogix cabinets / panels when Nordlogix (mcautomation) is loaded (plain clad stand-ins in
 * the templates otherwise; MDG never depends on Nordlogix).
 */
public final class RefinerySiteMachines {
    private RefinerySiteMachines() {}

    /** No shape updates on the neighbours: the pipes and cables of the templates carry their connection states already, and
     *  looking again beside a machine whose block entity is not there yet would drop their port sides. */
    public static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** A small W22 motor: drive end position, its facing (towards the machine), length 1 to 3. */
    public record Motor(int n, BlockPos pos, Direction facing) {}

    /** One machine slot: machine id, origin cell (local 0, 0, 0) and facing; box = min / max corner of its cells. */
    public record Slot(String id, String name, BlockPos origin, Direction facing, BlockPos min, BlockPos max, List<Motor> motors) {
        public boolean contains(BlockPos p) {
            return p.getX() >= min.getX() && p.getX() <= max.getX() && p.getY() >= min.getY() && p.getY() <= max.getY()
                    && p.getZ() >= min.getZ() && p.getZ() <= max.getZ();
        }
    }

    /** under: blocks of the templates below the site ground (buried ducts, the layer under the gravel); the tiles start that
     *  far below the ground, everything else (slots, Nordlogix cells, pipes.json) is in ground coordinates. */
    public record Site(int sizeX, int sizeY, int sizeZ, int tile, int under, List<Slot> slots, List<Map.Entry<BlockPos, String>> nordlogix,
                       Map<BlockPos, List<String>> ae2) {}

    private static Site site;

    public static synchronized Site site() {
        if (site != null) return site;
        try (InputStream in = RefinerySiteMachines.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/site.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray size = root.getAsJsonArray("size");
            List<Slot> slots = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("machines")) slots.add(parseSlot(e.getAsJsonObject()));
            List<Map.Entry<BlockPos, String>> nl = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("nordlogix")) {
                JsonArray a = e.getAsJsonArray();
                nl.add(Map.entry(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()), a.get(3).getAsString()));
            }
            // automation bus (AE2 + Nordlogix only): per cell "cable" / "dense" and "adapter:<side>"
            Map<BlockPos, List<String>> ae2 = new java.util.LinkedHashMap<>();
            if (root.has("ae2"))
                for (JsonElement e : root.getAsJsonArray("ae2")) {
                    JsonArray a = e.getAsJsonArray();
                    ae2.computeIfAbsent(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()), k -> new ArrayList<>())
                            .add(a.get(3).getAsString());
                }
            site = new Site(size.get(0).getAsInt(), size.get(1).getAsInt(), size.get(2).getAsInt(), root.get("tile").getAsInt(),
                    root.has("under") ? root.get("under").getAsInt() : 0, List.copyOf(slots), List.copyOf(nl), ae2);
        } catch (Exception ex) {
            throw new IllegalStateException("refinery/site.json", ex);
        }
        return site;
    }

    /** A slot from its json object (id, name, origin, facing, box, motors). */
    public static Slot parseSlot(JsonObject o) {
        JsonArray b = o.getAsJsonArray("box");
        List<Motor> motors = new ArrayList<>();
        if (o.has("motors"))
            for (JsonElement m : o.getAsJsonArray("motors")) {
                JsonObject mo = m.getAsJsonObject();
                motors.add(new Motor(mo.get("n").getAsInt(), pos(mo.getAsJsonArray("pos")), Direction.byName(mo.get("facing").getAsString())));
            }
        return new Slot(o.get("id").getAsString(), o.get("name").getAsString(), pos(o.getAsJsonArray("origin")),
                Direction.byName(o.get("facing").getAsString()),
                new BlockPos(b.get(0).getAsInt(), b.get(1).getAsInt(), b.get(2).getAsInt()),
                new BlockPos(b.get(3).getAsInt(), b.get(4).getAsInt(), b.get(5).getAsInt()), List.copyOf(motors));
    }

    /** The blocks of one slot (machine and its W22 motors) moved to `siteOrigin`; nothing when it needs Create and Create is absent. */
    public static void addSlot(Slot s, BlockPos siteOrigin, Map<BlockPos, BlockState> all) {
        boolean create = Multiblock.driveEnd != null;
        BlockPos origin = siteOrigin.offset(s.origin());
        MachineType type = typeOf(s);
        if (type != null) {
            Map<BlockPos, BlockState> m = OffshoreMachines.formed(type, origin, s.facing());
            if (m == null) return;
            all.putAll(m);
        } else if (fuelMachine(s.id()) != null) {
            com.jambonbeurre78.mdg.machines.FuelMachineBlock fm = fuelMachine(s.id());
            for (int i = 0; i < fm.cells().size(); i++)
                all.put(fm.cellPos(origin, s.facing(), i), fm.defaultBlockState()
                        .setValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.FACING, s.facing())
                        .setValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.CELL, i));
        } else if (create) {
            com.jambonbeurre78.mdg.compat.create.OffshoreCreate.auxMachine(s.id(), origin, s.facing(), all);
        } else return;
        if (create && !s.id().equals("loading_arm"))          // the loading arms are not placed: their W22 would hang in the air
            for (Motor mo : s.motors())
                com.jambonbeurre78.mdg.compat.create.OffshoreCreate.smallMotor(mo.n(), siteOrigin.offset(mo.pos()), mo.facing().getOpposite(), all);
    }

    private static BlockPos pos(JsonArray a) {
        return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
    }

    /** The multiblock of a slot, null for the shaft pumps / air compressors (Create blocks of the mod). */
    @Nullable
    public static MachineType typeOf(Slot s) {
        // the loading arms are not placed for now (a Create train is loaded through a Portable Fluid Interface, see todo_1.5.1): air
        if (s.id().equals("loading_arm")) return null;
        return MachineType.byId(s.id());
    }

    /** The fuel production machine (oil blender...) of a slot id, null for the other slots. */
    @Nullable
    public static com.jambonbeurre78.mdg.machines.FuelMachineBlock fuelMachine(String id) {
        for (var b : com.jambonbeurre78.mdg.registry.ModBlocks.FUEL_MACHINES)
            if (b.get().id().equals(id)) return b.get();
        return null;
    }

    /** Every block of every machine of the site (machines, their motors), by position (site frame moved to siteOrigin). */
    public static Map<BlockPos, BlockState> blocks(BlockPos siteOrigin) {
        Map<BlockPos, BlockState> all = new LinkedHashMap<>();
        for (Slot s : site().slots()) addSlot(s, siteOrigin, all);
        return all;
    }

    private static final Map<BlockPos, Map<Long, Map<BlockPos, BlockState>>> BY_CHUNK = new java.util.concurrent.ConcurrentHashMap<>();

    /** blocks(siteOrigin) by chunk, kept for the last few sites: world generation asks for one chunk at a time. */
    private static Map<Long, Map<BlockPos, BlockState>> byChunk(BlockPos siteOrigin) {
        Map<Long, Map<BlockPos, BlockState>> m = BY_CHUNK.get(siteOrigin);
        if (m != null) return m;
        Map<Long, Map<BlockPos, BlockState>> out = new java.util.HashMap<>();
        for (Map.Entry<BlockPos, BlockState> e : blocks(siteOrigin).entrySet())
            out.computeIfAbsent(net.minecraft.world.level.ChunkPos.asLong(e.getKey()), k -> new LinkedHashMap<>()).put(e.getKey(), e.getValue());
        if (BY_CHUNK.size() > 8) BY_CHUNK.clear();
        BY_CHUNK.put(siteOrigin, out);
        return out;
    }

    /** Writes the site's machines (and the Nordlogix cells when Nordlogix is there); only inside `limit` when given (world
     *  generation, one chunk at a time). Returns the number of blocks written. */
    public static int place(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        int n = 0;
        List<Map<BlockPos, BlockState>> parts = new ArrayList<>();
        if (limit == null) parts.add(blocks(siteOrigin));
        else {
            Map<Long, Map<BlockPos, BlockState>> bc = byChunk(siteOrigin);
            for (int cx = limit.minX() >> 4; cx <= limit.maxX() >> 4; cx++)
                for (int cz = limit.minZ() >> 4; cz <= limit.maxZ() >> 4; cz++) {
                    Map<BlockPos, BlockState> m = bc.get(net.minecraft.world.level.ChunkPos.asLong(cx, cz));
                    if (m != null) parts.add(m);
                }
        }
        for (Map<BlockPos, BlockState> part : parts)
            for (Map.Entry<BlockPos, BlockState> e : part.entrySet()) {
                if (limit != null && !limit.isInside(e.getKey())) continue;
                com.jambonbeurre78.mdg.offshore.OffshoreMachines.setBlock(level, e.getKey(), e.getValue(), FLAGS);
                n++;
            }
        linkBounding(level, siteOrigin, limit);
        prefill(level, siteOrigin, limit);
        isomerisationFeed(level, siteOrigin, limit);
        w50GasLine(level, siteOrigin, limit);
        n += applyFallbacks(level, siteOrigin, limit);
        n += RefineryDocks.apply(level, siteOrigin, limit);                     // docks cleaned, tracks moved, earth pillar removed
        n += RefineryGround.apply(level, siteOrigin, limit);                    // asphalt lanes, gravel / dirt yard and grass (after the docks: the covered pit is yard)
        n += RefineryPowerLinks.apply(level, siteOrigin, limit);                // the consumers his cabling leaves off the genset network (after the ground: risers)
        if (net.neoforged.fml.ModList.get().isLoaded("mcautomation")) {
            for (Map.Entry<BlockPos, String> e : site().nordlogix()) {
                BlockPos p = siteOrigin.offset(e.getKey());
                if (limit != null && !limit.isInside(p)) continue;
                BlockState st = parse(e.getValue());
                if (st != null) com.jambonbeurre78.mdg.offshore.OffshoreMachines.setBlock(level, p, st, FLAGS);
            }
            if (bus()) {                                                       // automation bus (config refineryAutomationCabling, off by default)
                RefineryControlRoom.configure(level, siteOrigin, limit);      // rack, PLC programs and HMI screens of the control room
                n += placeMeExtra(level, siteOrigin, limit);                   // ME stubs, adapters, pierced links (Nordlogix + AE2 only)
            }
        }
        return n;
    }

    /** What a storage tank of the site holds, by its slot origin: the tanks that his pipes lead to hold what their consumers take (the
     *  W50 / lube separator oil, the V8's gasoline); the unpiped tank farm (x < 120) holds crude, then the products. */
    @Nullable
    private static net.minecraft.world.level.material.Fluid storeFluid(Slot slot, int farmIndex) {
        BlockPos o = slot.origin();
        if (o.getX() == 240 && o.getZ() == 164) return com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get();
        // the oil tank by the lube separators takes their oil sludge (his pipes): it starts empty
        if (o.getX() == 300 && o.getZ() == 100) return null;
        // the tank by the vacuum columns holds their heavy oil (user, 2026-11-26)
        if (o.getX() == 154 && o.getZ() == 120) return com.jambonbeurre78.mdg.registry.ModFluids.HEAVY_FUEL.source().get();
        if (o.getZ() == 158) return com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE.source().get();
        var farm = List.of(com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL, com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL, com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL,
                com.jambonbeurre78.mdg.registry.ModFluids.DIESEL, com.jambonbeurre78.mdg.registry.ModFluids.DIESEL, com.jambonbeurre78.mdg.registry.ModFluids.KEROSENE,
                com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE, com.jambonbeurre78.mdg.registry.ModFluids.HEAVY_FUEL, com.jambonbeurre78.mdg.registry.ModFluids.NAPHTHA);
        return farm.get(farmIndex % farm.size()).source().get();
    }

    /** The share of a product tank of the site filled at placement (its units fill the rest; crude and the engines' own tanks come full). */
    public static final double PRODUCT_FILL = 0.15;

    /** The isomerisation feed pump (site frame): his build has it the wrong way round (suction on the isomerisation feed line,
     *  discharge into the heavy oil tank's inlet). */
    public static final BlockPos ISOM_PUMP = new BlockPos(155, 11, 124);

    /** The W50 #1 gas line: a drop from his fuel gas header (net18, (271, 15, 122) on the rack above) to its natural gas port. */
    public static final int W50_GAS_CELLS = 15;

    /** The pipe networks of pipes.json that the placement joins or extends (net77, the gas plant's light naphtha, to net27,
     *  the isomerisation feed line, beside the buffer tank both end at; net18 down to W50 #1): name -> cells (for the tests). */
    public static final Map<String, Integer> JOINED_PIPES = Map.of("net27", 195 + 102 + 2, "net77", 195 + 102 + 2, "net18", 895 + W50_GAS_CELLS);


    /** The cells of the W50 gas line (site frame): his header cell that gets a side down, then the new cells. */
    public static List<BlockPos> w50GasCells() {
        List<BlockPos> l = new ArrayList<>();
        for (int y = 15; y >= 1; y--) l.add(new BlockPos(271, y, 122));
        l.add(new BlockPos(272, 1, 122));
        return l;
    }

    /** The pipe cells the placement adds or re-sides (site frame, for the tests): the isomerisation feed link (two new cells,
     *  his two ends) and the W50 gas line. */
    public static final List<BlockPos> PIPE_EDIT_CELLS = pipeEditCells();

    private static List<BlockPos> pipeEditCells() {
        List<BlockPos> l = new ArrayList<>(List.of(new BlockPos(185, 11, 123), new BlockPos(185, 11, 124),
                new BlockPos(186, 11, 123), new BlockPos(185, 11, 125)));
        l.addAll(w50GasCells());
        return List.copyOf(l);
    }

    /**
     * The isomerisation gets the gas plant's light naphtha: his naphtha line (net77) ends in the Create tank on the rack at
     * (186, 11, 124) and his isomerisation feed line (net27) one cell beside it, at (185, 11, 125): two pipe cells join them
     * (the pumped naphtha then reaches the isomerisation, the tank stays a buffer on the way), and the feed pump at (155, 11, 124)
     * is turned round (suction on its top, discharge into the feed line): it no longer takes the feed away into the heavy oil
     * tank. Placement only (the templates keep his blocks).
     */
    private static void isomerisationFeed(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        var pipe = BuiltInRegistries.BLOCK.get(com.jambonbeurre78.mdg.MDG.id("tiny_steel_fluid_pipe"));
        if (pipe instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock) {
            var P = com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE;
            // new cells: (185, 11, 123) east + south, (185, 11, 124) north + south; his ends get the side towards them
            pipeCell(level, siteOrigin.offset(185, 11, 123), pipe.defaultBlockState(), limit, Direction.EAST, P, Direction.SOUTH, P);
            pipeCell(level, siteOrigin.offset(185, 11, 124), pipe.defaultBlockState(), limit, Direction.NORTH, P, Direction.SOUTH, P);
            BlockPos a = siteOrigin.offset(186, 11, 123), b = siteOrigin.offset(185, 11, 125);
            if ((limit == null || limit.isInside(a)) && level.getBlockState(a).getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)
                pipeCell(level, a, level.getBlockState(a), limit, Direction.WEST, P, null, null);
            if ((limit == null || limit.isInside(b)) && level.getBlockState(b).getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)
                pipeCell(level, b, level.getBlockState(b), limit, Direction.NORTH, P, null, null);
        }
        BlockPos pump = siteOrigin.offset(ISOM_PUMP);
        if ((limit == null || limit.isInside(pump)) && net.neoforged.fml.ModList.get().isLoaded("create"))
            com.jambonbeurre78.mdg.compat.create.OffshoreCreate.reversePump(level, pump);
    }

    /**
     * The fuel gas of the site (net18: the columns' heads, the vacuum pumps, the gas plant, the units' off-gas, what went to the
     * flares) to the natural gas port of W50 #1 (his build leaves it unconnected): his header on the rack at (271, 15, 122) gets
     * a side down, a normal steel pipe drops beside the engine to (271, 1, 122) and turns into its port at (273, 1, 122). The W50
     * burns it first, its diesel / heavy fuel the rest (dual fuel). W50 #2 stays on liquid fuel: its port is under the hall
     * roof, no line reaches it without taking his blocks away. Placement only.
     */
    private static void w50GasLine(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        var pipe = BuiltInRegistries.BLOCK.get(com.jambonbeurre78.mdg.MDG.id("normal_steel_fluid_pipe"));
        if (!(pipe instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)) return;
        var P = com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE;
        BlockPos head = siteOrigin.offset(271, 15, 122);
        if ((limit == null || limit.isInside(head)) && level.getBlockState(head).getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)
            pipeCell(level, head, level.getBlockState(head), limit, Direction.DOWN, P, null, null);
        for (int y = 14; y >= 2; y--)
            pipeCell(level, siteOrigin.offset(271, y, 122), pipe.defaultBlockState(), limit, Direction.UP, P, Direction.DOWN, P);
        pipeCell(level, siteOrigin.offset(271, 1, 122), pipe.defaultBlockState(), limit, Direction.UP, P, Direction.EAST, P);
        pipeCell(level, siteOrigin.offset(272, 1, 122), pipe.defaultBlockState(), limit, Direction.WEST, P, Direction.EAST,
                com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PORT);
    }

    private static void pipeCell(LevelAccessor level, BlockPos p, BlockState st, @Nullable BoundingBox limit, Direction d1,
                                 com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side s1, @Nullable Direction d2,
                                 @Nullable com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side s2) {
        if (limit != null && !limit.isInside(p)) return;
        if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)) return;
        boolean fresh = st != level.getBlockState(p);
        if (fresh && !level.getBlockState(p).isAir()) return;       // a new cell goes only where there is air
        // (his pipe: its connections, one side more; a new cell: those given)
        int c = fresh ? 0 : com.jambonbeurre78.mdg.conn.Conn.of(level, p);
        c = com.jambonbeurre78.mdg.conn.Conn.with(c, d1, s1.ordinal());
        if (d2 != null) c = com.jambonbeurre78.mdg.conn.Conn.with(c, d2, s2.ordinal());
        if (fresh) com.jambonbeurre78.mdg.conn.Conn.place(level, p, st, c, FLAGS);
        else com.jambonbeurre78.mdg.conn.Conn.set(level, p, c);
    }

    /** The site comes full: engines with their fuel (sump and starter full by default), process machines with the input of their
     *  buffers, tanks with a product each. No energy is given, so nothing starts by itself. Only the controllers inside `limit`. */
    public static void prefill(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        int tank = 0, w50s = 0;
        for (Slot slot : site().slots()) {
            MachineType type = typeOf(slot);
            if (type == null) continue;
            boolean piped = slot.origin().getX() >= 120;
            int myTank = type == MachineType.STORAGE_TANK && !piped ? tank++ : 0;
            int w50 = type == MachineType.W50 ? w50s++ : 0;
            BlockPos ctrl = com.jambonbeurre78.mdg.genset.Multiblock.toWorld(siteOrigin.offset(slot.origin()), slot.facing(),
                    com.jambonbeurre78.mdg.genset.MachineData.get(type).controller);
            if (limit != null && !limit.isInside(ctrl)) continue;
            var be = level.getBlockEntity(ctrl);
            if (be instanceof com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity g) {
                com.jambonbeurre78.mdg.command.MdgCommands.fillGenset(g);
                // the site's own fuel (what its units make and its lines carry), not another mod's that its pipes could not top up
                var own = (type == MachineType.HELI ? com.jambonbeurre78.mdg.registry.ModFluids.KEROSENE
                        : type.kind == MachineType.Kind.PETROL ? com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE : com.jambonbeurre78.mdg.registry.ModFluids.DIESEL).source().get();
                if (g.isFuelFluid(own)) {
                    g.clearFuelUnless(own);
                    g.fuelPort.fill(new net.neoforged.neoforge.fluids.FluidStack(own, 1_000_000), net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                }
                // the site's power plant (RefinerySitePower): gensets and the first W50 base, the second W50 standby, the gas turbines peaking
                // W50 #1 burns the site's fuel gas (w50GasLine): its gas tank starts empty (the bottled methane would keep the
                // refinery gas out); the standby W50 keeps its methane
                if (type == MachineType.W50 && w50 == 0) {
                    g.gasTank().drain(g.gasTank().getFluidAmount(), net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                    g.setGasSurplusOnly(true);
                }
                g.setDispatch(type == MachineType.HELI ? com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.DISPATCH_PEAKING
                        : type == MachineType.W50 && w50 > 0 ? com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.DISPATCH_STANDBY
                        : com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.DISPATCH_BASE, siteOrigin);
                if (g.coldTank().getCapacity() > 0)                // coolant (engines with a radiator or heat exchanger)
                    g.coldTank().fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, g.coldTank().getCapacity()),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            } else if (be instanceof com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity p) {
                if (type == MachineType.STORAGE_TANK) {
                    // the crude comes full, the products at PRODUCT_FILL (room for what the units make)
                    var f = storeFluid(slot, myTank);
                    p.prefill(null);
                    if (f != null) p.refineryTanks()[0].fill(new net.neoforged.neoforge.fluids.FluidStack(f,
                            f == com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get() ? p.refineryTanks()[0].getCapacity()
                                    : (int) (p.refineryTanks()[0].getCapacity() * PRODUCT_FILL)),
                            net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                } else p.prefill(null);
                // the site's outputs and tanks dump their excess (user, 2026-11-26): no unit stops on a full output
                p.setAllDump(com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.DumpMode.EXCESS);
                if (type == MachineType.COOLTOWER) p.setMakeUp(true);    // the W50 loops get make-up water from the site's water network
            }
        }
    }

    /** A new ME cell of the control-room link / machine couplers (site.json `me_extra`, site frame): small or dense smart cable of a colour,
     *  its connected sides, and the Nordlogix network adapter clipped on `side` (named `name` for the PLC programs). */
    public record MeCell(BlockPos pos, String colour, String kind, List<String> conn, @Nullable String side, @Nullable String name) {}

    private static List<MeCell> meExtra;
    private static List<BlockPos> mePierced;

    /** site.json `me_extra`: written only when Nordlogix and AE2 are both loaded (air, or his own ground block where `me_pierced`, otherwise). */
    public static synchronized List<MeCell> meExtra() {
        if (meExtra != null) return meExtra;
        List<MeCell> out = new ArrayList<>();
        List<BlockPos> pierced = new ArrayList<>();
        try (InputStream in = RefinerySiteMachines.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/site.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("me_extra"))
                for (JsonElement e : root.getAsJsonArray("me_extra")) {
                    JsonArray a = e.getAsJsonArray();
                    List<String> conn = new ArrayList<>();
                    for (JsonElement c : a.get(5).getAsJsonArray()) conn.add(c.getAsString());
                    out.add(new MeCell(pos(a), a.get(3).getAsString(), a.get(4).getAsString(), List.copyOf(conn),
                            a.get(6).isJsonNull() ? null : a.get(6).getAsString(), a.get(7).isJsonNull() ? null : a.get(7).getAsString()));
                }
            if (root.has("me_pierced")) for (JsonElement e : root.getAsJsonArray("me_pierced")) pierced.add(pos(e.getAsJsonArray()));
        } catch (Exception ex) {
            throw new IllegalStateException("refinery/site.json", ex);
        }
        mePierced = List.copyOf(pierced);
        return meExtra = List.copyOf(out);
    }

    /** The cells of the user's ground that the ME links replace when Nordlogix + AE2 are loaded (user permission 2026-11-10). */
    public static List<BlockPos> mePierced() {
        meExtra();
        return mePierced;
    }

    /** Cable bus block entities of the control-room link and of the machine adapters (Nordlogix network adapter parts, named). */
    private static int placeMeExtra(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        if (!net.neoforged.fml.ModList.get().isLoaded("ae2")) return 0;
        BlockState cable = parse("ae2:cable_bus[light_level=0,waterlogged=false]");
        if (cable == null) return 0;
        int n = 0;
        for (MeCell c : meExtra()) {
            BlockPos p = siteOrigin.offset(c.pos());
            if (limit != null && !limit.isInside(p)) continue;
            OffshoreMachines.setBlock(level, p, cable, FLAGS);
            var be = RefineryControlRoom.blockEntity(level, p);
            if (be == null) continue;
            net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
            tag.putInt("hasRedstone", 2);
            net.minecraft.nbt.CompoundTag cab = new net.minecraft.nbt.CompoundTag();
            cab.putString("id", "ae2:" + c.colour() + (c.kind().equals("dense") ? "_smart_dense_cable" : "_smart_cable"));
            net.minecraft.nbt.ListTag cs = new net.minecraft.nbt.ListTag();
            for (String s : c.conn()) cs.add(net.minecraft.nbt.StringTag.valueOf(s));
            net.minecraft.nbt.CompoundTag vis = new net.minecraft.nbt.CompoundTag();
            vis.put("connections", cs);
            cab.put("visual", vis);
            tag.put("cable", cab);
            if (c.side() != null) {
                net.minecraft.nbt.CompoundTag part = new net.minecraft.nbt.CompoundTag();
                part.putString("id", "mcautomation:network_adapter");
                if (c.name() != null) part.putString("UnitName", c.name());
                tag.put(c.side(), part);
            }
            be.loadWithComponents(tag, level.registryAccess());
            be.setChanged();
            n++;
        }
        return n;
    }

    /** A Mekanism bounding block of the user's generators (solar panels, wind generator): cell, its main block, main's id. */
    public record Bounding(BlockPos pos, BlockPos main, ResourceLocation mainId) {}

    private static List<Bounding> bounding;

    /** site.json `bounding` (site frame): the bounding blocks of his Mekanism generators. */
    public static synchronized List<Bounding> bounding() {
        if (bounding != null) return bounding;
        List<Bounding> out = new ArrayList<>();
        try (InputStream in = RefinerySiteMachines.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/site.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("bounding"))
                for (JsonElement e : root.getAsJsonArray("bounding")) {
                    JsonArray a = e.getAsJsonArray();
                    out.add(new Bounding(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()),
                            new BlockPos(a.get(3).getAsInt(), a.get(4).getAsInt(), a.get(5).getAsInt()), ResourceLocation.parse(a.get(6).getAsString())));
                }
        } catch (Exception ex) {
            throw new IllegalStateException("refinery/site.json", ex);
        }
        return bounding = out;
    }

    /** A building block of the user's modules whose mod may be absent (Chipped, Diagonal Windows, Framed Blocks): cell, its block
     *  id in the template, the stand-in written when that id is not registered (the template cell then loads as air). */
    public record Fallback(BlockPos pos, ResourceLocation id, String state) {}

    private static List<Fallback> fallbacks;

    /** site.json `fallback` (site frame), written by import_site.py from chavalon/modular_hall.py fallback(). */
    public static synchronized List<Fallback> fallbacks() {
        if (fallbacks != null) return fallbacks;
        List<Fallback> out = new ArrayList<>();
        try (InputStream in = RefinerySiteMachines.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/site.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("fallback"))
                for (JsonElement e : root.getAsJsonArray("fallback")) {
                    JsonArray a = e.getAsJsonArray();
                    out.add(new Fallback(pos(a), ResourceLocation.parse(a.get(3).getAsString()), a.get(4).getAsString()));
                }
            // groups of cells sharing one block id / stand-in (the lining of the ME service tunnel)
            if (root.has("fallback_groups"))
                for (JsonElement g : root.getAsJsonArray("fallback_groups")) {
                    JsonObject go = g.getAsJsonObject();
                    ResourceLocation id = ResourceLocation.parse(go.get("id").getAsString());
                    String state = go.get("state").getAsString();
                    for (JsonElement c : go.getAsJsonArray("cells")) out.add(new Fallback(pos(c.getAsJsonArray()), id, state));
                }
        } catch (Exception ex) {
            throw new IllegalStateException("refinery/site.json", ex);
        }
        return fallbacks = out;
    }

    /** The stand-ins of the building blocks whose mod is not loaded (keeps his blocks otherwise). */
    private static int applyFallbacks(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        int n = 0;
        for (Fallback f : fallbacks()) {
            if (BuiltInRegistries.BLOCK.containsKey(f.id())) continue;
            BlockPos p = siteOrigin.offset(f.pos());
            if (limit != null && !limit.isInside(p)) continue;
            BlockState st = parse(f.state());
            if (st == null) continue;
            level.setBlock(p, st, FLAGS);
            n++;
        }
        return n;
    }

    private static List<BlockPos> completed;

    /** site.json `completed` (site frame): core cells of the pumps whose core block is missing in the user's NBT (every
     *  other cell there), formed again whole with the rest of the pump. */
    public static synchronized List<BlockPos> completed() {
        if (completed != null) return completed;
        List<BlockPos> out = new ArrayList<>();
        try (InputStream in = RefinerySiteMachines.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/site.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            if (root.has("completed")) for (JsonElement e : root.getAsJsonArray("completed")) out.add(pos(e.getAsJsonArray()));
        } catch (Exception ex) {
            throw new IllegalStateException("refinery/site.json", ex);
        }
        return completed = out;
    }

    /** The template's Mekanism bounding blocks point at their main block in the user's save: pointed again at the main
     *  block of the site; removed when the generator's mod is absent (its main block is air, nothing would own them). */
    private static int linkBounding(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit) {
        int n = 0;
        for (Bounding b : bounding()) {
            BlockPos p = siteOrigin.offset(b.pos());
            if (limit != null && !limit.isInside(p)) continue;
            if (!BuiltInRegistries.BLOCK.containsKey(b.mainId())) {
                if (!level.getBlockState(p).isAir()) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), FLAGS);
                continue;
            }
            var be = level.getBlockEntity(p);
            if (be == null) continue;
            net.minecraft.nbt.CompoundTag tag = be.saveWithoutMetadata(level.registryAccess());
            tag.put("main", net.minecraft.nbt.NbtUtils.writeBlockPos(siteOrigin.offset(b.main())));
            be.loadWithComponents(tag, level.registryAccess());
            be.setChanged();
            n++;
        }
        return n;
    }

    /** /mdg spawn refinery_site no_bus: no automation bus for this spawn, whatever the config says. */
    public static boolean noBus;

    /** The automation cabling is laid (his AE2 cables, the control room programs, the network adapters): config
     *  refineryAutomationCabling (off by default), never for /mdg spawn refinery_site no_bus. */
    public static boolean bus() {
        if (noBus) return false;
        try {
            return com.jambonbeurre78.mdg.Config.REFINERY_AUTOMATION_BUS.get();
        } catch (IllegalStateException notLoaded) {
            return false;
        }
    }

    /** restorePorts for any list of (pipe cell, port block) pairs (the offshore platform's pipes.json). */
    public static int restorePorts(LevelAccessor level, BlockPos siteOrigin, @Nullable BoundingBox limit, List<BlockPos[]> ends) {
        int n = 0;
        for (BlockPos[] e : ends) {
            BlockPos cell = siteOrigin.offset(e[0]);
            if (limit != null && !limit.isInside(cell)) continue;
            BlockState st = level.getBlockState(cell);
            if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)) continue;
            Direction d = Direction.getNearest(e[1].getX() - e[0].getX(), e[1].getY() - e[0].getY(), e[1].getZ() - e[0].getZ());
            if (com.jambonbeurre78.mdg.conn.Conn.side(level, cell, d) == com.jambonbeurre78.mdg.conn.Conn.PORT) continue;
            com.jambonbeurre78.mdg.conn.Conn.setSide(level, cell, d, com.jambonbeurre78.mdg.conn.Conn.PORT);
            n++;
        }
        return n;
    }

    private static final Map<String, BlockState> PARSED = new java.util.concurrent.ConcurrentHashMap<>();

    @Nullable
    private static BlockState parse(String s) {
        BlockState st = PARSED.get(s);
        if (st != null) return st;
        try {
            st = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), s, false).blockState();
        } catch (Exception ex) {
            return null;
        }
        PARSED.put(s, st);
        return st;
    }
}
