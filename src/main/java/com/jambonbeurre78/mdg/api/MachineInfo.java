package com.jambonbeurre78.mdg.api;

import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

/**
 * For automation mods: the live signals of a machine of this mod (any of its blocks), by name, and the commands it
 * takes. Like the I/O list of a real plant: levels (%), contents (mB), pipe flows (mB/t, + in, - out), run state,
 * rates, temperatures. Commands work while a PLC supervises the machine ({@link PlantControl#supervise}); without it
 * the machine runs on its own (local mode). Called by reflection: plain maps of names to numbers.
 *
 * Process units: RUNNING, POWERED, REMOTE, RUN_CMD, RATE (mB/t of feed now), RATE_MAX, RATE_SP (%), SHAFT_RPM, ENERGY
 * (%), then for every tank &lt;NAME&gt;_LVL (%), &lt;NAME&gt;_MB, &lt;NAME&gt;_FLOW (pipe flow), for the output and storage
 * tanks &lt;NAME&gt;_DUMP (0 idle, 1 dump the excess, 2 dump), and ITEMS, ITEMS_DUMP (item output: dump above 48); small cooling tower MAKEUP (make-up water). Commands:
 * RUN (0/1), RATE_SP (0..100 %), &lt;NAME&gt;_DUMP (0..2, a setting: it does not need a supervising PLC), MAKEUP (0/1).
 * Motors: RUNNING, RPM, WINDING_C, TRIPPED, ENERGY. Commands: SPEED (rpm), RESET.
 * Engines: RUNNING, STATE (0 off .. 5), RPM, LOAD (%), KW, TEMP, FUEL_MB, FUEL_LVL, BROKEN; on a refinery site SITE_ROLE (1 base,
 * 2 standby, 3 peaking: started by the site while armed with START) and SITE_ON. Commands: START (0/1), THROTTLE (%).
 * Fuel machines (refinery, oil press, biodiesel reactor, oil blender, pumpjack): RUNNING, ENERGY, PROGRESS (%), IN1.._LVL/_MB,
 * OUT1.._LVL/_MB, ITEM_IN, ITEM_OUT, DEPOSIT (pumpjack, %). Commands: RUN (0/1).
 * Shaft pumps and compressor: RUNNING, RPM, RATE (mB/t), BUFFER_MB/_LVL. Commands: RUN (0/1).
 * W22 generators: RUNNING, RPM, FE (FE/t now), RATED_FE, ENERGY. Portable genset: RUNNING, FUEL_MB, FUEL_LVL, ENERGY.
 * Commands: START. Big cooling tower: FORMED, FLOW, MAX_FLOW, HOT_LVL/_MB, COLD_LVL/_MB. Load bank: STEP (0..4), command STEP.
 * HV transformers (hv_step_up_*, hv_step_down_*): STEP_UP, ENABLED, RATING (FE/t), FLOW (HtFE moved on the wires, FE/t), LOAD (%),
 * FE_IN / FE_OUT (FE/t on the low-voltage side), ENERGY (%), BUSHINGS, WIRED, NETWORK (id, -1 none), PEERS (other transformers on
 * the network). Command: ENABLE (0/1). HV line connector: LINKS (wires), TRANSFORMERS (on its network), NETWORK.
 * Tank (controller or valve): TANK_MB/_LVL, CAPACITY (mB), CELLS (blocks measured).
 * Lights (neon_light, cage_lamp, floodlight, bulkhead_light, area_lamp): ON, ALWAYS_ON (mode set by hand), CHANNEL (0 = none), CHANNEL_ON, POWERED
 * (redstone), REMOTE, ON_CMD (-1 = none). Commands: ON (0/1, while supervised it wins over channel and redstone), CHANNEL.
 * One-block machines take commands while supervised ({@link PlantControl#supervise}), like the multiblocks.
 */
public final class MachineInfo {
    private MachineInfo() {}

    /** The machine's id (e.g. "separator", "genset", "small_motor_2") or null when the block is no machine of this mod. */
    @Nullable
    public static String kind(Level level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return null;
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof FormedPartBlock fp) return fp.type.id();
        String k = Others.kind(level, pos, st);
        if (k != null) return k;
        if (ModList.get().isLoaded("create")) return CreateParts.kind(level, pos);
        return null;
    }

    /** Every signal of the machine the block at pos belongs to (empty when none). */
    public static Map<String, Double> read(Level level, BlockPos pos) {
        Map<String, Double> m = new LinkedHashMap<>();
        if (!level.hasChunkAt(pos)) return m;
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof FormedPartBlock fp) {
            GensetControllerBlockEntity g = fp.controller(level, st, pos);
            if (g != null) {
                engine(g, m);
                return m;
            }
            ProcessControllerBlockEntity p = fp.processController(level, st, pos);
            if (p != null) process(p, m);
            return m;
        }
        if (Others.read(level, pos, st, m)) return m;
        if (ModList.get().isLoaded("create")) CreateParts.read(level, pos, m);
        return m;
    }

    /** A command; false when the machine has no such command. */
    public static boolean write(Level level, BlockPos pos, String key, double value) {
        if (!level.hasChunkAt(pos)) return false;
        BlockState st = level.getBlockState(pos);
        if (st.getBlock() instanceof FormedPartBlock fp) {
            GensetControllerBlockEntity g = fp.controller(level, st, pos);
            if (g != null) {
                switch (key) {
                    case "START" -> {
                        if (g.manualOn() != (value != 0)) g.toggleManualSilently();
                        return true;
                    }
                    case "THROTTLE" -> {
                        g.setThrottle((int) Math.round(value));
                        return true;
                    }
                    default -> { return false; }
                }
            }
            ProcessControllerBlockEntity p = fp.processController(level, st, pos);
            if (p == null) return false;
            switch (key) {
                case "RUN" -> {
                    if (p.plcRun() != (value != 0)) {
                        p.plcCommand(value != 0, p.plcRate());
                        p.setChanged();
                    }
                    return true;
                }
                case "RATE_SP" -> {
                    float r = (float) Math.max(0, Math.min(100, value)) / 100f;
                    if (Math.abs(r - p.plcRate()) > 1e-4) {
                        p.plcCommand(p.plcRun(), r);
                        p.setChanged();
                    }
                    return true;
                }
                case "SPEED" -> { return MotorSpeed.set(level, pos, (int) Math.round(value)); }
                case "RESET" -> {
                    if (value != 0 && p.tripped()) p.resetTrip();
                    return true;
                }
                case "MAKEUP" -> {
                    if (p.unit != null || p.type.isMotor() || p.type == com.jambonbeurre78.mdg.genset.MachineType.SEPARATOR
                            || p.type == com.jambonbeurre78.mdg.genset.MachineType.DIGESTER) return false;
                    p.setMakeUp(value != 0);
                    return true;
                }
                case "ITEMS_DUMP" -> {
                    if (!p.hasItemOutput()) return false;
                    p.setItemDump(value != 0);
                    return true;
                }
                default -> {
                    // <NAME>_DUMP: the dump mode of an output / storage tank
                    if (key.endsWith("_DUMP")) {
                        var meters = p.meters();
                        for (int i = 0; i < meters.size(); i++)
                            if ((meters.get(i).key() + "_DUMP").equals(key) && p.dumpable(i)) {
                                p.setDumpMode(i, ProcessControllerBlockEntity.DumpMode.byOrdinal((int) Math.round(Math.max(0, Math.min(2, value)))));
                                return true;
                            }
                    }
                    return false;
                }
            }
        }
        if (key.equals("SPEED")) return MotorSpeed.set(level, pos, (int) Math.round(value));
        Boolean o = Others.write(level, pos, st, key, value);
        if (o != null) return o;
        return ModList.get().isLoaded("create") && CreateParts.write(level, pos, key, value);
    }

    private static double b(boolean v) { return v ? 1 : 0; }

    private static void engine(GensetControllerBlockEntity g, Map<String, Double> m) {
        m.put("RUNNING", b(g.firing()));
        m.put("STATE", (double) g.state().ordinal());
        m.put("START_CMD", b(g.manualOn()));
        m.put("RPM", g.rpm());
        m.put("LOAD", g.load() * 100);
        m.put("KW", g.kw());
        m.put("TEMP", g.temperature());
        m.put("FUEL_MB", (double) g.fuelAmount());
        m.put("FUEL_LVL", 100.0 * g.fuelAmount() / Math.max(1, g.fuelTank().getCapacity()));
        m.put("FUEL_RATE", g.fuelRate());
        m.put("THROTTLE", (double) g.throttle());
        m.put("BROKEN", b(g.brokenPart() != null));
        m.put("REMOTE", b(g.supervised()));
        if (g.dispatchRole() != GensetControllerBlockEntity.DISPATCH_NONE) {
            m.put("SITE_ROLE", (double) g.dispatchRole());
            m.put("SITE_ON", b(g.dispatchOn()));
        }
    }

    private static void process(ProcessControllerBlockEntity p, Map<String, Double> m) {
        if (p.type.isMotor()) {
            m.put("RUNNING", b(p.motorRpm() > 0.5f));
            m.put("RPM", (double) p.motorRpm());
            m.put("WINDING_C", (double) p.windingC());
            m.put("TRIPPED", b(p.tripped()));
            m.put("RS_ANALOG", b(p.motorAnalog()));
            m.put("RS_SIGNAL", (double) p.redstoneStrength());
            m.put("ENERGY", 100.0 * p.energy() / Math.max(1, p.energyCapacity()));
            return;
        }
        m.put("RUNNING", b(p.working()));
        m.put("POWERED", b(p.powered()));
        m.put("REMOTE", b(p.supervised()));
        m.put("RUN_CMD", b(p.plcRun()));
        m.put("RATE", p.rateNow());
        m.put("RATE_SP", p.plcRate() * 100.0);
        m.put("SHAFT_RPM", (double) p.shaftRpm());
        m.put("ENERGY", 100.0 * p.energy() / Math.max(1, p.energyCapacity()));
        var meters = p.meters();
        for (int i = 0; i < meters.size(); i++) {
            var mt = meters.get(i);
            int cap = Math.max(1, mt.tank().getCapacity());
            m.put(mt.key() + "_LVL", 100.0 * mt.tank().getFluidAmount() / cap);
            m.put(mt.key() + "_MB", (double) mt.tank().getFluidAmount());
            m.put(mt.key() + "_FLOW", p.meterFlow(i));
            if (p.dumpable(i)) m.put(mt.key() + "_DUMP", (double) p.dumpMode(i).ordinal());
        }
        if (p.hasItemOutput()) m.put("ITEMS_DUMP", b(p.itemDump()));
        if (p.unit == null && p.type != com.jambonbeurre78.mdg.genset.MachineType.SEPARATOR
                && p.type != com.jambonbeurre78.mdg.genset.MachineType.DIGESTER) m.put("MAKEUP", b(p.makeUp()));
        if (!p.refineryItem().isEmpty() || p.unit != null && p.unit.slots().stream().anyMatch(s -> s.isItem()))
            m.put("ITEMS", (double) p.refineryItem().getCount());
    }

    private static void tank(Map<String, Double> m, String key, net.neoforged.neoforge.fluids.capability.templates.FluidTank t) {
        m.put(key + "_MB", (double) t.getFluidAmount());
        m.put(key + "_LVL", 100.0 * t.getFluidAmount() / Math.max(1, t.getCapacity()));
    }

    /** The one-block machines that need no other mod. */
    static final class Others {
        @Nullable
        static String kind(Level level, BlockPos pos, BlockState st) {
            if (fuel(level, pos, st) != null) return fuel(level, pos, st).spec.id();
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.machines.FuelPumpBlock) return "fuel_dispenser";
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.machines.PortableGensetBlock) return "portable_genset";
            if (tower(level, pos) != null) return "cooling_tower";
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.loadbank.LoadBankBlock) return "load_bank";
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.power.CabinetBlock) return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.hv.HvTransformerBlock || st.getBlock() instanceof com.jambonbeurre78.mdg.hv.HvConnectorBlock)
                return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            if (tankBe(level, pos) != null) return "tank";
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.lights.LightBlock) return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
            GensetControllerBlockEntity c = community(level, pos);
            return c instanceof com.jambonbeurre78.mdg.community.CommunityEngineBlockEntity ce ? ce.engineId() : null;
        }

        @Nullable
        static com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity fuel(Level level, BlockPos pos, BlockState st) {
            return st.getBlock() instanceof com.jambonbeurre78.mdg.machines.FuelMachineBlock b ? b.machine(level, st, pos) : null;
        }

        @Nullable
        static com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity tower(Level level, BlockPos pos) {
            var be = level.getBlockEntity(pos);
            if (be instanceof com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity t) return t;
            if (be instanceof com.jambonbeurre78.mdg.cooling.CoolingTowerValveBlockEntity v && v.controllerPos() != null
                    && level.hasChunkAt(v.controllerPos()) && level.getBlockEntity(v.controllerPos()) instanceof com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity t)
                return t;
            return null;
        }

        /** Engines of data packs: the controller behind any of their blocks. */
        @Nullable
        static GensetControllerBlockEntity community(Level level, BlockPos pos) {
            var be = level.getBlockEntity(pos);
            if (be instanceof com.jambonbeurre78.mdg.community.CommunityEngineBlockEntity c) return c;
            if (be instanceof com.jambonbeurre78.mdg.community.CommunityPartBlockEntity p && p.main() != null && level.hasChunkAt(p.main())
                    && level.getBlockEntity(p.main()) instanceof com.jambonbeurre78.mdg.community.CommunityEngineBlockEntity c)
                return c;
            return null;
        }

        @Nullable
        static com.jambonbeurre78.mdg.lights.LightBlockEntity light(Level level, BlockPos pos, BlockState st) {
            return st.getBlock() instanceof com.jambonbeurre78.mdg.lights.LightBlock ? com.jambonbeurre78.mdg.lights.LightBlock.be(level, pos) : null;
        }

        @Nullable
        static com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity portable(Level level, BlockPos pos, BlockState st) {
            if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.machines.PortableGensetBlock)) return null;
            BlockPos m = com.jambonbeurre78.mdg.machines.PortableGensetBlock.mainPos(st, pos);
            return level.hasChunkAt(m) && level.getBlockEntity(m) instanceof com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity p ? p : null;
        }

        /** The tank controller at pos, or the one a tank valve at pos is linked to. */
        @Nullable
        static com.jambonbeurre78.mdg.tank.TankControllerBlockEntity tankBe(Level level, BlockPos pos) {
            var be = level.getBlockEntity(pos);
            if (be instanceof com.jambonbeurre78.mdg.tank.TankControllerBlockEntity c) return c;
            return be instanceof com.jambonbeurre78.mdg.tank.TankValveBlockEntity v ? v.controller() : null;
        }

        /** The block entity of the switchgear cabinet at pos (either half), null for the decorative gateway or no cabinet. */
        @Nullable
        static com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity cabinet(Level level, BlockPos pos, BlockState st) {
            if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.power.CabinetBlock)) return null;
            BlockPos lp = com.jambonbeurre78.mdg.power.CabinetBlock.lowerPos(st, pos);
            return level.hasChunkAt(lp) && level.getBlockEntity(lp) instanceof com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity c ? c : null;
        }

        static boolean read(Level level, BlockPos pos, BlockState st, Map<String, Double> m) {
            if (level.getBlockEntity(pos) instanceof com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity hv) {
                hv.signals(m);
                return true;
            }
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.hv.HvConnectorBlock && level instanceof net.minecraft.server.level.ServerLevel sl) {
                var lines = com.jambonbeurre78.mdg.hv.HvLines.get(sl);
                m.put("LINKS", (double) lines.degree(pos));
                m.put("TRANSFORMERS", (double) lines.members(pos).size());
                m.put("NETWORK", (double) lines.network(pos));
                return true;
            }
            var cab = cabinet(level, pos, st);
            if (cab != null) {
                cab.signals(m);
                return true;
            }
            var tk = tankBe(level, pos);
            if (tk != null) {
                tank(m, "TANK", tk.tank());
                m.put("CAPACITY", (double) tk.capacity());
                m.put("CELLS", (double) tk.cells());
                return true;
            }
            var f = fuel(level, pos, st);
            if (f != null) {
                m.put("RUNNING", b(f.working()));
                m.put("REMOTE", b(f.remote.supervised(level)));
                m.put("RUN_CMD", b(f.remote.run()));
                m.put("ENERGY", 100.0 * f.energyStored() / Math.max(1, f.energyCap()));
                m.put("PROGRESS", 100.0 * Math.min(1, f.progress()));
                for (int i = 0; i < f.inputs().size(); i++) tank(m, "IN" + (i + 1), f.inputs().get(i));
                for (int i = 0; i < f.outputs().size(); i++) tank(m, "OUT" + (i + 1), f.outputs().get(i));
                m.put("ITEM_IN", (double) f.itemIn().getCount());
                m.put("ITEM_OUT", (double) f.itemOut().getCount());
                if (f.deposit() >= 0) m.put("DEPOSIT", 100.0 * f.deposit());
                return true;
            }
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.machines.FuelPumpBlock) {
                var fp = com.jambonbeurre78.mdg.machines.FuelPumpBlock.be(level, pos, st);
                if (fp == null) return false;
                tank(m, "FUEL", fp.tank());
                return true;
            }
            var pg = portable(level, pos, st);
            if (pg != null) {
                m.put("RUNNING", b(pg.active()));
                tank(m, "FUEL", pg.fuelTank());
                m.put("ENERGY", 100.0 * pg.energyStored() / com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity.BUFFER);
                return true;
            }
            var t = tower(level, pos);
            if (t != null) {
                m.put("FORMED", b(t.isFormed()));
                m.put("FLOW", t.flowNow());
                m.put("MAX_FLOW", t.maxFlow());
                tank(m, "HOT", t.hotTank());
                tank(m, "COLD", t.coldTank());
                return true;
            }
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.loadbank.LoadBankBlock) {
                m.put("STEP", (double) st.getValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP));
                m.put("FE", (double) com.jambonbeurre78.mdg.loadbank.LoadBankBlock.demand(st));
                return true;
            }
            var l = light(level, pos, st);
            if (l != null) {
                m.put("ON", b(st.getValue(com.jambonbeurre78.mdg.lights.LightBlock.LIT)));
                m.put("ALWAYS_ON", b(l.alwaysOn()));
                m.put("CHANNEL", (double) l.channel());
                m.put("CHANNEL_ON", b(LightChannels.isOn(level, l.channel())));
                m.put("POWERED", b(level.hasNeighborSignal(pos)));
                m.put("REMOTE", b(l.remote.supervised(level)));
                m.put("ON_CMD", (double) l.command());
                return true;
            }
            GensetControllerBlockEntity c = community(level, pos);
            if (c != null) {
                engine(c, m);
                return true;
            }
            return false;
        }

        /** null: no such machine here; else whether the command exists. */
        @Nullable
        static Boolean write(Level level, BlockPos pos, BlockState st, String key, double value) {
            if (level.getBlockEntity(pos) instanceof com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity hv) {
                if (!key.equals("ENABLE")) return false;
                hv.setEnabled(value != 0);
                return true;
            }
            var f = fuel(level, pos, st);
            if (f != null) {
                if (!key.equals("RUN")) return false;
                if (f.remote.run() != (value != 0)) {
                    f.remote.setRun(value != 0);
                    f.setChanged();
                }
                return true;
            }
            var cab = cabinet(level, pos, st);
            if (cab != null) return cab.command(key, value);
            var pg = portable(level, pos, st);
            if (pg != null) {
                if (!key.equals("START")) return false;
                if (pg.active() != (value != 0)) pg.toggle();
                return true;
            }
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.loadbank.LoadBankBlock) {
                if (!key.equals("STEP")) return false;
                int step = (int) Math.max(0, Math.min(4, Math.round(value)));
                if (st.getValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP) != step)
                    level.setBlock(pos, st.setValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP, step), net.minecraft.world.level.block.Block.UPDATE_ALL);
                return true;
            }
            GensetControllerBlockEntity c = community(level, pos);
            if (c != null) {
                switch (key) {
                    case "START" -> {
                        if (c.manualOn() != (value != 0)) c.toggleManualSilently();
                        return true;
                    }
                    case "THROTTLE" -> {
                        c.setThrottle((int) Math.round(value));
                        return true;
                    }
                    default -> { return false; }
                }
            }
            var l = light(level, pos, st);
            if (l != null) {
                switch (key) {
                    case "ON" -> {
                        if (l.command() != (value != 0 ? 1 : 0)) l.setCommand(value != 0);
                        return true;
                    }
                    case "CHANNEL" -> {
                        l.setChannel((int) Math.max(0, Math.min(LightChannels.MAX, Math.round(value))));
                        return true;
                    }
                    default -> { return false; }
                }
            }
            if (tower(level, pos) != null) return false;
            return null;
        }
    }

    /** Create-only blocks (small motors), kept apart so this class loads without Create. */
    static final class CreateParts {
        @Nullable
        static com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity aux(Level level, BlockPos pos) {
            BlockState st = level.getBlockState(pos);
            if (level.getBlockEntity(pos) instanceof com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity a) return a;
            return st.getBlock() instanceof com.jambonbeurre78.mdg.compat.create.AuxPartBlock
                    ? com.jambonbeurre78.mdg.compat.create.AuxPartBlock.driveBe(level, pos, st) : null;
        }

        @Nullable
        static com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlockEntity generator(Level level, BlockPos pos) {
            if (level.getBlockEntity(pos) instanceof com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlockEntity g) return g;
            BlockState st = level.getBlockState(pos);
            if (st.getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock
                    && com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock.mainBe(level, pos, st) instanceof com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlockEntity g)
                return g;
            return null;
        }

        @Nullable
        static GensetControllerBlockEntity tdi(Level level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof com.jambonbeurre78.mdg.compat.create.TdiDriveEndBlockEntity t ? t.controller() : null;
        }

        @Nullable
        static String kind(Level level, BlockPos pos) {
            var a = aux(level, pos);
            if (a != null) return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(a.getBlockState().getBlock()).getPath();
            var g = generator(level, pos);
            if (g != null) return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(g.getBlockState().getBlock()).getPath();
            var shaftEngine = tdi(level, pos);
            if (shaftEngine != null) return shaftEngine.type.id();
            BlockPos d = MotorSpeed.driveEnd(level, pos);
            return d != null && level.getBlockEntity(d) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity
                    ? net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(d).getBlock()).getPath() : null;
        }

        static void read(Level level, BlockPos pos, Map<String, Double> m) {
            var a = aux(level, pos);
            if (a != null) {
                m.put("RUNNING", b(a.working()));
                m.put("REMOTE", b(a.remote.supervised(level)));
                m.put("RUN_CMD", b(a.remote.run()));
                m.put("RPM", (double) Math.abs(a.getSpeed()));
                m.put("RATE", (double) a.perTick());
                tank(m, "BUFFER", a.buffer());
                return;
            }
            var g = generator(level, pos);
            if (g != null) {
                m.put("RUNNING", b(g.producing() > 0));
                m.put("RPM", (double) Math.abs(g.getSpeed()));
                m.put("FE", (double) g.producing());
                m.put("RATED_FE", (double) g.ratedFe());
                m.put("ENERGY", 100.0 * g.stored() / Math.max(1, g.energy.getMaxEnergyStored()));
                return;
            }
            var t = tdi(level, pos);
            if (t != null) {
                engine(t, m);
                return;
            }
            BlockPos d = MotorSpeed.driveEnd(level, pos);
            if (d == null || !(level.getBlockEntity(d) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity s)) return;
            m.put("RUNNING", b(Math.abs(s.getSpeed()) > 0.5f));
            m.put("RPM", (double) Math.abs(s.getSpeed()));
            m.put("WINDING_C", (double) s.windingC());
            m.put("TRIPPED", b(s.tripped()));
            m.put("RS_MODE", (double) s.redstoneMode().ordinal());   // 0 stop, 1 analog, 2 ignore
            m.put("RS_SIGNAL", (double) s.redstoneStrength());
        }

        static boolean supervise(Level level, BlockPos pos, int ticks) {
            var a = aux(level, pos);
            if (a != null) { a.remote.supervise(level, ticks); return true; }
            var t = tdi(level, pos);
            if (t != null) { t.supervise(ticks); return true; }
            return false;
        }

        static boolean supervised(Level level, BlockPos pos) {
            var a = aux(level, pos);
            if (a != null) return a.remote.supervised(level);
            var t = tdi(level, pos);
            return t != null && t.supervised();
        }

        static boolean write(Level level, BlockPos pos, String key, double value) {
            var a = aux(level, pos);
            if (a != null) {
                if (!key.equals("RUN")) return false;
                if (a.remote.run() != (value != 0)) {
                    a.remote.setRun(value != 0);
                    a.setChanged();
                }
                return true;
            }
            var t = tdi(level, pos);
            if (t != null) {
                switch (key) {
                    case "START" -> { if (t.manualOn() != (value != 0)) t.toggleManualSilently(); return true; }
                    case "THROTTLE" -> { t.setThrottle((int) Math.round(value)); return true; }
                    default -> { return false; }
                }
            }
            BlockPos d = MotorSpeed.driveEnd(level, pos);
            if (d == null || !(level.getBlockEntity(d) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity s)) return false;
            if (key.equals("RESET")) {
                if (value != 0) s.resetFromPlc();
                return true;
            }
            return false;
        }
    }
}
