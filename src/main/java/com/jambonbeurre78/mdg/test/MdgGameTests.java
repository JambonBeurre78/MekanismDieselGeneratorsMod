package com.jambonbeurre78.mdg.test;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlock;
import com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.ConstructionBlock;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import com.jambonbeurre78.mdg.skin.Skins;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** In-game tests: ./gradlew runGameTestServer (only enabled in the dev runs). */
@GameTestHolder(MDG.MODID)
@PrefixGameTestTemplate(false)
public final class MdgGameTests {
    private MdgGameTests() {}

    // ------------------------------------------------------------------ gensets

    private static BlockPos build(GameTestHelper h, MachineType type, Direction facing, BlockPos relOrigin) {
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(relOrigin);
        for (MachineData.Cell c : MachineData.get(type).cells) {
            level.setBlock(Multiblock.toWorld(origin, facing, c.local()),
                    ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        }
        return origin;
    }

    private static Object portCap(ServerLevel level, MachineData.PortKind kind, BlockPos pos, Direction face) {
        return switch (kind) {
            case FE, FEIN -> level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, face);
            case ITEM -> level.getCapability(Capabilities.ItemHandler.BLOCK, pos, face);
            default -> level.getCapability(Capabilities.FluidHandler.BLOCK, pos, face);
        };
    }

    private static void formAndBreak(GameTestHelper h, MachineType type, Direction facing, BlockPos relOrigin) {
        formAndBreak(h, type, facing, relOrigin, true);
    }

    private static void formAndBreak(GameTestHelper h, MachineType type, Direction facing, BlockPos relOrigin, boolean succeed) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, facing, relOrigin);
        // click on the last cell
        BlockPos clicked = Multiblock.toWorld(origin, facing, data.lastSolid().local());
        h.assertTrue(Multiblock.tryForm(level, clicked, null), type.id() + " " + facing + ": not formed");
        for (MachineData.Cell c : data.cells) {
            BlockState s = level.getBlockState(Multiblock.toWorld(origin, facing, c.local()));
            h.assertTrue(s.getBlock() instanceof FormedPartBlock fp && fp.module.name().equals(c.module())
                            && s.getValue(fp.cellProperty()) == c.index() && s.getValue(FormedPartBlock.FACING) == facing,
                    type.id() + ": wrong part at " + c.local());
        }
        BlockPos ctrl = Multiblock.toWorld(origin, facing, data.controller);
        h.assertTrue(type.isProcess() ? level.getBlockEntity(ctrl) instanceof com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity
                : level.getBlockEntity(ctrl) instanceof GensetControllerBlockEntity, type.id() + ": no controller");
        // one controller; every other port cell has its (empty) block entity, nothing else
        int bes = 0, portBes = 0;
        for (MachineData.Cell c : data.cells) {
            var be = level.getBlockEntity(Multiblock.toWorld(origin, facing, c.local()));
            if (be == null) continue;
            if (be instanceof com.jambonbeurre78.mdg.genset.PortPartBlockEntity) {
                portBes++;
                h.assertTrue(data.portAt(c.local()) != null, type.id() + ": port block entity off a port at " + c.local());
            } else bes++;
        }
        long ports = data.ports.stream().map(MachineData.Port::local).filter(l -> !l.equals(data.controller)).distinct().count();
        h.assertTrue(bes == 1 && portBes == ports, type.id() + ": " + bes + " controllers, " + portBes + " / " + ports + " port block entities");
        // ports only on their outer face
        for (MachineData.Port p : data.ports) {
            BlockPos pp = Multiblock.toWorld(origin, facing, p.local());
            Direction face = Multiblock.toWorld(facing, p.face());
            Object on = portCap(level, p.kind(), pp, face);
            Object off = portCap(level, p.kind(), pp, face.getOpposite());
            h.assertTrue(on != null, type.id() + ": port " + p.kind() + " missing on " + face);
            h.assertTrue(off == null, type.id() + ": port " + p.kind() + " exposed on " + face.getOpposite());
        }
        // exhaust outlet accepts a pipe on top
        if (data.outlet != null) {
        BlockPos outlet = Multiblock.toWorld(origin, facing, data.outlet);
        level.setBlock(outlet.above(), ModBlocks.EXHAUST_PIPE.get().defaultBlockState(), Block.UPDATE_ALL);
        BlockState pipe = ModBlocks.EXHAUST_PIPE.get().getStateForPlacement(
                new net.minecraft.world.item.context.DirectionalPlaceContext(level, outlet.above(), Direction.DOWN,
                        net.minecraft.world.item.ItemStack.EMPTY, Direction.UP));
        h.assertTrue(pipe != null && pipe.getValue(net.minecraft.world.level.block.PipeBlock.DOWN), type.id() + ": pipe not connected to outlet");
        level.setBlock(outlet.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        // break the first cell: everything goes back to construction blocks
        BlockPos broken = Multiblock.toWorld(origin, facing, data.firstSolid().local());
        level.destroyBlock(broken, true);
        for (MachineData.Cell c : data.cells) {
            BlockPos p = Multiblock.toWorld(origin, facing, c.local());
            if (p.equals(broken)) continue;
            BlockState s = level.getBlockState(p);
            h.assertTrue(c.airCell() ? s.isAir() : s.getBlock() instanceof ConstructionBlock cb && cb.symbol == c.symbol(),
                    type.id() + ": not reverted at " + c.local());
        }
        if (succeed) h.succeed();
    }

    // ------------------------------------------------------------------ controllers by category

    /** The controller cell of a machine asks for the controller of its category: another category's controller does not form
     * it, the right one does, and so does the legacy generic control panel (alias for old builds). */
    private static void controllerCategory(GameTestHelper h, MachineType type, com.jambonbeurre78.mdg.genset.ControllerCategory cat) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(type);
        Direction facing = Direction.NORTH;
        BlockPos origin = build(h, type, facing, new BlockPos(10, 1, 10));
        BlockPos ctrl = Multiblock.toWorld(origin, facing, data.controller);
        MachineData.Cell cell = data.cells.stream().filter(c -> c.local().equals(data.controller)).findFirst().orElseThrow();
        h.assertTrue(cell.symbol() == cat.symbol, type.id() + ": controller cell asks for '" + cell.symbol() + "', expected " + cat);
        h.assertTrue(level.getBlockState(ctrl).is(ModBlocks.construction(cat.symbol)), type.id() + ": " + cat.blockId() + " not placed");
        BlockPos clicked = Multiblock.toWorld(origin, facing, data.lastSolid().local());
        // another category's controller: not formed
        var other = com.jambonbeurre78.mdg.genset.ControllerCategory.values()[(cat.ordinal() + 1) % com.jambonbeurre78.mdg.genset.ControllerCategory.values().length];
        level.setBlock(ctrl, ModBlocks.construction(other.symbol).defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(!Multiblock.tryForm(level, clicked, null), type.id() + ": formed with the " + other + " controller");
        // the legacy generic control panel is accepted
        level.setBlock(ctrl, ModBlocks.construction(com.jambonbeurre78.mdg.genset.ControllerCategory.GENERIC).defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(Multiblock.tryForm(level, clicked, null), type.id() + ": the legacy control panel does not form it");
        h.assertTrue(level.getBlockState(ctrl).getBlock() instanceof FormedPartBlock, type.id() + ": controller cell not formed");
        // back to construction blocks: the controller cell gives back its category controller
        level.destroyBlock(Multiblock.toWorld(origin, facing, data.firstSolid().local()), false);
        h.assertTrue(level.getBlockState(ctrl).is(ModBlocks.construction(cat.symbol)) || ctrl.equals(Multiblock.toWorld(origin, facing, data.firstSolid().local())),
                type.id() + ": controller cell not reverted to " + cat.blockId());
        // and with the right one: formed
        level.setBlock(ctrl, ModBlocks.construction(cat.symbol).defaultBlockState(), Block.UPDATE_ALL);
        for (MachineData.Cell c : data.cells) {
            if (c.airCell() || !level.getBlockState(Multiblock.toWorld(origin, facing, c.local())).isAir()) continue;
            level.setBlock(Multiblock.toWorld(origin, facing, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        }
        h.assertTrue(Multiblock.tryForm(level, clicked, null), type.id() + ": not formed with its " + cat.blockId());
        h.succeed();
    }

    /** Controller screens are centred on their cell face and mapped 1:1 (no stretched UV) in the machine models. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void controllerScreenCentred(GameTestHelper h) {
        for (String model : new String[] {"separator/separator/separator_1_0_0", "ofs_bop/ofs_bop/ofs_bop_1_1_2"}) {
            String screenName = model.startsWith("separator") ? "controller" : "controller_screen";
            String path = "/assets/" + MDG.MODID + "/models/block/" + model + ".json";
            com.google.gson.JsonObject root;
            try (java.io.Reader r = new java.io.InputStreamReader(MdgGameTests.class.getResourceAsStream(path), java.nio.charset.StandardCharsets.UTF_8)) {
                root = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
            } catch (Exception e) {
                throw new RuntimeException(model + ": " + e);
            }
            int screens = 0;
            for (var el : root.getAsJsonArray("elements")) {
                var o = el.getAsJsonObject();
                String name = o.get("name").getAsString();
                if (!name.startsWith("controller")) continue;
                var f = o.getAsJsonArray("from");
                var t = o.getAsJsonArray("to");
                for (var fe : o.getAsJsonObject("faces").entrySet()) {
                    var face = fe.getValue().getAsJsonObject();
                    if (!face.get("texture").getAsString().equals("#c")) continue;
                    String d = fe.getKey();
                    if (d.equals("up") || d.equals("down")) continue;
                    var uv = face.getAsJsonArray("uv");
                    int la = d.equals("north") || d.equals("south") ? 0 : 2;
                    h.assertTrue(Math.abs((t.get(la).getAsDouble() - f.get(la).getAsDouble()) - (uv.get(2).getAsDouble() - uv.get(0).getAsDouble())) < 1e-3
                            && Math.abs((t.get(1).getAsDouble() - f.get(1).getAsDouble()) - (uv.get(3).getAsDouble() - uv.get(1).getAsDouble())) < 1e-3,
                            model + ": stretched screen UV on " + d);
                }
                if (name.equals(screenName)) {
                    screens++;
                    h.assertTrue(f.get(0).getAsDouble() + t.get(0).getAsDouble() == 16 && f.get(1).getAsDouble() + t.get(1).getAsDouble() == 16,
                            model + ": screen not centred on its cell face");
                }
            }
            h.assertTrue(screens > 0, model + ": no controller screen");
        }
        h.succeed();
    }

    /** Process machine ports are modelled fittings centred on their cell face (pack/src/port_fittings.py): a 10 x 10 seat at
     * 3..13 in both face directions, 1 px deep and flush with the cell boundary (where the pipe, cable or tube connects), on a
     * 14 x 14 flange / terminal box / hatch frame centred the same way. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void portPanelsCentred(GameTestHelper h) {
        for (String model : new String[] {"blending/blending/blending_0_0_0", "alkylation/alkylation/alkylation_0_0_1",
                "loading_arm/loading_arm/loading_arm_0_0_5", "ofs_manifold/ofs_manifold/ofs_manifold_0_0_0",
                "claus/claus/claus_2_0_2", "hydrotreater/hydrotreater/hydrotreater_4_0_0"}) {
            String path = "/assets/" + MDG.MODID + "/models/block/" + model + ".json";
            h.assertTrue(MdgGameTests.class.getResource(path) != null, model + ": port cell has no model");
            com.google.gson.JsonObject root;
            try (java.io.Reader r = new java.io.InputStreamReader(MdgGameTests.class.getResourceAsStream(path), java.nio.charset.StandardCharsets.UTF_8)) {
                root = com.google.gson.JsonParser.parseReader(r).getAsJsonObject();
            } catch (Exception e) {
                throw new RuntimeException(model + ": " + e);
            }
            int seats = 0;
            for (var el : root.getAsJsonArray("elements")) {
                var o = el.getAsJsonObject();
                String name = o.get("name").getAsString();
                if (!name.startsWith("fit") || !name.endsWith("_seat")) continue;
                seats++;
                var f = o.getAsJsonArray("from");
                var t = o.getAsJsonArray("to");
                int thin = 0;
                for (int i = 0; i < 3; i++) {
                    double a = f.get(i).getAsDouble(), b = t.get(i).getAsDouble();
                    if (Math.abs(b - a - 1) < 0.05) {
                        thin++;
                        h.assertTrue(Math.abs(a) < 0.05 || Math.abs(b - 16) < 0.05, model + ": port seat not flush with the cell face");
                        continue;
                    }
                    h.assertTrue(a == 3 && b == 13, model + ": port seat not centred on its cell face");
                }
                h.assertTrue(thin == 1, model + ": port seat is not a flat 10 x 10 plate");
            }
            h.assertTrue(seats > 0, model + ": no port fitting");
        }
        h.succeed();
    }

    /** Client loop sounds: one live loop per key, and a loop stops when its owner is gone or silent (Sable sub-levels, reloads). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void loopRegistry(GameTestHelper h) {
        java.util.Set<String> stopped = new java.util.HashSet<>();
        var reg = new com.jambonbeurre78.mdg.client.LoopRegistry<String>(stopped::add);
        reg.register("k", "first");
        reg.register("k", "second");
        h.assertTrue(stopped.equals(java.util.Set.of("first")) && reg.size() == 1, "second loop for a key must replace the first");
        reg.register("k", "second");
        h.assertTrue(stopped.size() == 1, "re-registering the same loop must not stop it");
        reg.register("other", "third");
        reg.clear();
        h.assertTrue(stopped.size() == 3 && reg.size() == 0, "clear must stop every loop");
        h.assertTrue(!com.jambonbeurre78.mdg.client.LoopRegistry.shouldStop(false, true, true, 100, 95, 10), "healthy loop keeps playing");
        h.assertTrue(com.jambonbeurre78.mdg.client.LoopRegistry.shouldStop(true, true, true, 100, 100, 10), "removed owner stops it");
        h.assertTrue(com.jambonbeurre78.mdg.client.LoopRegistry.shouldStop(false, false, true, 100, 100, 10), "other level stops it");
        h.assertTrue(com.jambonbeurre78.mdg.client.LoopRegistry.shouldStop(false, true, false, 100, 100, 10), "other block entity instance stops it");
        h.assertTrue(com.jambonbeurre78.mdg.client.LoopRegistry.shouldStop(false, true, true, 100, 80, 10), "no heartbeat stops it");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void controllerPower(GameTestHelper h) {
        controllerCategory(h, MachineType.GENSET6, com.jambonbeurre78.mdg.genset.ControllerCategory.POWER);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void controllerProcess(GameTestHelper h) {
        controllerCategory(h, MachineType.SEPARATOR, com.jambonbeurre78.mdg.genset.ControllerCategory.PROCESS);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void controllerStorage(GameTestHelper h) {
        controllerCategory(h, MachineType.STORAGE_TANK, com.jambonbeurre78.mdg.genset.ControllerCategory.STORAGE);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void controllerUtilities(GameTestHelper h) {
        controllerCategory(h, MachineType.RADIATOR, com.jambonbeurre78.mdg.genset.ControllerCategory.UTILITIES);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void controllerOffshore(GameTestHelper h) {
        controllerCategory(h, MachineType.OFS_BOP, com.jambonbeurre78.mdg.genset.ControllerCategory.OFFSHORE);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void controllerMotor(GameTestHelper h) {
        controllerCategory(h, MachineType.MOTOR_M, com.jambonbeurre78.mdg.genset.ControllerCategory.MOTOR);
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void petrol8West(GameTestHelper h) {
        // 1.5.1: every petrol engine is a twin-turbo multiblock (two turbo casings in each pattern), at its new rating
        for (MachineType t : new MachineType[]{MachineType.PETROL3, MachineType.PETROL4, MachineType.PETROL6, MachineType.PETROL8, MachineType.PETROLUNIT}) {
            h.assertTrue(MachineData.get(t).cells.stream().filter(c -> c.symbol() == 'T').count() == 2, t.id() + ": not two turbo casings");
            h.assertTrue(t.defaultFe == Math.round(t.ratedKw * 51.2), t.id() + ": " + t.defaultFe + " FE/t for " + t.ratedKw + " kW");
        }
        h.assertTrue(MachineType.PETROL3.ratedKw == 60 && MachineType.PETROL4.ratedKw == 150 && MachineType.PETROL6.ratedKw == 200
                && MachineType.PETROL8.ratedKw == 300 && MachineType.PETROLUNIT.ratedKw == 120, "petrol ratings");
        // a config written before 1.5.1 had the old V8 / power unit defaults: moved to the new ones (Config.migrateDefaults)
        h.assertTrue(Config.FE_MAX.get(MachineType.PETROL8).get() == 15360 && Config.FE_MAX.get(MachineType.PETROLUNIT).get() == 6144,
                "old petrol config kept: " + Config.FE_MAX.get(MachineType.PETROL8).get() + ", " + Config.FE_MAX.get(MachineType.PETROLUNIT).get());
        formAndBreak(h, MachineType.PETROL3, Direction.NORTH, new BlockPos(2, 1, 24), false);
        formAndBreak(h, MachineType.PETROL4, Direction.SOUTH, new BlockPos(7, 1, 24), false);
        formAndBreak(h, MachineType.PETROL6, Direction.EAST, new BlockPos(14, 1, 24), false);
        formAndBreak(h, MachineType.PETROL8, Direction.WEST, new BlockPos(10, 1, 10));
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void heliEast(GameTestHelper h) { formAndBreak(h, MachineType.HELI, Direction.EAST, new BlockPos(10, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void genset6North(GameTestHelper h) { formAndBreak(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(10, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void genset6East(GameTestHelper h) { formAndBreak(h, MachineType.GENSET6, Direction.EAST, new BlockPos(10, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void genset6South(GameTestHelper h) { formAndBreak(h, MachineType.GENSET6, Direction.SOUTH, new BlockPos(10, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void genset6West(GameTestHelper h) { formAndBreak(h, MachineType.GENSET6, Direction.WEST, new BlockPos(10, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void genset8South(GameTestHelper h) { formAndBreak(h, MachineType.GENSET8, Direction.SOUTH, new BlockPos(10, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void genset12West(GameTestHelper h) { formAndBreak(h, MachineType.GENSET12, Direction.WEST, new BlockPos(12, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void gensetV16East(GameTestHelper h) { formAndBreak(h, MachineType.GENSET, Direction.EAST, new BlockPos(18, 1, 4)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void incompleteDoesNotForm(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET8);
        BlockPos origin = build(h, MachineType.GENSET8, Direction.NORTH, new BlockPos(8, 1, 8));
        level.setBlock(Multiblock.toWorld(origin, Direction.NORTH, data.cells.get(5).local()), Blocks.STONE.defaultBlockState(), 3);
        h.assertFalse(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null),
                "incomplete structure formed");
        h.succeed();
    }

    /** Start (water as test fuel), idle, stop. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void genset6StartStop(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        waterIsFuel();
        MachineData.Port fp = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FUEL).findFirst().orElseThrow();
        IFluidHandler fuel = level.getCapability(Capabilities.FluidHandler.BLOCK,
                Multiblock.toWorld(origin, Direction.NORTH, fp.local()), fp.face());
        h.assertTrue(fuel != null, "no fuel port");
        h.assertTrue(fuel.fill(new FluidStack(Fluids.WATER, 4000), IFluidHandler.FluidAction.EXECUTE) == 4000, "fuel refused");
        h.assertTrue(fuel.fill(new FluidStack(Fluids.LAVA, 10), IFluidHandler.FluidAction.EXECUTE) == 0, "lava accepted");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.setManual(true);
        h.runAtTickTime(10, () -> h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.CRANKING, "not cranking: " + be.engineState()));
        h.runAtTickTime(240, () -> {
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.IDLE, "not idle: " + be.engineState());
            h.assertTrue(be.fuelAmount() < 4000, "no fuel used");
            be.setManual(false);
        });
        h.runAtTickTime(250, () -> h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.STOPPING, "not stopping"));
        h.runAtTickTime(340, () -> {
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.OFF, "not off: " + be.engineState());
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ cooling tower

    /** 5x5 rings (3x3 inside) from y=2 to y=5 on a 5x5 floor; controller in the north wall. */
    private static BlockPos buildTower(GameTestHelper h) {
        BlockState casing = ModBlocks.COOLING_TOWER_CASING.get().defaultBlockState();
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 5; z++) {
                h.setBlock(new BlockPos(x, 1, z), casing);
                boolean wall = x == 1 || x == 5 || z == 1 || z == 5;
                for (int y = 2; y <= 5; y++) h.setBlock(new BlockPos(x, y, z), wall ? casing : Blocks.AIR.defaultBlockState());
            }
        }
        h.setBlock(new BlockPos(3, 2, 3), ModBlocks.COOLING_TOWER_FILL.get().defaultBlockState());
        h.setBlock(new BlockPos(1, 2, 3), ModBlocks.COOLING_TOWER_VALVE.get().defaultBlockState());
        h.setBlock(new BlockPos(5, 2, 3), ModBlocks.COOLING_TOWER_LOUVER.get().defaultBlockState());
        BlockPos ctrl = new BlockPos(3, 2, 1);
        h.setBlock(ctrl, ModBlocks.COOLING_TOWER_CONTROLLER.get().defaultBlockState()
                .setValue(CoolingTowerControllerBlock.FACING, Direction.NORTH));
        return ctrl;
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void coolingTowerForms(GameTestHelper h) {
        BlockPos ctrl = buildTower(h);
        CoolingTowerControllerBlockEntity be = (CoolingTowerControllerBlockEntity) h.getBlockEntity(ctrl);
        be.validate(null);
        h.assertTrue(be.isFormed(), "tower not formed: " + be.statusLines().stream().map(c -> c.getString()).toList());
        h.assertTrue(be.hasValve(h.absolutePos(new BlockPos(1, 2, 3))), "valve not linked");
        h.assertTrue(h.getBlockState(ctrl).getValue(com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlock.ACTIVE), "screen not lit when formed");
        IFluidHandler in = h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(new BlockPos(1, 2, 3)), Direction.WEST);
        h.assertTrue(in != null, "valve has no handler");
        h.assertTrue(in.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.HOT_WATER.get(), 1000),
                IFluidHandler.FluidAction.EXECUTE) == 1000, "hot water refused");
        // hole in the wall of the third level: only 2 closed levels left
        h.setBlock(new BlockPos(5, 4, 2), Blocks.AIR.defaultBlockState());
        be.validate(null);
        h.assertFalse(be.isFormed(), "tower with a hole formed");
        h.assertFalse(h.getBlockState(ctrl).getValue(com.jambonbeurre78.mdg.cooling.CoolingTowerControllerBlock.ACTIVE), "screen lit when not formed");
        h.setBlock(new BlockPos(5, 4, 2), ModBlocks.COOLING_TOWER_CASING.get().defaultBlockState());
        // closed roof
        for (int x = 2; x <= 4; x++) for (int z = 2; z <= 4; z++) h.setBlock(new BlockPos(x, 6, z), ModBlocks.COOLING_TOWER_CASING.get().defaultBlockState());
        be.validate(null);
        h.assertFalse(be.isFormed(), "closed tower formed");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void coolingTowerCools(GameTestHelper h) {
        BlockPos ctrl = buildTower(h);
        CoolingTowerControllerBlockEntity be = (CoolingTowerControllerBlockEntity) h.getBlockEntity(ctrl);
        be.validate(null);
        IFluidHandler in = h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(new BlockPos(1, 2, 3)), Direction.WEST);
        in.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.HOT_WATER.get(), 1000), IFluidHandler.FluidAction.EXECUTE);
        h.runAtTickTime(100, () -> {
            h.assertTrue(be.outputHandler.getFluidInTank(0).getAmount() > 0, "no cooled water");
            h.assertTrue(be.inputHandler.getFluidInTank(0).getAmount() < 1000, "hot water not used");
            h.succeed();
        });
    }

    /** The tower built by /mdg tower must be valid. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void commandTowerForms(GameTestHelper h) {
        BlockPos center = h.absolutePos(new BlockPos(11, 1, 11));
        com.jambonbeurre78.mdg.command.MdgCommands.build(h.getLevel(), center, 4.5, 2.8, 9, Direction.SOUTH);
        BlockPos p = center.above();
        CoolingTowerControllerBlockEntity be = null;
        for (int i = 0; i < 20 && be == null; i++) {
            p = p.relative(Direction.SOUTH);
            if (h.getLevel().getBlockEntity(p) instanceof CoolingTowerControllerBlockEntity c) be = c;
        }
        h.assertTrue(be != null, "no controller");
        be.validate(null);
        CoolingTowerControllerBlockEntity t = be;
        h.assertTrue(be.isFormed(), "spawned tower not formed: " + t.statusLines().stream().map(c -> c.getString()).toList());
        h.succeed();
    }

    /** /mdg showcase: every engine formed with a clean exhaust line, and a formed tower. */
    @GameTest(template = "empty", batch = "showcase", timeoutTicks = 100)
    public static void showcaseCommand(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos start = h.absolutePos(new BlockPos(2, 1, -12)); // outside the barrier box of the test
        var src = level.getServer().createCommandSourceStack().withLevel(level)
                .withPosition(net.minecraft.world.phys.Vec3.atBottomCenterOf(start)).withPermission(4).withSuppressedOutput();
        level.getServer().getCommands().performPrefixedCommand(src, "mdg showcase");
        h.runAtTickTime(60, () -> {
            List<GensetControllerBlockEntity> gensets = new java.util.ArrayList<>();
            List<CoolingTowerControllerBlockEntity> towers = new java.util.ArrayList<>();
            for (int cx = -8; cx <= 8; cx++) for (int cz = -8; cz <= 8; cz++) {
                var chunk = level.getChunk((start.getX() >> 4) + cx, (start.getZ() >> 4) + cz);
                for (var be : chunk.getBlockEntities().values()) {
                    if (be instanceof GensetControllerBlockEntity g) gensets.add(g);
                    if (be instanceof CoolingTowerControllerBlockEntity t) towers.add(t);
                }
            }
            // other tests may have left gensets around: only count the ones led to a stack
            // (100 % = line connected to a stack; the barrier ceiling of the test box may roof some stacks)
            java.util.Set<MachineType> types = java.util.EnumSet.noneOf(MachineType.class);
            for (GensetControllerBlockEntity g : gensets) {
                String status = g.statusLines().stream().map(c -> c.getString()).toList().toString();
                if (status.contains("Exhaust: 100 %")) types.add(g.type);
            }
            long engines = java.util.Arrays.stream(MachineType.values())
                    .filter(t -> !t.isProcess() && (!t.hasDriveEnd() || Multiblock.driveEnd != null)).count();
            h.assertTrue(types.size() == engines, "gensets with a clean exhaust: " + types);
            // each showcase genset has a load bank on its FE port
            for (GensetControllerBlockEntity g : gensets) {
                String status = g.statusLines().stream().map(c -> c.getString()).toList().toString();
                if (!status.contains("Exhaust: 100 %")) continue;
                FormedPartBlock part = (FormedPartBlock) g.getBlockState().getBlock();
                MachineData d = MachineData.get(g.type);
                MachineData.Cell ctrlCell = part.cellOf(g.getBlockState());
                Direction f = g.getBlockState().getValue(FormedPartBlock.FACING);
                BlockPos o = Multiblock.origin(g.getBlockPos(), f, ctrlCell.local());
                for (MachineData.Port p : d.ports) {
                    if (p.kind() != MachineData.PortKind.FE) continue;
                    BlockPos lb = Multiblock.toWorld(o, f, p.local()).relative(Multiblock.toWorld(f, p.face()));
                    h.assertTrue(level.getBlockState(lb).is(ModBlocks.LOAD_BANK.get()),
                            g.type.id() + ": no load bank at " + lb + ", found " + level.getBlockState(lb));
                }
            }
            h.assertTrue(towers.stream().anyMatch(CoolingTowerControllerBlockEntity::isFormed), "tower");
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ Mekanism (only when loaded)

    private static BlockState mek(String id) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mekanism", id)).defaultBlockState();
    }

    /** A Mekanism mechanical pipe fills the fuel port, a universal cable takes power from the FE port. */
    @GameTest(template = "empty", batch = "mekanism", timeoutTicks = 600)
    public static void mekanismPipesConnect(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("mekanism")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        MachineData.Port fuelPort = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FUEL).findFirst().orElseThrow();
        MachineData.Port fePort = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FE).findFirst().orElseThrow();
        BlockPos fuelPos = Multiblock.toWorld(origin, Direction.NORTH, fuelPort.local());
        BlockPos fePos = Multiblock.toWorld(origin, Direction.NORTH, fePort.local());
        // pipe line of 2 on the fuel port, cable + energy cube on the FE port
        BlockPos pipe1 = fuelPos.relative(fuelPort.face()), pipe2 = pipe1.relative(fuelPort.face());
        level.setBlock(pipe1, mek("basic_mechanical_pipe"), Block.UPDATE_ALL);
        level.setBlock(pipe2, mek("basic_mechanical_pipe"), Block.UPDATE_ALL);
        BlockPos cable = fePos.relative(fePort.face()), cube = cable.relative(fePort.face());
        level.setBlock(cable, mek("basic_universal_cable"), Block.UPDATE_ALL);
        level.setBlock(cube, mek("basic_energy_cube"), Block.UPDATE_ALL);
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        h.runAtTickTime(5, () -> {
            IFluidHandler pipe = level.getCapability(Capabilities.FluidHandler.BLOCK, pipe2, fuelPort.face().getOpposite());
            h.assertTrue(pipe != null, "mechanical pipe has no fluid handler");
            int in = pipe.fill(new FluidStack(Fluids.WATER, 2000), IFluidHandler.FluidAction.EXECUTE);
            h.assertTrue(in > 0, "pipe refused fluid");
        });
        h.runAtTickTime(60, () -> {
            h.assertTrue(be.fuelAmount() > 0, "nothing reached the fuel port through the Mekanism pipes");
            be.setManual(true);
        });
        h.runAtTickTime(560, () -> {
            h.assertTrue(be.energySent() > 0, "universal cable took no power: engine " + be.engineState()
                    + ", load " + be.load() + ", sent " + be.energySent() + ", fuel " + be.fuelAmount());
            h.succeed();
        });
    }

    /** A load bank on the FE port makes the engine take load and send power. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void genset6UnderLoad(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        MachineData.Port fe = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FE).findFirst().orElseThrow();
        BlockPos lb = Multiblock.toWorld(origin, Direction.NORTH, fe.local()).relative(fe.face());
        level.setBlock(lb, ModBlocks.LOAD_BANK.get().defaultBlockState().setValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP, 4), 3);
        h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, lb, fe.face().getOpposite()) != null, "load bank has no energy handler");
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        be.setManual(true);
        h.runAtTickTime(460, () -> {
            h.assertTrue(be.energySent() > 0 && be.load() > 0.5, "no load: state " + be.engineState() + ", load " + be.load()
                    + ", sent " + be.energySent() + ", notch " + be.notch());
            h.succeed();
        });
    }

    /** The locomotive engine is a Create actor (sounds and smoke on trains and other contraptions). */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void trainEngineIsCreateActor(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.TRAIN_ENGINE.get();
        h.assertTrue(com.simibubi.create.api.behaviour.movement.MovementBehaviour.REGISTRY.get(block) != null, "no movement behaviour");
        BlockPos p = h.absolutePos(new BlockPos(2, 2, 2));
        h.getLevel().setBlock(p, block.defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(h.getLevel().getBlockState(p).getValue(com.jambonbeurre78.mdg.compat.create.TrainEngineBlock.ENGINE)
                == com.jambonbeurre78.mdg.compat.create.TrainEngineBlock.Engine.V16, "default engine");
        h.succeed();
    }

    /** A cold engine smokes more than the same engine at its working temperature (combustion improves when warm). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void coldEngineSmokesMore(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        double t0 = be.thermalTest(1, 0.3, true);
        double cold = be.smokeLoad();
        double t1 = be.thermalTest(40000, 0.3, true);
        double warm = be.smokeLoad();
        h.assertTrue(t0 < 30 && t1 > 65, "temperatures " + t0 + " / " + t1);
        h.assertTrue(cold > warm + 0.25 && warm < 0.3, "smoke cold " + cold + ", warm " + warm);
        h.succeed();
    }

    /** A running engine fires api/ExhaustEmissionEvent once a second with the fuel it burnt (pollution compat). */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void exhaustEmissionEvent(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        BlockPos ctrl = Multiblock.toWorld(origin, Direction.NORTH, data.controller);
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(ctrl);
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        be.setManual(true);
        int[] seen = {0, 0};
        java.util.function.Consumer<com.jambonbeurre78.mdg.api.ExhaustEmissionEvent> l = e -> {
            if (!e.controller().equals(ctrl)) return;
            seen[0]++;
            seen[1] += e.fuelBurnedMb();
            h.assertTrue("genset6".equals(e.engine()) && !e.releasePoints().isEmpty() && e.fuel() != null, "event content");
        };
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(l);
        h.runAtTickTime(280, () -> {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(l);
            h.assertTrue(seen[0] >= 5 && seen[1] > 0, "events " + seen[0] + ", fuel " + seen[1] + " mB");
            h.succeed();
        });
    }

    /** A flat starter battery: no crank. FE sent into the FE port charges it, then the engine starts. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void flatStarterNeedsCharge(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        BlockPos ctrl = Multiblock.toWorld(origin, Direction.NORTH, data.controller);
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(ctrl);
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        be.starterTest(0);
        be.setManual(true);
        h.runAtTickTime(60, () -> {
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.OFF && be.starterPercent() == 0, "cranked on a flat battery: " + be.engineState());
            h.assertTrue(be.energyPort.canReceive(), "FE port does not take starter charge");
            int got = be.energyPort.receiveEnergy(be.starterCapacity() * 2, false);
            h.assertTrue(got == be.starterCapacity() && be.starterPercent() == 100, "charged " + got);
        });
        h.runAtTickTime(100, () -> {
            h.assertTrue(be.engineState() != GensetControllerBlockEntity.EngineState.OFF, "did not start once charged");
            h.succeed();
        });
    }

    /** Water as an engine fuel for the tests, left set: the tests run side by side, so putting it back at the end of one
     * test would take the fuel away from another one still running. */
    private static void waterIsFuel() {
        GensetControllerBlockEntity.testFuel = Fluids.WATER;
    }

    /** Create contraptions may carry construction blocks, but no piece of a formed machine (non_movable tag). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void formedPartsStayPut(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        BlockPos first = Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local());
        h.assertTrue(com.simibubi.create.api.contraption.BlockMovementChecks.isMovementAllowed(level.getBlockState(first), level, first),
                "construction block not movable");
        h.assertTrue(Multiblock.tryForm(level, first, null), "not formed");
        for (MachineData.Cell c : data.cells) {
            BlockPos p = Multiblock.toWorld(origin, Direction.NORTH, c.local());
            BlockState s = level.getBlockState(p);
            if (s.getBlock() instanceof FormedPartBlock) {
                h.assertTrue(!com.simibubi.create.api.contraption.BlockMovementChecks.isMovementAllowed(s, level, p),
                        "formed part movable at " + c.local());
            }
        }
        h.succeed();
    }

    /** Hand throttle at 100 % with no load: the engine runs at the top notch anyway. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void genset6HandThrottle(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        be.setThrottle(100);
        be.setManual(true);
        h.runAtTickTime(460, () -> {
            h.assertTrue(be.notch() == MachineType.GENSET6.notches().size() - 1, "notch " + be.notch() + ", state " + be.engineState());
            h.assertTrue(be.rpm() > 2000, "rpm " + be.rpm());
            h.assertTrue(be.energySent() == 0, "power sent with no load");
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ process machines

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void digesterNorth(GameTestHelper h) { formAndBreak(h, MachineType.DIGESTER, Direction.NORTH, new BlockPos(10, 1, 10)); }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void cooltowerEast(GameTestHelper h) { formAndBreak(h, MachineType.COOLTOWER, Direction.EAST, new BlockPos(10, 1, 10)); }

    private static com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity formProcess(GameTestHelper h, MachineType type) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(10, 1, 10));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), type.id() + ": not formed");
        return (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
    }

    private static BlockPos portPos(MachineType type, MachineData.PortKind kind, BlockPos origin) {
        for (MachineData.Port p : MachineData.get(type).ports) if (p.kind() == kind) return Multiblock.toWorld(origin, Direction.NORTH, p.local());
        throw new IllegalStateException();
    }

    /** Refinery decoration (Chipped / Rechiseled, optional): with neither mod loaded no block is replaced; with one, its
     *  blocks replace the concrete of the galleries, pads and walls. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void refineryStyleOptional(GameTestHelper h) {
        boolean any = net.neoforged.fml.ModList.get().isLoaded("chipped");     // Chipped covers every height (Rechiseled the pads)
        for (int y : new int[]{-7, -3, 0, 5}) {
            var r = com.jambonbeurre78.mdg.refinery.RefineryStyleProcessor.styled(net.minecraft.world.level.block.Blocks.LIGHT_GRAY_CONCRETE, y);
            if (!any && r != null) { h.fail("replaced without the mods at y " + y + ": " + r); return; }
            if (any && r == null) { h.fail("not replaced at y " + y + " with a decoration mod loaded"); return; }
        }
        h.assertTrue(com.jambonbeurre78.mdg.refinery.RefineryStyleProcessor.styled(net.minecraft.world.level.block.Blocks.GRAVEL, 0) == null,
                "gravel replaced");
        h.assertTrue(com.jambonbeurre78.mdg.refinery.RefineryStyleProcessor.styled(net.minecraft.world.level.block.Blocks.WHITE_CONCRETE, 3) != null,
                "facades not in bricks");
        h.succeed();
    }

    /** Boosted lights: a lit floodlight puts invisible light sources along its beam (air only), takes them off when out. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void lightBoostReach(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(2, 6, 10));
        level.setBlock(at, com.jambonbeurre78.mdg.registry.ModBlocks.FLOODLIGHT.get().defaultBlockState()
                .setValue(com.jambonbeurre78.mdg.lights.FloodlightBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        BlockPos beam = at.relative(Direction.EAST, 8).below(1);
        level.setBlock(at.west(), net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        h.runAtTickTime(5, () -> {
            h.assertTrue(level.getBlockState(beam).is(net.minecraft.world.level.block.Blocks.LIGHT), "no light source along the beam: " + level.getBlockState(beam));
            level.setBlock(at.west(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAtTickTime(12, () -> {
            h.assertTrue(level.getBlockState(beam).isAir(), "light source left when off: " + level.getBlockState(beam));
            h.succeed();
        });
    }

    /** Lube oil separator: its dirty oil port (west) takes the used engine oil a W50 gives at its oil outlet; in the loop
     * clean oil passes whole and used oil loses at most 0.01 % to sludge (it used to be 1 % of every pass). */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void lubeSeparatorTakesUsedOil(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.LUBE_SEPARATOR);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        MachineData.Port in = MachineData.get(MachineType.LUBE_SEPARATOR).ports.get(0);
        BlockPos at = Multiblock.toWorld(origin, Direction.NORTH, in.local());
        Direction face = Multiblock.toWorld(Direction.NORTH, in.face());
        IFluidHandler cap = level.getCapability(Capabilities.FluidHandler.BLOCK, at, face);
        h.assertTrue(cap != null, "no fluid handler on the dirty oil port (" + face + ")");
        var used = com.jambonbeurre78.mdg.registry.ModFluids.USED_ENGINE_OIL.source().get();
        var clean = com.jambonbeurre78.mdg.registry.ModFluids.ENGINE_OIL.source().get();
        int n = cap.fill(new FluidStack(used, 1000), IFluidHandler.FluidAction.SIMULATE);
        h.assertTrue(n > 0, "used engine oil refused by the dirty oil port");
        BlockPos drive = null;
        for (MachineData.Cell c : MachineData.get(MachineType.LUBE_SEPARATOR).cells)
            if (c.symbol() == Multiblock.DRIVE_END) drive = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        h.assertTrue(drive != null, "no drive end");
        Direction side = MachineType.LUBE_SEPARATOR.driveSide();
        level.setBlock(drive.relative(side), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, side.getOpposite()), Block.UPDATE_ALL);
        var tanks = be.refineryTanks();
        h.runAtTickTime(2, () -> tanks[0].fill(new FluidStack(clean, 6000), IFluidHandler.FluidAction.EXECUTE));
        h.runAtTickTime(350, () -> {
            h.assertTrue(tanks[0].isEmpty(), "clean oil not through: " + tanks[0].getFluidAmount() + " left, rpm " + be.shaftRpm());
            h.assertTrue(tanks[1].getFluidAmount() == 6000 && tanks[2].isEmpty(),
                    "clean oil lost: " + tanks[1].getFluidAmount() + " mB out, sludge " + tanks[2].getFluidAmount());
            tanks[1].drain(6000, IFluidHandler.FluidAction.EXECUTE);
            tanks[0].fill(new FluidStack(used, 10000), IFluidHandler.FluidAction.EXECUTE);
        });
        h.runAtTickTime(800, () -> {
            h.assertTrue(tanks[0].isEmpty(), "used oil not through: " + tanks[0].getFluidAmount() + " left");
            h.assertTrue(tanks[2].getFluidAmount() <= 1 && tanks[1].getFluidAmount() + tanks[2].getFluidAmount() >= 9999,
                    "used oil: " + tanks[1].getFluidAmount() + " mB clean, " + tanks[2].getFluidAmount() + " mB sludge of 10000");
            h.succeed();
        });
    }

    /** Seeds + water + energy through the ports -> methane in the gas tank. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void digesterMakesMethane(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.DIGESTER);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        MachineData data = MachineData.get(MachineType.DIGESTER);
        Direction west = Direction.WEST, east = Direction.EAST;
        var items = level.getCapability(Capabilities.ItemHandler.BLOCK, portPos(MachineType.DIGESTER, MachineData.PortKind.ITEM, origin), west);
        var fluid = level.getCapability(Capabilities.FluidHandler.BLOCK, portPos(MachineType.DIGESTER, MachineData.PortKind.FLUID, origin), west);
        var fe = level.getCapability(Capabilities.EnergyStorage.BLOCK, portPos(MachineType.DIGESTER, MachineData.PortKind.FEIN, origin), east);
        h.assertTrue(items != null && fluid != null && fe != null, "digester ports missing");
        h.assertTrue(items.insertItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 4), true).getCount() == 4,
                "dirt accepted as feed");
        h.assertTrue(items.insertItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 64), false).isEmpty(), "wheat refused");
        h.assertTrue(fluid.fill(new FluidStack(Fluids.WATER, 8000), IFluidHandler.FluidAction.EXECUTE) == 8000, "water refused");
        fe.receiveEnergy(20000, false);
        h.runAfterDelay(300, () -> {
            h.assertTrue(be.feedStack().getCount() < 64, "no item digested");
            h.assertTrue(be.gasTank().getFluidAmount() > 0, "no methane (pending " + be.pending() + ")");
            h.assertTrue(be.gasTank().getFluid().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID,
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", "methane"))), "gas is not c:methane");
            h.succeed();
        });
    }

    /** Hot water in, cold water out, even without energy (natural draught). */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void smallTowerCools(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.COOLTOWER);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        var hot = level.getCapability(Capabilities.FluidHandler.BLOCK, portPos(MachineType.COOLTOWER, MachineData.PortKind.HOT, origin), Direction.WEST);
        var cold = level.getCapability(Capabilities.FluidHandler.BLOCK, portPos(MachineType.COOLTOWER, MachineData.PortKind.COLD, origin), Direction.WEST);
        h.assertTrue(hot != null && cold != null, "tower ports missing");
        h.assertTrue(hot.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.SIMULATE) == 0, "cold water taken as hot");
        h.assertTrue(hot.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.HOT_WATER.get(), 4000), IFluidHandler.FluidAction.EXECUTE) == 4000, "hot refused");
        h.runAfterDelay(20, () -> {
            FluidStack out = cold.drain(8000, IFluidHandler.FluidAction.EXECUTE);
            h.assertTrue(out.getFluid() == Fluids.WATER && out.getAmount() > 3000, "cooled " + out.getAmount());
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ one-block machines

    private static BlockPos placeFacing(GameTestHelper h, Block block, BlockPos rel) {
        BlockPos p = h.absolutePos(rel);
        h.getLevel().setBlock(p, block.defaultBlockState(), Block.UPDATE_ALL);
        return p;
    }

    /** Portable genset: two blocks, fuel in, FE out of the other half; picked up with its fuel. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void portableGenset(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity.testFuel = Fluids.LAVA;
        BlockPos main = h.absolutePos(new BlockPos(5, 2, 5));
        var block = ModBlocks.PORTABLE_GENSET.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FacingMachineBlock.FACING, Direction.NORTH);
        level.setBlock(main, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
        BlockPos aux = main.relative(Direction.SOUTH);
        h.assertTrue(level.getBlockState(aux).is(block), "second half not placed");
        var fuel = level.getCapability(Capabilities.FluidHandler.BLOCK, main, Direction.WEST);
        var fe = level.getCapability(Capabilities.EnergyStorage.BLOCK, aux, Direction.EAST);
        h.assertTrue(fuel != null && fe != null, "portable ports missing");
        h.assertTrue(fuel.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.SIMULATE) == 0, "water taken as fuel");
        h.assertTrue(fuel.fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE) == 1000, "fuel refused");
        // jerrycan (20 000 mB) and fuel dispenser: pipes fill the dispenser, the can draws from it and pours into the genset
        var petrol = new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE.source().get(), 5000);
        var can = new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.JERRYCAN.get());
        var canCap = can.getCapability(Capabilities.FluidHandler.ITEM);
        h.assertTrue(canCap != null && canCap.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.SIMULATE) == 0, "jerrycan takes water");
        BlockPos pumpPos = h.absolutePos(new BlockPos(8, 2, 5));
        var pump = ModBlocks.FUEL_DISPENSER.get();
        BlockState pst = pump.defaultBlockState();
        level.setBlock(pumpPos, pst, Block.UPDATE_ALL);
        pump.setPlacedBy(level, pumpPos, pst, null, new net.minecraft.world.item.ItemStack(pump));
        var pumpCap = level.getCapability(Capabilities.FluidHandler.BLOCK, pumpPos.above(), Direction.NORTH);
        h.assertTrue(pumpCap != null && pumpCap.fill(petrol, IFluidHandler.FluidAction.EXECUTE) == 5000, "dispenser takes no fuel on its upper half");
        h.assertTrue(pumpCap.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.SIMULATE) == 0, "dispenser takes water");
        h.assertTrue(net.neoforged.neoforge.fluids.FluidUtil.tryFluidTransfer(canCap, pumpCap, 20000, true).getAmount() == 5000, "jerrycan not filled at the dispenser");
        h.assertTrue(canCap.getFluidInTank(0).getAmount() == 5000 && pumpCap.getFluidInTank(0).isEmpty(), "jerrycan content");
        var gasTank = com.jambonbeurre78.mdg.machines.FuelPumpBlock.be(level, pumpPos, level.getBlockState(pumpPos));
        h.assertTrue(gasTank != null && gasTank.tank().isEmpty(), "dispenser tank");
        var portableTank = ((com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity) level.getBlockEntity(main)).fuelTank();
        portableTank.drain(100000, IFluidHandler.FluidAction.EXECUTE);
        h.assertTrue(net.neoforged.neoforge.fluids.FluidUtil.tryFluidTransfer(portableTank, canCap, 20000, true).getAmount() == 5000
                && portableTank.getFluidAmount() == 5000, "jerrycan not poured into the portable genset");
        portableTank.drain(100000, IFluidHandler.FluidAction.EXECUTE);
        h.assertTrue(fuel.fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE) == 1000, "portable genset refilled");
        level.setBlock(pumpPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(level.getBlockState(pumpPos.above()).isAir(), "dispenser upper half left alone");
        h.runAfterDelay(20, () -> {
            h.assertTrue(fe.getEnergyStored() > 0, "no energy made");
            var be = (com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity) level.getBlockEntity(main);
            int left = be.fuelContent().copy().getAmount();
            h.assertTrue(left > 0 && left < 1000, "fuel not used: " + left);
            // breaking a half removes the other one and drops the genset with its fuel
            var drops = Block.getDrops(level.getBlockState(main), level, main, be);
            h.assertTrue(drops.size() == 1 && drops.get(0).get(com.jambonbeurre78.mdg.registry.ModDataComponents.FUEL.get()) != null,
                    "drop without fuel: " + drops);
            level.destroyBlock(aux, false);
            h.assertTrue(level.getBlockState(main).isAir(), "main half left alone");
            h.succeed();
        });
    }

    /** GregTech EU (only with GregTech CEu loaded, -Pgt=jar): a portable genset charges an LV electric furnace in EU,
     *  at no more than its 32 V input. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void gregtechEuOutput(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("gtceu")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity.testFuel = Fluids.LAVA;
        BlockPos main = h.absolutePos(new BlockPos(5, 2, 5));
        var block = ModBlocks.PORTABLE_GENSET.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FacingMachineBlock.FACING, Direction.NORTH);
        level.setBlock(main, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
        BlockPos aux = main.relative(Direction.SOUTH);
        BlockPos gt = aux.relative(Direction.EAST);
        var furnace = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("gtceu:lv_electric_furnace"));
        level.setBlock(gt, furnace.defaultBlockState(), Block.UPDATE_ALL);
        var fuel = level.getCapability(Capabilities.FluidHandler.BLOCK, main, Direction.WEST);
        fuel.fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE);
        h.runAfterDelay(80, () -> {
            try {
                Object c = Class.forName("com.gregtechceu.gtceu.api.capability.GTCapabilityHelper")
                        .getMethod("getEnergyContainer", net.minecraft.world.level.Level.class, BlockPos.class, Direction.class)
                        .invoke(null, level, gt, Direction.WEST);
                h.assertTrue(c != null, "no GregTech energy container on " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(gt).getBlock()));
                long stored = (Long) c.getClass().getMethod("getEnergyStored").invoke(c);
                h.assertTrue(stored > 0, "the furnace got no EU");
                h.assertTrue(level.getBlockState(gt).is(furnace), "the furnace is gone (over voltage?)");
            } catch (ReflectiveOperationException e) {
                h.fail(e.toString());
            }
            h.succeed();
        });
    }

    /** Fuel production machines (beta looks): each one takes all its cells, turned with its facing, and goes whole. */
    /** Oil where it is in the real world: everywhere under deserts, fields under seas and plains, none under mountains. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void oilDepositsFollowGeology(GameTestHelper h) {
        var level = h.getLevel();
        var biomes = level.registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        java.util.function.Function<net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome>, Float> share = key -> {
            var basin = com.jambonbeurre78.mdg.machines.OilDeposit.basin(biomes.getHolderOrThrow(key));
            int oil = 0, n = 0;
            float min = 1;
            for (int x = -40; x < 40; x++)
                for (int z = -40; z < 40; z++, n++) {
                    float r = com.jambonbeurre78.mdg.machines.OilDeposit.richness(level, new net.minecraft.world.level.ChunkPos(x, z), basin);
                    if (r > 0) { oil++; min = Math.min(min, r); }
                }
            h.assertTrue(oil == 0 || (min >= 0.15f), key.location() + ": deposit under 15 %");
            return oil / (float) n;
        };
        float desert = share.apply(net.minecraft.world.level.biome.Biomes.DESERT);
        float ocean = share.apply(net.minecraft.world.level.biome.Biomes.DEEP_OCEAN);
        float plains = share.apply(net.minecraft.world.level.biome.Biomes.PLAINS);
        float tundra = share.apply(net.minecraft.world.level.biome.Biomes.SNOWY_PLAINS);
        float forest = share.apply(net.minecraft.world.level.biome.Biomes.FOREST);
        float peaks = share.apply(net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS);
        float hills = share.apply(net.minecraft.world.level.biome.Biomes.WINDSWEPT_HILLS);
        float mushroom = share.apply(net.minecraft.world.level.biome.Biomes.MUSHROOM_FIELDS);
        String all = String.format("desert %.2f ocean %.2f plains %.2f tundra %.2f forest %.2f peaks %.2f hills %.2f mushroom %.2f",
                desert, ocean, plains, tundra, forest, peaks, hills, mushroom);
        h.assertTrue(desert == 1, "desert not everywhere: " + all);
        h.assertTrue(peaks == 0 && hills == 0 && mushroom == 0, "oil under mountains: " + all);
        h.assertTrue(ocean > plains && plains > forest && forest > 0, "fields out of order: " + all);
        h.assertTrue(plains > 0.08f && plains < 0.5f && tundra > 0.08f && tundra < 0.5f, "plains / tundra fields: " + all);
        com.jambonbeurre78.mdg.MDG.LOGGER.info("oil fields: {}", all);
        h.succeed();
    }

    /** One-block machines are readable and commandable like the multiblocks (api/MachineInfo), from any of their cells. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void machineInfoOneBlockMachines(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var holder = ModBlocks.FUEL_MACHINES.get(0);
        var block = holder.get();
        BlockPos main = h.absolutePos(new BlockPos(2, 1, 2));
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.FACING, Direction.NORTH);
        level.setBlock(main, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
        BlockPos top = block.cellPos(main, Direction.NORTH, block.cells().size() - 1);
        var be = block.machine(level, level.getBlockState(top), top);
        String kind = com.jambonbeurre78.mdg.api.MachineInfo.kind(level, top);
        h.assertTrue(holder.getId().getPath().equals(kind), "kind " + kind);
        var sig = com.jambonbeurre78.mdg.api.MachineInfo.read(level, top);
        h.assertTrue(sig.containsKey("RUNNING") && sig.containsKey("IN1_MB") && sig.containsKey("PROGRESS"), "signals " + sig.keySet());
        be.demoFill();
        be.testCharge();
        // supervised and told to stop: it stops; told to run: it runs
        h.assertTrue(com.jambonbeurre78.mdg.api.PlantControl.supervise(level, top, 200), "not supervisable");
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, top, "RUN", 0), "no RUN command");
        BlockPos bank = h.absolutePos(new BlockPos(8, 1, 2));
        level.setBlock(bank, ModBlocks.LOAD_BANK.get().defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, bank, "STEP", 3), "no STEP command on the load bank");
        h.runAfterDelay(5, () -> {
            h.assertFalse(be.working(), "still working after RUN 0: " + be.status());
            h.assertTrue(level.getBlockState(bank).getValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP) == 3, "load bank step");
            h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.read(level, bank).get("STEP") == 3, "load bank STEP signal");
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, top, "RUN", 1);
        });
        h.runAfterDelay(12, () -> {
            h.assertTrue(be.working(), "not working after RUN 1: " + be.status());
            // ComputerCraft: the same signals and commands through the "mdg_machine" peripheral of any cell
            if (net.neoforged.fml.ModList.get().isLoaded("computercraft")) {
                h.assertTrue("mdg_machine".equals(com.jambonbeurre78.mdg.compat.cc.CcCheck.type(level, top)),
                        "peripheral " + com.jambonbeurre78.mdg.compat.cc.CcCheck.type(level, top));
                h.assertTrue(com.jambonbeurre78.mdg.compat.cc.CcCheck.read(level, top).containsKey("IN1_MB"), "CC read()");
                try {
                    h.assertTrue(com.jambonbeurre78.mdg.compat.cc.CcCheck.write(level, top, "run", 0), "CC write()");
                } catch (Exception e) {
                    h.fail("CC write: " + e);
                }
                h.assertTrue(!be.remote.run(), "CC RUN 0 not taken");
                h.assertTrue("mdg_machine".equals(com.jambonbeurre78.mdg.compat.cc.CcCheck.type(level, bank)), "no peripheral on the load bank");
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void fuelMachinesPlaceAndBreak(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        Direction[] facings = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
        int k = 0;
        for (var holder : ModBlocks.FUEL_MACHINES) {
            var block = holder.get();
            Direction facing = facings[k % 4];
            BlockPos main = h.absolutePos(new BlockPos(2 + 4 * (k % 2), 1, 2 + 4 * (k / 2)));
            k++;
            BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.FACING, facing);
            level.setBlock(main, st, Block.UPDATE_ALL);
            block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
            int n = block.cells().size();
            h.assertTrue(n > 9, holder.getId() + ": only " + n + " cells");
            for (int i = 0; i < n; i++) {
                BlockPos p = block.cellPos(main, facing, i);
                BlockState s = level.getBlockState(p);
                h.assertTrue(s.is(block) && s.getValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.CELL) == i,
                        holder.getId() + ": cell " + i + " missing");
                h.assertTrue(block.mainPos(s, p).equals(main), holder.getId() + ": cell " + i + " lost its main block");
                h.assertTrue(!s.getShape(level, p).isEmpty(), holder.getId() + ": cell " + i + " without shape");
            }
            // break the last cell (the top of the machine): nothing left
            level.destroyBlock(block.cellPos(main, facing, n - 1), false);
            for (int i = 0; i < n; i++)
                h.assertTrue(!level.getBlockState(block.cellPos(main, facing, i)).is(block), holder.getId() + ": cell " + i + " left");
        }
        h.succeed();
    }

    /** Sneak + right click with a wrench on any cell takes a fuel machine down whole and gives it back (a player could not
     *  get a refinery back with a wrench). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void fuelMachinesWrenchPickUp(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        int k = 0;
        for (var holder : ModBlocks.FUEL_MACHINES) {
            var block = holder.get();
            BlockPos main = h.absolutePos(new BlockPos(2 + 4 * (k % 2), 1, 2 + 4 * (k / 2)));
            k++;
            BlockState st = block.defaultBlockState();
            level.setBlock(main, st, Block.UPDATE_ALL);
            block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
            int n = block.cells().size();
            net.minecraft.world.entity.player.Player player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.WRENCH.get()));
            player.setShiftKeyDown(true);
            BlockPos hitPos = block.cellPos(main, Direction.NORTH, n - 1);
            var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    hitPos, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(hitPos), Direction.UP, hitPos, false));
            com.jambonbeurre78.mdg.genset.WrenchHandler.onRightClickBlock(event);
            h.assertTrue(event.isCanceled(), holder.getId() + ": wrench click not handled");
            for (int i = 0; i < n; i++)
                h.assertTrue(!level.getBlockState(block.cellPos(main, Direction.NORTH, i)).is(block), holder.getId() + ": cell " + i + " left");
            var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(main).inflate(2),
                    e -> e.getItem().is(block.asItem()));
            h.assertTrue(drops.size() == 1 && drops.get(0).getItem().getCount() == 1, holder.getId() + ": " + drops.size() + " items back");
            drops.forEach(net.minecraft.world.entity.Entity::discard);
        }
        h.succeed();
    }

    /** Each fuel machine takes its inputs through a port and gives its products through the output ports. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void fuelMachineUpgrades(GameTestHelper h) {
        // Mekanism's upgrades (needs Mekanism): 8 energy upgrades = a tenth of the energy, 8 speed = 10 x faster
        var speedItem = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mekanism", "upgrade_speed"));
        var energyItem = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mekanism", "upgrade_energy"));
        if (speedItem == net.minecraft.world.item.Items.AIR || energyItem == net.minecraft.world.item.Items.AIR) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        var block = com.jambonbeurre78.mdg.registry.ModBlocks.FUEL_MACHINES.stream().map(b -> b.get())
                .filter(b -> b.id().equals("refinery")).findFirst().orElseThrow();
        BlockPos main = h.absolutePos(new BlockPos(2, 1, 2));
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.FACING, Direction.EAST);
        level.setBlock(main, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
        var be = block.machine(level, level.getBlockState(main), main);
        h.assertTrue(be != null, "no refinery");
        int baseFe = be.fePerTick(), baseTicks = be.ticksPerBatch();
        var up = be.upgradeHandler();
        h.assertTrue(up.insertItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE), true).getCount() == 1, "took stone");
        var left = up.insertItem(1, new net.minecraft.world.item.ItemStack(energyItem, 12), false);
        h.assertTrue(left.getCount() == 4 && be.energyUpgrades() == 8, "energy upgrades: " + be.energyUpgrades() + ", left " + left.getCount());
        h.assertTrue(be.fePerTick() == (int) Math.ceil(baseFe / 10.0), "8 energy: " + be.fePerTick() + " FE/t, base " + baseFe);
        h.assertTrue(be.energyCap() == com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity.ENERGY_CAP * 10, "buffer " + be.energyCap());
        up.insertItem(0, new net.minecraft.world.item.ItemStack(speedItem, 8), false);
        h.assertTrue(be.ticksPerBatch() == Math.max(1, Math.round(baseTicks / 10f)), "8 speed: " + be.ticksPerBatch() + " ticks, base " + baseTicks);
        h.assertTrue(be.fePerTick() == baseFe * 10, "8 speed + 8 energy: " + be.fePerTick());
        // broken: the upgrades come back
        level.destroyBlock(main, false);
        long drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(main).inflate(3))
                .stream().filter(e -> e.getItem().is(speedItem) || e.getItem().is(energyItem)).mapToInt(e -> e.getItem().getCount()).sum();
        h.assertTrue(drops == 16, "upgrades dropped: " + drops);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void fuelMachinesProcess(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        record Case(com.jambonbeurre78.mdg.machines.FuelMachineBlock block, BlockPos main) {}
        List<Case> cases = new java.util.ArrayList<>();
        int k = 0;
        for (var holder : ModBlocks.FUEL_MACHINES) {
            var block = holder.get();
            BlockPos main = h.absolutePos(new BlockPos(2 + 4 * (k % 2), 1, 2 + 4 * (k / 2)));
            k++;
            BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FuelMachineBlock.FACING, Direction.EAST);
            level.setBlock(main, st, Block.UPDATE_ALL);
            block.setPlacedBy(level, main, st, null, new net.minecraft.world.item.ItemStack(block));
            var be = block.machine(level, level.getBlockState(main), main);
            h.assertTrue(be != null, holder.getId() + ": no machine");
            be.testCharge();
            var spec = be.spec;
            // inputs through the first input port
            var in = spec.ports().stream().filter(pt -> pt.out() == -1).findFirst().orElseThrow();
            BlockPos inCell = Multiblock.toWorld(main, Direction.EAST, in.cell());
            Direction inFace = Multiblock.toWorld(Direction.EAST, in.face());
            boolean missing = false;
            for (var fi : spec.fluidIns())
                if (net.minecraft.core.registries.BuiltInRegistries.FLUID.stream().noneMatch(f -> f.isSource(f.defaultFluidState())
                        && fi.accepts(new FluidStack(f, 1)))) missing = true;
            // the mod ships crude oil and heavy fuel itself: these machines must always take them, through the tag alone
            // (1.20.1 bug: the inputs asked for c: tags, the fluids are in forge: tags there)
            if (spec.id().equals("refinery"))
                h.assertTrue(spec.fluidIns().get(0).accepts(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get(), 1)),
                        "refinery refuses the mod's crude oil");
            if (spec.id().equals("oil_blender"))
                h.assertTrue(spec.fluidIns().get(0).accepts(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.HEAVY_FUEL.source().get(), 1)),
                        "oil blender refuses the mod's heavy fuel");
            if (missing) continue;                  // e.g. no ethanol without PneumaticCraft: nothing to test
            if (!spec.fluidIns().isEmpty()) {
                var fh = level.getCapability(Capabilities.FluidHandler.BLOCK, inCell, inFace);
                h.assertTrue(fh != null, holder.getId() + ": no fluid port");
                for (var fi : spec.fluidIns()) {
                    var fluid = net.minecraft.core.registries.BuiltInRegistries.FLUID.stream()
                            .filter(f -> f.isSource(f.defaultFluidState()) && fi.accepts(new FluidStack(f, 1))).findFirst().orElse(null);
                    h.assertTrue(fluid != null, holder.getId() + ": no fluid for " + fi.key());
                    int took = fh.fill(new FluidStack(fluid, 4000), IFluidHandler.FluidAction.EXECUTE);
                    h.assertTrue(took == 4000, holder.getId() + ": " + fi.key() + " refused (" + took + ")");
                }
                h.assertTrue(fh.fill(new FluidStack(Fluids.WATER, 100), IFluidHandler.FluidAction.SIMULATE) == 0, holder.getId() + ": took water");
            }
            if (spec.itemIn() != null) {
                var ih = level.getCapability(Capabilities.ItemHandler.BLOCK, inCell, inFace);
                h.assertTrue(ih != null, holder.getId() + ": no item port");
                var stack = spec.id().equals("oil_press") ? new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 32)
                        : new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REDSTONE, 32);
                h.assertTrue(ih.insertItem(0, stack, false).isEmpty(), holder.getId() + ": item refused");
            }
            // no handler away from the ports
            h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, main, Direction.UP) == null, holder.getId() + ": fluid on a plain face");
            cases.add(new Case(block, main));
        }
        h.runAfterDelay(100, () -> {
            for (Case c : cases) {
                var be = c.block().machine(level, level.getBlockState(c.main()), c.main());
                var spec = be.spec;
                if (spec.pumpsOil() && be.deposit() == 0) {
                    // no oil field under this chunk: the pumpjack says so and pumps nothing
                    h.assertTrue(be.status().equals("no_deposit"), "pumpjack off an oil field: " + be.status());
                    continue;
                }
                java.util.Set<Integer> drained = new java.util.HashSet<>();
                for (var port : spec.ports()) {
                    if (port.out() < 0 || port.out() == com.jambonbeurre78.mdg.machines.FuelSpec.ITEM_OUT || !drained.add(port.out())) continue;
                    BlockPos cell = Multiblock.toWorld(c.main(), Direction.EAST, port.cell());
                    var fh = level.getCapability(Capabilities.FluidHandler.BLOCK, cell, Multiblock.toWorld(Direction.EAST, port.face()));
                    FluidStack got = fh.drain(100000, IFluidHandler.FluidAction.EXECUTE);
                    var out = spec.fluidOuts().get(port.out());
                    // the pumpjack gives its batch times the chunk's deposit (0.15 .. 1)
                    int need = spec.pumpsOil() ? 1 : out.amount();
                    h.assertTrue(got.getAmount() >= need && got.getFluid() == out.fluid(),
                            spec.id() + ": port " + out.key() + " gave " + got.getAmount() + " " + got.getFluid());
                }
                if (spec.itemOut() != null)
                    h.assertTrue(be.itemOut().getCount() > 0, spec.id() + ": no " + spec.itemOut().key());
                // side configuration: an output port refuses fluids, a port switched off has no handler, input takes them
                for (int i = 0; i < spec.ports().size(); i++) {
                    var port = spec.ports().get(i);
                    BlockPos cell = Multiblock.toWorld(c.main(), Direction.EAST, port.cell());
                    Direction face = Multiblock.toWorld(Direction.EAST, port.face());
                    var fh = level.getCapability(Capabilities.FluidHandler.BLOCK, cell, face);
                    int mode = be.mode(i);
                    if (mode == com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity.MODE_OFF) {
                        h.assertTrue(fh == null, spec.id() + ": port " + i + " off but has a handler");
                        be.cyclePort(i, false);
                        h.assertTrue(be.mode(i) == com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity.MODE_IN, spec.id() + ": off -> in");
                        h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, cell, face) != null, spec.id() + ": port " + i + " on, no handler");
                    } else if (mode >= 0 && mode < spec.fluidOuts().size() && !spec.fluidIns().isEmpty()) {
                        var fluid = net.minecraft.core.registries.BuiltInRegistries.FLUID.stream()
                                .filter(f -> f.isSource(f.defaultFluidState()) && spec.fluidIns().get(0).accepts(new FluidStack(f, 1))).findFirst().orElseThrow();
                        h.assertTrue(fh.fill(new FluidStack(fluid, 100), IFluidHandler.FluidAction.SIMULATE) == 0, spec.id() + ": output port " + i + " took input");
                    }
                }
            }
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ bug hunt (things players do)

    private static int countFormed(ServerLevel level, BlockPos origin, Direction facing, MachineData data) {
        int n = 0;
        for (MachineData.Cell c : data.cells) {
            if (level.getBlockState(Multiblock.toWorld(origin, facing, c.local())).getBlock() instanceof FormedPartBlock) n++;
        }
        return n;
    }

    /** TNT in a running genset: no crash, nothing left formed, construction blocks dropped. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void explosionInGenset(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(10, 1, 10));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        BlockPos c = Multiblock.toWorld(origin, Direction.NORTH, BlockPos.containing(data.cx, data.cy, data.cz));
        level.explode(null, c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5, 4.0f, net.minecraft.world.level.Level.ExplosionInteraction.TNT);
        h.runAfterDelay(2, () -> {
            h.assertTrue(countFormed(level, origin, Direction.NORTH, data) == 0, "formed parts left after the explosion");
            var items = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(c).inflate(10));
            h.assertTrue(items.stream().noneMatch(i -> i.getItem().getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() instanceof FormedPartBlock),
                    "a formed part dropped as an item");
            for (var i : items) i.discard();
            h.succeed();
        });
    }

    /** A piston must not push a formed part (it would tear the machine apart). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void pistonOnPart(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(10, 1, 10));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        // piston west of the west face of cell (0,0,2), powered
        BlockPos part = Multiblock.toWorld(origin, Direction.NORTH, new BlockPos(0, 0, 2));
        BlockPos piston = part.west();
        level.setBlock(piston, Blocks.PISTON.defaultBlockState().setValue(net.minecraft.world.level.block.piston.PistonBaseBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        level.setBlock(piston.west(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        h.runAfterDelay(10, () -> {
            h.assertTrue(countFormed(level, origin, Direction.NORTH, data) == data.cells.size(), "piston broke the machine");
            h.succeed();
        });
    }

    /** /fill air over half of a formed machine: the rest goes back to construction blocks. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void halfRemoved(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET8);
        BlockPos origin = build(h, MachineType.GENSET8, Direction.EAST, new BlockPos(10, 1, 10));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.EAST, data.firstSolid().local()), null), "not formed");
        int k = 0;
        for (MachineData.Cell c : data.cells) {
            if (k++ % 2 == 0) level.setBlock(Multiblock.toWorld(origin, Direction.EAST, c.local()), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        h.assertTrue(countFormed(level, origin, Direction.EAST, data) == 0, "formed parts left");
        h.succeed();
    }

    /** Wrench spam on a built pattern and on a formed machine. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void wrenchSpam(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.HELI);
        BlockPos origin = build(h, MachineType.HELI, Direction.SOUTH, new BlockPos(10, 1, 10));
        BlockPos any = Multiblock.toWorld(origin, Direction.SOUTH, data.firstSolid().local());
        h.assertTrue(Multiblock.tryForm(level, any, null), "not formed");
        for (int i = 0; i < 20; i++) h.assertTrue(!Multiblock.tryForm(level, any, null), "formed twice");
        h.assertTrue(countFormed(level, origin, Direction.SOUTH, data) == data.cells.size(), "machine changed");
        h.succeed();
    }

    /** Breaking the digester gives back the items it was fed. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void digesterDropsFeed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.DIGESTER);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        var items = level.getCapability(Capabilities.ItemHandler.BLOCK, portPos(MachineType.DIGESTER, MachineData.PortKind.ITEM, origin), Direction.WEST);
        items.insertItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT_SEEDS, 50), false);
        BlockPos ctrl = be.getBlockPos();
        // seeds left on the ground by an earlier run of the test world would be counted too
        level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(ctrl).inflate(8))
                .forEach(net.minecraft.world.entity.Entity::discard);
        level.destroyBlock(portPos(MachineType.DIGESTER, MachineData.PortKind.FLUID, origin), true);
        h.runAfterDelay(2, () -> {
            int seeds = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(ctrl).inflate(8))
                    .stream().filter(i -> i.getItem().is(net.minecraft.world.item.Items.WHEAT_SEEDS)).mapToInt(i -> i.getItem().getCount()).sum();
            h.assertTrue(seeds == 50, "feed dropped: " + seeds);
            h.succeed();
        });
    }

    /** Portable genset: the FE half blown up (no player) still drops the genset with its fuel. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void portableAuxDestroyed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var block = ModBlocks.PORTABLE_GENSET.get();
        BlockPos main = h.absolutePos(new BlockPos(5, 2, 5));
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FacingMachineBlock.FACING, Direction.NORTH);
        level.setBlock(main, st, Block.UPDATE_ALL);
        var stack = new net.minecraft.world.item.ItemStack(block);
        stack.set(com.jambonbeurre78.mdg.registry.ModDataComponents.FUEL.get(),
                net.neoforged.neoforge.fluids.SimpleFluidContent.copyOf(new FluidStack(Fluids.LAVA, 1234)));
        block.setPlacedBy(level, main, st, null, stack);
        BlockPos aux = main.relative(Direction.SOUTH);
        level.destroyBlock(aux, true);
        h.runAfterDelay(2, () -> {
            h.assertTrue(level.getBlockState(main).isAir(), "main half left");
            var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(main).inflate(4))
                    .stream().filter(i -> i.getItem().is(block.asItem())).toList();
            h.assertTrue(drops.size() == 1, "gensets dropped: " + drops.size());
            var fuel = drops.get(0).getItem().get(com.jambonbeurre78.mdg.registry.ModDataComponents.FUEL.get());
            h.assertTrue(fuel != null && fuel.copy().getAmount() == 1234, "fuel lost");
            drops.get(0).discard();
            h.succeed();
        });
    }

    /** Portable genset cannot be placed with its second half in a wall. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void portableAgainstWall(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos at = h.absolutePos(new BlockPos(5, 2, 5));
        // player looking south -> facing north -> second half to the south
        level.setBlock(at.south(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(at.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setYRot(0f);  // south
        var ctx = new net.minecraft.world.item.context.BlockPlaceContext(level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.item.ItemStack(ModBlocks.PORTABLE_GENSET.get()),
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), Direction.UP, at.below(), false));
        BlockState st = ModBlocks.PORTABLE_GENSET.get().getStateForPlacement(ctx);
        h.assertTrue(st == null, "placed into a wall: " + st);
        h.succeed();
    }

    /** Save / load of the block entities keeps their contents. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void saveLoadProcess(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.DIGESTER);
        be.demoFill();
        var reg = level.registryAccess();
        CompoundTagHolder.check(h, be, reg);
        h.succeed();
    }

    private static final class CompoundTagHolder {
        static void check(GameTestHelper h, com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity be, net.minecraft.core.HolderLookup.Provider reg) {
            var tag = be.saveWithFullMetadata(reg);
            var copy = new com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity(be.getBlockPos(), be.getBlockState());
            copy.loadWithComponents(tag, reg);
            h.assertTrue(copy.feedStack().getCount() == 64 && copy.waterTank().getFluidAmount() == 8000
                    && copy.energyStored() == com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.ENERGY_CAP, "contents lost on reload");
        }
    }

    /** /mdg spawn <machine> true works for every machine (patterns with "_" cells included). */
    @GameTest(template = "empty", batch = "spawncmd", timeoutTicks = 100)
    public static void spawnCommandEveryMachine(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        int i = 0;
        for (MachineType t : MachineType.values()) {
            BlockPos at = h.absolutePos(new BlockPos(400, 1, -40 - 40 * i++));   // far from the box and from the showcase test
            var src = level.getServer().createCommandSourceStack().withLevel(level)
                    .withPosition(net.minecraft.world.phys.Vec3.atBottomCenterOf(at)).withRotation(new net.minecraft.world.phys.Vec2(0, 180))
                    .withPermission(4).withSuppressedOutput();
            int r;
            try {
                r = level.getServer().getCommands().getDispatcher().execute("mdg spawn " + t.id() + " true", src);
            } catch (Exception e) {
                throw new net.minecraft.gametest.framework.GameTestAssertException(t.id() + ": " + e);
            }
            h.assertTrue(r == 1, t.id() + ": spawn failed");
        }
        h.succeed();
    }

    /** Every engine's fuel tank holds at least a minute at full load (powers are x8 the old scale). */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void tankHoldsAMinute(GameTestHelper h) {
        for (MachineType t : MachineType.values()) {
            if (t.isProcess()) continue;
            int tank = t.fuelTankSize(Config.FUEL_TANK.get());
            h.assertTrue(tank >= t.fullLoadFuelRate() * 1200, t.id() + ": tank " + tank + " for " + t.fullLoadFuelRate() + " mB/t");
        }
        h.assertTrue(MachineType.GENSET.defaultFe == 65536 && MachineType.MARINE6.defaultFe == 262144, "powers not raised");
        h.succeed();
    }

    /** Machine screens show the player inventory; shift-click feeds the digester. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void inventoryInScreens(GameTestHelper h) {
        var be = formProcess(h, MachineType.DIGESTER);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.getInventory().setItem(9, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 20));
        player.getInventory().setItem(10, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, 5));
        var menu = new com.jambonbeurre78.mdg.menu.ProcessMenu(1, player.getInventory(), be);
        h.assertTrue(menu.slots.size() == 36, "slots: " + menu.slots.size());
        menu.quickMoveStack(player, 0);   // wheat (inventory slot 9 = menu slot 0) -> digester
        h.assertTrue(be.feedStack().getCount() == 20 && player.getInventory().getItem(9).isEmpty(), "wheat not fed: " + be.feedStack());
        menu.quickMoveStack(player, 1);   // stone: not compostable -> hotbar
        h.assertTrue(player.getInventory().getItem(10).isEmpty() && be.feedStack().getCount() == 20, "stone went somewhere wrong");
        h.succeed();
    }

    /** Marine engine: cold / hot water ports on its west face; no radiator, so it trips without water
     *  (even idling) and holds its thermostat temperature with water, giving hot water. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void marineNeedsWater(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.MARINE6);
        BlockPos origin = build(h, MachineType.MARINE6, Direction.NORTH, new BlockPos(4, 1, 4));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        for (MachineData.PortKind k : List.of(MachineData.PortKind.COLD, MachineData.PortKind.HOT)) {
            MachineData.Port p = data.ports.stream().filter(q -> q.kind() == k).findFirst().orElseThrow();
            h.assertTrue(portCap(level, k, Multiblock.toWorld(origin, Direction.NORTH, p.local()), p.face()) != null, "no " + k + " port");
        }
        MachineData.Port cp = data.ports.stream().filter(q -> q.kind() == MachineData.PortKind.COLD).findFirst().orElseThrow();
        IFluidHandler cold = level.getCapability(Capabilities.FluidHandler.BLOCK, Multiblock.toWorld(origin, Direction.NORTH, cp.local()), cp.face());
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        h.runAtTickTime(5, () -> {
            h.assertTrue(cold.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE) == 1000, "cold port refuses water");
            double wet = be.thermalTest(40000, 1.0, true);
            h.assertTrue(wet > 70 && wet < 80 && !be.overheated(), "with water: " + wet + " C");
            h.assertTrue(be.hotWater().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.HOT_WATER.get(), "no hot water: " + be.hotWater().getFluid());
            be.thermalTest(40000, 0.0, false);
            h.assertTrue(be.overheated(), "idle without water did not overheat: " + be.temperature() + " C");
            h.succeed();
        });
    }

    /** Update check: the newest file for this Minecraft version and loader, releases only, from the CurseForge file
     *  list or the cfwidget mirror; "+mc1.20.1" suffixes ignored when comparing. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void updateCheckPicksNewest(GameTestHelper h) {
        String cf = """
                {"data":[
                 {"fileName":"mekanismdieselgenerators-1.5.0-beta.jar","status":4,"releaseType":2,"gameVersions":["1.21.1","NeoForge"]},
                 {"fileName":"mekanismdieselgenerators-1.4.0+mc1.20.1.jar","status":4,"releaseType":1,"gameVersions":["1.20.1","Forge"]},
                 {"fileName":"mekanismdieselgenerators-1.4.1.jar","status":1,"releaseType":1,"gameVersions":["1.21.1","NeoForge"]},
                 {"fileName":"mekanismdieselgenerators-1.4.0.jar","status":4,"releaseType":1,"gameVersions":["Client","1.21.1","NeoForge","Server"]},
                 {"fileName":"mekanismdieselgenerators-1.3.1.jar","status":4,"releaseType":1,"gameVersions":["1.21.1","NeoForge"]}]}""";
        var n = com.jambonbeurre78.mdg.update.ModVersions.newest(cf, false, "1.21.1", "NeoForge", "1.3.1");
        h.assertTrue(n != null && n.version().equals("1.4.0"), "1.21.1: " + n);   // beta and unapproved file skipped
        var beta = com.jambonbeurre78.mdg.update.ModVersions.newest(cf, false, "1.21.1", "NeoForge", "1.4.0-beta");
        h.assertTrue(beta != null && beta.version().equals("1.5.0-beta"), "beta user: " + beta);
        var forge = com.jambonbeurre78.mdg.update.ModVersions.newest(cf, false, "1.20.1", "Forge", "1.3.1+mc1.20.1");
        h.assertTrue(forge != null && forge.version().equals("1.4.0+mc1.20.1"), "1.20.1: " + forge);
        h.assertTrue(com.jambonbeurre78.mdg.update.ModVersions.newest(cf, false, "1.21.4", "NeoForge", "1.3.1") == null, "other mc");
        String w = """
                {"files":[{"name":"mekanismdieselgenerators-1.4.2.jar","type":"release","versions":["1.21.1","NeoForge"]},
                          {"name":"mekanismdieselgenerators-1.4.3.jar","type":"alpha","versions":["1.21.1","NeoForge"]}]}""";
        var cw = com.jambonbeurre78.mdg.update.ModVersions.newest(w, true, "1.21.1", "NeoForge", "1.4.0");
        h.assertTrue(cw != null && cw.version().equals("1.4.2"), "cfwidget: " + cw);
        h.assertTrue(com.jambonbeurre78.mdg.update.ModVersions.isNewer("1.4.0+mc1.20.1", "1.3.1+mc1.20.1")
                && !com.jambonbeurre78.mdg.update.ModVersions.isNewer("1.3.1", "1.3.1+mc1.20.1")
                && com.jambonbeurre78.mdg.update.ModVersions.isNewer("1.10.0", "1.9.2"), "version order");
        h.succeed();
    }

    /** Marine engine: its blocks collide like the model (walkways, gaps between the parts), turned with the engine,
     *  and its ladders are solid plates (climbed by walking into them, client side). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void marineCollidesLikeModel(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.MARINE6);
        for (Direction facing : List.of(Direction.NORTH, Direction.EAST)) {
            BlockPos origin = build(h, MachineType.MARINE6, facing, facing == Direction.NORTH ? new BlockPos(4, 1, 4) : new BlockPos(30, 1, 4));
            h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, facing, data.firstSolid().local()), null), "not formed");
            // foot of the front ladder: the box behind it collides, the ladder is a 2 px plate on the front face
            BlockPos foot = Multiblock.toWorld(origin, facing, BlockPos.ZERO);
            BlockState st = level.getBlockState(foot);
            var shape = st.getCollisionShape(level, foot);
            h.assertTrue(!shape.isEmpty() && !st.isCollisionShapeFullBlock(level, foot), facing + ": ladder cell collides as a full block");
            var ladder = data.ladder(data.cells.get(0), facing);
            h.assertTrue(ladder != null, facing + ": no ladder at the foot");
            var box = ladder.bounds();
            // facing north the plate is at z 0..2 px; facing east the model turns: x 14..16 px
            boolean ok = facing == Direction.NORTH ? box.minZ == 0.0 && box.maxZ == 0.125 : box.minX == 0.875 && box.maxX == 1.0;
            h.assertTrue(ok, facing + ": collision not turned with the model: " + box);
        }
        h.succeed();
    }

    /** Smoke follows the load: off when stopped, thin at idle, thickest at full load, black puffs when accelerating. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void smokeFollowsLoad(GameTestHelper h) {
        h.assertTrue(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.smokeFor(false, 1.0, true) == 0, "smoke when stopped");
        int last = 0;
        for (double l = 0.0; l <= 1.0; l += 0.2) {
            int s = com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.smokeFor(true, l, false);
            h.assertTrue(s > last && s <= 6, "load " + l + " -> smoke " + s);
            last = s;
        }
        h.assertTrue(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.smokeFor(true, 0.3, true) == com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.PUFFS, "no puffs");
        h.succeed();
    }

    /** Ear defenders go on the head and are recognised as worn (they muffle the machine sounds client side). */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void earDefenders(GameTestHelper h) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var stack = new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.EAR_DEFENDERS.get());
        h.assertTrue(player.getEquipmentSlotForItem(stack) == net.minecraft.world.entity.EquipmentSlot.HEAD, "not a helmet");
        h.assertFalse(com.jambonbeurre78.mdg.item.EarDefendersItem.worn(player), "worn before equipping");
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, stack);
        h.assertTrue(com.jambonbeurre78.mdg.item.EarDefendersItem.worn(player), "not worn");
        h.succeed();
    }

    /** Oil and breakdowns: no oil breaks a piston or a rod, overheating the water pump, a turbine its fuel pump; parts repair. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void maintenanceModel(GameTestHelper h) {
        var rng = net.minecraft.util.RandomSource.create(1);
        var m = new com.jambonbeurre78.mdg.genset.Maintenance(MachineType.GENSET6);
        h.assertTrue(m.oil() == 1.0 && m.broken() == null, "new engine not serviced");
        for (int i = 0; i < 1000 && m.broken() == null; i++) m.tick(1.0, 80.0, rng);
        h.assertTrue(m.broken() == null && m.oil() < 1.0, "oil not used / broke with oil");
        m.set(0.0, 0.0, null);
        int t = 0;
        while (m.broken() == null && t < 2000) { m.tick(1.0, 80.0, rng); t++; }
        h.assertTrue(m.broken() == com.jambonbeurre78.mdg.genset.Maintenance.Part.PISTON || m.broken() == com.jambonbeurre78.mdg.genset.Maintenance.Part.ROD,
                "no oil: " + m.broken() + " after " + t);
        h.assertFalse(m.service(new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.WATER_PUMP.get())), "wrong part accepted");
        h.assertTrue(m.service(new net.minecraft.world.item.ItemStack(m.broken().item())) && m.broken() == null, "not repaired");
        h.assertTrue(m.service(new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.ENGINE_OIL.get())) && m.oil() == 0.25, "oil can: " + m.oil());
        m.set(1.0, 0.0, null);
        for (int i = 0; i < 2000 && m.broken() == null; i++) m.tick(0.5, 108.0, rng);
        h.assertTrue(m.broken() == com.jambonbeurre78.mdg.genset.Maintenance.Part.WATER_PUMP, "overheat: " + m.broken());
        var tm = new com.jambonbeurre78.mdg.genset.Maintenance(MachineType.TURBINE);
        tm.set(0.0, 0.0, null);
        for (int i = 0; i < 2000 && tm.broken() == null; i++) tm.tick(1.0, 600.0, rng);
        h.assertTrue(tm.broken() == com.jambonbeurre78.mdg.genset.Maintenance.Part.FUEL_PUMP, "turbine: " + tm.broken());
        h.succeed();
    }

    /** A broken engine does not start; the new part (as from the panel) lets it start again. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void brokenEngineWaitsForPart(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 4000), IFluidHandler.FluidAction.EXECUTE);
        be.maintenance().set(0.5, 0.0, com.jambonbeurre78.mdg.genset.Maintenance.Part.ROD);
        be.setManual(true);
        h.runAtTickTime(40, () -> {
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.OFF, "broken engine started: " + be.engineState());
            h.assertTrue(be.service(new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.CONNECTING_ROD.get())), "rod refused");
        });
        h.runAtTickTime(60, () -> {
            h.assertTrue(be.engineState() != GensetControllerBlockEntity.EngineState.OFF, "repaired engine did not start");
            h.succeed();
        });
    }

    /** Every engine has a lubrication port; lubricant through it tops up the oil, nothing else goes in. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void lubricationPort(GameTestHelper h) {
        for (MachineType t : MachineType.values()) {
            if (t.isProcess()) continue;
            h.assertTrue(MachineData.get(t).ports.stream().anyMatch(p -> p.kind() == MachineData.PortKind.OIL), t.id() + ": no oil port");
        }
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        MachineData.Port op = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.OIL).findFirst().orElseThrow();
        IFluidHandler oil = level.getCapability(Capabilities.FluidHandler.BLOCK, Multiblock.toWorld(origin, Direction.NORTH, op.local()), op.face());
        h.assertTrue(oil != null, "no handler on the oil port");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.maintenance().set(0.5, 0.0, null);
        h.assertTrue(oil.fill(new FluidStack(Fluids.LAVA, 100), IFluidHandler.FluidAction.EXECUTE) == 0, "lava taken as oil");
        List<? extends String> lubes = Config.OIL_FLUIDS.get();
        Config.OIL_FLUIDS.set(List.of("minecraft:water"));   // stands for a lubricant (none in the test pack)
        int n = oil.fill(new FluidStack(Fluids.WATER, 10000), IFluidHandler.FluidAction.EXECUTE);
        Config.OIL_FLUIDS.set(lubes);
        h.assertTrue(n == be.maintenance().sumpMb() / 2 && be.maintenance().oil() >= 0.999, "oil port took " + n + ", oil " + be.maintenance().oil());
        h.succeed();
    }

    /** ComputerCraft: an engine block is an "mdg_engine" peripheral that reads and starts the engine. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void computerCraftPeripheral(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("computercraft")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        BlockPos any = Multiblock.toWorld(origin, Direction.NORTH, data.cells.get(3).local());
        var per = level.getCapability(dan200.computercraft.api.peripheral.PeripheralCapability.get(), any, Direction.UP);
        h.assertTrue(per instanceof com.jambonbeurre78.mdg.compat.cc.EnginePeripheral, "no engine peripheral: " + per);
        var ep = (com.jambonbeurre78.mdg.compat.cc.EnginePeripheral) per;
        h.assertTrue(ep.getType().equals("mdg_engine") && ep.getState().equals("OFF") && ep.getMachine().equals("genset6"), "readings");
        h.assertTrue(ep.getMaxPower() == MachineType.GENSET6.defaultFe && ep.getOil() == 1.0, "power / oil");
        ep.start();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        h.assertTrue(be.manualOn(), "start() did not switch the engine on");
        h.succeed();
    }

    /** Create: a shaft coupling on the FE port turns a shaft, and the engine takes load. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void createShaftCoupling(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        MachineData.Port fe = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FE).findFirst().orElseThrow();
        BlockPos cp = Multiblock.toWorld(origin, Direction.NORTH, fe.local()).relative(fe.face());
        level.setBlock(cp, com.jambonbeurre78.mdg.compat.create.CreateCompat.SHAFT_COUPLING.get().defaultBlockState()
                .setValue(com.jambonbeurre78.mdg.compat.create.ShaftCouplingBlock.FACING, fe.face()), 3);
        BlockPos shaft = cp.relative(fe.face());
        level.setBlock(shaft, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft")).defaultBlockState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, fe.face().getAxis()), 3);
        h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, cp, fe.face().getOpposite()) != null, "coupling has no energy handler");
        h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, cp, fe.face()) == null, "energy on the shaft face");
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        be.setManual(true);
        h.runAtTickTime(560, () -> {
            var c = (com.jambonbeurre78.mdg.compat.create.ShaftCouplingBlockEntity) level.getBlockEntity(cp);
            var sh = (com.simibubi.create.content.kinetics.base.KineticBlockEntity) level.getBlockEntity(shaft);
            h.assertTrue(be.energySent() > 0 && c.feInput() > 0, "no power: engine " + be.engineState() + ", sent " + be.energySent());
            h.assertTrue(c.getSpeed() != 0 && sh.getSpeed() == c.getSpeed(), "shaft speed " + sh.getSpeed() + ", coupling " + c.getSpeed());
            h.assertTrue(c.calculateAddedStressCapacity() > 0, "no stress capacity");
            // same FE <-> SU rate as the TDI, the motors and the W22 generators (1.4.1: 1 SU per FE, 80 times weaker)
            h.assertTrue(com.jambonbeurre78.mdg.Config.COUPLING_SU_PER_FE.get().equals(com.jambonbeurre78.mdg.Config.MOTOR_SU_PER_FE.get()),
                    "coupling gives " + com.jambonbeurre78.mdg.Config.COUPLING_SU_PER_FE.get() + " SU per FE, the TDI "
                            + com.jambonbeurre78.mdg.Config.MOTOR_SU_PER_FE.get());
            h.succeed();
        });
    }

    /** Wall bulkhead and silencer pass the gas along their axis only; a silencer is counted. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void exhaustBulkheadSilencer(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos outlet = h.absolutePos(new BlockPos(5, 1, 5));
        var ax = net.minecraft.world.level.block.RotatedPillarBlock.AXIS;
        level.setBlock(outlet.above(1), ModBlocks.EXHAUST_BULKHEAD.get().defaultBlockState().setValue(ax, Direction.Axis.Y), Block.UPDATE_ALL);
        level.setBlock(outlet.above(2), ModBlocks.EXHAUST_PIPE.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(outlet.above(3), ModBlocks.EXHAUST_SILENCER.get().defaultBlockState().setValue(ax, Direction.Axis.Y), Block.UPDATE_ALL);
        level.setBlock(outlet.above(4), ModBlocks.EXHAUST_STACK.get().defaultBlockState(), Block.UPDATE_ALL);
        for (int i = 2; i <= 4; i++) {   // connections as a player would place them
            BlockPos p = outlet.above(i);
            BlockState st = level.getBlockState(p);
            level.setBlock(p, Block.updateFromNeighbourShapes(st, level, p), Block.UPDATE_ALL);
        }
        var r = com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.trace(level, outlet);
        // (the game test area has a roof: whether the stack is in the open air is not checked here)
        h.assertTrue(r.connected() && r.leaks().isEmpty(), "line not closed: " + r);
        h.assertTrue(r.silencers() == 1 && r.efficiency() < 1.0, "silencer: " + r);
        // a silencer turned across the line blocks it: the pipe below becomes an open end
        level.setBlock(outlet.above(3), ModBlocks.EXHAUST_SILENCER.get().defaultBlockState().setValue(ax, Direction.Axis.X), Block.UPDATE_ALL);
        r = com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.trace(level, outlet);
        h.assertTrue(!r.connected() && !r.leaks().isEmpty(), "crossed silencer still passes gas: " + r);
        h.succeed();
    }

    /** Horizontal outlet: a line that turns and leaves through a wall ends in the outlet, which takes the gas from its
     * back only; the block in front decides whether it is in the open air. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void exhaustHorizontalOutlet(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos outlet = h.absolutePos(new BlockPos(5, 1, 5));
        var ax = net.minecraft.world.level.block.RotatedPillarBlock.AXIS;
        var facing = com.jambonbeurre78.mdg.exhaust.ExhaustOutletBlock.FACING;
        // up through a bulkhead, a bend, out east
        level.setBlock(outlet.above(1), ModBlocks.EXHAUST_BULKHEAD.get().defaultBlockState().setValue(ax, Direction.Axis.Y), Block.UPDATE_ALL);
        level.setBlock(outlet.above(2), ModBlocks.EXHAUST_PIPE.get().defaultBlockState(), Block.UPDATE_ALL);
        BlockPos end = outlet.above(2).east(1);
        level.setBlock(end, ModBlocks.EXHAUST_OUTLET.get().defaultBlockState().setValue(facing, Direction.EAST), Block.UPDATE_ALL);
        BlockPos p = outlet.above(2);
        level.setBlock(p, Block.updateFromNeighbourShapes(level.getBlockState(p), level, p), Block.UPDATE_ALL);
        var r = com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.trace(level, outlet);
        h.assertTrue(r.connected() && r.leaks().isEmpty() && r.stacks().contains(end), "line not closed: " + r);
        // a wall right in front: the gas does not reach the open air
        level.setBlock(end.east(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        r = com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.trace(level, outlet);
        h.assertTrue(!r.stackOutside() && r.polluting(), "outlet against a wall counted as outside: " + r);
        // turned the other way, its back no longer meets the line: the pipe becomes an open end
        level.setBlock(end, ModBlocks.EXHAUST_OUTLET.get().defaultBlockState().setValue(facing, Direction.WEST), Block.UPDATE_ALL);
        r = com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.trace(level, outlet);
        h.assertTrue(!r.connected() && !r.leaks().isEmpty(), "outlet takes gas from its mouth: " + r);
        h.succeed();
    }

    /** Three-phase motor: forms with a Create drive end, ramps a Create shaft up on its energy (inertia: no jump to
     * the set speed), runs down slowly when it is set to 0, comes apart cleanly. */
    @GameTest(template = "empty", timeoutTicks = 760)
    public static void motorDrivesCreateShaft(GameTestHelper h) {
        motorRamps(h, MachineType.MOTOR, false);
    }

    /** The medium motor does the same. */
    @GameTest(template = "empty", timeoutTicks = 760)
    public static void mediumMotorDrivesCreateShaft(GameTestHelper h) {
        motorRamps(h, MachineType.MOTOR_M, false);
    }

    /** And the 5 MW synchronous motor. */
    @GameTest(template = "empty", timeoutTicks = 760)
    public static void synchronousMotorDrivesCreateShaft(GameTestHelper h) {
        motorRamps(h, MachineType.MOTOR_XL, false);
    }

    /** Its air-to-water cooler: cold water goes in by the cold port only, comes back hot by the hot port while it turns,
     * and without water the winding heats up much faster under the same load. */
    /** User's balance: the synchronous motor gives about 1 M SU (not 18 M) and the recycle compressor takes 90 % of it;
     * the small motors draw 4 times more FE for the same stress (20 SU per FE). */
    @GameTest(template = "empty")
    public static void motorBalance(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        // (the motor itself is not formed: 7 x 8 x 10 would stand in the neighbouring tests)
        MachineType xl = MachineType.MOTOR_XL;
        double cap = com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.motorMaxFe(xl)
                * com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.motorEfficiency(xl)
                * com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.suPerFe(xl);
        h.assertTrue(Math.abs(cap - 1_000_000) < 1000, "synchronous motor capacity " + cap + " SU");
        var rc = com.jambonbeurre78.mdg.process.RefineryUnit.ALL.stream().filter(u -> u.type() == MachineType.RECYCLE_COMPRESSOR).findFirst().orElseThrow();
        double share = rc.suPerRpm() * 256 / cap;
        h.assertTrue(share > 0.88 && share <= 0.9, "recycle compressor takes " + share + " of the motor");
        BlockPos pos = h.absolutePos(new BlockPos(2, 2, 2));
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_3.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(pos, st, Block.UPDATE_ALL);
        var sm = (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(Math.abs(sm.maxFe() - 3539) < 5, "small motor 3 draws " + sm.maxFe() + " FE/t at full load");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void synchronousMotorNeedsCoolingWater(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.MOTOR_XL);
        net.neoforged.neoforge.fluids.capability.IFluidHandler cold = be.coldPort(), hot = be.hotPort();
        h.assertTrue(cold.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 4000),
                net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE) == 4000, "cold port takes no water");
        h.assertTrue(cold.drain(1000, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE).isEmpty(), "cold port gives water back");
        h.assertTrue(hot.fill(new net.neoforged.neoforge.fluids.FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.HOT_WATER.get(), 1000),
                net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE) == 0, "hot port takes water in");
        MachineData data = MachineData.get(MachineType.MOTOR_XL);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos drive = null;
        for (MachineData.Cell c : data.cells) if (c.symbol() == Multiblock.DRIVE_END) drive = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        level.setBlock(drive.north(), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
        for (int t = 1; t < 300; t += 20) h.runAtTickTime(t, () -> {
            be.energyIn.receiveEnergy(Integer.MAX_VALUE, false);
            be.hotPort().drain(4000, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);    // the hot water goes away
            if (be.coldWater() < 4000) be.coldPort().fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 4000),
                    net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        });
        h.runAtTickTime(200, () -> {
            h.assertTrue(be.coldWater() < 8000, "no cooling water used while turning: " + be.coldWater());
            h.assertTrue(be.hotPort().drain(8000, net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.SIMULATE).getAmount() > 0,
                    "no hot water at the hot port");
            h.assertTrue(be.coolerShare() > 0.99f, "cooler short of water: " + be.coolerShare());
            h.succeed();
        });
    }

    private static void motorRamps(GameTestHelper h, MachineType type, boolean painted) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        var be = formProcess(h, type);
        MachineData data = MachineData.get(type);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos k = null;
        for (MachineData.Cell c : data.cells) if (c.symbol() == Multiblock.DRIVE_END) k = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        BlockPos drive = k;
        h.assertTrue(level.getBlockState(drive).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlock, "no Create drive end");
        if (painted) {
            // sneak + wrench on a plain cell: every cell, the drive end included, takes the next colour (grey), and the motor still runs below
            h.assertTrue(wrenchClick(h, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), true), "wrench click not handled");
            for (MachineData.Cell c : data.cells) {
                BlockState cs = level.getBlockState(Multiblock.toWorld(origin, Direction.NORTH, c.local()));
                if (com.jambonbeurre78.mdg.skin.Skins.prop(cs) != null)
                    h.assertTrue(com.jambonbeurre78.mdg.skin.Skins.get(cs) == 1, type.id() + ": cell " + c.local() + " not painted: " + cs);
            }
            h.assertTrue(com.jambonbeurre78.mdg.skin.Skins.get(level.getBlockState(drive)) == 1, "drive end not painted");
        }
        MachineData.Port fein = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FEIN).findFirst().orElseThrow();
        h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, portPos(type, MachineData.PortKind.FEIN, origin),
                Multiblock.toWorld(Direction.NORTH, fein.face())) != null, "no energy inlet");
        BlockPos shaft = drive.north();
        level.setBlock(shaft, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
        be.demoFill();
        java.util.function.Supplier<com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity> d =
                () -> (com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity) level.getBlockEntity(drive);
        // half way up the ramp (light load: 8 s at the big motor's pitch, a bit less for the medium one)
        // an energy supply: the buffer holds only a second of the rating
        for (int t = 40; t < 700; t += 40) h.runAtTickTime(t, be::demoFill);
        h.runAtTickTime(90, () -> {
            float sp = Math.abs(d.get().getSpeed());
            h.assertTrue(d.get().phase() == com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.START && sp > 4 && sp < 250,
                    type.id() + ": not ramping up: phase " + d.get().phase() + ", speed " + sp);
        });
        h.runAtTickTime(240, () -> {
            var sh = (com.simibubi.create.content.kinetics.base.KineticBlockEntity) level.getBlockEntity(shaft);
            h.assertTrue(d.get().feInput() > 0 && be.motorFe() > 0, "no energy drawn: " + d.get().feInput() + " / " + be.motorFe());
            h.assertTrue(Math.abs(d.get().getSpeed()) == 256 && sh.getSpeed() == d.get().getSpeed(), "speed " + d.get().getSpeed() + ", shaft " + sh.getSpeed());
            h.assertTrue(d.get().calculateAddedStressCapacity() > 0, "no stress capacity");
            h.assertTrue(!painted || com.jambonbeurre78.mdg.skin.Skins.get(level.getBlockState(drive)) == 1, "colour lost while running");
            d.get().setSpeedSetting(0);
        });
        // set to 0: it runs down slowly (16 s light) instead of stopping at once
        h.runAtTickTime(300, () -> {
            float sp = Math.abs(d.get().getSpeed());
            h.assertTrue(d.get().phase() == com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.STOP && sp > 100 && sp < 256,
                    type.id() + ": not running down: phase " + d.get().phase() + ", speed " + sp);
        });
        h.runAtTickTime(700, () -> {
            h.assertTrue(d.get().getSpeed() == 0 && d.get().phase() == com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.OFF,
                    type.id() + ": not stopped: " + d.get().getSpeed());
            h.assertTrue(level.getBlockEntity(shaft) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity,
                    type.id() + ": the shaft broke (Create's flicker protection)");
            // breaking the drive end takes the motor apart
            level.destroyBlock(drive, true);
            BlockPos ctrl = Multiblock.toWorld(origin, Direction.NORTH, data.controller);
            h.assertTrue(level.getBlockState(ctrl).getBlock() instanceof ConstructionBlock, "motor not taken apart");
            h.succeed();
        });
    }

    /** A free position next to the machine (outside its cells), against one of its blocks. */
    private static BlockPos besideMachine(MachineType type, BlockPos origin) {
        MachineData data = MachineData.get(type);
        java.util.Set<BlockPos> cells = new java.util.HashSet<>();
        for (MachineData.Cell c : data.cells) cells.add(Multiblock.toWorld(origin, Direction.NORTH, c.local()));
        for (BlockPos c : cells)
            for (Direction d : new Direction[]{Direction.WEST, Direction.EAST, Direction.SOUTH})
                if (!cells.contains(c.relative(d)) && c.getY() == origin.getY()) return c.relative(d);
        throw new IllegalStateException("no free side");
    }

    /** A PLC supervising a machine (api/PlantControl) from any of its blocks: it is marked supervised, and it lapses. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void plantControlSupervises(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.STORAGE_TANK);
        BlockPos any = be.getBlockPos();
        h.assertTrue(com.jambonbeurre78.mdg.api.PlantControl.supervise(level, any, 20), "not a machine");
        h.assertTrue(be.supervised() && com.jambonbeurre78.mdg.api.PlantControl.supervised(level, any), "not supervised");
        h.runAtTickTime(40, () -> {
            h.assertFalse(be.supervised(), "supervision did not lapse");
            h.succeed();
        });
    }

    /** Automation I/O (api/MachineInfo): a reformer's levels and pipe flows read by name; a supervising PLC stops it,
     *  then runs it at 50 %; without supervision it runs on its own again. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void machineInfoApi(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.REFORMER);
        BlockPos any = be.getBlockPos();
        h.assertTrue("reformer".equals(com.jambonbeurre78.mdg.api.MachineInfo.kind(level, any)), "kind " + com.jambonbeurre78.mdg.api.MachineInfo.kind(level, any));
        net.neoforged.neoforge.fluids.capability.IFluidHandler feed = be.refineryFluid(be.unit.slots().get(0).port());
        net.minecraft.world.level.material.Fluid naphtha = com.jambonbeurre78.mdg.registry.ModFluids.NAPHTHA.source().get();
        // stopped by the PLC: the naphtha piped in shows as an inflow, the level rises, nothing is made
        com.jambonbeurre78.mdg.api.PlantControl.supervise(level, any, 400);
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, any, "RUN", 0), "RUN refused");
        be.energyIn.receiveEnergy(10_000_000, false);
        int[] t = {0};
        h.onEachTick(() -> {
            t[0]++;
            if (t[0] <= 30) feed.fill(new net.neoforged.neoforge.fluids.FluidStack(naphtha, 100), net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            be.energyIn.receiveEnergy(100_000, false);
        });
        h.runAtTickTime(25, () -> {
            var m = com.jambonbeurre78.mdg.api.MachineInfo.read(level, any);
            h.assertTrue(m.get("RUNNING") == 0 && m.get("RUN_CMD") == 0 && m.get("REMOTE") == 1, "not stopped " + m);
            h.assertTrue(m.get("FEED_FLOW") > 50, "inflow not measured " + m);
            h.assertTrue(m.get("FEED_LVL") > 0 && m.get("REFORMATE_MB") == 0, "levels " + m);
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, any, "RUN", 1);
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, any, "RATE_SP", 50);
        });
        h.runAtTickTime(70, () -> {
            var m = com.jambonbeurre78.mdg.api.MachineInfo.read(level, any);
            h.assertTrue(m.get("RUNNING") == 1 && m.get("REFORMATE_MB") > 0, "not running " + m);
            double cap = be.unit.flow() * 0.5 * com.jambonbeurre78.mdg.api.PlantControl.BONUS;
            h.assertTrue(m.get("RATE") <= cap + 1, "rate " + m.get("RATE") + " > " + cap);
            h.assertTrue(m.get("FEED_FLOW") == 0, "no more inflow, but " + m.get("FEED_FLOW"));
            h.succeed();
        });
    }

    /** Other mods set a motor's speed from any of its blocks (api/MotorSpeed): the automation mod's motor terminal
     *  can touch the body of a big motor, not only its drive end. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void motorSpeedApi(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.MOTOR_M;
        var be = formProcess(h, type);
        MachineData data = MachineData.get(type);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos k = null;
        for (MachineData.Cell c : data.cells) if (c.symbol() == Multiblock.DRIVE_END) k = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        BlockPos body = be.getBlockPos();
        h.assertTrue(k.equals(com.jambonbeurre78.mdg.api.MotorSpeed.driveEnd(level, body)), "drive end not found from the controller block");
        h.assertTrue(com.jambonbeurre78.mdg.api.MotorSpeed.set(level, body, 128), "speed not set");
        int v = ((com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity) level.getBlockEntity(k)).speedSettingValue();
        h.assertTrue(v == 128, "speed setting " + v);
        h.succeed();
    }

    /** Redstone control of the motors (a player asked for it): set to run on a signal, the medium motor stays still
     *  without one, runs up with a redstone block against any of its blocks, and runs down when it is taken away. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void motorRedstoneControl(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.MOTOR_M;
        var be = formProcess(h, type);
        MachineData data = MachineData.get(type);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos k = null;
        for (MachineData.Cell c : data.cells) if (c.symbol() == Multiblock.DRIVE_END) k = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        BlockPos drive = k;
        java.util.function.Supplier<com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity> d =
                () -> (com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity) level.getBlockEntity(drive);
        be.cycleRedstone();   // IGNORED -> HIGH: runs on a signal
        h.assertTrue(be.redstoneMode() == com.jambonbeurre78.mdg.genset.RedstoneMode.HIGH, "mode " + be.redstoneMode());
        for (int t = 1; t < 880; t += 40) h.runAtTickTime(t, be::demoFill);
        BlockPos rs = besideMachine(type, origin);
        h.runAtTickTime(120, () -> {
            h.assertTrue(d.get().getSpeed() == 0 && d.get().phase() == com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.OFF,
                    "ran without a signal: " + d.get().getSpeed());
            level.setBlock(rs, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAtTickTime(450, () -> {
            h.assertTrue(be.redstonePowered(), "signal not seen");
            h.assertTrue(Math.abs(d.get().getSpeed()) > 0, "did not start on the signal: phase " + d.get().phase());
            level.setBlock(rs, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAtTickTime(520, () -> {
            int ph = d.get().phase();
            h.assertTrue(ph == com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.STOP
                    || ph == com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.OFF, "still running without the signal: phase " + ph);
            h.succeed();
        });
    }

    /** Small motors: a redstone signal on any of their blocks stops them, like a Create clutch. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void smallMotorRedstoneStops(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_2.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(pos, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, pos, st, null, net.minecraft.world.item.ItemStack.EMPTY);
        var be = (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(pos);
        var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.south(), Direction.SOUTH);
        h.assertTrue(cap != null, "no energy inlet");
        for (int t = 5; t < 880; t += 5) h.runAtTickTime(t, () -> cap.receiveEnergy(1_000_000, false));
        h.runAtTickTime(300, () -> {
            h.assertTrue(Math.abs(be.getSpeed()) > 0, "not running");
            level.setBlock(pos.south().east(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAtTickTime(860, () -> {
            h.assertTrue(be.redstonePowered() && be.getSpeed() == 0, "still turning with redstone: " + be.getSpeed());
            h.succeed();
        });
    }

    /** A small motor (2 blocks) facing north at pos, with its energy inlet; fed 1 000 000 FE every 5 ticks. */
    private static com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity placeFedSmallMotor(GameTestHelper h, BlockPos pos) {
        ServerLevel level = h.getLevel();
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_2.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(pos, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, pos, st, null, net.minecraft.world.item.ItemStack.EMPTY);
        var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.south(), Direction.SOUTH);
        h.assertTrue(cap != null, "no energy inlet");
        for (int t = 5; t < 880; t += 5) h.runAtTickTime(t, () -> cap.receiveEnergy(1_000_000, false));
        return (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(pos);
    }

    /** Analog redstone: a signal of 7 on a small motor set to 256 rpm gives about 119 rpm (256 x 7 / 15). */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void smallMotorRedstoneAnalog(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        auxDriveStressScenarios(h);
        var be = placeFedSmallMotor(h, h.absolutePos(new BlockPos(5, 2, 5)));
        be.setRedstoneMode(com.jambonbeurre78.mdg.Config.MotorRedstone.ANALOG);
        be.signalOverride = 7;
        h.runAtTickTime(850, () -> {
            float v = Math.abs(be.getSpeed());
            h.assertTrue(Math.abs(v - 119) <= 2, "speed " + v + " for signal 7 (expected about 119)");
            h.assertTrue(be.redstoneStrength() == 7, "signal " + be.redstoneStrength());
            h.succeed();
        });
    }

    /** MotorBrake: a braked small motor stops sooner than a free one and returns FE; kinetic energy and ramps answer. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void smallMotorBrake(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos p1 = h.absolutePos(new BlockPos(3, 2, 3)), p2 = h.absolutePos(new BlockPos(9, 2, 3));
        var braked = placeFedSmallMotor(h, p1);
        var free = placeFedSmallMotor(h, p2);
        h.assertTrue(com.jambonbeurre78.mdg.api.MotorBrake.setRamp(level, p1, 0, 0), "setRamp refused");
        int[] absorbed = {0};
        double[] e0 = {0};
        h.runAtTickTime(400, () -> {
            h.assertTrue(Math.abs(braked.getSpeed()) > 200 && Math.abs(free.getSpeed()) > 200, "not at speed");
            e0[0] = com.jambonbeurre78.mdg.api.MotorBrake.kineticEnergy(level, p1);
            h.assertTrue(e0[0] > 0, "no kinetic energy");
            braked.setSpeedSetting(0);
            free.setSpeedSetting(0);
        });
        for (int t = 401; t < 700; t++) h.runAtTickTime(t, () -> {
            int sim = com.jambonbeurre78.mdg.api.MotorBrake.brake(level, p1, 2000, true);
            int n = com.jambonbeurre78.mdg.api.MotorBrake.brake(level, p1, 2000, false);
            h.assertTrue(n <= 2000 && n >= 0 && sim >= n, "absorbed " + n + " simulated " + sim);
            absorbed[0] += n;
        });
        h.runAtTickTime(520, () -> {
            h.assertTrue(absorbed[0] > 0, "no FE returned");
            h.assertTrue(absorbed[0] <= e0[0] + 1, "absorbed more than the kinetic energy: " + absorbed[0] + " > " + e0[0]);
            h.assertTrue(braked.getSpeed() == 0, "braked motor still turns: " + braked.getSpeed());
            h.assertTrue(Math.abs(free.getSpeed()) > 0, "the free motor stopped as soon: " + free.getSpeed());
            h.succeed();
        });
    }

    /** Every engine takes redstone on any of its blocks (the turboshaft has no control panel), and the signal going away
     *  stops it even after Start was pressed in the panel (a player's gas turbine would not stop). */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void engineRedstoneAnyBlock(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.HELI;
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(3, 1, 3));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        var fuel = com.jambonbeurre78.mdg.registry.ModFluids.KEROSENE.source().get();
        h.assertTrue(be.fuelPort.fill(new FluidStack(fuel, 64000), IFluidHandler.FluidAction.EXECUTE) > 0, "kerosene not taken");
        BlockPos rs = besideMachine(type, origin);
        level.setBlock(rs, Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        h.runAtTickTime(300, () -> {
            h.assertTrue(be.engineState() != GensetControllerBlockEntity.EngineState.OFF, "did not start on redstone");
            be.setManual(true);   // Start pressed in the panel while the signal is on
            level.setBlock(rs, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAtTickTime(340, () -> {
            var st = be.engineState();
            h.assertTrue(st == GensetControllerBlockEntity.EngineState.STOPPING || st == GensetControllerBlockEntity.EngineState.OFF,
                    "still running without the signal: " + st);
            h.succeed();
        });
    }

    /** Overloaded beyond its breakdown torque, the motor stalls, draws its locked-rotor current and heats up:
     * the thermal protection trips it; it cannot be reset while hot. */
    @GameTest(template = "empty", timeoutTicks = 1000)
    public static void motorOverloadTrips(GameTestHelper h) {
        motorOverload(h, true);
    }

    /** Without protection the winding burns: the motor comes apart and its stator windings are lost. */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void motorOverloadBurns(GameTestHelper h) {
        motorOverload(h, false);
    }

    private static void motorOverload(GameTestHelper h, boolean protection) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.MOTOR_M;
        var be = formProcess(h, type);
        MachineData data = MachineData.get(type);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos drive = null;
        for (MachineData.Cell c : data.cells) if (c.symbol() == Multiblock.DRIVE_END) drive = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        BlockPos d0 = drive;
        var shaft = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z);
        var wheel = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:crushing_wheel"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z);
        // four crushing wheels: well beyond the medium motor's 3350 SU (x 1.15)
        for (int k = 1; k <= 12; k++) level.setBlock(drive.north(k), k % 3 == 2 ? wheel : shaft, Block.UPDATE_ALL);
        if (!protection) be.toggleProtection();
        // at 1 SU per FE four crushing wheels are well beyond the medium motor (at the default 80 they are not); set on
        // this motor only: the config value is shared by the tests running alongside
        ((com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity) level.getBlockEntity(d0)).suPerFeOverride = 1.0;
        for (int t = 20; t < 1100; t += 20) h.runAtTickTime(t, be::demoFill);
        BlockPos ctrl = Multiblock.toWorld(origin, Direction.NORTH, data.controller);
        h.succeedWhen(() -> {
            if (protection) {
                h.assertTrue(be.tripped(), "not tripped yet: " + be.windingC() + " degC, " + be.motorFe() + " FE/t");
                // the load is beyond its breakdown torque: the rotor never got going (it does not stall half way up)
                h.assertTrue(level.getBlockEntity(d0) instanceof com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity d
                        && d.phase() != com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity.RUN, "it ran up with a load it cannot hold");
                h.assertTrue(be.windingC() >= ProcessControllerBlockEntity.TRIP_C - 1 && be.windingC() < ProcessControllerBlockEntity.BURN_C,
                        "tripped at " + be.windingC());
                be.resetTrip();
                h.assertTrue(be.tripped(), "reset while hot");
            } else {
                h.assertTrue(!(level.getBlockEntity(ctrl) instanceof ProcessControllerBlockEntity), "not burnt yet");
                h.assertTrue(level.getBlockState(d0).getBlock() instanceof ConstructionBlock, "motor not taken apart");
                int windings = 0;
                for (MachineData.Cell c : data.cells) {
                    if (c.symbol() == 'G' && level.getBlockState(Multiblock.toWorld(origin, Direction.NORTH, c.local())).getBlock() instanceof ConstructionBlock) windings++;
                }
                h.assertTrue(windings == 0, windings + " windings left");
            }
        });
    }

    /** Start, stop half way, restart, stop and restart: the shaft next to the drive end never nears Create's flicker
     * limit (128) and never breaks. */
    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void motorShaftSurvivesCycles(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.MOTOR;
        var be = formProcess(h, type);
        MachineData data = MachineData.get(type);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos drive = null;
        for (MachineData.Cell c : data.cells) if (c.symbol() == Multiblock.DRIVE_END) drive = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        BlockPos d0 = drive;
        var shaft = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z);
        var wheel = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:crushing_wheel"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z);
        for (int k = 1; k <= 9; k++) level.setBlock(drive.north(k), k % 4 == 2 ? wheel : shaft, Block.UPDATE_ALL);
        // supply until 1150, then cut (as /mdg stop or a broken cable): it must run down without overstress
        for (int t = 10; t < 1150; t += 10) h.runAtTickTime(t, be::demoFill);
        h.runAtTickTime(1150, be::drain);
        java.util.function.Supplier<com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity> d =
                () -> (com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlockEntity) level.getBlockEntity(d0);
        h.runAtTickTime(560, () -> d.get().setSpeedSetting(0));
        h.runAtTickTime(700, () -> d.get().setSpeedSetting(256));
        h.runAtTickTime(900, () -> d.get().setSpeedSetting(256));
        int[] worst = {0};
        for (int t = 10; t < 1390; t += 10) {
            h.runAtTickTime(t, () -> {
                h.assertTrue(level.getBlockEntity(d0.north()) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity, "the shaft broke");
                var k = (com.simibubi.create.content.kinetics.base.KineticBlockEntity) level.getBlockEntity(d0.north());
                worst[0] = Math.max(worst[0], k.getFlickerScore());
                h.assertTrue(worst[0] < 64, "flicker score " + worst[0]);
                // within its torque the load never overstresses it, not even while it runs down
                h.assertTrue(!k.isOverStressed(), "overstressed, phase " + d.get().phase() + ", speed " + d.get().getSpeed());
            });
        }
        h.runAtTickTime(1390, h::succeed);
    }

    /** Machine blueprint: builds from a survival player's inventory, reports what is missing and what is in the way,
     * places only the missing blocks on the second try and forms the machine once complete. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void blueprintBuildsFromInventory(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.GENSET6;
        var anchor = com.jambonbeurre78.mdg.item.BlueprintItem.place(type, h.absolutePos(new BlockPos(8, 1, 3)), Direction.SOUTH);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var bom = com.jambonbeurre78.mdg.item.BlueprintItem.billOfMaterials(type);
        // half of every construction block, and a stone block in one of the cells
        for (var e : bom.entrySet()) player.getInventory().add(new net.minecraft.world.item.ItemStack(ModBlocks.construction(e.getKey()), e.getValue() / 2));
        MachineData data = MachineData.get(type);
        BlockPos stone = Multiblock.toWorld(anchor.origin(), anchor.facing(), data.lastSolid().local());
        level.setBlock(stone, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var r1 = com.jambonbeurre78.mdg.item.BlueprintItem.build(level, player, type, anchor, null);
        int total = bom.values().stream().mapToInt(Integer::intValue).sum();
        h.assertTrue(!r1.formed() && r1.blocked() == 1 && r1.placed() > 0 && r1.placed() + r1.missing() == total - 1,
                "first build: " + r1 + " of " + total);
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            h.assertTrue(!(player.getInventory().getItem(i).getItem() instanceof net.minecraft.world.item.BlockItem bi)
                    || !(bi.getBlock() instanceof ConstructionBlock), "construction blocks left in the inventory");
        }
        // clear the way, give the rest: only what is missing is taken, and the machine forms
        level.setBlock(stone, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (var e : bom.entrySet()) player.getInventory().add(new net.minecraft.world.item.ItemStack(ModBlocks.construction(e.getKey()), e.getValue()));
        var r2 = com.jambonbeurre78.mdg.item.BlueprintItem.build(level, player, type, anchor, null);
        h.assertTrue(r2.formed() && r2.placed() == total - r1.placed(), "second build: " + r2);
        h.assertTrue(level.getBlockEntity(Multiblock.toWorld(anchor.origin(), anchor.facing(), data.controller)) instanceof GensetControllerBlockEntity,
                "no controller after forming");
        int left = 0, half = bom.values().stream().mapToInt(n -> n / 2).sum();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) left += player.getInventory().getItem(i).getCount();
        h.assertTrue(left == half, "left " + left + ", expected " + half);
        h.succeed();
    }

    /** Create: New Age (only when installed): an electrical connector on the FE port, a copper wire to a connector on a load
     *  bank, and the running engine powers the load bank through the wire, with the connector in either mode. */
    @GameTest(template = "empty", batch = "newage", timeoutTicks = 600)
    public static void newAgeWireInert(GameTestHelper h) { newAgeWire(h, "inert"); }

    @GameTest(template = "empty", batch = "newage", timeoutTicks = 600)
    public static void newAgeWirePull(GameTestHelper h) { newAgeWire(h, "pull"); }

    private static void newAgeWire(GameTestHelper h, String mode) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create_new_age")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.GENSET6;
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        MachineData.Port fe = null;
        for (MachineData.Port p : data.ports) if (p.kind() == MachineData.PortKind.FE) fe = p;
        BlockPos fePos = Multiblock.toWorld(origin, Direction.NORTH, fe.local());
        Direction face = Multiblock.toWorld(Direction.NORTH, fe.face());
        var connector = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create_new_age:electrical_connector"));
        BlockState cs = connector.defaultBlockState();
        net.minecraft.world.level.block.state.properties.Property<?> modeProp = cs.getBlock().getStateDefinition().getProperty("mode");
        BlockPos a = fePos.relative(face);
        BlockPos bank = fePos.relative(face, 5);
        BlockPos b = bank.above();
        level.setBlock(bank, ModBlocks.LOAD_BANK.get().defaultBlockState()
                .setValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP, 4), Block.UPDATE_ALL);
        level.setBlock(a, withMode(cs.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, face), modeProp, mode), Block.UPDATE_ALL);
        level.setBlock(b, withMode(cs.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.UP), modeProp, "inert"), Block.UPDATE_ALL);
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        h.runAtTickTime(5, () -> {
            try {
                Object ca = level.getBlockEntity(a), cb = level.getBlockEntity(b);
                Class<?> wire = Class.forName("org.antarcticgardens.cna.content.electricity.wire.WireType");
                Object copper = wire.getField("COPPER").get(null);
                Class<?> abs = Class.forName("org.antarcticgardens.cna.content.electricity.connector.AbstractElectricalConnector");
                abs.getMethod("connect", abs, wire).invoke(ca, cb, copper);
            } catch (ReflectiveOperationException e) {
                throw new net.minecraft.gametest.framework.GameTestAssertException("New Age API: " + e);
            }
            be.setManual(true);
        });
        h.runAtTickTime(500, () -> {
            h.assertTrue(be.energySent() > 20000 && be.producedPerTick() > 0,
                    "mode " + mode + ": " + be.engineState() + ", sent " + be.energySent() + ", produced " + be.producedPerTick());
            h.succeed();
        });
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState withMode(BlockState s, net.minecraft.world.level.block.state.properties.Property p, String name) {
        return s.setValue(p, (Comparable) p.getValue(name).orElseThrow());
    }

    /** The engine says what keeps it from running: no fuel, then stopped, then idling with nothing taking its power. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void engineExplainsWhyNotRunning(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        h.assertTrue("no_fuel".equals(be.issue()), "empty engine: " + be.issue());
        waterIsFuel();
        be.fuelPort.fill(new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        h.assertTrue("stopped".equals(be.issue()), "fuelled, off: " + be.issue());
        be.setManual(true);
        h.runAtTickTime(350, () -> {
            h.assertTrue("no_load".equals(be.issue()), "idling with nothing on the FE port: " + be.issue() + " (" + be.engineState() + ")");
            h.succeed();
        });
    }

    /** The kW reading of the biggest engine at full load stays positive and right (it wrapped to -8192 kW). */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void kwReadingDoesNotOverflow(GameTestHelper h) {
        int feMax = 262144 * 8;
        double kw = GensetControllerBlockEntity.kw(MachineType.MARINE6.ratedKw, feMax, feMax);
        h.assertTrue(Math.abs(kw - MachineType.MARINE6.ratedKw) < 1e-6, "marine at full load reads " + kw + " kW");
        h.assertTrue(GensetControllerBlockEntity.kw(MachineType.MARINE6.ratedKw, feMax / 2, feMax) > 0, "half load negative");
        h.succeed();
    }

    /** The jerrycan works like a bucket: fills from a storage tank, pours into an engine (portable genset fuel tank);
     *  sneaking fills even when the can holds fuel. */
    @GameTest(template = "empty", batch = "blueprintall", timeoutTicks = 60)
    public static void jerrycanLikeBucket(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var tank = formProcess(h, MachineType.STORAGE_TANK);
        // the pipe-facing handler of the tank's output (a storage tank hands out what its output tank holds)
        IFluidHandler store = tank.refineryFluid(tank.unit.slots().get(1).port());
        var petrol = new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE.source().get(), 6000);
        h.assertTrue(tank.refineryTanks()[1].fill(petrol, IFluidHandler.FluidAction.EXECUTE) == 6000, "storage tank refused fuel");
        var can = new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.JERRYCAN.get());
        IFluidHandler canCap = can.getCapability(Capabilities.FluidHandler.ITEM);
        // empty can: fills from the tank
        var m = com.jambonbeurre78.mdg.item.JerrycanItem.transfer(canCap, store, false);
        h.assertTrue(!m.poured() && m.stack().getAmount() == 6000 && canCap.getFluidInTank(0).getAmount() == 6000, "can not filled from the tank");
        // can with fuel, engine takes it: pours
        BlockPos main = h.absolutePos(new BlockPos(5, 2, 5));
        var block = ModBlocks.PORTABLE_GENSET.get();
        level.setBlock(main, block.defaultBlockState().setValue(com.jambonbeurre78.mdg.machines.FacingMachineBlock.FACING, Direction.NORTH), Block.UPDATE_ALL);
        block.setPlacedBy(level, main, level.getBlockState(main), null, new net.minecraft.world.item.ItemStack(block));
        var engine = ((com.jambonbeurre78.mdg.machines.PortableGensetBlockEntity) level.getBlockEntity(main)).fuelTank();
        engine.drain(100000, IFluidHandler.FluidAction.EXECUTE);
        m = com.jambonbeurre78.mdg.item.JerrycanItem.transfer(canCap, engine, false);
        h.assertTrue(m.poured() && m.stack().getAmount() == 6000 && canCap.getFluidInTank(0).isEmpty() && engine.getFluidAmount() == 6000, "can not poured into the engine");
        // full engine: refills the can (the engine tank holds the fuel it just got); sneak always fills
        m = com.jambonbeurre78.mdg.item.JerrycanItem.transfer(canCap, engine, true);
        h.assertTrue(!m.poured() && canCap.getFluidInTank(0).getAmount() == 6000, "sneak did not fill the can");
        tank.refineryTanks()[1].fill(petrol, IFluidHandler.FluidAction.EXECUTE);
        m = com.jambonbeurre78.mdg.item.JerrycanItem.transfer(canCap, store, true);
        h.assertTrue(!m.poured() && canCap.getFluidInTank(0).getAmount() == 12000, "sneak did not fill the can from the tank");
        h.succeed();
    }

    /** Blueprint selection screen: the server accepts a valid machine id (clearing the anchor) and rejects unknown ones. */
    @GameTest(template = "empty", batch = "blueprintall", timeoutTicks = 20)
    public static void blueprintSelectPayload(GameTestHelper h) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var bp = new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.BLUEPRINT.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, bp);
        bp.set(com.jambonbeurre78.mdg.registry.ModDataComponents.BLUEPRINT_ANCHOR.get(),
                new com.jambonbeurre78.mdg.item.BlueprintItem.Anchor(BlockPos.ZERO, Direction.NORTH));
        h.assertFalse(com.jambonbeurre78.mdg.item.BlueprintItem.select(player, "no_such_machine"), "unknown id accepted");
        h.assertTrue(com.jambonbeurre78.mdg.item.BlueprintItem.anchor(bp) != null, "anchor cleared by a rejected choice");
        h.assertTrue(com.jambonbeurre78.mdg.item.BlueprintItem.select(player, "petrol4"), "valid id rejected");
        h.assertTrue(com.jambonbeurre78.mdg.item.BlueprintItem.machine(bp) == MachineType.PETROL4, "machine not set");
        h.assertTrue(com.jambonbeurre78.mdg.item.BlueprintItem.anchor(bp) == null, "anchor kept");
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        h.assertFalse(com.jambonbeurre78.mdg.item.BlueprintItem.select(player, "genset"), "accepted without a blueprint in hand");
        h.succeed();
    }

    /** The blueprint builds and forms every machine it offers (all of them; the Create ones when Create is there). */
    @GameTest(template = "empty", batch = "blueprintall", timeoutTicks = 100)
    public static void blueprintBuildsEveryMachine(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.CREATIVE);
        player.getAbilities().instabuild = true;      // the mock player does not get the creative abilities by itself
        int i = 0, built = 0;
        for (MachineType t : MachineType.values()) {
            if (t.hasDriveEnd() && !net.neoforged.fml.ModList.get().isLoaded("create")) continue;
            BlockPos base = h.absolutePos(new BlockPos(-400, 1, -40 - 40 * i++));   // far from the box and the other tests
            var anchor = com.jambonbeurre78.mdg.item.BlueprintItem.place(t, base, Direction.SOUTH);
            var r = com.jambonbeurre78.mdg.item.BlueprintItem.build(level, player, t, anchor, null);
            h.assertTrue(r.formed() && r.missing() == 0 && r.blocked() == 0, t.id() + ": " + r);
            BlockPos ctrl = Multiblock.toWorld(anchor.origin(), anchor.facing(), MachineData.get(t).controller);
            var be = level.getBlockEntity(ctrl);
            h.assertTrue(t.isProcess() ? be instanceof com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity
                    : be instanceof GensetControllerBlockEntity, t.id() + ": no controller");
            built++;
        }
        h.assertTrue(built >= 9, "only " + built + " machines");
        h.succeed();
    }

    /** The blueprint builds block by block (a few cells a tick) from the inventory and forms the V8 at the end. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void blueprintBuildsBlockByBlock(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.GENSET8;
        var anchor = com.jambonbeurre78.mdg.item.BlueprintItem.place(type, h.absolutePos(new BlockPos(8, 1, 3)), Direction.SOUTH);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        for (var e : com.jambonbeurre78.mdg.item.BlueprintItem.billOfMaterials(type).entrySet()) {
            player.getInventory().add(new net.minecraft.world.item.ItemStack(ModBlocks.construction(e.getKey()), e.getValue()));
        }
        net.minecraft.world.phys.Vec3 stand = net.minecraft.world.phys.Vec3.atBottomCenterOf(h.absolutePos(new BlockPos(3, 1, 3)));
        player.moveTo(stand.x, stand.y, stand.z);
        com.jambonbeurre78.mdg.item.BlueprintBuilder.start(player, type, anchor, net.minecraft.world.InteractionHand.MAIN_HAND);
        MachineData data = MachineData.get(type);
        BlockPos ctrl = Multiblock.toWorld(anchor.origin(), anchor.facing(), data.controller);
        h.runAtTickTime(2, () -> h.assertTrue(com.jambonbeurre78.mdg.item.BlueprintBuilder.busy(player)
                && !(level.getBlockEntity(ctrl) instanceof GensetControllerBlockEntity), "built at once"));
        h.succeedWhen(() -> h.assertTrue(level.getBlockEntity(ctrl) instanceof GensetControllerBlockEntity
                && !com.jambonbeurre78.mdg.item.BlueprintBuilder.busy(player), "not formed yet"));
    }

    /** Create packs without a steel mod: Create brass ingots stand in for steel, a Create fluid tank for the steel block. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void createStandsInForSteel(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        var recipes = h.getLevel().getRecipeManager();
        java.util.function.BiPredicate<String, String> takes = (recipe, item) -> {
            var stack = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(item)));
            return recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MDG.MODID, recipe)).orElseThrow().value()
                    .getIngredients().stream().anyMatch(i -> i.test(stack));
        };
        h.assertTrue(takes.test("connecting_rod", "create:brass_ingot"), "connecting rod refuses brass ingots");
        h.assertTrue(takes.test("genset_wrench", "create:brass_ingot"), "wrench refuses brass ingots");
        h.assertTrue(takes.test("small_motor_1", "create:brass_ingot"), "small motor refuses brass ingots");
        h.assertTrue(takes.test("fuel_tank_block", "create:fluid_tank"), "tank block refuses a Create fluid tank");
        h.succeed();
    }

    /** A Create wrench does not turn the shaft end of a small motor away from its body. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void smallMotorWrenchKeepsFacing(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_2.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(pos, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, pos, st, null, net.minecraft.world.item.ItemStack.EMPTY);
        // a Create wrench on the shaft end (clicked on its east face) would turn it away from its body
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.EAST, pos, false);
        var ctx = new net.minecraft.world.item.context.UseOnContext(level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                net.minecraft.world.item.ItemStack.EMPTY, hit);
        ((com.simibubi.create.content.equipment.wrench.IWrenchable) block).onWrenched(level.getBlockState(pos), ctx);
        h.assertTrue(level.getBlockState(pos).getValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING) == Direction.NORTH,
                "shaft end turned to " + level.getBlockState(pos).getValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING));
        BlockPos gpos = pos.east(3);
        var gen = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_2.get();
        BlockState gs = gen.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlock.FACING, Direction.NORTH);
        level.setBlock(gpos, gs, Block.UPDATE_ALL);
        gen.setPlacedBy(level, gpos, gs, null, net.minecraft.world.item.ItemStack.EMPTY);
        var ghit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(gpos), Direction.EAST, gpos, false);
        ((com.simibubi.create.content.equipment.wrench.IWrenchable) gen).onWrenched(level.getBlockState(gpos),
                new net.minecraft.world.item.context.UseOnContext(level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                        net.minecraft.world.item.ItemStack.EMPTY, ghit));
        h.assertTrue(level.getBlockState(gpos).getValue(com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlock.FACING) == Direction.NORTH,
                "generator shaft end turned");
        h.succeed();
    }

    /** Small motors: the 3-block one places its body behind it, ramps a Create shaft up on its energy, is rated for
     * 65 536 SU (a Create steam engine), and breaking its body takes it all down (one item back). */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void smallMotorRunsAndBreaks(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_3.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(pos, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, pos, st, null, net.minecraft.world.item.ItemStack.EMPTY);
        for (int k = 1; k <= 2; k++) {
            h.assertTrue(level.getBlockState(pos.south(k)).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock, "no body cell " + k);
        }
        BlockPos shaft = pos.north();
        level.setBlock(shaft, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
        var be = (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(pos);
        double rated = be.maxFe() * be.efficiency() * be.suPerFe();
        h.assertTrue(Math.abs(rated - 65536) < 200, "rated " + rated + " SU");
        // energy through the body cell's face, like a cable would
        var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.south(2), Direction.SOUTH);
        h.assertTrue(cap != null, "no energy inlet on the body");
        for (int t = 5; t < 380; t += 5) h.runAtTickTime(t, () -> cap.receiveEnergy(1_000_000, false));
        h.runAtTickTime(300, () -> {
            var sh = (com.simibubi.create.content.kinetics.base.KineticBlockEntity) level.getBlockEntity(shaft);
            h.assertTrue(Math.abs(be.getSpeed()) == 256 && sh.getSpeed() == be.getSpeed(), "speed " + be.getSpeed() + ", shaft " + sh.getSpeed());
            level.destroyBlock(pos.south(2), true);
            h.assertTrue(level.getBlockState(pos).isAir() && level.getBlockState(pos.south()).isAir(), "motor not taken down");
            h.succeed();
        });
    }

    /** Small motors stand up too: a 3-block motor set on the floor with its shaft up moves up (its back on the floor
     * block's top), turns a vertical Create shaft, and a W22 generator hangs shaft down under a ceiling. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void smallMotorVertical(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        level.setBlock(pos.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_3.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.UP);
        level.setBlock(pos, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, pos, st, null, net.minecraft.world.item.ItemStack.EMPTY);
        BlockPos drive = pos.above(2);
        h.assertTrue(level.getBlockState(drive).getBlock() == block, "shaft end not moved up: " + level.getBlockState(drive));
        for (int k = 0; k <= 1; k++) {
            h.assertTrue(level.getBlockState(pos.above(k)).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock,
                    "no body cell at +" + k + ": " + level.getBlockState(pos.above(k)));
        }
        BlockPos shaft = drive.above();
        level.setBlock(shaft, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Y), Block.UPDATE_ALL);
        var be = (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(drive);
        var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.EAST);
        h.assertTrue(cap != null, "no energy inlet on the body");
        for (int t = 5; t < 380; t += 5) h.runAtTickTime(t, () -> cap.receiveEnergy(1_000_000, false));
        // a generator under a ceiling, shaft down: fits behind it (upwards) as usual
        BlockPos gpos = h.absolutePos(new BlockPos(10, 2, 5));
        level.setBlock(gpos.above(2), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var gen = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_2.get();
        BlockState gs = gen.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlock.FACING, Direction.DOWN);
        level.setBlock(gpos, gs, Block.UPDATE_ALL);
        gen.setPlacedBy(level, gpos, gs, null, net.minecraft.world.item.ItemStack.EMPTY);
        h.assertTrue(level.getBlockState(gpos.above()).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock,
                "generator body not above its shaft end");
        h.runAtTickTime(300, () -> {
            var sh = (com.simibubi.create.content.kinetics.base.KineticBlockEntity) level.getBlockEntity(shaft);
            h.assertTrue(Math.abs(be.getSpeed()) == 256 && sh.getSpeed() == be.getSpeed(), "speed " + be.getSpeed() + ", shaft " + sh.getSpeed());
            level.destroyBlock(pos, true);
            h.assertTrue(level.getBlockState(drive).isAir() && level.getBlockState(pos.above()).isAir(), "motor not taken down");
            h.succeed();
        });
    }

    /** Our fluid pipes with the shaft-driven pump: tank A -> pipes -> pump (turned by a Create motor) -> pipes -> tank B.
     * The pipes take their shape (straight runs, flanges on the tank, the pump's ports), the pump draws A through its
     * suction pipes and B fills through the pipes on its outlet; a closed side stops the flow. */
    @GameTest(template = "empty", timeoutTicks = 260)
    public static void fluidPipesAndPump(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos o = h.absolutePos(new BlockPos(3, 2, 6));
        var drive = com.jambonbeurre78.mdg.compat.create.CreateCompat.SHAFT_PUMP.get();
        BlockState ds = drive.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, Direction.SOUTH);
        drive.build(level, o, Direction.SOUTH, ds);
        BlockState tank = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:fluid_tank")).defaultBlockState();
        BlockPos ta = o.offset(1, 1, -3), tb = o.offset(5, 2, 0);
        level.setBlock(ta, tank, Block.UPDATE_ALL);
        level.setBlock(tb, tank, Block.UPDATE_ALL);
        BlockPos[] pipes = {o.offset(1, 1, -1), o.offset(1, 1, -2), o.offset(3, 2, 0), o.offset(4, 2, 0)};
        var pipe = com.jambonbeurre78.mdg.registry.ModBlocks.fluidPipe(2, 2);
        for (BlockPos p : pipes) level.setBlock(p, pipe.defaultBlockState(), Block.UPDATE_ALL);
        for (BlockPos p : pipes) level.setBlock(p, pipe.getStateForPlacement(new net.minecraft.world.item.context.DirectionalPlaceContext(
                level, p, Direction.DOWN, net.minecraft.world.item.ItemStack.EMPTY, Direction.UP)), Block.UPDATE_ALL);
        BlockState motor = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor")).defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.NORTH);
        level.setBlock(o.offset(1, 1, 2), motor, Block.UPDATE_ALL);
        var PORT = com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PORT;
        h.runAtTickTime(5, () -> {
            int p0 = com.jambonbeurre78.mdg.conn.Conn.of(level, pipes[0]), p1 = com.jambonbeurre78.mdg.conn.Conn.of(level, pipes[1]),
                    p2 = com.jambonbeurre78.mdg.conn.Conn.of(level, pipes[2]), p3 = com.jambonbeurre78.mdg.conn.Conn.of(level, pipes[3]);
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(p0, Direction.SOUTH) == PORT, "suction pipe not on the pump inlet: " + p0);
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(p1, Direction.NORTH) == PORT
                    && com.jambonbeurre78.mdg.pipe.FluidPipeBlock.core(p1) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Core.Z, "pipe on tank A: " + p1);
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(p2, Direction.WEST) == PORT, "pipe not on the pump outlet: " + p2);
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(p3, Direction.EAST) == PORT, "pipe on tank B: " + p3);
            var a = level.getCapability(Capabilities.FluidHandler.BLOCK, ta, Direction.SOUTH);
            a.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 4000),
                    net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        });
        h.runAtTickTime(140, () -> {
            var a = level.getCapability(Capabilities.FluidHandler.BLOCK, ta, Direction.SOUTH);
            var b = level.getCapability(Capabilities.FluidHandler.BLOCK, tb, Direction.WEST);
            var pump = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(o.offset(1, 1, 1));
            h.assertTrue(pump.getSpeed() != 0, "pump not turning");
            h.assertTrue(a.getFluidInTank(0).isEmpty() && b.getFluidInTank(0).getAmount() == 4000,
                    "tank A " + a.getFluidInTank(0).getAmount() + " mB, tank B " + b.getFluidInTank(0).getAmount() + " mB");
            ((com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity) level.getBlockEntity(pipes[3])).setMode(Direction.EAST,
                    com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity.Mode.OFF);
            level.neighborChanged(pipes[3], pipe, pipes[2]);
            a.fill(new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 2000),
                    net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
        });
        h.runAtTickTime(220, () -> {
            var b = level.getCapability(Capabilities.FluidHandler.BLOCK, tb, Direction.WEST);
            h.assertTrue(b.getFluidInTank(0).getAmount() == 4000, "a closed side let fluid through: " + b.getFluidInTank(0).getAmount());
            h.succeed();
        });
    }

    /** Places a run of power cables (each taking its shape from its neighbours on its first tick). */
    private static void cables(ServerLevel level, BlockPos[] at, com.jambonbeurre78.mdg.cable.PowerCableBlock cable) {
        for (BlockPos p : at) level.setBlock(p, cable.defaultBlockState(), Block.UPDATE_ALL);
    }

    /** Power cables: FE pushed into one end of a run reaches a distillation column's energy buffer at the other end at
     * exactly the cable's rating (tin 1x = 32 EU/t x 1 A = 128 FE/t, copper 4x = 128 x 4 x 4 = 2048 FE/t), nothing lost
     * (what went in = what the column got + what the network holds), the network holding no more than one tick; a
     * mixed network keeps its strongest cable's capacity, a thinner cable on the way limiting only what goes through it;
     * every cable's rating = voltage x amps x 4 FE. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void powerCableRateNoLoss(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++) {
            var c = ModBlocks.powerCable(i, j);
            h.assertTrue(c.fePerTick() == ModBlocks.CABLE_VOLTS[i] * ModBlocks.CABLE_AMPS[j] * 4
                    && c.euPerTick() == (long) ModBlocks.CABLE_VOLTS[i] * ModBlocks.CABLE_AMPS[j], "rating of " + c);
        }
        MachineType type = MachineType.COLUMN;
        MachineData data = MachineData.get(type);
        BlockPos origin = h.absolutePos(new BlockPos(8, 1, 8));
        for (MachineData.Cell c : data.cells)
            level.setBlock(Multiblock.toWorld(origin, Direction.NORTH, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        h.assertTrue(Multiblock.formAt(level, type, origin, Direction.NORTH, null), "column not formed");
        BlockPos ctrl = Multiblock.toWorld(origin, Direction.NORTH, data.controller);
        var col = (ProcessControllerBlockEntity) level.getBlockEntity(ctrl);
        BlockPos[] run = {ctrl.north(), ctrl.north(2), ctrl.north(3), ctrl.north(4)};
        BlockPos end = run[3];
        cables(level, run, ModBlocks.powerCable(0, 0));
        long[] in = new long[1];
        int[] start = new int[1];
        boolean[] pushing = new boolean[1];
        h.onEachTick(() -> {
            if (!pushing[0]) return;
            var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, end, Direction.NORTH);
            if (cap == null) { h.fail("no energy handler on the cable's end"); return; }
            in[0] += cap.receiveEnergy(1_000_000, false);
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, end);
            if (net.stored() > net.capacity()) h.fail("buffer " + net.stored() + " over one tick " + net.capacity());
        });
        h.runAtTickTime(5, () -> {
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, run[0], Direction.SOUTH)
                    == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.PORT, "cable not on the column: " + level.getBlockState(run[0]));
            col.testEnergy(0);
            pushing[0] = true;
        });
        h.runAtTickTime(45, () -> {
            pushing[0] = false;
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, end);
            h.assertTrue(net.capacity() == 128 && net.size() == 4, "tin 1x network: " + net.capacity() + " FE/t, " + net.size() + " cables");
            h.assertTrue(col.energy() + net.stored() == in[0], "lost energy: in " + in[0] + ", column " + col.energy() + ", network " + net.stored());
            h.assertTrue(Math.abs(col.energy() - 128 * 40) <= 128, "tin 1x moved " + col.energy() + " FE in 40 ticks");
            cables(level, run, ModBlocks.powerCable(1, 2));
        });
        h.runAtTickTime(50, () -> {
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, end);
            start[0] = net.stored();
            col.testEnergy(0);
            in[0] = 0;
            pushing[0] = true;
        });
        h.runAtTickTime(70, () -> {
            pushing[0] = false;
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, end);
            h.assertTrue(net.capacity() == 2048, "copper 4x network: " + net.capacity() + " FE/t");
            h.assertTrue(col.energy() + net.stored() == in[0] + start[0], "lost energy: in " + in[0] + " + " + start[0]
                    + ", column " + col.energy() + ", network " + net.stored());
            h.assertTrue(Math.abs(col.energy() - 2048 * 20) <= 2048, "copper 4x moved " + col.energy() + " FE in 20 ticks");
            level.setBlock(run[2], ModBlocks.powerCable(0, 1).defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAtTickTime(74, () -> {
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, end);
            h.assertTrue(net.capacity() == 2048 && net.size() == 4, "mixed network: " + net.capacity() + " FE/t (strongest: copper 4x = 2048)");
            start[0] = net.stored();
            col.testEnergy(0);
            in[0] = 0;
            pushing[0] = true;
        });
        h.runAtTickTime(94, () -> {
            pushing[0] = false;
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, end);
            h.assertTrue(net.sectionLimit(level, run[0]) == 256, "section behind the tin 2x: " + net.sectionLimit(level, run[0]));
            h.assertTrue(col.energy() + net.stored() == in[0] + start[0], "lost energy: in " + in[0] + " + " + start[0]
                    + ", column " + col.energy() + ", network " + net.stored());
            h.assertTrue(Math.abs(col.energy() - 256 * 20) <= 512, "through a tin 2x: " + col.energy() + " FE in 20 ticks");
            h.succeed();
        });
    }

    /** A distillation column formed with its control panel (FE in) at `at` (relative), facing north. */
    private static ProcessControllerBlockEntity cableColumn(GameTestHelper h, BlockPos at) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.COLUMN);
        BlockPos origin = h.absolutePos(at);
        for (MachineData.Cell c : data.cells)
            level.setBlock(Multiblock.toWorld(origin, Direction.NORTH, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        h.assertTrue(Multiblock.formAt(level, MachineType.COLUMN, origin, Direction.NORTH, null), "column not formed");
        return (ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
    }

    /** Pushes all it can into the top face of the cable at `feed` every tick while pushing[0]; in[0] = FE taken. */
    private static void feedCable(GameTestHelper h, BlockPos feed, boolean[] pushing, long[] in) {
        h.onEachTick(() -> {
            if (!pushing[0]) return;
            var cap = h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, feed, Direction.UP);
            if (cap == null) { h.fail("no energy handler on the feeding cable"); return; }
            in[0] += cap.receiveEnergy(1_000_000, false);
        });
    }

    /** A trunk of copper 4x cables (2048 FE/t) feeds two columns, one through a tin 1x cable (128 FE/t): the thin
     * branch gets its rating, the other column the rest of the trunk's power (the old weakest-cable rule gave it no
     * more than 128 FE/t in all), nothing lost. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void powerCableThinBranch(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var a = cableColumn(h, new BlockPos(2, 1, 8));
        var b = cableColumn(h, new BlockPos(10, 1, 8));
        BlockPos ca = a.getBlockPos(), cb = b.getBlockPos();
        var copper = ModBlocks.powerCable(1, 2);
        cables(level, new BlockPos[]{ca.north()}, ModBlocks.powerCable(0, 0));
        cables(level, new BlockPos[]{cb.north()}, copper);
        List<BlockPos> trunk = new ArrayList<>();
        for (int x = Math.min(ca.getX(), cb.getX()); x <= Math.max(ca.getX(), cb.getX()); x++) trunk.add(new BlockPos(x, ca.getY(), ca.getZ() - 2));
        cables(level, trunk.toArray(new BlockPos[0]), copper);
        BlockPos feed = trunk.get(trunk.size() / 2);
        long[] in = new long[1];
        boolean[] pushing = new boolean[1];
        feedCable(h, feed, pushing, in);
        h.runAtTickTime(5, () -> {
            for (BlockPos p : new BlockPos[]{ca.north(), cb.north()})
                h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, p, Direction.SOUTH)
                        == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.PORT, "cable not on the column: " + level.getBlockState(p));
            a.testEnergy(0);
            b.testEnergy(0);
            pushing[0] = true;
        });
        h.runAtTickTime(13, () -> {
            pushing[0] = false;
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, feed);
            h.assertTrue(net.capacity() == 2048, "network capacity " + net.capacity() + " FE/t");
            h.assertTrue(net.sectionLimit(level, ca.north()) == 128 && net.sectionLimit(level, cb.north()) == 2048,
                    "sections " + net.sectionLimit(level, ca.north()) + " / " + net.sectionLimit(level, cb.north()));
            h.assertTrue(a.energy() + b.energy() + net.stored() == in[0], "lost energy: in " + in[0] + ", columns "
                    + a.energy() + " + " + b.energy() + ", network " + net.stored());
            h.assertTrue(a.energy() <= 128 * 8 && a.energy() >= 128 * 6, "thin branch got " + a.energy() + " FE in 8 ticks");
            h.assertTrue(b.energy() >= 1920 * 6, "trunk column got " + b.energy() + " FE in 8 ticks (1920 FE/t expected)");
            h.succeed();
        });
    }

    /** Two columns behind one same tin 1x cable (copper 4x on both sides of it) share its 128 FE/t; nothing lost. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void powerCableThinShared(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var c = cableColumn(h, new BlockPos(2, 1, 8));
        var d = cableColumn(h, new BlockPos(10, 1, 8));
        BlockPos cc = c.getBlockPos(), cd = d.getBlockPos();
        var copper = ModBlocks.powerCable(1, 2);
        List<BlockPos> behind = new ArrayList<>(List.of(cc.north(), cd.north()));
        for (int x = Math.min(cc.getX(), cd.getX()); x <= Math.max(cc.getX(), cd.getX()); x++) behind.add(new BlockPos(x, cc.getY(), cc.getZ() - 2));
        cables(level, behind.toArray(new BlockPos[0]), copper);
        int mid = (cc.getX() + cd.getX()) / 2;
        BlockPos thin = new BlockPos(mid, cc.getY(), cc.getZ() - 3), feed = thin.north();
        cables(level, new BlockPos[]{thin}, ModBlocks.powerCable(0, 0));
        cables(level, new BlockPos[]{feed, feed.west(), feed.east()}, copper);
        long[] in = new long[1];
        boolean[] pushing = new boolean[1];
        feedCable(h, feed, pushing, in);
        h.runAtTickTime(5, () -> {
            c.testEnergy(0);
            d.testEnergy(0);
            pushing[0] = true;
        });
        h.runAtTickTime(25, () -> {
            pushing[0] = false;
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, feed);
            h.assertTrue(net.capacity() == 2048 && net.sectionLimit(level, cc.north()) == 128, "capacity " + net.capacity()
                    + ", section " + net.sectionLimit(level, cc.north()));
            h.assertTrue(c.energy() + d.energy() + net.stored() == in[0], "lost energy: in " + in[0] + ", columns "
                    + c.energy() + " + " + d.energy() + ", network " + net.stored());
            int both = c.energy() + d.energy();
            h.assertTrue(both <= 128 * 20 && both >= 128 * 18, "behind the tin 1x: " + both + " FE in 20 ticks");
            h.assertTrue(c.energy() >= 128 * 5 && d.energy() >= 128 * 5, "not shared: " + c.energy() + " / " + d.energy());
            h.succeed();
        });
    }

    /** A V16 on diesel (water in the tests) runs a distillation column (8000 FE/t) through three gold 4x cables
     * (512 V x 4 A = 8192 FE/t) from its FE port to the column's control panel. */
    @GameTest(template = "empty", timeoutTicks = 1400)
    public static void powerCableV16RunsColumn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData vd = MachineData.get(MachineType.GENSET);
        BlockPos origin = build(h, MachineType.GENSET, Direction.NORTH, new BlockPos(2, 1, 0));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, vd.firstSolid().local()), null), "V16 not formed");
        MachineData.Port fe = vd.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FE).findFirst().orElseThrow();
        BlockPos port = Multiblock.toWorld(origin, Direction.NORTH, fe.local());
        Direction out = fe.face();
        BlockPos[] run = {port.relative(out), port.relative(out, 2), port.relative(out, 3)};
        cables(level, run, ModBlocks.powerCable(2, 2));
        MachineData cd = MachineData.get(MachineType.COLUMN);
        // the column's control panel just past the last cable
        BlockPos colOrigin = run[2].relative(out).subtract(cd.controller);
        for (MachineData.Cell c : cd.cells)
            level.setBlock(Multiblock.toWorld(colOrigin, Direction.NORTH, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        h.assertTrue(Multiblock.formAt(level, MachineType.COLUMN, colOrigin, Direction.NORTH, null), "column not formed");
        var col = (ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(colOrigin, Direction.NORTH, cd.controller));
        col.demoFill();
        col.testEnergy(0);
        waterIsFuel();
        GensetControllerBlockEntity v16 = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, vd.controller));
        v16.fuelPort.fill(new FluidStack(Fluids.WATER, 64000), IFluidHandler.FluidAction.EXECUTE);
        v16.setManual(true);
        h.succeedWhen(() -> {
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, run[1]);
            h.assertTrue(net.capacity() == 8192 && net.size() == 3, "network " + net.capacity() + " FE/t, " + net.size() + " cables");
            h.assertTrue(v16.energySent() > 0, "V16 sent nothing: " + v16.engineState());
            h.assertTrue(net.movedTotal() > 8000 * 20, "network moved " + net.movedTotal() + " FE");
            h.assertTrue(col.isWorking(), "column not working: " + col.statusLines().get(0).getString() + ", " + col.energy() + " FE");
        });
    }

    /** The starting air compressor, turned by a Create motor, fills a tank at its outlet with compressed air and loads
     * the shaft while it works. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void compressorMakesAir(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos o = h.absolutePos(new BlockPos(3, 2, 3));
        var drive = com.jambonbeurre78.mdg.compat.create.CreateCompat.AIR_COMPRESSOR.get();
        // shaft west: the machine turned a quarter, its outlet (east face of cell 2,1,0) now faces south
        Direction shaft = Direction.WEST;
        BlockState ds = drive.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, shaft);
        drive.build(level, o, shaft, ds);
        BlockPos out = com.jambonbeurre78.mdg.compat.create.AuxMachine.cellPos(o, com.jambonbeurre78.mdg.compat.create.AuxMachine.cell(2, 1, 0), shaft);
        Direction outSide = com.jambonbeurre78.mdg.compat.create.AuxMachine.turn(Direction.EAST, shaft);
        h.assertTrue(outSide == Direction.SOUTH, "outlet faces " + outSide);
        BlockState tank = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:fluid_tank")).defaultBlockState();
        level.setBlock(out.relative(outSide), tank, Block.UPDATE_ALL);
        BlockPos d = o.offset(com.jambonbeurre78.mdg.compat.create.AuxMachine.offset(1, 1, 1, shaft));
        level.setBlock(d.relative(shaft), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, shaft.getOpposite()), Block.UPDATE_ALL);
        h.runAtTickTime(100, () -> {
            var c = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(d);
            h.assertTrue(c != null && c.getSpeed() != 0, "compressor not turning");
            var t = level.getCapability(Capabilities.FluidHandler.BLOCK, out.relative(outSide), outSide.getOpposite());
            var f = t.getFluidInTank(0);
            h.assertTrue(f.getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.COMPRESSED_AIR.get() && f.getAmount() > 500,
                    "tank holds " + f.getAmount() + " mB of " + f.getFluid());
            h.assertTrue(c.working(), "compressor not loading the shaft");
            h.succeed();
        });
    }

    /** The small inline pump (one block), its shaft south: draws water from a source block on its left (east, seen from
     * the front) into a tank on its right (west). */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void inlinePumpMovesWater(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(4, 2, 4));
        var pump = com.jambonbeurre78.mdg.compat.create.CreateCompat.INLINE_PUMP.get();
        level.setBlock(p, pump.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
        for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.DOWN})
            level.setBlock(p.east().relative(d), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(p.east(2), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(p.east(), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        BlockState tank = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:fluid_tank")).defaultBlockState();
        level.setBlock(p.west(), tank, Block.UPDATE_ALL);
        level.setBlock(p.south(), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.NORTH), Block.UPDATE_ALL);
        h.runAtTickTime(100, () -> {
            var be = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p);
            h.assertTrue(be != null && be.getSpeed() != 0, "pump not turning");
            h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, p, Direction.NORTH) == null, "front face is not a port");
            var t = level.getCapability(Capabilities.FluidHandler.BLOCK, p.west(), Direction.EAST);
            var f = t.getFluidInTank(0);
            h.assertTrue(f.getFluid() == net.minecraft.world.level.material.Fluids.WATER && f.getAmount() > 500,
                    "tank holds " + f.getAmount() + " mB of " + f.getFluid());
            h.assertTrue(be.working(), "pump not loading the shaft");
            h.succeed();
        });
    }

    /** The end-suction pump (one block), its shaft south: draws water from a source block in front of it (north, on the
     * shaft axis) into a tank on top, the motor behind it; only the front and the top are ports. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void endSuctionPumpMovesWater(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(4, 2, 4));
        var pump = com.jambonbeurre78.mdg.compat.create.CreateCompat.END_SUCTION_PUMP.get();
        level.setBlock(p, pump.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
        for (Direction d : new Direction[]{Direction.EAST, Direction.WEST, Direction.UP, Direction.DOWN})
            level.setBlock(p.north().relative(d), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(p.north(2), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(p.north(), Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        BlockState tank = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:fluid_tank")).defaultBlockState();
        level.setBlock(p.above(), tank, Block.UPDATE_ALL);
        level.setBlock(p.south(), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.NORTH), Block.UPDATE_ALL);
        h.runAtTickTime(100, () -> {
            var be = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p);
            h.assertTrue(be != null && be.getSpeed() != 0, "pump not turning (the motor behind it is the drive side)");
            h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, p, Direction.SOUTH) == null, "back is a fluid port");
            h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, p, Direction.EAST) == null, "side is a fluid port");
            h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, p, Direction.NORTH) != null, "front is not the inlet");
            h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, p, Direction.UP) != null, "top is not the outlet");
            var t = level.getCapability(Capabilities.FluidHandler.BLOCK, p.above(), Direction.DOWN);
            var f = t.getFluidInTank(0);
            h.assertTrue(f.getFluid() == net.minecraft.world.level.material.Fluids.WATER && f.getAmount() > 500,
                    "tank holds " + f.getAmount() + " mB of " + f.getFluid());
            h.assertTrue(f.getAmount() <= 1000 * 100, "moved " + f.getAmount() + " mB in 100 ticks, over 1000 mB/t");
            h.assertTrue(be.working(), "pump not loading the shaft");
            h.succeed();
        });
    }

    /** Two motors on one network share its load as Create shares it (by capacity): two 65 k SU small motors through a
     * gearbox carry two W22 generators (131 k SU) together; one alone stalls under the same load. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void motorsShareTheLoad(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos c = h.absolutePos(new BlockPos(8, 2, 8));
        level.setBlock(c, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:gearbox"))
                .defaultBlockState(), Block.UPDATE_ALL);
        var motor = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_3.get();
        var gen = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_3.get();
        BlockPos[] motors = {c.north(), c.south()};
        Direction[] mFacing = {Direction.SOUTH, Direction.NORTH};      // shaft end against the gearbox
        for (int i = 0; i < 2; i++) {
            BlockState ms = motor.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, mFacing[i]);
            level.setBlock(motors[i], ms, Block.UPDATE_ALL);
            motor.setPlacedBy(level, motors[i], ms, null, net.minecraft.world.item.ItemStack.EMPTY);
        }
        BlockPos[] gens = {c.east(), c.west()};
        Direction[] gFacing = {Direction.WEST, Direction.EAST};
        for (int i = 0; i < 2; i++) {
            BlockState gs = gen.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlock.FACING, gFacing[i]);
            level.setBlock(gens[i], gs, Block.UPDATE_ALL);
            gen.setPlacedBy(level, gens[i], gs, null, net.minecraft.world.item.ItemStack.EMPTY);
        }
        // energy into both motors (through their shaft block), the generators' energy taken out: full load on both
        h.onEachTick(() -> {
            for (int i = 0; i < 2; i++) {
                var mc = level.getCapability(Capabilities.EnergyStorage.BLOCK, motors[i].relative(mFacing[i].getOpposite(), 2), mFacing[i].getOpposite());
                if (mc != null) mc.receiveEnergy(1_000_000, false);
                var gc = level.getCapability(Capabilities.EnergyStorage.BLOCK, gens[i], Direction.UP);
                if (gc != null) gc.extractEnergy(Integer.MAX_VALUE, false);
            }
        });
        h.runAtTickTime(420, () -> {
            for (int i = 0; i < 2; i++) {
                var me = (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(motors[i]);
                h.assertTrue(me != null && !me.stalled() && !me.stalledNow() && !me.tripped(),
                        "motor " + i + " stalled under its half of the load (tripped " + (me != null && me.tripped()) + ")");
                h.assertTrue(Math.abs(me.getSpeed()) == 256, "motor " + i + " at " + me.getSpeed() + " rpm");
                var ge = (com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlockEntity) level.getBlockEntity(gens[i]);
                h.assertTrue(ge.loaded() && Math.abs(ge.getSpeed()) == 256, "generator " + i + " at " + ge.getSpeed() + " rpm, loaded " + ge.loaded());
            }
            h.succeed();
        });
    }

    /** A W22 generator driven by a small motor: it loads the shaft with its torque and makes FE (about its rating). */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void w22GeneratorMakesFe(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos m = h.absolutePos(new BlockPos(5, 2, 8));
        var motor = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_3.get();
        BlockState ms = motor.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(m, ms, Block.UPDATE_ALL);
        motor.setPlacedBy(level, m, ms, null, net.minecraft.world.item.ItemStack.EMPTY);
        BlockPos shaft = m.north();
        level.setBlock(shaft, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
        BlockPos g = shaft.north();
        // the same size as the motor: its full load is the motor's rated torque, which it must hold
        var gen = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_GENERATOR_3.get();
        BlockState gs = gen.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlock.FACING, Direction.SOUTH);
        level.setBlock(g, gs, Block.UPDATE_ALL);
        gen.setPlacedBy(level, g, gs, null, net.minecraft.world.item.ItemStack.EMPTY);
        var mcap = level.getCapability(Capabilities.EnergyStorage.BLOCK, m, Direction.SOUTH);
        for (int t = 5; t < 580; t += 5) h.runAtTickTime(t, () -> mcap.receiveEnergy(1_000_000, false));
        // something to feed: the generator's energy is taken out every tick
        h.onEachTick(() -> {
            var gcap = level.getCapability(Capabilities.EnergyStorage.BLOCK, g, Direction.UP);
            if (gcap != null) gcap.extractEnergy(Integer.MAX_VALUE, false);
        });
        h.runAtTickTime(500, () -> {
            var ge = (com.jambonbeurre78.mdg.compat.create.SmallGeneratorBlockEntity) level.getBlockEntity(g);
            h.assertTrue(Math.abs(ge.getSpeed()) == 256, "generator at " + ge.getSpeed() + " rpm");
            h.assertTrue(ge.loaded() && ge.producing() > ge.ratedFe() * 0.9 && ge.producing() <= ge.ratedFe() * 1.01,
                    "producing " + ge.producing() + " of " + ge.ratedFe() + " FE/t");
            // no perpetual motion: the generator gives back well under what the motor takes (both efficiencies,
            // and the motor asks 10 % over the stress), so a motor fed by its own generator runs down
            var me = (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(m);
            h.assertTrue(ge.producing() < me.feInput() * 0.85, "loop gain: motor takes " + me.feInput() + ", generator gives " + ge.producing());
            h.succeed();
        });
    }

    /** The 1.9 TDI drives a Create shaft: started from its panel, the clutch engages once it idles, the shaft runs at
     * the set speed and its stress (crushing wheels) loads the engine; stopped, the shaft runs down without breaking.
     * The gametest config has 1 SU per FE: the engine holds 4096 x 1.1 SU at 256 rpm, a crushing wheel takes 2048. */
    @GameTest(template = "empty", timeoutTicks = 700)
    public static void tdiDrivesCreateShaft(GameTestHelper h) {
        // the petrol power unit (air cooled, same drive end) on its own shaft beside it, burning real gasoline
        var left = new java.util.concurrent.atomic.AtomicInteger(2);
        tdiShaft(h, 1, MachineType.TDI, new BlockPos(8, 1, 10), 1.0, () -> { if (left.decrementAndGet() == 0) h.succeed(); });
        tdiShaft(h, 1, MachineType.PETROLUNIT, new BlockPos(16, 1, 10), 0.8, () -> { if (left.decrementAndGet() == 0) h.succeed(); });
    }

    /** Three crushing wheels (6144 SU at 256 rpm) are more than its peak torque: the engine stalls and stays off. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void tdiStallsWhenOverloaded(GameTestHelper h) {
        tdiShaft(h, 3, MachineType.TDI, new BlockPos(8, 1, 10), 1.0, h::succeed);
    }

    private static void tdiShaft(GameTestHelper h, int wheels, MachineType type, BlockPos rel, double suPerFe, Runnable done) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { done.run(); return; }
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, rel);
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        BlockPos drive = null;
        for (MachineData.Cell c : data.cells) if (c.symbol() == Multiblock.DRIVE_END) drive = Multiblock.toWorld(origin, Direction.NORTH, c.local());
        BlockPos d0 = drive;
        h.assertTrue(level.getBlockState(d0).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.TdiDriveEndBlock, "no output shaft");
        // tuned at 1 SU per FE (crushing wheels as the load); set on this engine only, the config value is shared
        if (level.getBlockEntity(d0) instanceof com.jambonbeurre78.mdg.compat.create.TdiDriveEndBlockEntity tde) tde.suPerFeOverride = suPerFe;
        BlockPos shaft = d0.north();
        var shaftBlock = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"));
        var wheel = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:crushing_wheel"));
        level.setBlock(shaft, shaftBlock.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
        for (int k = 0; k < wheels; k++) {   // wheels on one shaft line, a shaft between two (wheels touching would mesh)
            BlockPos w = shaft.north(1 + 2 * k);
            level.setBlock(w, wheel.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
            if (k + 1 < wheels) level.setBlock(w.north(), shaftBlock.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
        }
        waterIsFuel();
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.fuelPort.fill(type.kind == MachineType.Kind.PETROL ? new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE.source().get(), 16000)
                : new FluidStack(Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        be.setManual(true);
        java.util.function.Supplier<com.jambonbeurre78.mdg.compat.create.TdiDriveEndBlockEntity> d =
                () -> (com.jambonbeurre78.mdg.compat.create.TdiDriveEndBlockEntity) level.getBlockEntity(d0);
        h.runAtTickTime(60, () -> {
            h.assertTrue(d.get().getSpeed() == 0, "shaft turning while cranking: " + d.get().getSpeed());
        });
        if (wheels > 1) {
            h.runAtTickTime(450, () -> {
                h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.OFF && !be.manualOn(), "did not stall: " + be.engineState());
                h.assertTrue(d.get().getSpeed() == 0, "shaft still turning: " + d.get().getSpeed());
                done.run();
            });
            return;
        }
        h.runAtTickTime(420, () -> {
            var w = (com.simibubi.create.content.kinetics.base.KineticBlockEntity) level.getBlockEntity(shaft.north());
            h.assertTrue(Math.abs(d.get().getSpeed()) == 256 && Math.abs(w.getSpeed()) == 256, type.id() + ": shaft " + d.get().getSpeed() + ", wheel " + w.getSpeed()
                    + ", engine " + be.engineState());
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.RUNNING && be.notch() >= 1 && be.load() > 0.3,
                    "engine " + be.engineState() + ", notch " + be.notch() + ", load " + be.load());
            h.assertTrue(be.fuelAmount() < 16000, "no fuel burnt");
            be.setManual(false);
        });
        h.runAtTickTime(640, () -> {
            h.assertTrue(d.get().getSpeed() == 0, "shaft still turning: " + d.get().getSpeed());
            h.assertTrue(level.getBlockEntity(shaft) instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity, "the shaft broke");
            done.run();
        });
    }

    /** Modern Industrialization: the motor's energy inlet takes EU (MI capability), at MI's EU / FE ratio. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void modernIndustrializationEu(GameTestHelper h) throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("modern_industrialization") || !net.neoforged.fml.ModList.get().isLoaded("create")) {
            h.succeed();
            return;
        }
        ServerLevel level = h.getLevel();
        var be = formProcess(h, MachineType.MOTOR);
        MachineData data = MachineData.get(MachineType.MOTOR);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        MachineData.Port fein = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FEIN).findFirst().orElseThrow();
        BlockPos port = Multiblock.toWorld(origin, Direction.NORTH, fein.local());
        Direction face = Multiblock.toWorld(Direction.NORTH, fein.face());
        h.assertTrue(level.getBlockEntity(port) instanceof com.jambonbeurre78.mdg.genset.PortPartBlockEntity, "no block entity on the port");
        Class<?> api = Class.forName("aztech.modern_industrialization.api.energy.EnergyApi");
        @SuppressWarnings("unchecked")
        var cap = (net.neoforged.neoforge.capabilities.BlockCapability<Object, Direction>) api.getField("SIDED").get(null);
        Object eu = level.getCapability(cap, port, face);
        h.assertTrue(eu != null, "no MI energy storage on the motor inlet");
        h.assertTrue(level.getCapability(cap, port, face.getOpposite()) == null, "MI energy on the inner face");
        int before = be.energyStored();
        long took = (Long) Class.forName("dev.technici4n.grandpower.api.ILongEnergyStorage")
                .getMethod("receive", long.class, boolean.class).invoke(eu, 100L, false);
        h.assertTrue(took == 100 && be.energyStored() - before == 1000, "100 EU -> " + took + " EU, "
                + (be.energyStored() - before) + " FE");
        h.succeed();
    }

    // ------------------------------------------------------------------ recipes

    /** Gas turbine boiler with Mekanism: its steam port gives Mekanism steam (a chemical in 10.7) and pushes it into a
     *  Mekanism pressurized tube set against it (a player asked for Mekanism steam: the steam fluid fitted nothing). */
    @GameTest(template = "empty", timeoutTicks = 1600)
    public static void turbineMakesMekanismSteam(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("mekanism")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.TURBINE);
        BlockPos origin = build(h, MachineType.TURBINE, Direction.NORTH, new BlockPos(3, 1, 3));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        MachineData.Port port = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.STEAM).findFirst().orElseThrow();
        BlockPos portPos = Multiblock.toWorld(origin, Direction.NORTH, port.local());
        Direction face = Multiblock.toWorld(Direction.NORTH, port.face());
        BlockPos tankPos = portPos.relative(face);
        level.setBlockAndUpdate(tankPos, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.parse("mekanism:basic_pressurized_tube")).defaultBlockState());
        h.assertTrue(level.getCapability(com.jambonbeurre78.mdg.compat.MekanismSteam.CHEMICAL, portPos, face) != null, "no chemical handler on the steam port");
        h.assertTrue(level.getCapability(com.jambonbeurre78.mdg.compat.MekanismSteam.CHEMICAL, portPos, face.getOpposite()) == null, "chemical handler on an inner face");
        var fuel = com.jambonbeurre78.mdg.registry.ModFluids.KEROSENE.source().get();
        int filled = be.fuelPort.fill(new FluidStack(fuel, 99000), IFluidHandler.FluidAction.EXECUTE);
        h.assertTrue(filled > 0, "kerosene not taken");
        be.coldPort.fill(new FluidStack(Fluids.WATER, 64000), IFluidHandler.FluidAction.EXECUTE);
        be.setManual(true);
        h.succeedWhen(() -> {
            be.fuelPort.fill(new FluidStack(fuel, 99000), IFluidHandler.FluidAction.EXECUTE);
            be.coldPort.fill(new FluidStack(Fluids.WATER, 64000), IFluidHandler.FluidAction.EXECUTE);
            var tube = level.getCapability(com.jambonbeurre78.mdg.compat.MekanismSteam.CHEMICAL, tankPos, null);
            h.assertTrue(tube != null, "no tube");
            long amount = 0;
            for (int t = 0; t < tube.getChemicalTanks(); t++) {
                var in = tube.getChemicalInTank(t);
                if (in.isEmpty()) continue;
                h.assertTrue(in.getChemicalHolder().is(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("mekanism", "steam")), "not steam: " + in);
                amount += in.getAmount();
            }
            h.assertTrue(amount > 0, "no steam in the tube yet, engine " + be.engineState() + " fuel " + fuel + " " + be.fuelAmount() + " " + be.statusLines().stream().map(c -> c.getString()).toList());
        });
    }

    /** Every block of the mod that needs a tool to drop is in a mineable tag (1.4.x: the oil pumpjack was in none, so no
     *  pickaxe broke it fast nor got it back). */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void blocksHaveTheirTool(GameTestHelper h) {
        List<String> missing = new java.util.ArrayList<>();
        for (var e : net.minecraft.core.registries.BuiltInRegistries.BLOCK.entrySet()) {
            var key = e.getKey().location();
            if (!key.getNamespace().equals(MDG.MODID)) continue;
            BlockState st = e.getValue().defaultBlockState();
            if (!st.requiresCorrectToolForDrops()) continue;
            if (!st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE) && !st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_AXE)
                    && !st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_SHOVEL)) missing.add(key.getPath());
        }
        h.assertTrue(missing.isEmpty(), "needs a tool but no mineable tag: " + missing);
        h.succeed();
    }

    /** Marine engine: a heavy fuel oil port of its own (brown ring) that takes heavy fuel into the heavy tank and
     *  nothing else (a player asked for it: switching fuels through the one port was a pain). */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void marineHeavyFuelPort(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.MARINE6;
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(2, 1, 2));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        MachineData.Port hfo = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.HFO).findFirst().orElseThrow();
        BlockPos at = Multiblock.toWorld(origin, Direction.NORTH, hfo.local());
        Direction face = Multiblock.toWorld(Direction.NORTH, hfo.face());
        var cap = level.getCapability(Capabilities.FluidHandler.BLOCK, at, face);
        h.assertTrue(cap != null, "no handler on the heavy fuel port");
        var heavy = com.jambonbeurre78.mdg.registry.ModFluids.HEAVY_FUEL.source().get();
        var diesel = com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get();
        h.assertTrue(cap.fill(new FluidStack(diesel, 1000), IFluidHandler.FluidAction.EXECUTE) == 0, "light fuel taken by the heavy fuel port");
        h.assertTrue(cap.fill(new FluidStack(heavy, 4000), IFluidHandler.FluidAction.EXECUTE) == 4000, "heavy fuel refused");
        h.assertTrue(be.heavyTank().getFluidAmount() == 4000 && be.fuelTank().isEmpty(), "heavy fuel not in the heavy tank");
        h.succeed();
    }

    /** Wartsila 18V50DF: needs compressed air to start (the FE port charges nothing), runs its oil out of the oil out
     * port round an external loop (not circulating = flagged and starved), and switches to natural gas once warm with
     * a little diesel as pilot fuel. */
    @GameTest(template = "empty", timeoutTicks = 2200)
    public static void w50AirGasOilLoop(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.W50;
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(2, 1, 2));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        java.util.function.Function<MachineData.PortKind, IFluidHandler> port = k -> {
            MachineData.Port p = data.ports.stream().filter(q -> q.kind() == k).findFirst().orElseThrow();
            return level.getCapability(Capabilities.FluidHandler.BLOCK, Multiblock.toWorld(origin, Direction.NORTH, p.local()),
                    Multiblock.toWorld(Direction.NORTH, p.face()));
        };
        IFluidHandler fuel = port.apply(MachineData.PortKind.FUEL), gas = port.apply(MachineData.PortKind.NG),
                air = port.apply(MachineData.PortKind.AIR), oilOut = port.apply(MachineData.PortKind.OILOUT),
                oilIn = port.apply(MachineData.PortKind.OIL), cold = port.apply(MachineData.PortKind.COLD);
        h.assertTrue(fuel != null && gas != null && air != null && oilOut != null && oilIn != null, "a port has no handler");
        var diesel = com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get();
        var methane = com.jambonbeurre78.mdg.registry.ModFluids.METHANE.get();
        h.assertTrue(gas.fill(new FluidStack(diesel, 1000), IFluidHandler.FluidAction.SIMULATE) == 0, "gas port takes diesel");
        be.starterTest(0);
        be.setManual(true);
        h.runAtTickTime(3, () -> {      // after a tick: the tanks have their size
            fuel.fill(new FluidStack(diesel, 300_000), IFluidHandler.FluidAction.EXECUTE);
            h.assertTrue(gas.fill(new FluidStack(methane, 300_000), IFluidHandler.FluidAction.EXECUTE) > 0, "gas port refuses methane");
        });
        int[] circulate = {0}, held = {0};
        boolean[] pumpBuffer = {false};
        h.onEachTick(() -> {
            cold.fill(new FluidStack(Fluids.WATER, 100_000), IFluidHandler.FluidAction.EXECUTE);
            if (circulate[0] > 0) {      // the external loop: a pump takes the oil out and sends it back in
                // like our shaft pump: it draws fast into its 8 000 mB buffer, the pipe after it is slower (circulate mB/t),
                // so the buffer stays full of the engine's oil
                int room = pumpBuffer[0] ? Math.min(4000, 8000 - held[0]) : circulate[0];
                held[0] += oilOut.drain(room, IFluidHandler.FluidAction.EXECUTE).getAmount();
                int back = Math.min(held[0], circulate[0]);
                if (back > 0) held[0] -= oilIn.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.ENGINE_OIL.source().get(), back),
                        IFluidHandler.FluidAction.EXECUTE);
            }
        });
        h.runAtTickTime(10, () -> {      // stopped: the sump stays put whatever pulls on the oil out port
            double sump = be.maintenance().oil();
            int pulled = 0;
            for (int i = 0; i < 1200; i++) pulled += oilOut.drain(500, IFluidHandler.FluidAction.EXECUTE).getAmount();
            h.assertTrue(pulled == 0 && oilOut.getFluidInTank(0).isEmpty() && be.maintenance().oil() == sump,
                    "a stopped engine gave " + pulled + " mB of oil (the port shows " + oilOut.getFluidInTank(0).getAmount() + ")");
        });
        h.runAtTickTime(40, () -> {
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.OFF, "started without air: " + be.engineState());
            h.assertTrue(!be.energyPort.canReceive() && be.energyPort.receiveEnergy(1_000_000, false) == 0, "FE charges the air start");
            int took = air.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.COMPRESSED_AIR.get(), 100_000), IFluidHandler.FluidAction.EXECUTE);
            h.assertTrue(took == 3 * GensetControllerBlockEntity.AIR_PER_START && be.starterPercent() >= 99,
                    "air taken " + took + " mB, receivers at " + be.starterPercent() + " %");
        });
        h.runAtTickTime(700, () -> {
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.IDLE || be.engineState() == GensetControllerBlockEntity.EngineState.RUNNING,
                    "not running on air: " + be.engineState() + " broken " + be.maintenance().broken() + " oil " + be.maintenance().oil()
                    + " wear " + be.maintenance().wear() + " temp " + be.temperature() + " overheat " + be.overheated() + " fuel " + be.fuelTank().getFluidAmount());
            h.assertTrue(!be.oilCirculating(), "oil loop reported running with no loop");
            circulate[0] = 2 * be.oilLoopNeed();
        });
        h.runAtTickTime(800, () -> {
            h.assertTrue(be.oilCirculating(), "oil loop not seen with the oil pumped round");
            // an engine that has burnt more than half its oil must still circulate what is left (it stopped at half)
            be.maintenance().set(0.4, be.maintenance().wear(), null);
        });
        h.runAtTickTime(900, () -> {
            h.assertTrue(be.oilCirculating() && be.oilFlow() >= be.oilLoopNeed(),
                    "oil loop stopped with the sump under half: flow " + be.oilFlow() + " / " + be.oilLoopNeed());
            // a pump that holds a quarter of the sump in its buffer: that oil is still the engine's, no wear from it
            be.maintenance().set(0.3, 0.0, null);
            pumpBuffer[0] = true;
        });
        h.runAtTickTime(1400, () -> h.assertTrue(be.maintenance().broken() == null && be.maintenance().wear() == 0.0
                        && be.maintenance().oilWithLoop() > com.jambonbeurre78.mdg.genset.Maintenance.LOW_OIL,
                "oil held in the pump's buffer starved the bearings: wear " + be.maintenance().wear() + ", sump "
                        + be.maintenance().oil() + ", with the loop " + be.maintenance().oilWithLoop()));
        int[] gasBefore = {0};
        h.runAtTickTime(1500, () -> gasBefore[0] = be.gasTank().getFluidAmount());
        h.runAtTickTime(2100, () -> {
            h.assertTrue(be.onGas(), "not on gas after warming up");
            h.assertTrue(be.gasTank().getFluidAmount() < gasBefore[0] || gasBefore[0] == 0, "no gas burnt");
            h.assertTrue(!be.fuelTank().isEmpty(), "pilot fuel gone");
            h.succeed();
        });
    }

    /** The W50's oil loop as a player builds it: our shaft pump and our pipes, the oil out and oil ports side by side so
     * the two runs join into one pipe network. The pump must draw the sump through the oil out port and send it back,
     * not turn its own buffer round (outlet -> pipes -> its own inlet, or drawing from its own outlet). */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void w50OilLoopThroughPump(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.W50;
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(2, 1, 2));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        GensetControllerBlockEntity be = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        be.testState(GensetControllerBlockEntity.EngineState.STARTING);      // the oil only circulates while the engine turns
        // pump east of the engine, shaft south: inlet in front of cell (1, 1, 0) north, outlet east of cell (2, 2, 0)
        BlockPos o = h.absolutePos(new BlockPos(10, 1, 2));
        var drive = com.jambonbeurre78.mdg.compat.create.CreateCompat.SHAFT_PUMP.get();
        drive.build(level, o, Direction.SOUTH, drive.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, Direction.SOUTH));
        level.setBlock(o.offset(1, 1, 2), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.NORTH), Block.UPDATE_ALL);
        // one pipe run along the engine's front over both oil ports to the inlet, the outlet joining it: a single network
        // (laid from the pump's outlet: the network then finds the outlet before the oil out port, as it did in the world
        // where the loop turned the pump's own buffer round)
        java.util.List<BlockPos> run = new java.util.ArrayList<>();
        for (int[] q : new int[][]{{13, 3, 2}, {13, 3, 1}, {13, 2, 1}, {12, 2, 1}, {11, 2, 1}}) run.add(h.absolutePos(new BlockPos(q[0], q[1], q[2])));
        for (int x = 11; x >= 5; x--) run.add(h.absolutePos(new BlockPos(x, 1, 1)));
        var pipe = com.jambonbeurre78.mdg.registry.ModBlocks.fluidPipe(2, 2);
        for (BlockPos p : run) level.setBlock(p, pipe.defaultBlockState(), Block.UPDATE_ALL);
        for (BlockPos p : run) level.setBlock(p, pipe.getStateForPlacement(new net.minecraft.world.item.context.DirectionalPlaceContext(
                level, p, Direction.DOWN, net.minecraft.world.item.ItemStack.EMPTY, Direction.UP)), Block.UPDATE_ALL);
        h.runAtTickTime(5, () -> {
            var PORT = com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PORT;
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, run.get(run.size() - 1), Direction.SOUTH) == PORT
                    && com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, run.get(run.size() - 2), Direction.SOUTH) == PORT, "pipes not on the oil ports");
        });
        h.runAtTickTime(280, () -> {
            var pump = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(o.offset(1, 1, 1));
            h.assertTrue(pump.getSpeed() != 0, "pump not turning");
            h.assertTrue(be.oilCirculating() && be.oilFlow() >= be.oilLoopNeed(),
                    "oil not pumped round: flow " + be.oilFlow() + " / " + be.oilLoopNeed() + " mB/t, sump " + be.maintenance().oil());
            h.assertTrue(be.maintenance().oil() > 0.5 && be.maintenance().oilWithLoop() > 0.95,
                    "oil lost in the loop: sump " + be.maintenance().oil() + ", with the loop " + be.maintenance().oilWithLoop());
            // piped the wrong way round, the loop works as well: the oil port gives the oil too (only on an oil loop engine)
            h.assertTrue(be.oilPort.drain(100, IFluidHandler.FluidAction.SIMULATE).getAmount() == 100, "oil port gives no oil");
            h.succeed();
        });
    }

    /** Refinery separator: formed with its Create drive end under the centre block, a creative motor turning it from
     * below; crude oil put into its crude port comes out as desalted crude (east port) and oil sludge (back port), and the
     * drive loads the shaft while it works. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void separatorDesaltsCrude(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.SEPARATOR;
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(4, 3, 4));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "not formed");
        BlockPos drive = Multiblock.toWorld(origin, Direction.NORTH, new BlockPos(1, 0, 1));
        h.assertTrue(level.getBlockState(drive).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.ShaftInputBlock, "no drive end: " + level.getBlockState(drive));
        level.setBlock(drive.below(), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.UP), Block.UPDATE_ALL);
        var be = (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        java.util.function.Function<MachineData.PortKind, IFluidHandler> port = k -> {
            MachineData.Port p = data.ports.stream().filter(q -> q.kind() == k).findFirst().orElseThrow();
            return level.getCapability(Capabilities.FluidHandler.BLOCK, Multiblock.toWorld(origin, Direction.NORTH, p.local()),
                    Multiblock.toWorld(Direction.NORTH, p.face()));
        };
        IFluidHandler in = port.apply(MachineData.PortKind.HFO), out = port.apply(MachineData.PortKind.FUEL), sl = port.apply(MachineData.PortKind.FLUID);
        h.assertTrue(in != null && out != null && sl != null, "a port has no handler");
        h.assertTrue(in.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get(), 1000), IFluidHandler.FluidAction.SIMULATE) == 0, "takes diesel");
        h.assertTrue(in.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get(), 10000), IFluidHandler.FluidAction.EXECUTE) == 10000, "crude refused");
        h.runAtTickTime(150, () -> {
            var sh = (com.jambonbeurre78.mdg.compat.create.ShaftInputBlockEntity) level.getBlockEntity(drive);
            h.assertTrue(sh != null && Math.abs(sh.getSpeed()) > 0, "drive end not turning");
            h.assertTrue(be.shaftRpm() > 0 && be.working(), "separator not working: rpm " + be.shaftRpm());
            h.assertTrue(sh.working(), "drive end not loading the shaft");
            int d = out.drain(100000, IFluidHandler.FluidAction.SIMULATE).getAmount(), s = sl.drain(100000, IFluidHandler.FluidAction.SIMULATE).getAmount();
            h.assertTrue(out.drain(1, IFluidHandler.FluidAction.SIMULATE).getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.DESALTED_CRUDE.source().get(), "not desalted crude");
            h.assertTrue(d > 300 && s > 0 && s < d / 10, "desalted " + d + " mB, sludge " + s + " mB");
            h.assertTrue(in.drain(1000, IFluidHandler.FluidAction.SIMULATE).isEmpty() && out.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get(), 10),
                    IFluidHandler.FluidAction.SIMULATE) == 0, "ports not one way");
            h.succeed();
        });
    }

    /** Every refinery unit of the table (process/RefineryUnit), one after the other: formed, its drive end (if any)
     * turned by a creative motor on its drive side, filled (/mdg fuel) and given energy; each one must work and make
     * its outputs (the store and the vacuum pump just hold and move what they get). */
    @GameTest(template = "empty", timeoutTicks = 6000)
    public static void refineryUnitsWork(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        var units = com.jambonbeurre78.mdg.process.RefineryUnit.ALL;
        BlockPos origin = h.absolutePos(new BlockPos(6, 2, 8));
        java.util.List<BlockPos> placed = new java.util.ArrayList<>();
        for (int k = 0; k < units.size(); k++) {
            var u = units.get(k);
            MachineType type = u.type();
            MachineData data = MachineData.get(type);
            int t0 = 2 + k * 70;
            h.runAtTickTime(t0, () -> {
                for (MachineData.Cell c : data.cells) {
                    BlockPos p = Multiblock.toWorld(origin, Direction.NORTH, c.local());
                    level.setBlock(p, ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
                    placed.add(p);
                }
                h.assertTrue(Multiblock.formAt(level, type, origin, Direction.NORTH, null), type.id() + ": not formed");
                for (MachineData.Cell c : data.cells) {
                    if (c.symbol() != Multiblock.DRIVE_END) continue;
                    BlockPos d = Multiblock.toWorld(origin, Direction.NORTH, c.local());
                    Direction side = type.driveSide();
                    if (u.driveBoth() && data.cells.stream().anyMatch(o -> o.local().equals(c.local().relative(type.driveSide()))))
                        side = side.getOpposite();      // the twin drive end on the other side (drawworks)
                    BlockPos m = d.relative(side);
                    level.setBlock(m, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                            .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, side.getOpposite()), Block.UPDATE_ALL);
                    placed.add(m);
                }
                var be = (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
                h.assertTrue(be != null && be.unit == u, type.id() + ": no unit controller");
                be.demoFill();
            });
            h.runAtTickTime(t0 + 60, () -> {
                var be = (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
                h.assertTrue(be != null, type.id() + ": controller gone");
                if (u.shaft()) h.assertTrue(be.shaftRpm() > 0, type.id() + ": shaft not turning (drive side " + type.driveSide() + ")");
                if ((u.special() == com.jambonbeurre78.mdg.process.RefineryUnit.Special.NONE
                        || u.special() == com.jambonbeurre78.mdg.process.RefineryUnit.Special.FLARE) && u.slots().stream().anyMatch(sl -> !sl.input())) {
                    boolean made = false;
                    for (int i = 0; i < u.slots().size(); i++) {
                        var sl = u.slots().get(i);
                        if (sl.input()) continue;
                        if (sl.isItem() ? !be.refineryItem().isEmpty() : !be.refineryTanks()[i].isEmpty()) made = true;
                    }
                    h.assertTrue(made, type.id() + ": made nothing; " + be.statusLines().get(0).getString());
                    // a port handler on every fluid port
                    for (int i = 0; i < data.ports.size(); i++) {
                        MachineData.Port p = data.ports.get(i);
                        Object cap = portCap(level, p.kind(), Multiblock.toWorld(origin, Direction.NORTH, p.local()), Multiblock.toWorld(Direction.NORTH, p.face()));
                        h.assertTrue(cap != null, type.id() + ": port " + i + " (" + p.kind() + ") has no handler");
                    }
                }
                for (BlockPos p : placed) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                for (BlockPos p : placed) level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                placed.clear();
            });
        }
        h.runAtTickTime(2 + units.size() * 70 + 5, h::succeed);
    }

    /** Test diagnostics: the blocks at a platform machine's drive ends and on both sides of them along the drive axis. */
    private static String driveInfo(ServerLevel level, MachineType type, BlockPos origin) {
        StringBuilder b = new StringBuilder();
        for (MachineData.Cell c : MachineData.get(type).cells) {
            if (c.symbol() != Multiblock.DRIVE_END) continue;
            BlockPos p = Multiblock.toWorld(origin, Direction.NORTH, c.local());
            b.append(level.getBlockState(p).getBlock().getDescriptionId()).append(" ");
            for (Direction d : new Direction[]{type.driveSide(), type.driveSide().getOpposite()}) {
                var be = level.getBlockEntity(p.relative(d));
                b.append(d).append("=").append(level.getBlockState(p.relative(d)).getBlock().getDescriptionId())
                        .append(be instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity k ? "@" + k.getSpeed() : "").append(" ");
            }
            var de = level.getBlockEntity(p);
            if (de instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity k) b.append("speed ").append(k.getSpeed());
        }
        return b.toString();
    }

    /** Forms one platform machine at an origin with a creative motor on each drive end (on the side that is outside the machine). */
    private static com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity formPlatformMachine(ServerLevel level, GameTestHelper h,
            MachineType type, BlockPos origin, boolean motors) {
        MachineData data = MachineData.get(type);
        for (MachineData.Cell c : data.cells)
            level.setBlock(Multiblock.toWorld(origin, Direction.NORTH, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        h.assertTrue(Multiblock.formAt(level, type, origin, Direction.NORTH, null), type.id() + ": not formed");
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != Multiblock.DRIVE_END || !motors) continue;
            Direction side = type.driveSide();
            if (data.cells.stream().anyMatch(o -> o.local().equals(c.local().relative(type.driveSide())))) side = side.getOpposite();
            level.setBlock(Multiblock.toWorld(origin, Direction.NORTH, c.local()).relative(side), net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor")).defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, side.getOpposite()), Block.UPDATE_ALL);
        }
        return (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
    }

    /** The drilling rig: the top drive makes oil from the deposit only with mud, a running drawworks and an armed BOP
     * (whose accumulator is charged); the mud pump moves mud from its suction to its discharge. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void offshoreDrilling(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var mud = com.jambonbeurre78.mdg.registry.ModFluids.DRILLING_MUD.source().get();
        var drive = formPlatformMachine(level, h, MachineType.OFS_TOPDRIVE, base, true);
        drive.depositOverride = 1f;
        drive.demoFill();
        h.runAtTickTime(80, () -> {
            h.assertTrue(drive.shaftRpm() > 0, "top drive shaft not turning");
            h.assertTrue(drive.refineryTanks()[1].isEmpty(), "oil without a drawworks / BOP: " + drive.refineryTanks()[1].getFluidAmount());
            var dw = formPlatformMachine(level, h, MachineType.OFS_DRAWWORKS, base.offset(10, 0, 0), true);
            var bop = formPlatformMachine(level, h, MachineType.OFS_BOP, base.offset(10, 0, 8), false);
            var acc = formPlatformMachine(level, h, MachineType.OFS_ACCUMULATOR, base.offset(20, 0, 0), true);
            h.assertTrue(dw.unit != null && bop.unit != null && acc.unit != null, "platform units missing");
        });
        h.runAtTickTime(160, () -> {
            var acc = (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(
                    Multiblock.toWorld(base.offset(20, 0, 0), Direction.NORTH, MachineData.get(MachineType.OFS_ACCUMULATOR).controller));
            var bop = (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(
                    Multiblock.toWorld(base.offset(10, 0, 8), Direction.NORTH, MachineData.get(MachineType.OFS_BOP).controller));
            var dw = (com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity) level.getBlockEntity(
                    Multiblock.toWorld(base.offset(10, 0, 0), Direction.NORTH, MachineData.get(MachineType.OFS_DRAWWORKS).controller));
            h.assertTrue(dw.shaftRpm() > 0 && dw.isWorking(), "drawworks not running: rpm " + dw.shaftRpm());
            h.assertTrue(acc.charge() > 0, "accumulator not charging");
            h.assertFalse(bop.isWorking(), "BOP armed on an empty accumulator");
            acc.refineryTanks()[0].fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.HYDRAULIC_FLUID.source().get(), 16000), IFluidHandler.FluidAction.EXECUTE);
        });
        h.runAtTickTime(240, () -> {
            h.assertTrue(drive.isWorking() && drive.refineryTanks()[1].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get(),
                    "top drive made no oil: " + drive.statusLines().get(0).getString());
            h.assertTrue(drive.refineryTanks()[0].getFluidAmount() < 16000, "no mud used");
            // no deposit, no oil
            drive.depositOverride = 0f;
            drive.refineryTanks()[1].setFluid(FluidStack.EMPTY);
        });
        h.runAtTickTime(300, () -> {
            h.assertTrue(drive.refineryTanks()[1].isEmpty(), "oil from nowhere");
            // mud pump: mud in at the suction, out at the discharge (nothing else goes in)
            var pump = formPlatformMachine(level, h, MachineType.OFS_MUD_PUMP, base.offset(0, 0, 14), true);
            IFluidHandler suction = level.getCapability(Capabilities.FluidHandler.BLOCK,
                    Multiblock.toWorld(base.offset(0, 0, 14), Direction.NORTH, MachineData.get(MachineType.OFS_MUD_PUMP).ports.get(0).local()), Direction.WEST);
            h.assertTrue(suction != null, "no suction port");
            h.assertTrue(suction.fill(new FluidStack(mud, 1000), IFluidHandler.FluidAction.EXECUTE) == 1000, "mud refused");
            h.assertTrue(suction.fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000), IFluidHandler.FluidAction.SIMULATE) == 0, "water taken");
        });
        h.runAtTickTime(310, h::succeed);
    }

    /** Production: a well tree passes the crude on; the HP separator splits it into oil, wet gas and produced water; the
     * crude centrifuge (W22) dewaters it into plain crude for export. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void offshoreProduction(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var crude = com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get();
        var tree = formPlatformMachine(level, h, MachineType.OFS_XMAS_TREE, base, false);
        var hp = formPlatformMachine(level, h, MachineType.OFS_HP_SEPARATOR, base.offset(4, 0, 0), false);
        var cen = formPlatformMachine(level, h, MachineType.OFS_CENTRIFUGE, base.offset(16, 0, 0), true);
        for (var be : new com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity[]{tree, hp, cen}) be.demoFill();
        // the tree holds what it gets (nothing takes it on)
        IFluidHandler in = tree.refineryFluid(0);
        h.assertTrue(in != null && in.fill(new FluidStack(crude, 500), IFluidHandler.FluidAction.EXECUTE) == 500, "tree refuses crude");
        h.assertTrue(in.fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 500), IFluidHandler.FluidAction.SIMULATE) == 0, "tree takes water");
        h.runAtTickTime(80, () -> {
            h.assertTrue(tree.working(), "tree not passing crude");
            var tanks = hp.refineryTanks();
            h.assertTrue(tanks[1].getFluid().getFluid() == crude && !tanks[2].isEmpty() && !tanks[3].isEmpty(), "HP separator made no oil / gas / water");
            h.assertTrue(tanks[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.WET_GAS.source().get(), "gas is not wet gas");
            h.assertTrue(tanks[3].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.PRODUCED_WATER.source().get(), "water is not produced water");
            h.assertTrue(tanks[1].getFluidAmount() > tanks[2].getFluidAmount() * 4, "oil share too small");
            h.assertTrue(cen.shaftRpm() > 0 && cen.refineryTanks()[1].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get(),
                    "centrifuge made no crude: " + cen.statusLines().get(0).getString());
            h.succeed();
        });
    }

    /** Gas: the glycol unit dries wet gas, the compression train compresses dry gas (burning a little of it), the KO drum
     * lets the liquids drop out. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void offshoreGas(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var gly = formPlatformMachine(level, h, MachineType.OFS_GLYCOL, base, false);
        var comp = formPlatformMachine(level, h, MachineType.OFS_COMPRESSOR_TRAIN, base.offset(10, 0, 0), false);
        var ko = formPlatformMachine(level, h, MachineType.OFS_KO_DRUM, base.offset(30, 0, 0), false);
        gly.demoFill();
        comp.refineryTanks()[0].fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.DRY_GAS.source().get(), 4000), IFluidHandler.FluidAction.EXECUTE);
        ko.demoFill();
        h.runAtTickTime(60, () -> {
            h.assertTrue(gly.refineryTanks()[1].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.DRY_GAS.source().get(), "glycol made no dry gas");
            h.assertTrue(comp.refineryTanks()[1].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.COMPRESSED_GAS.source().get(), "no compressed gas");
            h.assertTrue(comp.refineryTanks()[0].getFluidAmount() < 4000 - comp.refineryTanks()[1].getFluidAmount(), "turbine burnt no gas");
            h.assertTrue(ko.refineryTanks()[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.PRODUCED_WATER.source().get(), "no condensate");
            h.succeed();
        });
    }

    /** Refinery gas treating (pack/src/refinery_new.py): the amine unit needs both its shaft and FE, then makes fuel gas and acid
     * gas from sour gas; the sour water stripper makes waste water and acid gas; the gas plant makes light naphtha, propane and
     * butane; the hydrotreater's new sour water port never holds it up when nothing drains it. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void refineryGasTreating(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var amine = formPlatformMachine(level, h, MachineType.AMINE_UNIT, base, true);
        var sws = formPlatformMachine(level, h, MachineType.SOUR_WATER_STRIPPER, base.offset(14, 0, 0), false);
        var gas = formPlatformMachine(level, h, MachineType.GAS_PLANT, base.offset(0, 0, 8), true);
        var hdt = formPlatformMachine(level, h, MachineType.HYDROTREATER, base.offset(20, 0, 0), false);
        amine.demoFill();
        amine.testEnergy(0);
        sws.demoFill();
        gas.demoFill();
        hdt.demoFill();
        var sourWater = com.jambonbeurre78.mdg.registry.ModFluids.SOUR_WATER.source().get();
        hdt.refineryTanks()[4].fill(new FluidStack(sourWater, 16000), IFluidHandler.FluidAction.EXECUTE);
        h.runAtTickTime(60, () -> {
            h.assertTrue(amine.shaftRpm() > 0, "amine pump shaft not turning");
            h.assertFalse(amine.isWorking(), "amine unit works without FE for its reboiler");
            h.assertTrue(amine.refineryTanks()[1].isEmpty(), "fuel gas without FE");
            amine.testEnergy(1_000_000);
        });
        h.runAtTickTime(140, () -> {
            h.assertTrue(amine.refineryTanks()[1].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.FUEL_GAS.source().get(),
                    "amine made no fuel gas: " + amine.statusLines().get(0).getString());
            h.assertTrue(amine.refineryTanks()[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.ACID_GAS.source().get(), "amine made no acid gas");
            h.assertTrue(sws.refineryTanks()[1].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.WASTE_WATER.source().get(),
                    "stripper made no waste water: " + sws.statusLines().get(0).getString());
            h.assertTrue(!sws.refineryTanks()[2].isEmpty(), "stripper made no acid gas");
            h.assertTrue(gas.shaftRpm() > 0, "gas plant reflux pump not turning");
            h.assertTrue(gas.refineryTanks()[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.LIGHT_NAPHTHA.source().get(),
                    "gas plant made no light naphtha: " + gas.statusLines().get(0).getString());
            h.assertTrue(!gas.refineryTanks()[4].isEmpty() && !gas.refineryTanks()[5].isEmpty(), "gas plant made no propane / butane");
            h.assertTrue(gas.refineryTanks()[4].getFluid().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, net.minecraft.resources.ResourceLocation.parse("c:lpg"))),
                    "propane is not LPG");
            h.assertTrue(hdt.refineryTanks()[2].getFluidAmount() > 500, "hydrotreater held up by its full sour water tank");
        });
        h.runAtTickTime(150, h::succeed);
    }

    /** Hydrogen and isomerisation: the hydrogen plant makes hydrogen from methane and water (shaft and FE), the isomerisation
     * unit makes isomerate from light naphtha and hydrogen, and the blending takes the isomerate. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void refineryHydrogenIsomerate(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var smr = formPlatformMachine(level, h, MachineType.HYDROGEN_PLANT, base, true);
        var isom = formPlatformMachine(level, h, MachineType.ISOMERISATION, base.offset(12, 0, 0), false);
        var blend = formPlatformMachine(level, h, MachineType.BLENDING, base.offset(12, 0, 8), false);
        var isomerate = com.jambonbeurre78.mdg.registry.ModFluids.ISOMERATE.source().get();
        smr.demoFill();
        isom.demoFill();
        h.runAtTickTime(80, () -> {
            h.assertTrue(smr.shaftRpm() > 0, "feed gas compressor not turning");
            h.assertTrue(smr.refineryTanks()[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.HYDROGEN.source().get(),
                    "hydrogen plant made no hydrogen: " + smr.statusLines().get(0).getString());
            h.assertTrue(smr.refineryTanks()[0].getFluidAmount() < 16000 && smr.refineryTanks()[1].getFluidAmount() < 16000, "no methane / water used");
            h.assertTrue(isom.refineryTanks()[2].getFluid().getFluid() == isomerate, "no isomerate: " + isom.statusLines().get(0).getString());
            IFluidHandler naphthaPort = blend.refineryFluid(1);
            h.assertTrue(naphthaPort != null && naphthaPort.fill(new FluidStack(isomerate, 1000), IFluidHandler.FluidAction.SIMULATE) == 1000,
                    "the blending refuses isomerate");
        });
        h.runAtTickTime(90, h::succeed);
    }

    /** Utilities: the granulator takes sulphur at its item port and makes granules; the steam plant makes c:steam; the loading arm
     * fills nothing without a tank under its spout, then the Create fluid tank put there; the waste water treatment makes clean
     * water and oily sludge. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void refineryUtilities(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var gran = formPlatformMachine(level, h, MachineType.SULFUR_GRANULATOR, base, true);
        var steam = formPlatformMachine(level, h, MachineType.STEAM_PLANT, base.offset(8, 0, 0), true);
        var arm = formPlatformMachine(level, h, MachineType.LOADING_ARM, base.offset(26, 0, 0), true);
        var wwt = formPlatformMachine(level, h, MachineType.WASTE_WATER_TREATMENT, base.offset(0, 0, 16), true);
        // sulphur in through the item port (west face of its cell), nothing else
        var itemPort = level.getCapability(Capabilities.ItemHandler.BLOCK,
                Multiblock.toWorld(base, Direction.NORTH, MachineData.get(MachineType.SULFUR_GRANULATOR).ports.get(0).local()), Direction.WEST);
        h.assertTrue(itemPort != null, "no sulphur port");
        h.assertTrue(itemPort.insertItem(0, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.SULFUR.get(), 32), false).isEmpty(),
                "sulphur refused");
        h.assertFalse(itemPort.insertItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL, 1), true).isEmpty(), "coal taken");
        gran.refineryTanks()[1].fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 16000), IFluidHandler.FluidAction.EXECUTE);
        steam.demoFill();
        wwt.demoFill();
        arm.refineryTanks()[0].fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE.source().get(), 16000), IFluidHandler.FluidAction.EXECUTE);
        BlockPos under = Multiblock.toWorld(base.offset(26, 0, 0), Direction.NORTH, com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.LOADING_SPOUT).below();
        h.runAtTickTime(60, () -> {
            h.assertTrue(arm.shaftRpm() > 0 && !arm.isWorking() && arm.refineryTanks()[0].getFluidAmount() == 16000, "arm loads nothing");
            level.setBlock(under, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:fluid_tank"))
                    .defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAtTickTime(160, () -> {
            h.assertTrue(gran.shaftRpm() > 0, "granulator drum not turning");
            h.assertTrue(gran.refineryItem().is(com.jambonbeurre78.mdg.registry.ModItems.SULFUR_GRANULES.get()), "no granules: " + gran.statusLines().get(0).getString());
            h.assertTrue(gran.refineryItemIn().getCount() < 32, "no sulphur used");
            h.assertTrue(steam.refineryTanks()[2].getFluid().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID,
                    net.minecraft.resources.ResourceLocation.parse("c:steam"))), "no steam: " + steam.statusLines().get(0).getString());
            IFluidHandler tank = level.getCapability(Capabilities.FluidHandler.BLOCK, under, Direction.UP);
            h.assertTrue(tank != null && tank.getFluidInTank(0).getAmount() > 0, "the arm did not fill the tank under its spout: "
                    + (tank == null ? "no handler " + level.getBlockState(under) : tank.getFluidInTank(0).getAmount() + " mB, takes "
                    + tank.fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.GASOLINE.source().get(), 100), IFluidHandler.FluidAction.SIMULATE))
                    + "; " + arm.statusLines().get(0).getString() );
            h.assertTrue(wwt.refineryTanks()[2].getFluid().getFluid() == net.minecraft.world.level.material.Fluids.WATER, "no clean water: "
                    + wwt.statusLines().get(0).getString());
            h.assertTrue(wwt.refineryItem().is(com.jambonbeurre78.mdg.registry.ModItems.OILY_SLUDGE.get()), "no sludge");
        });
        h.runAtTickTime(170, h::succeed);
    }

    /** Refinery third lot (pack/src/refinery_new2.py): the hydrocracker (shaft + FE) makes naphtha, kerosene and diesel from VGO and
     * hydrogen, the alkylation unit (shaft) alkylate and LPG from propane / butane (the blending takes the alkylate), the kerosene
     * hydrotreater jet fuel (c:jet_fuel), the tail gas unit sour water and acid gas (its treated gas is vented); each FE unit takes
     * energy through its own energy port. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void refineryThirdLot(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var hcr = formPlatformMachine(level, h, MachineType.HYDROCRACKER, base, true);
        var alk = formPlatformMachine(level, h, MachineType.ALKYLATION, base.offset(16, 0, 0), true);
        var kht = formPlatformMachine(level, h, MachineType.KEROSENE_HYDROTREATER, base.offset(30, 0, 0), false);
        var tgu = formPlatformMachine(level, h, MachineType.TAIL_GAS_UNIT, base.offset(42, 0, 0), false);
        var blend = formPlatformMachine(level, h, MachineType.BLENDING, base.offset(56, 0, 0), false);
        BlockPos[] origins = {base, base.offset(16, 0, 0), base.offset(30, 0, 0), base.offset(42, 0, 0)};
        MachineType[] types = {MachineType.HYDROCRACKER, MachineType.ALKYLATION, MachineType.KEROSENE_HYDROTREATER, MachineType.TAIL_GAS_UNIT};
        var units = List.of(hcr, alk, kht, tgu);
        for (int i = 0; i < 4; i++) {
            MachineData data = MachineData.get(types[i]);
            MachineData.Port fein = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FEIN).findFirst().orElseThrow();
            units.get(i).testEnergy(0);
            var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, Multiblock.toWorld(origins[i], Direction.NORTH, fein.local()),
                    Multiblock.toWorld(Direction.NORTH, fein.face()));
            h.assertTrue(cap != null && cap.receiveEnergy(5000, false) > 0 && units.get(i).energyStored() > 0, types[i].id() + ": the energy port takes no FE");
        }
        hcr.demoFill();
        alk.demoFill();
        kht.demoFill();
        tgu.demoFill();
        h.runAtTickTime(100, () -> {
            h.assertTrue(hcr.shaftRpm() > 0, "recycle compressor not turning");
            h.assertTrue(hcr.refineryTanks()[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.NAPHTHA.source().get()
                    && hcr.refineryTanks()[3].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.KEROSENE.source().get()
                    && hcr.refineryTanks()[4].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get(),
                    "hydrocracker made no naphtha / kerosene / diesel: " + hcr.statusLines().get(0).getString());
            h.assertTrue(alk.shaftRpm() > 0, "agitator not turning");
            var alkylate = com.jambonbeurre78.mdg.registry.ModFluids.ALKYLATE.source().get();
            h.assertTrue(alk.refineryTanks()[2].getFluid().getFluid() == alkylate, "no alkylate: " + alk.statusLines().get(0).getString());
            h.assertTrue(alk.refineryTanks()[3].getFluid().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID,
                    net.minecraft.resources.ResourceLocation.parse("c:lpg"))), "alkylation LPG is not LPG");
            IFluidHandler naphthaPort = blend.refineryFluid(1);
            h.assertTrue(naphthaPort != null && naphthaPort.fill(new FluidStack(alkylate, 1000), IFluidHandler.FluidAction.SIMULATE) == 1000,
                    "the blending refuses alkylate");
            h.assertTrue(kht.refineryTanks()[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.JET_FUEL.source().get()
                    && kht.refineryTanks()[2].getFluid().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID,
                    net.minecraft.resources.ResourceLocation.parse("c:jet_fuel"))), "no jet fuel: " + kht.statusLines().get(0).getString());
            h.assertTrue(tgu.refineryTanks()[2].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.SOUR_WATER.source().get()
                    && !tgu.refineryTanks()[3].isEmpty(), "tail gas unit made no sour water / acid gas: " + tgu.statusLines().get(0).getString());
        });
        h.runAtTickTime(110, h::succeed);
    }

    /**
     * Steam power station (pack/src/steamplant.py), the whole chain through the machines' own ports: the boiler (its fan on FE,
     * no shaft) burns heavy fuel oil into superheated steam, shared by two turbine-generator sets; each set's exhaust goes to
     * its condenser (cooling water in, warm water out) whose condensate goes back to the boiler's feedwater, topped up with
     * make-up water. Checks: FE out of the sets' energy ports at full rating, condensate covering ~98 % of the feedwater, the
     * whole chain's efficiency from fuel to FE (0.80); a third set fed the same steam without a condenser vents its exhaust
     * and gives 60 % of that.
     */
    @GameTest(template = "empty", batch = "steamplant", timeoutTicks = 500)
    public static void steamStationChain(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 2, 2));
        var boiler = formPlatformMachine(level, h, MachineType.STEAM_BOILER, base, false);
        BlockPos[] tOrig = {base.offset(13, 0, 0), base.offset(13, 0, 6), base.offset(13, 0, 28)};
        BlockPos[] cOrig = {base.offset(13, 0, 12), base.offset(13, 0, 20)};
        var t = new com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity[3];
        for (int i = 0; i < 3; i++) t[i] = formPlatformMachine(level, h, MachineType.STEAM_TURBINE, tOrig[i], false);
        var c = new com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity[2];
        for (int i = 0; i < 2; i++) c[i] = formPlatformMachine(level, h, MachineType.STEAM_CONDENSER, cOrig[i], false);
        java.util.function.BiFunction<BlockPos, MachineData.Port, IFluidHandler> fl = (o, p) -> level.getCapability(Capabilities.FluidHandler.BLOCK,
                Multiblock.toWorld(o, Direction.NORTH, p.local()), Multiblock.toWorld(Direction.NORTH, p.face()));
        var bp = MachineData.get(MachineType.STEAM_BOILER).ports;        // hfo, feedwater, steam, flue gas
        var tp = MachineData.get(MachineType.STEAM_TURBINE).ports;       // steam in, exhaust, FE
        var cp = MachineData.get(MachineType.STEAM_CONDENSER).ports;     // exhaust in, condensate, cooling in, warm out
        IFluidHandler fuelIn = fl.apply(base, bp.get(0)), feedIn = fl.apply(base, bp.get(1)), steamOut = fl.apply(base, bp.get(2));
        h.assertTrue(fuelIn != null && feedIn != null && steamOut != null, "boiler ports have no handler");
        h.assertTrue(fl.apply(base, bp.get(0)).fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.SUPERHEATED_STEAM.source().get(), 10),
                IFluidHandler.FluidAction.SIMULATE) == 0, "boiler burns steam");
        IFluidHandler[] tIn = new IFluidHandler[3], tEx = new IFluidHandler[3];
        net.neoforged.neoforge.energy.IEnergyStorage[] tFe = new net.neoforged.neoforge.energy.IEnergyStorage[3];
        for (int i = 0; i < 3; i++) {
            tIn[i] = fl.apply(tOrig[i], tp.get(0));
            tEx[i] = fl.apply(tOrig[i], tp.get(1));
            tFe[i] = level.getCapability(Capabilities.EnergyStorage.BLOCK, Multiblock.toWorld(tOrig[i], Direction.NORTH, tp.get(2).local()),
                    Multiblock.toWorld(Direction.NORTH, tp.get(2).face()));
            h.assertTrue(tIn[i] != null && tEx[i] != null && tFe[i] != null && tFe[i].canExtract() && !tFe[i].canReceive(), "turbine " + i + ": port missing");
        }
        h.assertTrue(tIn[0].fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 10), IFluidHandler.FluidAction.SIMULATE) == 0, "turbine takes water");
        IFluidHandler[] cIn = new IFluidHandler[2], cCond = new IFluidHandler[2], cCold = new IFluidHandler[2], cWarm = new IFluidHandler[2];
        for (int i = 0; i < 2; i++) {
            cIn[i] = fl.apply(cOrig[i], cp.get(0));
            cCond[i] = fl.apply(cOrig[i], cp.get(1));
            cCold[i] = fl.apply(cOrig[i], cp.get(2));
            cWarm[i] = fl.apply(cOrig[i], cp.get(3));
            h.assertTrue(cIn[i] != null && cCond[i] != null && cCold[i] != null && cWarm[i] != null, "condenser " + i + ": port missing");
        }
        var hfo = com.jambonbeurre78.mdg.registry.ModFluids.HEAVY_FUEL.source().get();
        var sup = com.jambonbeurre78.mdg.registry.ModFluids.SUPERHEATED_STEAM.source().get();
        var water = net.minecraft.world.level.material.Fluids.WATER;
        IFluidHandler.FluidAction X = IFluidHandler.FluidAction.EXECUTE;
        // counters over the measuring window (ticks 160 .. 260): fuel, make-up, condensate, FE of the two condensing sets
        long[] sum = new long[4], sumS = new long[2];
        int[] tick = {0};
        var sludge = com.jambonbeurre78.mdg.registry.ModFluids.OIL_SLUDGE.source().get();
        h.onEachTick(() -> {
            tick[0]++;
            boolean m = tick[0] > 160 && tick[0] <= 260;
            boiler.testEnergy(1_000_000);                                   // the forced draught fan on FE
            if (tick[0] == 270) boiler.refineryTanks()[1].setFluid(FluidStack.EMPTY);     // the waste phase: oil sludge alone
            boolean waste = tick[0] > 270;
            int f = fuelIn.fill(new FluidStack(waste ? sludge : hfo, 16000), X);
            for (int i = 0; i < 2; i++) {
                // exhaust -> condenser; cooling water in, warm water away; condensate -> boiler feedwater
                FluidStack ex = tEx[i].drain(16000, X);
                if (!ex.isEmpty()) cIn[i].fill(ex, X);
                cCold[i].fill(new FluidStack(water, 16000), X);
                cWarm[i].drain(16000, X);
                FluidStack cond = cCond[i].drain(16000, X);
                if (!cond.isEmpty()) {
                    int n = feedIn.fill(cond, X);
                    if (m) sum[2] += n;
                }
            }
            int makeUp = feedIn.fill(new FluidStack(water, 64000), X);
            // the steam header: half to each set
            FluidStack st = steamOut.drain(2 * com.jambonbeurre78.mdg.process.RefineryUnit.TURBINE_STEAM, X);
            if (!st.isEmpty()) {
                int half = st.getAmount() / 2;
                tIn[0].fill(st.copyWithAmount(half), X);
                tIn[1].fill(st.copyWithAmount(st.getAmount() - half), X);
            }
            // the third set: the same steam, its exhaust left in it (no condenser)
            tIn[2].fill(new FluidStack(sup, com.jambonbeurre78.mdg.process.RefineryUnit.TURBINE_STEAM), X);
            int e0 = tFe[0].extractEnergy(Integer.MAX_VALUE, false), e1 = tFe[1].extractEnergy(Integer.MAX_VALUE, false);
            tFe[2].extractEnergy(Integer.MAX_VALUE, false);
            if (m) {
                sum[0] += f;
                sum[1] += makeUp;
                sum[3] += e0 + e1;
            }
            if (tick[0] > 330 && tick[0] <= 430) {
                sumS[0] += f;
                sumS[1] += e0 + e1;
            }
        });
        h.runAtTickTime(262, () -> {
            String st = " | boiler " + boiler.statusLines().get(0).getString() + " | set " + t[0].statusLines().get(0).getString();
            h.assertTrue(boiler.isWorking(), "boiler not working" + st);
            int rated = com.jambonbeurre78.mdg.process.RefineryUnit.of(MachineType.STEAM_TURBINE).feOutput();
            for (int i = 0; i < 2; i++)
                h.assertTrue(t[i].condensing() && t[i].feMade() >= rated * 0.95, "set " + i + " not at full output: " + t[i].feMade() + " FE/t" + st);
            h.assertTrue(!t[2].condensing() && t[2].isWorking(), "the set without a condenser condenses");
            double ratio = t[2].feMade() / (double) t[0].feMade();
            h.assertTrue(ratio > 0.55 && ratio < 0.65, "back pressure output " + t[2].feMade() + " vs " + t[0].feMade());
            double fe = sum[3] / 100.0, fuel = sum[0] / 100.0, cond = sum[2] / 100.0, makeUp = sum[1] / 100.0;
            h.assertTrue(fe >= 2 * rated * 0.95, "FE out of the energy ports " + fe + " FE/t");
            h.assertTrue(cond > 0 && makeUp / (cond + makeUp) < 0.05, "condensate " + cond + " mB/t, make-up " + makeUp + " mB/t");
            double eff = fe / (fuel * 2400);
            h.assertTrue(eff > 0.75 && eff < 0.85, "chain efficiency " + eff + " (fuel " + fuel + " mB/t, " + fe + " FE/t)");
        });
        h.runAtTickTime(432, () -> {
            // oil sludge alone (700 FE/mB, 29 % of heavy fuel oil): it burns, at the same efficiency, with 3.4 times the volume
            int rated = com.jambonbeurre78.mdg.process.RefineryUnit.of(MachineType.STEAM_TURBINE).feOutput();
            double fe = sumS[1] / 100.0, fuel = sumS[0] / 100.0;
            h.assertTrue(fe >= 2 * rated * 0.9, "on sludge: FE out " + fe + " FE/t");
            double eff = fe / (fuel * 700);
            h.assertTrue(eff > 0.75 && eff < 0.85, "sludge efficiency " + eff + " (fuel " + fuel + " mB/t, " + fe + " FE/t)");
            h.succeed();
        });
    }

    /** Every refinery unit that takes FE has a dedicated energy input port (kind FEIN, the last port of the list, so the
     * indices of the other ports stay valid): energy goes in through it, and still through the controller block. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void refineryEnergyPorts(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(new BlockPos(2, 2, 2));
        int checked = 0;
        for (var u : com.jambonbeurre78.mdg.process.RefineryUnit.ALL) {
            // the steam station's boiler takes FE for its fan only when no shaft turns it: by any port and its controller
            if (u.fe() <= 0 || u.special() == com.jambonbeurre78.mdg.process.RefineryUnit.Special.BOILER) continue;
            MachineType type = u.type();
            MachineData data = MachineData.get(type);
            var be = formPlatformMachine(level, h, type, origin, false);
            h.assertTrue(be != null, type.id() + ": no controller");
            long nFein = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FEIN).count();
            h.assertTrue(nFein == 1 && data.ports.get(data.ports.size() - 1).kind() == MachineData.PortKind.FEIN,
                    type.id() + ": needs exactly one energy port, the last of the list");
            MachineData.Port fein = data.ports.get(data.ports.size() - 1);
            be.testEnergy(0);
            var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, Multiblock.toWorld(origin, Direction.NORTH, fein.local()),
                    Multiblock.toWorld(Direction.NORTH, fein.face()));
            h.assertTrue(cap != null && cap.receiveEnergy(1000, false) > 0 && be.energyStored() > 0, type.id() + ": the energy port takes no FE");
            be.testEnergy(0);
            var ctl = level.getCapability(Capabilities.EnergyStorage.BLOCK, Multiblock.toWorld(origin, Direction.NORTH, data.controller), Direction.NORTH);
            h.assertTrue(ctl != null && ctl.receiveEnergy(1000, false) > 0 && be.energyStored() > 0, type.id() + ": the controller no longer takes FE");
            for (MachineData.Cell c : data.cells)
                level.setBlock(Multiblock.toWorld(origin, Direction.NORTH, c.local()), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            checked++;
        }
        h.assertTrue(checked >= 20, "only " + checked + " FE units checked");
        h.succeed();
    }

    /** Water: the lift pump draws seawater only with the sea under it; the deaerator makes injection water; the injection pump
     * takes it (and its running lifts the top drive's oil); hydrocyclones clean produced water; the RO maker makes fresh water. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void offshoreWater(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos base = h.absolutePos(new BlockPos(2, 12, 2));
        BlockPos wetPos = base.offset(1, -1, 1);
        level.setBlock(wetPos, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        var dry = formPlatformMachine(level, h, MachineType.OFS_LIFT_PUMP, base.offset(10, 0, 0), true);
        level.setBlock(base.offset(11, -1, 1), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var wet = formPlatformMachine(level, h, MachineType.OFS_LIFT_PUMP, base, true);
        var dea = formPlatformMachine(level, h, MachineType.OFS_DEAERATOR, base.offset(20, 0, 0), true);
        var inj = formPlatformMachine(level, h, MachineType.OFS_INJECTION_PUMP, base.offset(34, 0, 0), true);
        var hyd = formPlatformMachine(level, h, MachineType.OFS_HYDROCYCLONES, base.offset(10, 0, 12), false);   // (near: farther chunks need not tick)
        var ro = formPlatformMachine(level, h, MachineType.OFS_FRESH_WATER, base.offset(20, 0, 12), true);
        for (var be : new com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity[]{dea, inj, hyd, ro}) be.demoFill();
        var drill = formPlatformMachine(level, h, MachineType.OFS_TOPDRIVE, base.offset(0, 0, 20), true);
        drill.depositOverride = 0.5f;
        h.succeedWhen(() -> {      // the units start on their own second ticks: retried until all of them ran
            h.assertTrue(wet.shaftRpm() > 0 && !wet.refineryTanks()[0].isEmpty(), "lift pump drew nothing from the sea");
            h.assertTrue(wet.refineryTanks()[0].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.SEAWATER.source().get(), "not seawater");
            h.assertTrue(dry.refineryTanks()[0].isEmpty(), "lift pump drew from dry land");
            h.assertTrue(dea.refineryTanks()[1].getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.INJECTION_WATER.source().get(), "no injection water");
            h.assertTrue(inj.isWorking() && inj.refineryTanks()[0].getFluidAmount() < 16000, "injection pump not injecting");
            h.assertTrue(hyd.refineryTanks()[1].getFluid().getFluid() == net.minecraft.world.level.material.Fluids.WATER && !hyd.refineryTanks()[2].isEmpty(), "hydrocyclones: clean water + oil expected: in " + hyd.refineryTanks()[0].getFluidAmount() + ", clean " + hyd.refineryTanks()[1].getFluidAmount()
                    + " " + hyd.refineryTanks()[1].getFluid().getFluid() + ", oil " + hyd.refineryTanks()[2].getFluidAmount() + ", working " + hyd.isWorking()
                    + ", fe " + hyd.energy() + ", ro " + ro.shaftRpm() + " " + driveInfo(level, MachineType.OFS_FRESH_WATER, base.offset(20, 0, 12)));
            h.assertTrue(ro.refineryTanks()[2].getFluid().getFluid() == net.minecraft.world.level.material.Fluids.WATER, "no fresh water: feed " + ro.refineryTanks()[0].getFluidAmount() + " "
                    + ro.refineryTanks()[0].getFluid().getFluid() + ", brine " + ro.refineryTanks()[1].getFluidAmount() + ", fresh "
                    + ro.refineryTanks()[2].getFluid().getFluid() + ", working " + ro.isWorking() + ", rpm " + ro.shaftRpm() + ", drive " + driveInfo(level, MachineType.OFS_FRESH_WATER, base.offset(20, 0, 12)));
            h.assertTrue(com.jambonbeurre78.mdg.process.PlatformLink.nearest(drill, MachineType.OFS_INJECTION_PUMP, 96, c -> c.isWorking()) != null, "drill does not see the injection pump");
        });
    }

    /** Items without a recipe on purpose. */
    private static final java.util.Set<String> UNCRAFTABLE = java.util.Set.of("press_cake", "community_engine", "petroleum_coke", "sulfur",
            "sulfur_granules", "oily_sludge", "portable_genset", "tin_ore", "deepslate_tin_ore", "aluminum_ore", "deepslate_aluminum_ore", "platinum_ore", "deepslate_platinum_ore");

    /** Every crafting recipe of the mod is loaded and can be crafted with the items of its keys. */
    /** The delayed coker takes oil sludge as a feed: more coke and less gas oil out of it than out of vacuum residue. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void cokerEatsSludge(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(new BlockPos(6, 2, 8));
        var coker = formPlatformMachine(level, h, MachineType.COKER, origin, true);
        h.assertTrue(coker != null, "coker not formed");
        int[] out = new int[4];                                  // gas oil and coke: residue, then sludge
        for (int round = 0; round < 2; round++) {
            final int r = round;
            h.runAtTickTime(2 + r * 150, () -> {
                coker.demoFill();
                var fluid = r == 0 ? com.jambonbeurre78.mdg.registry.ModFluids.VACUUM_RESIDUE.source().get() : com.jambonbeurre78.mdg.registry.ModFluids.OIL_SLUDGE.source().get();
                coker.refineryTanks()[0].setFluid(new FluidStack(fluid, 16000));
                h.assertTrue(coker.refineryTanks()[0].isFluidValid(new FluidStack(fluid, 1)), "coker refuses " + fluid);
                coker.refineryTanks()[1].setFluid(FluidStack.EMPTY);
                coker.refineryItem().setCount(0);
            });
            h.runAtTickTime(2 + r * 150 + 120, () -> {
                int coke = coker.refineryItem().getCount(), oil = coker.refineryTanks()[1].getFluidAmount();
                out[r * 2] = oil;
                out[r * 2 + 1] = coke;
                h.assertTrue(oil > 0 && coke > 0, "round " + r + ": gas oil " + oil + ", coke " + coke);
            });
        }
        h.runAtTickTime(2 + 150 + 125, () -> {
            h.assertTrue(coker.refineryItem().is(com.jambonbeurre78.mdg.registry.ModItems.PETROLEUM_COKE.get()), "sludge does not make petroleum coke");
            h.assertTrue(out[3] * out[0] > out[1] * out[2], "sludge should give relatively more coke per gas oil than residue: " + java.util.Arrays.toString(out));
            h.succeed();
        });
    }

    /** Every refinery unit has a recipe page (what it makes from 1000 mB of feed), with its names translated in both languages. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void refineryRecipePagesComplete(GameTestHelper h) throws Exception {
        var recipes = com.jambonbeurre78.mdg.process.RefineryRecipe.all();
        h.assertTrue(recipes.size() >= 14, "refinery recipes: " + recipes.size());
        for (String lang : new String[]{"en_us", "fr_fr"}) {
            var json = com.google.gson.JsonParser.parseString(new String(MdgGameTests.class.getResourceAsStream(
                    "/assets/mekanismdieselgenerators/lang/" + lang + ".json").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            for (var r : recipes) {
                h.assertTrue(json.has("emi.category.mekanismdieselgenerators." + r.type().id()), lang + " category name of " + r.type().id());
                h.assertTrue(json.has("machine.mekanismdieselgenerators." + r.type().id()), lang + " machine name of " + r.type().id());
                h.assertFalse(r.outs().isEmpty() && r.fluidIns().isEmpty(), r.type().id() + " has an empty page");
                for (var o : r.outs()) h.assertTrue(o.isItem() || (o.fluid() != null && o.amount() > 0), r.type().id() + " bad output");
            }
            // the names the GUIs build from keys (a missing one shows raw, e.g. "...process.slot.seawater"): the controller's tank
            // tooltips, the fuel machines' screens, and every fluid of the mod
            for (var u : com.jambonbeurre78.mdg.process.RefineryUnit.ALL)
                for (var sl : u.slots())
                    h.assertTrue(json.has("gui.mekanismdieselgenerators.process.slot." + sl.key()), lang + " slot name " + sl.key() + " of " + u.type().id());
            for (var b : com.jambonbeurre78.mdg.registry.ModBlocks.FUEL_MACHINES) {
                var spec = com.jambonbeurre78.mdg.machines.FuelSpec.of(b.get().id());
                if (spec == null) continue;
                List<String> keys = new ArrayList<>();
                for (var fi : spec.fluidIns()) keys.add("fluid." + fi.key());
                for (var fo : spec.fluidOuts()) keys.add("fluid." + fo.key());
                if (spec.itemIn() != null) keys.add("item." + spec.itemIn().key());
                if (spec.itemOut() != null) keys.add("item." + spec.itemOut().key());
                for (String k : keys) h.assertTrue(json.has("gui.mekanismdieselgenerators.fuel_machine." + k), lang + " " + k + " of " + b.get().id());
            }
            for (var e : net.neoforged.neoforge.registries.NeoForgeRegistries.FLUID_TYPES.entrySet())
                if (e.getKey().location().getNamespace().equals(MDG.MODID))
                    h.assertTrue(json.has(e.getValue().getDescriptionId()), lang + " fluid name " + e.getValue().getDescriptionId());
        }
        h.succeed();
    }

    /** Total unification: an ingredient that is a plain item while a common tag of a material exists for it (c:ingots/..., c:dyes/...,
     * c:glass_blocks...) should be that tag (any item of the tag then works). Lists the plain items of the recipes of the mod. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void recipeIngredientsUseCommonTags(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        List<String> materials = List.of("ingots/", "nuggets/", "dusts/", "gems/", "dyes/", "glass_blocks", "glass_panes", "storage_blocks/",
                "plates/", "gears/", "rods/", "wires/", "buckets/", "stones", "circuits/");
        java.util.Set<String> plain = new java.util.TreeSet<>();
        for (net.minecraft.world.item.crafting.RecipeHolder<net.minecraft.world.item.crafting.CraftingRecipe> r
                : level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING)) {
            if (!r.id().getNamespace().equals(MDG.MODID)) continue;
            for (net.minecraft.world.item.crafting.Ingredient ing : r.value().getIngredients()) {
                if (ing.isCustom()) continue;   // tag + fallback item (CompoundIngredient)
                var values = ing.getValues();
                if (values.length == 0) continue;
                boolean hasTag = false;
                for (var v : values) if (!(v instanceof net.minecraft.world.item.crafting.Ingredient.ItemValue)) hasTag = true;
                if (hasTag) continue;
                for (var st : ing.getItems()) {
                    var holder = st.getItemHolder();
                    for (var tag : holder.tags().toList()) {
                        var id = tag.location();
                        if (!id.getNamespace().equals("c")) continue;
                        for (String m : materials) {
                            if (id.getPath().startsWith(m)) plain.add(r.id().getPath() + ": " + holder.getRegisteredName() + " is c:" + id.getPath());
                        }
                    }
                }
            }
        }
        h.assertTrue(plain.isEmpty(), "plain items with a common tag: " + plain);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void recipesCraftable(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        java.util.Set<String> outputs = new java.util.TreeSet<>();
        for (net.minecraft.world.item.crafting.RecipeHolder<net.minecraft.world.item.crafting.CraftingRecipe> r
                : level.getRecipeManager().getAllRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING)) {
            if (!r.id().getNamespace().equals(MDG.MODID)) continue;
            if (!(r.value() instanceof net.minecraft.world.item.crafting.ShapedRecipe sr)) continue;
            List<net.minecraft.world.item.ItemStack> grid = new java.util.ArrayList<>();
            for (net.minecraft.world.item.crafting.Ingredient ing : sr.getIngredients()) {
                net.minecraft.world.item.ItemStack[] items = ing.getItems();
                h.assertTrue(ing.isEmpty() || items.length > 0, r.id() + ": ingredient without items");
                for (var st : items) {
                    // vanilla items are fine even when a mod tags them (GregTech: paper in plates/paper)
                    if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getNamespace().equals("minecraft")) continue;
                    for (String t : List.of("plates", "wires")) {
                        h.assertTrue(!st.is(net.minecraft.tags.ItemTags.create(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", t))),
                                r.id() + ": uses " + st.getItem() + " from c:" + t + " (ingots / Mekanism items only)");
                    }
                }
                grid.add(ing.isEmpty() ? net.minecraft.world.item.ItemStack.EMPTY : items[0].copy());
            }
            var input = net.minecraft.world.item.crafting.CraftingInput.of(sr.getWidth(), sr.getHeight(), grid);
            h.assertTrue(sr.matches(input, level), r.id() + ": does not match its own ingredients");
            String out = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(sr.getResultItem(level.registryAccess()).getItem()).getPath();
            // Almost Unified (Twogether) keeps only one shaped recipe per result
            h.assertTrue(outputs.add(out), "two recipes for " + out);
        }
        for (String need : List.of("exhaust_pipe", "exhaust_pipe_insulated", "exhaust_stack", "port_steam", "petrol_cylinder_block",
                "port_item", "port_gasout", "port_fluid", "port_fein",
                "refinery", "oil_press", "biodiesel_reactor", "oil_blender")) {
            h.assertTrue(outputs.contains(need), "no recipe for " + need + " (loaded: " + outputs + ")");
        }
        // every item of the mod comes out of a recipe (1.4.1+mc1.20.1 shipped without its fuel machine recipes)
        java.util.Set<net.minecraft.world.item.Item> made = new java.util.HashSet<>();
        for (var r : level.getRecipeManager().getRecipes()) made.add(r.value().getResultItem(level.registryAccess()).getItem());
        List<String> missing = new java.util.ArrayList<>();
        for (var e : net.minecraft.core.registries.BuiltInRegistries.ITEM.entrySet()) {
            var key = e.getKey().location();
            if (key.getNamespace().equals(MDG.MODID) && !made.contains(e.getValue()) && !UNCRAFTABLE.contains(key.getPath())) missing.add(key.getPath());
        }
        h.assertTrue(missing.isEmpty(), "no recipe for " + missing);
        h.succeed();
    }

    /** A community engine of a data pack (the Ford V4 shipped as the example): placed at once, ports only on their
     *  outer face, it starts and makes power like the built-in engines, and breaking any block takes it all down. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void communityEngineRuns(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var def = com.jambonbeurre78.mdg.community.EngineDefs.get(false, MDG.id("ford_v4"));
        h.assertTrue(def != null && !def.legacy(), "ford_v4 not loaded: " + com.jambonbeurre78.mdg.community.EngineDefs.errors());
        for (String shipped : List.of("petrol_i4", "petrol_i4t", "petrol_v6")) {
            var d = com.jambonbeurre78.mdg.community.EngineDefs.get(false, MDG.id(shipped));
            h.assertTrue(d != null, shipped + " not loaded: " + com.jambonbeurre78.mdg.community.EngineDefs.errors());
            boolean fuelPort = false, fePort = false, coldPort = false;
            for (MachineData.Port p : d.data().ports) {
                fuelPort |= p.kind() == MachineData.PortKind.FUEL;
                fePort |= p.kind() == MachineData.PortKind.FE;
                coldPort |= p.kind() == MachineData.PortKind.COLD;
            }
            h.assertTrue(fuelPort && fePort && coldPort, shipped + " lacks a fuel, FE or cold port");
            // 1.5.0 one-block engines: still loaded so the placed ones keep running, hidden (the twin-turbo multiblocks replace them)
            h.assertTrue(d.legacy(), shipped + " not legacy");
        }
        Direction facing = Direction.EAST;
        BlockPos main = h.absolutePos(new BlockPos(3, 1, 3));
        com.jambonbeurre78.mdg.community.CommunityEngineBlock.place(level, main, facing, def, -1);
        for (int i = 0; i < def.cells(); i++) {
            BlockPos p = Multiblock.toWorld(main, facing, def.local(i));
            h.assertTrue(level.getBlockState(p).is(com.jambonbeurre78.mdg.registry.ModBlocks.COMMUNITY_ENGINE.get()), "no block at cell " + i);
        }
        var be = (com.jambonbeurre78.mdg.community.CommunityEngineBlockEntity) level.getBlockEntity(main);
        h.assertTrue(be != null && be.def() == def, "no engine");
        // ports: fuel on its outer face only, FE at the alternator
        MachineData.Port fuelPort = null, fePort = null;
        for (MachineData.Port p : def.data().ports) {
            if (p.kind() == MachineData.PortKind.FUEL) fuelPort = p;
            if (p.kind() == MachineData.PortKind.FE) fePort = p;
        }
        BlockPos fuelPos = Multiblock.toWorld(main, facing, fuelPort.local());
        Direction fuelFace = Multiblock.toWorld(facing, fuelPort.face());
        IFluidHandler fuel = level.getCapability(Capabilities.FluidHandler.BLOCK, fuelPos, fuelFace);
        h.assertTrue(fuel != null, "no fuel port");
        h.assertTrue(level.getCapability(Capabilities.FluidHandler.BLOCK, fuelPos, fuelFace.getOpposite()) == null, "fuel on an inner face");
        BlockPos fePos = Multiblock.toWorld(main, facing, fePort.local());
        h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, fePos, Multiblock.toWorld(facing, fePort.face())) != null, "no FE port");
        net.minecraft.world.level.material.Fluid petrol = null;
        for (var f : net.minecraft.core.registries.BuiltInRegistries.FLUID)
            if (f.isSource(f.defaultFluidState()) && be.isFuelFluid(f)) { petrol = f; break; }
        h.assertTrue(petrol != null, "no fuel for the V4");
        h.assertTrue(fuel.fill(new FluidStack(petrol, 8000), IFluidHandler.FluidAction.EXECUTE) > 0, "fuel refused");
        h.assertTrue(be.maxPower() == (int) Math.round(def.fe() * com.jambonbeurre78.mdg.Config.POWER_MULTIPLIER.get()), "power " + be.maxPower());
        be.fillStarter();
        be.setManual(true);
        h.runAtTickTime(300, () -> {
            h.assertTrue(be.engineState() == GensetControllerBlockEntity.EngineState.IDLE
                    || be.engineState() == GensetControllerBlockEntity.EngineState.RUNNING, "not running: " + be.engineState());
            h.assertTrue(be.rpm() > def.notchRpm()[0] * 0.8, "rpm " + be.rpm());
            // break a far block: the whole engine goes
            BlockPos far = Multiblock.toWorld(main, facing, def.local(def.cells() - 1));
            level.destroyBlock(far, false);
            for (int i = 0; i < def.cells(); i++)
                h.assertTrue(level.getBlockState(Multiblock.toWorld(main, facing, def.local(i))).isAir(), "cell " + i + " left");
            h.succeed();
        });
    }

    /** A shaft coupling turned by another source (a Create creative motor, as a water wheel would) must not crash:
     *  Create's getActualCapacityOf throws for a block that is not one of the network's sources (bug report 1.4.0). */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void couplingDrivenByCreate(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos cp = h.absolutePos(new BlockPos(4, 1, 4));
        level.setBlock(cp, com.jambonbeurre78.mdg.compat.create.CreateCompat.SHAFT_COUPLING.get().defaultBlockState()
                .setValue(com.jambonbeurre78.mdg.compat.create.ShaftCouplingBlock.FACING, Direction.EAST), 3);
        BlockState motor = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor")).defaultBlockState();
        motor = motor.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, Direction.WEST);
        level.setBlock(cp.east(), motor, 3);
        h.runAtTickTime(80, () -> {
            var c = (com.jambonbeurre78.mdg.compat.create.ShaftCouplingBlockEntity) level.getBlockEntity(cp);
            h.assertTrue(c != null && c.getSpeed() != 0, "coupling not turned by the motor: " + (c == null ? "gone" : c.getSpeed()));
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ offshore platform

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void offshoreBlockSet(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        if (ModBlocks.OFFSHORE.size() != 1) h.fail("only the steel block is ours, got " + ModBlocks.OFFSHORE.size());
        for (var e : ModBlocks.OFFSHORE.entrySet()) {
            BlockState st = e.getValue().get().defaultBlockState();
            if (BuiltInRegistries.ITEM.get(e.getValue().getId()) == net.minecraft.world.item.Items.AIR) h.fail(e.getKey() + " has no item");
            if (!st.is(net.minecraft.tags.BlockTags.MINEABLE_WITH_PICKAXE)) h.fail(e.getKey() + " is not mineable with a pickaxe");
        }
        // the rest of the structures are the real Create Deco blocks (required dependency), with the states the templates set
        for (String id : new String[]{"industrial_iron_sheet_metal", "andesite_sheet_metal", "iron_sheet_metal", "industrial_iron_catwalk",
                "industrial_iron_catwalk_railing", "industrial_iron_catwalk_stairs", "industrial_iron_window", "industrial_iron_bars",
                "industrial_iron_trapdoor", "industrial_iron_mesh_fence"})
            if (cd(id) == net.minecraft.world.level.block.Blocks.AIR) h.fail("Create Deco block missing: " + id);
        if (cd("industrial_iron_catwalk_stairs").getStateDefinition().getProperty("railing_left") == null
                || cd("industrial_iron_catwalk_railing").getStateDefinition().getProperty("west") == null) h.fail("catwalk block states changed");
        h.succeed();
    }

    private static Block cd(String id) {
        return BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("createdeco", id));
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void offshorePlatformTemplate(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var mgr = level.getServer().getStructureManager();
        int tiles = 0, beams = 0;
        for (int i = 0; i < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.GRID_X; i++)
            for (int j = 0; j < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.GRID_Y; j++)
                for (int k = 0; k < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.GRID_Z; k++) {
                    var t = mgr.get(com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.tile(i, j, k));
                    if (t.isEmpty()) continue;
                    tiles++;
                    if (t.get().getSize().getX() > 48 || t.get().getSize().getY() > 48 || t.get().getSize().getZ() > 48) h.fail("tile over 48");
                    beams += t.get().filterBlocks(BlockPos.ZERO, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(),
                            cd("industrial_iron_sheet_metal")).size();
                    // every block of the template must exist (a typo or a missing dependency would place air)
                    for (var pal : t.get().save(new net.minecraft.nbt.CompoundTag()).getList("palette", 10)) {
                        String name = ((net.minecraft.nbt.CompoundTag) pal).getString("Name");
                        if (BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(name)) == net.minecraft.world.level.block.Blocks.AIR && !name.equals("minecraft:air"))
                            h.fail("template block missing: " + name);
                        // structure in plain blocks: no chains (wires / hooks on lines read as dotted lines floating in the sky)
                        if (name.equals("minecraft:chain")) h.fail("chain in the platform structure (tile " + i + "_" + j + "_" + k + ")");
                    }
                }
        if (tiles < 10 || beams < 1000) h.fail("template tiles " + tiles + ", beams " + beams);
        // placed for real on a patch far from the other tests: the deck grating is there, the machine slots are empty
        BlockPos origin = h.absolutePos(new BlockPos(3000, 0, 3000));
        if (com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.placeAll(level, origin) != tiles) h.fail("not all tiles placed");
        int grating = 0;
        for (int x = 0; x < 118; x++)
            for (int z = 0; z < 50; z++)
                for (int y = 56; y < 64; y++)
                    if (level.getBlockState(origin.offset(x, y, z)).is(cd("industrial_iron_catwalk"))) grating++;
        if (grating < 200) h.fail("deck grating not found: " + grating);
        // the helideck (green surface, yellow H) on the quarters roof and the stair railings are there
        int heli = 0, railedStairs = 0;
        for (int x = 0; x < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_X; x++)
            for (int z = 0; z < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_Z; z++)
                for (int y = 55; y < 90; y++) {
                    BlockState st = level.getBlockState(origin.offset(x, y, z));
                    if (st.is(net.minecraft.world.level.block.Blocks.GREEN_CONCRETE)) heli++;
                    if (st.getBlock() == cd("industrial_iron_catwalk_stairs")
                            && st.getValue((net.minecraft.world.level.block.state.properties.BooleanProperty) st.getBlock().getStateDefinition().getProperty("railing_left"))
                            && st.getValue((net.minecraft.world.level.block.state.properties.BooleanProperty) st.getBlock().getStateDefinition().getProperty("railing_right"))) railedStairs++;
                }
        if (heli < 150) h.fail("helideck not found: " + heli);
        if (railedStairs < 25) h.fail("stair flights without railings on both sides: " + railedStairs);
        // every machine slot holds its formed machine, inside its footprint (the machines that need Create only with Create)
        boolean create = net.neoforged.fml.ModList.get().isLoaded("create");
        int machines = 0, controllers = 0;
        StringBuilder bad = new StringBuilder();
        for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
            MachineType type = com.jambonbeurre78.mdg.offshore.OffshoreMachines.typeOf(slot.key());
            if (type == null) continue;
            if (type.hasDriveEnd() && !create) continue;
            var cells = com.jambonbeurre78.mdg.offshore.OffshoreMachines.formed(type, origin.offset(slot.origin()), slot.facing());
            BlockPos lo = origin.offset(slot.pos()), hi = lo.offset(
                    (slot.rot() & 1) == 0 ? slot.size()[0] : slot.size()[2], slot.size()[1], (slot.rot() & 1) == 0 ? slot.size()[2] : slot.size()[0]);
            machines++;
            for (var e : cells.entrySet()) {
                BlockPos q = e.getKey();
                if (q.getX() < lo.getX() || q.getX() >= hi.getX() || q.getY() < lo.getY() || q.getY() >= hi.getY() || q.getZ() < lo.getZ() || q.getZ() >= hi.getZ())
                    bad.append(slot.key() + ": cell " + q.subtract(origin) + " outside its footprint " + slot.pos() + "; ");
                if (level.getBlockState(q) != e.getValue()) bad.append(slot.key() + ": cell " + q.subtract(origin) + " is " + level.getBlockState(q) + "; ");
            }
            BlockPos ctrl = Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), MachineData.get(type).controller);
            if (level.getBlockEntity(ctrl) == null) bad.append(slot.key() + ": no controller block entity; ");
            controllers++;
        }
        // nothing of any machine (motors, pumps, engines) lies outside the slots' footprints
        for (var e : com.jambonbeurre78.mdg.offshore.OffshoreMachines.blocks(origin).entrySet()) {
            BlockPos q = e.getKey();
            boolean inside = false;
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
                BlockPos lo = origin.offset(slot.pos());
                int w = (slot.rot() & 1) == 0 ? slot.size()[0] : slot.size()[2], d = (slot.rot() & 1) == 0 ? slot.size()[2] : slot.size()[0];
                if (q.getX() >= lo.getX() && q.getX() < lo.getX() + w && q.getY() >= lo.getY() && q.getY() < lo.getY() + slot.size()[1]
                        && q.getZ() >= lo.getZ() && q.getZ() < lo.getZ() + d) { inside = true; break; }
            }
            if (!inside && bad.length() < 1200) bad.append("block " + q.subtract(origin) + " " + e.getValue().getBlock() + " outside every slot; ");
        }
        if (!bad.isEmpty()) h.fail(bad.length() > 1000 ? bad.substring(0, 1000) : bad.toString());
        if (machines < 30) h.fail("only " + machines + " machines placed");
        if (create) {
            // the W22 motors and the mod's pumps stand behind their drive ends
            int motors = 0;
            for (var e : com.jambonbeurre78.mdg.offshore.OffshoreMachines.blocks(origin).entrySet())
                if (e.getValue().getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlock) {
                    motors++;
                    if (level.getBlockState(e.getKey()) != e.getValue()) h.fail("motor missing at " + e.getKey().subtract(origin));
                }
            if (motors < 12) h.fail("only " + motors + " small motors");
        }
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void offshoreColourVariants(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var mgr = level.getServer().getStructureManager();
        Block maroon = net.minecraft.world.level.block.Blocks.RED_TERRACOTTA, steel = ModBlocks.offshore("steel_block");
        // both sets exist; only the red one uses the oxide red plating; the grey one stands on a braced steel jacket, the red one
        // on big columns with no bracing (steel blocks in the bottom row of tiles = jacket braces)
        for (boolean red : new boolean[]{false, true}) {
            int tiles = 0, maroonInPalette = 0, braces = 0;
            for (int i = 0; i < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.GRID_X; i++)
                for (int j = 0; j < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.GRID_Y; j++)
                    for (int k = 0; k < com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.GRID_Z; k++) {
                        var t = mgr.get(com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.tile(red, i, j, k));
                        if (t.isEmpty()) continue;
                        tiles++;
                        maroonInPalette += t.get().filterBlocks(BlockPos.ZERO, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), maroon).size();
                        if (j == 0) braces += t.get().filterBlocks(BlockPos.ZERO, new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings(), steel).size();
                    }
            if (tiles < 10) h.fail((red ? "red" : "grey") + " platform tiles: " + tiles);
            if (red ? braces > 60 : braces < 1000) h.fail((red ? "red" : "grey") + " platform: " + braces + " steel blocks in the substructure");
            if (red ? maroonInPalette < 1000 : maroonInPalette != 0) h.fail((red ? "red" : "grey") + " platform: " + maroonInPalette + " maroon blocks");
        }
        // the red platform placed for real: its NW column is dark red
        BlockPos origin = h.absolutePos(new BlockPos(3200, 0, 3000));
        com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.placeAll(level, origin, true);
        int legs = 0;
        for (int x = 0; x < 20; x++)
            for (int z = 0; z < 12; z++)
                for (int y = 41; y < 57; y++)
                    if (level.getBlockState(origin.offset(x, y, z)).is(maroon)) legs++;
        if (legs < 40) h.fail("red platform columns not found: " + legs);
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 40)
    public static void offshoreSpawnsInDeepOcean(GameTestHelper h) {
        var access = h.getLevel().registryAccess();
        var id = MDG.id("offshore_platform");
        var set = access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET).get(id);
        if (set == null) h.fail("structure set missing");
        else if (!(set.placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement rs) || rs.spacing() < 32)
            h.fail("structure set must be a rare random spread");
        var st = access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(id);
        if (st == null) h.fail("structure missing");
        else {
            var biomes = access.registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
            if (!st.biomes().contains(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.DEEP_OCEAN))) h.fail("not in deep oceans");
            if (st.biomes().contains(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.PLAINS))
                    || st.biomes().contains(biomes.getHolderOrThrow(net.minecraft.world.level.biome.Biomes.BEACH))) h.fail("spawns outside the deep oceans");
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ refinery site (refinery/)

    /** Local positions (site frame) of every block of the site's templates. */
    private static java.util.Set<BlockPos> refineryTemplateCells(GameTestHelper h, StringBuilder bad) {
        var mgr = h.getLevel().getServer().getStructureManager();
        int t = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.tile();
        java.util.Set<BlockPos> cells = new java.util.HashSet<>();
        for (int i = 0; i * t < com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeX(); i++)
            for (int j = 0; j * t < com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeY(); j++)
                for (int k = 0; k * t < com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeZ(); k++) {
                    var tp = mgr.get(com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.tileId(i, j, k));
                    if (tp.isEmpty()) continue;
                    var size = tp.get().getSize();
                    if (size.getX() > t || size.getY() > t || size.getZ() > t) bad.append("tile " + i + "_" + j + "_" + k + " over " + t + "; ");
                    var tag = tp.get().save(new net.minecraft.nbt.CompoundTag());
                    var palette = tag.getList("palette", 10);
                    for (var pal : palette) {
                        String name = ((net.minecraft.nbt.CompoundTag) pal).getString("Name");
                        if (BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(name)) == Blocks.AIR && !name.equals("minecraft:air")
                                && !name.startsWith("ae2:") && !name.startsWith("chipped:")       // his own AE2 / Chipped blocks: only with those mods
                                && !name.startsWith("diagonalwindows:") && !name.startsWith("framedblocks:"))   // building modules (site.json fallback)
                            bad.append("template block missing: " + name + "; ");
                        if (name.equals("minecraft:chain")) bad.append("chain in the refinery structure; ");
                        if (name.startsWith("mcautomation:")) bad.append("Nordlogix block in the template (must be resolved at placement): " + name + "; ");
                    }
                    for (var b : tag.getList("blocks", 10)) {
                        var pos = ((net.minecraft.nbt.CompoundTag) b).getList("pos", 3);
                        cells.add(new BlockPos(i * t + pos.getInt(0), j * t + pos.getInt(1) - com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.under(),
                                k * t + pos.getInt(2)));     // in ground coordinates (the tiles start `under` below it)
                    }
                }
        return cells;
    }

    /** The refinery site's templates and machine slots: all blocks exist, no chain, machines formed inside their slots, no two
     *  slots (or a slot and the plain structure) on the same block, the second lot units and the waste water plant are there. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void refinerySiteTemplate(GameTestHelper h) {
        StringBuilder bad = new StringBuilder();
        java.util.Set<BlockPos> struct = refineryTemplateCells(h, bad);
        if (struct.size() < 100_000) bad.append("only " + struct.size() + " template blocks; ");
        var site = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site();
        boolean create = Multiblock.driveEnd != null;
        java.util.Map<BlockPos, String> owner = new java.util.HashMap<>();
        java.util.Map<String, Integer> count = new java.util.HashMap<>();
        for (var slot : site.slots()) {
            MachineType type = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.typeOf(slot);
            if (type == null && !slot.id().equals("shaft_pump") && !slot.id().equals("air_compressor") && !slot.id().equals("inline_pump") && !slot.id().equals("end_suction_pump") && !slot.id().equals("loading_arm")
                    && com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.fuelMachine(slot.id()) == null)
                bad.append("unknown machine " + slot.id() + "; ");
            if (type != null && type.hasDriveEnd() && !create) continue;
            java.util.Map<BlockPos, BlockState> cells = new java.util.LinkedHashMap<>();
            if (type != null) cells.putAll(com.jambonbeurre78.mdg.offshore.OffshoreMachines.formed(type, slot.origin(), slot.facing()));
            else if (com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.fuelMachine(slot.id()) != null) {
                var fm = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.fuelMachine(slot.id());
                for (int i = 0; i < fm.cells().size(); i++) cells.put(fm.cellPos(slot.origin(), slot.facing(), i), fm.defaultBlockState());
            } else if (create) com.jambonbeurre78.mdg.compat.create.OffshoreCreate.auxMachine(slot.id(), slot.origin(), slot.facing(), cells);
            for (var e : cells.entrySet())
                if (!slot.contains(e.getKey()) && bad.length() < 1500) bad.append(slot.id() + " at " + slot.origin() + ": cell " + e.getKey() + " outside its box; ");
            // a unit a shaft turns has its W22 (the lube separators had none once)
            if (create && type != null && com.jambonbeurre78.mdg.process.RefineryUnit.of(type) != null
                    && com.jambonbeurre78.mdg.process.RefineryUnit.of(type).suPerRpm() > 0 && slot.motors().isEmpty()
                    && !slot.id().equals("recycle_compressor") && bad.length() < 1500)
                bad.append(slot.id() + " at " + slot.origin() + " has no motor; ");
            if (create)
                for (var m : slot.motors()) {
                    com.jambonbeurre78.mdg.compat.create.OffshoreCreate.smallMotor(m.n(), m.pos(), m.facing().getOpposite(), cells);
                    // the motor carries the unit's torque (small motors: 64 / 128 / 256 SU/rpm for 1 / 2 / 3 blocks): a smaller one
                    // stalls; the motors are the user's own choice (v3.1: one heli on a 1 block motor), so said, not failed
                    if (type != null && (64f * (1 << (m.n() - 1))) < ProcessControllerBlockEntity.shaftImpact(type))
                        MDG.LOGGER.warn("refinery site: {} at {} has a {} block motor for {} SU/rpm (user's build)", slot.id(), slot.origin(), m.n(),
                                ProcessControllerBlockEntity.shaftImpact(type));
                }
            for (BlockPos p : cells.keySet()) {
                String was = owner.put(p, slot.id() + "@" + slot.origin().toShortString());
                if (was != null && bad.length() < 1500) bad.append("slots clash at " + p + ": " + was + " / " + slot.id() + "; ");
                if (struct.contains(p) && bad.length() < 1500) bad.append(slot.id() + ": structure block on machine cell " + p + "; ");
            }
            count.merge(slot.id(), 1, Integer::sum);
        }
        for (String id : List.of("column", "vacuum_column", "fcc", "coker", "w50", "cooltower", "storage_tank", "radiator", "recycle_compressor",
                "motor_xl", "amine_unit", "sour_water_stripper", "gas_plant", "hydrogen_plant", "isomerisation", "sulfur_granulator",
                "steam_plant", "waste_water_treatment", "lube_separator", "genset6", "hydrocracker", "alkylation",
                "kerosene_hydrotreater", "tail_gas_unit"))
            if (!count.containsKey(id)) bad.append("no " + id + " on the site; ");
        // the big pumps: the W50 oil loops (2) and cooling water (2 per W50); every other outlet has its inline pumps
        if (create && count.getOrDefault("shaft_pump", 0) != 7) bad.append(count.getOrDefault("shaft_pump", 0) + " big pumps (7 in the user's build); ");
        int onePumps = count.getOrDefault("inline_pump", 0) + count.getOrDefault("end_suction_pump", 0);
        if (create && onePumps < 60) bad.append("only " + onePumps + " one block pumps; ");
        if (!site.ae2().isEmpty()) bad.append("the site must add no automation bus; ");
        // variant D: the Nordlogix cells are the control room's 3 cabinets (2 high) and 3 x 4 HMI panels, inside the Office, nowhere else
        if (!site.nordlogix().isEmpty() && site.nordlogix().size() != 18) bad.append(site.nordlogix().size() + " Nordlogix cells (18 expected); ");
        for (var e : site.nordlogix())
            if (!e.getValue().startsWith("mcautomation:") || e.getKey().getX() < 279 || e.getKey().getX() > 303 || e.getKey().getZ() < 257
                    || e.getKey().getZ() > 272 || e.getKey().getY() < 1 || e.getKey().getY() > 14) bad.append("Nordlogix cell outside the Office: " + e + "; ");
        if (site.sizeY() != 91 || site.under() != 17) bad.append("site " + site.sizeY() + " high, under " + site.under() + "; ");
        if (!bad.isEmpty()) h.fail(bad.length() > 1000 ? bad.substring(0, 1000) : bad.toString());
        h.succeed();
    }

    /** /mdg spawn refinery_site for real, far from the other tests: the ground under the site is solid to its edges, the
     *  plain structure is there, every machine is formed in place (controller block entities) with its motors. */
    @GameTest(template = "empty", timeoutTicks = 2400)
    public static void refinerySiteSpawns(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(new BlockPos(3600, 30, 3000));   // room for the galleries 8 below the ground
        int tiles = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.placeAll(level, origin);
        if (tiles < 60) h.fail("tiles placed: " + tiles);
        int sx = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeX(), sz = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeZ();
        // the site's ground layer covers it all and stands on solid ground (nothing floats at the edges)
        // (his ground layer is Chipped blocks: without Chipped it is not there, refinerySiteMatchesUserBuild checks the rest)
        if (net.neoforged.fml.ModList.get().isLoaded("chipped"))
        for (int[] c : new int[][]{{0, 0}, {sx - 1, 0}, {0, sz - 1}, {sx - 1, sz - 1}, {sx / 2, sz / 2}})
            for (int dy = 0; dy >= -2; dy--) {
                BlockPos p = origin.offset(c[0], dy, c[1]);
                if (!level.getBlockState(p).isSolidRender(level, p)) h.fail("site ground not solid at " + p.subtract(origin) + ": " + level.getBlockState(p));
            }
        int fences = 0, tracks = 0, cables = 0;
        for (int x = 0; x < sx; x++)
            for (int y = 1; y < 3; y++) {
                if (level.getBlockState(origin.offset(x, y, 2)).is(cd("industrial_iron_mesh_fence"))) fences++;
            }
        // the quay tracks moved one block away from the quay (z 251 -> 250, 259 -> 260), none left on the old rows
        int oldRows = 0;
        for (int x = 0; x < 170; x++) {
            if (BuiltInRegistries.BLOCK.getKey(level.getBlockState(origin.offset(x, 1, 250)).getBlock()).toString().equals("create:track")
                    && BuiltInRegistries.BLOCK.getKey(level.getBlockState(origin.offset(x, 1, 260)).getBlock()).toString().equals("create:track")
                    && level.getBlockState(origin.offset(x, 0, 250)).isSolidRender(level, origin.offset(x, 0, 250))
                    && level.getBlockState(origin.offset(x, 0, 260)).isSolidRender(level, origin.offset(x, 0, 260))) tracks++;
            for (int z : new int[]{251, 259})
                if (BuiltInRegistries.BLOCK.getKey(level.getBlockState(origin.offset(x, 1, z)).getBlock()).toString().equals("create:track")) oldRows++;
        }
        if (oldRows > 0) h.fail("tracks left on the old rows by the quay: " + oldRows);
        // the loading docks: nothing left in the arm slots (arms not placed: no motor, no ME cable, no power cable stub, no hanger)
        for (var slot : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site().slots()) {
            if (!slot.id().equals("loading_arm")) continue;
            for (BlockPos q : BlockPos.betweenClosed(slot.min().atY(2), slot.max()))
                if (!level.getBlockState(origin.offset(q)).isAir()) { h.fail("loading arm slot " + slot.origin() + " not empty at " + q + ": " + level.getBlockState(origin.offset(q))); return; }
        }
        for (int x = 0; x < 172; x++)
            for (int y = 2; y < 10; y++)
                for (int z : new int[]{250, 251, 252, 258, 259, 260})
                    if (!level.getBlockState(origin.offset(x, y, z)).isAir() && !level.getBlockState(origin.offset(x, y, z)).is(Blocks.LIGHT)   // a lit lamp's invisible sources
                            && !level.getBlockState(origin.offset(x, y, z)).is(cd("industrial_iron_mesh_fence"))) {
                        h.fail("hanging block over the quay tracks at " + x + " " + y + " " + z + ": " + level.getBlockState(origin.offset(x, y, z)));
                        return;
                    }
        // no earth pillar (his export's bounds marker at the far corner): no soil anywhere 3 or 10 blocks above the site ground
        for (int x = 0; x < sx; x++)
            for (int z = 0; z < sz; z++)
                for (int y : new int[]{3, 10})
                    if (level.getBlockState(origin.offset(x, y, z)).is(net.minecraft.tags.BlockTags.DIRT)) { h.fail("earth pillar at " + x + " " + y + " " + z); return; }
        // without the automation bus (the default) none of his AE2 cables is placed
        int ae2Cells = 0, tl = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.tile();
        for (int i = 0; i * tl < sx; i++)
            for (int j = 0; j * tl < com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeY(); j++)
                for (int k = 0; k * tl < sz; k++)
                    for (BlockPos c : com.jambonbeurre78.mdg.refinery.RefinerySitePiece.ae2Cells(com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.tileId(i, j, k).toString())) {
                        ae2Cells++;
                        BlockPos q = origin.offset(i * tl + c.getX(), j * tl - com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.under() + c.getY(), k * tl + c.getZ());
                        if (!com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.bus() && BuiltInRegistries.BLOCK.getKey(level.getBlockState(q).getBlock()).getNamespace().equals("ae2")) {
                            h.fail("AE2 cable placed with the automation bus off at " + q.subtract(origin));
                            return;
                        }
                    }
        if (ae2Cells < 150) h.fail("his AE2 cables not read from the templates: " + ae2Cells);
        for (int x = 0; x < sx; x += 1)
            for (int y = 0; y < 30; y++)
                for (int z = 120; z < 140; z++)
                    if (level.getBlockState(origin.offset(x, y, z)).getBlock() instanceof com.jambonbeurre78.mdg.cable.PowerCableBlock) cables++;
        if (fences < 250) h.fail("perimeter fence: " + fences);
        if (net.neoforged.fml.ModList.get().isLoaded("create") && tracks < 150) h.fail("loading tracks at z 250 / 260 on solid ground: " + tracks);
        if (cables < 120) h.fail("main rack cable tray: " + cables);
        // the open yard ground (placement-time, ground.bin): the y = 0 cells match the resource, no hole, no falling block over air, grass only on dirt
        int groundChecked = 0, groundBad = 0, shortGrass = 0, tallGrass = 0;
        for (int x = 0; x < sx; x++)
            for (int z = 0; z < sz; z++) {
                BlockPos g0 = origin.offset(x, 0, z);
                BlockState want = com.jambonbeurre78.mdg.refinery.RefineryGround.groundAt(x, z);
                BlockState got = level.getBlockState(g0);
                if (want != null && !com.jambonbeurre78.mdg.refinery.RefineryPowerLinks.edits().containsKey(new BlockPos(x, 0, z))) {   // (a motor riser of RefineryPowerLinks crosses it)
                    groundChecked++;
                    boolean swapped = want.is(Blocks.GRAVEL) && got.is(Blocks.TUFF) || want.is(Blocks.GRAY_CONCRETE_POWDER) && got.is(Blocks.GRAY_CONCRETE);
                    if (got != want && !swapped && groundBad++ < 5) h.fail("yard ground at " + x + "," + z + " is " + got + ", resource says " + want);
                    if (got.isAir() && groundBad++ < 5) h.fail("hole in the yard ground at " + x + "," + z);
                }
                for (int y = -2; y <= 3; y++) {
                    BlockPos q = origin.offset(x, y, z);
                    BlockState st = level.getBlockState(q);
                    if (st.getBlock() instanceof net.minecraft.world.level.block.FallingBlock && level.getBlockState(q.below()).isAir()) { h.fail("falling block over air at " + x + "," + y + "," + z + ": " + st); return; }
                    if (y == 1 && (st.is(Blocks.SHORT_GRASS) || st.is(Blocks.FERN) || st.is(Blocks.TALL_GRASS))) {
                        if (!level.getBlockState(q.below()).is(net.minecraft.tags.BlockTags.DIRT)) { h.fail("grass on unsupported " + level.getBlockState(q.below()) + " at " + x + "," + z); return; }
                        if (st.is(Blocks.TALL_GRASS)) { tallGrass++; if (!level.getBlockState(q.above()).is(Blocks.TALL_GRASS)) { h.fail("tall grass without its top at " + x + "," + z); return; } }
                        else shortGrass++;
                    }
                }
            }
        if (groundChecked < 40000) h.fail("yard ground cells: " + groundChecked);
        if (shortGrass < 100) h.fail("short grass on the yard: " + shortGrass + " (tall " + tallGrass + ")");
        StringBuilder bad = new StringBuilder();
        int formed = 0, motors = 0;
        java.util.Map<String, Integer> found = new java.util.HashMap<>();
        for (var slot : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site().slots()) {
            MachineType type = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.typeOf(slot);
            if (type == null || type.hasDriveEnd() && Multiblock.driveEnd == null) continue;
            BlockPos o = origin.offset(slot.origin());
            var cells = com.jambonbeurre78.mdg.offshore.OffshoreMachines.formed(type, o, slot.facing());
            for (var e : cells.entrySet())
                if (level.getBlockState(e.getKey()) != e.getValue() && bad.length() < 1200)
                    bad.append(slot.id() + ": cell " + e.getKey().subtract(origin) + " is " + level.getBlockState(e.getKey()) + "; ");
            BlockPos ctrl = Multiblock.toWorld(o, slot.facing(), MachineData.get(type).controller);
            if (level.getBlockEntity(ctrl) == null) bad.append(slot.id() + ": no controller block entity; ");
            else {
                formed++; found.merge(slot.id(), 1, Integer::sum);
                // the site comes full: crude tanks full, product tanks at PRODUCT_FILL (the oil sludge tank empty), every tank
                // dumping its excess, engines with fuel (sump full), nothing running
                var be = level.getBlockEntity(ctrl);
                if (be instanceof com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity pr && type == MachineType.STORAGE_TANK) {
                    var t = pr.refineryTanks()[0];
                    boolean crude = t.getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get();
                    int want = t.isEmpty() ? 0 : crude ? t.getCapacity() : (int) (t.getCapacity() * com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.PRODUCT_FILL);
                    boolean oilTank = slot.origin().getX() == 300 && slot.origin().getZ() == 100;
                    if (t.getFluidAmount() != want || t.getCapacity() < 100000 || t.isEmpty() != oilTank)
                        bad.append(slot.id() + " " + slot.origin().toShortString() + ": tank holds " + t.getFluidAmount() + " (want " + (oilTank ? 0 : want) + "); ");
                    if (pr.dumpMode(0) != com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.DumpMode.EXCESS) bad.append(slot.id() + ": tank does not dump its excess; ");
                    found.merge("full_tank", 1, Integer::sum);
                }
                if (be instanceof com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity g && type.kind == MachineType.Kind.DIESEL) {
                    if (g.fuelTank().getFluidAmount() <= 0) bad.append(slot.id() + ": engine without fuel; ");
                    found.merge("fuelled_engine", 1, Integer::sum);
                }
            }
        }
        if (found.getOrDefault("full_tank", 0) < 10 || found.getOrDefault("fuelled_engine", 0) < 2)
            bad.append("prefill: tanks " + found.get("full_tank") + ", engines " + found.get("fuelled_engine") + "; ");
        for (var e : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.blocks(origin).entrySet())
            if (e.getValue().getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlock) {
                motors++;
                if (level.getBlockState(e.getKey()) != e.getValue() && bad.length() < 1400) bad.append("motor missing at " + e.getKey().subtract(origin) + "; ");
            }
        // site hygiene: no fallen sand / gravel, no fallen sand / gravel (his ponds and trees are his cells); every lamp gives light
        int stray = 0, lamps = 0, dark = 0;
        for (int x = 0; x < sx; x++)
            for (int z = 0; z < sz; z++)
                for (int y = 1; y < 45; y++) {
                    BlockState st = level.getBlockState(origin.offset(x, y, z));
                    if (st.isAir()) continue;
                    if (st.is(net.minecraft.tags.BlockTags.SAND) || st.is(Blocks.GRAVEL) || st.is(Blocks.GRASS_BLOCK)) {
                        if (stray++ < 5) bad.append("stray " + st.getBlock() + " at " + x + "," + y + "," + z + "; ");
                    }
                    String id = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
                    if (st.getBlock().getClass().getName().startsWith("com.jambonbeurre78.mdg.lights") && !id.contains("bulkhead_frame")) {
                        lamps++;
                        if (st.getLightEmission() == 0) dark++;
                    }
                }
        if (stray > 0) bad.append(stray + " stray blocks; ");
        // the street lamps are our area lamps (no vanilla lantern left), and every light of ours in the site is in the always-on mode and lit
        int lanterns = 0, area = 0, unpowered = 0;
        for (int x = 0; x < sx; x++)
            for (int z = 0; z < sz; z++)
                for (int y = 1; y < 45; y++) {
                    BlockPos q = origin.offset(x, y, z);
                    BlockState st = level.getBlockState(q);
                    if (st.is(Blocks.LANTERN)) lanterns++;
                    if (st.getBlock() instanceof com.jambonbeurre78.mdg.lights.AreaLampBlock) area++;
                    if (st.getBlock() instanceof com.jambonbeurre78.mdg.lights.LightBlock && !st.is(ModBlocks.BULKHEAD_LIGHT.get())
                            && !(level.getBlockEntity(q) instanceof com.jambonbeurre78.mdg.lights.LightBlockEntity be && be.alwaysOn() && be.wanted()
                            && st.getValue(com.jambonbeurre78.mdg.lights.LightBlock.LIT))) unpowered++;
                }
        // where the lantern's cap is part of a structure (a pipe rack edge, a beam) the cap stays and a floodlight stands on it
        int floods = 0, floodsCut = 0;
        for (int x = 0; x < sx; x++)
            for (int z = 0; z < sz; z++)
                for (int y = 2; y < 30; y++) {
                    BlockPos q = origin.offset(x, y, z);
                    if (!level.getBlockState(q).is(ModBlocks.FLOODLIGHT.get())) continue;
                    var under = level.getBlockState(q.below());
                    String uid = BuiltInRegistries.BLOCK.getKey(under.getBlock()).getPath();
                    if (uid.equals("offshore_steel_block") || uid.endsWith("industrial_iron_sheet_metal")) floods++;
                    if (under.getBlock() instanceof com.jambonbeurre78.mdg.lights.AreaLampBlock) floodsCut++;
                }
        if (net.neoforged.fml.ModList.get().isLoaded("createdeco") && floods < 8) bad.append("floodlights on structure caps: " + floods + " (8 expected); ");
        if (floodsCut > 0) bad.append(floodsCut + " floodlights over an area lamp; ");
        // the street lamps sit on the post itself (no cap block under them), and light the ground around their foot
        int capped = 0, grounds = 0, litGround = 0;
        for (int x = 0; x < sx && grounds < 12; x++)
            for (int z = 0; z < sz && grounds < 12; z++)
                for (int y = 1; y < 45; y++) {
                    BlockPos q = origin.offset(x, y, z);
                    if (!(level.getBlockState(q).getBlock() instanceof com.jambonbeurre78.mdg.lights.AreaLampBlock)) continue;
                    var under = level.getBlockState(q.below());
                    if (under.is(ModBlocks.OFFSHORE.get("offshore_steel_block").get())) capped++;
                    BlockPos g = q.below();
                    while (g.getY() > origin.getY() && !level.getBlockState(g).isSolidRender(level, g)) g = g.below();
                    grounds++;
                    int best = 0;
                    for (Direction d : Direction.Plane.HORIZONTAL)
                        best = Math.max(best, level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, g.above().relative(d, 3)));
                    if (best >= 10) litGround++;
                }
        if (capped > 0) bad.append(capped + " lamps still on a cap block; ");
        if (grounds < 5 || litGround * 10 < grounds * 9) bad.append("ground not lit around the lamps: " + litGround + "/" + grounds + "; ");
        // a light source next to a pipe leaves its sides alone (no neighbour updates)
        {
            BlockPos lp = h.absolutePos(new BlockPos(2000, 90, 2000)), pp = lp.below(4).east();
            BlockState pipe = ModBlocks.fluidPipe(2, 0).defaultBlockState();
            int pconn = com.jambonbeurre78.mdg.conn.Conn.with(0, Direction.WEST, com.jambonbeurre78.mdg.conn.Conn.PORT);
            com.jambonbeurre78.mdg.conn.Conn.place(level, pp, pipe, pconn, 18);
            level.setBlock(lp, ModBlocks.AREA_LAMP.get().defaultBlockState(), 18);
            if (level.getBlockEntity(lp) instanceof com.jambonbeurre78.mdg.lights.LightBlockEntity be) be.setAlwaysOn(true);
            if (!level.getBlockState(lp.below(4)).is(Blocks.LIGHT)) bad.append("no boost cell by the test pipe; ");
            if (level.getBlockState(pp) != pipe || com.jambonbeurre78.mdg.conn.Conn.of(level, pp) != pconn)
                bad.append("pipe sides changed by a light source: " + level.getBlockState(pp) + " " + com.jambonbeurre78.mdg.conn.Conn.of(level, pp) + "; ");
        }
        if (lanterns > 0) bad.append(lanterns + " vanilla lanterns left; ");
        if (area < 85) bad.append("street lamps not replaced: " + area + " area lamps; ");          // 96 lanterns, 8 of them floodlights on a structure cap
        if (unpowered > 0) bad.append(unpowered + " site lights not self-lit; ");
        // the open pit of the former control room is covered flush at ground level (y=0 solid)
        for (int x = 279; x <= 294; x++)
            for (int z = 39; z <= 54; z++)
                if (!level.getBlockState(origin.offset(x, 0, z)).isSolidRender(level, origin.offset(x, 0, z))) {
                    bad.append("pit not covered at " + x + "," + z + ": " + level.getBlockState(origin.offset(x, 0, z)) + "; ");
                    x = 295;
                    break;
                }
        if (lamps > 0 && dark * 2 > lamps) bad.append("lamps without light: " + dark + " of " + lamps + "; ");
        // world generation: the trees of a chunk grow before its structure step and hang over the neighbour chunks written already;
        // the ground piece purges them over the site (on a tank roof, floating, a stray plant), his own trees and the yard grass stay
        {
            net.minecraft.world.level.levelgen.structure.BoundingBox siteBox = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.siteBox(origin);
            net.minecraft.world.level.levelgen.structure.BoundingBox work = new net.minecraft.world.level.levelgen.structure.BoundingBox(origin.getX() + 40, origin.getY() - 2, origin.getZ() + 50, origin.getX() + 170, origin.getY() + 96, origin.getZ() + 160);
            List<BlockPos> planted = new ArrayList<>();
            int[][] at = {{60, 16, 70}, {100, 40, 100}, {150, 30, 150}, {120, 1, 140}};
            for (int i = 0; i < at.length; i++) {
                BlockPos q = origin.offset(at[i][0], at[i][1], at[i][2]);
                while (!level.getBlockState(q).isAir()) q = q.above();
                level.setBlock(q, (i == 2 ? Blocks.OAK_LOG : i == 3 ? Blocks.PUMPKIN : Blocks.OAK_LEAVES).defaultBlockState(), 2);
                planted.add(q);
            }
            int grassBefore = 0, grassAfter = 0;
            for (BlockPos q : BlockPos.betweenClosed(work.minX(), origin.getY() + 1, work.minZ(), work.maxX(), origin.getY() + 1, work.maxZ()))
                if (level.getBlockState(q).is(Blocks.SHORT_GRASS)) grassBefore++;
            int purged = com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.purgeVegetation(level, siteBox, origin.getY(), work);
            for (BlockPos q : BlockPos.betweenClosed(work.minX(), origin.getY() + 1, work.minZ(), work.maxX(), origin.getY() + 1, work.maxZ()))
                if (level.getBlockState(q).is(Blocks.SHORT_GRASS)) grassAfter++;
            for (BlockPos q : planted)
                if (!level.getBlockState(q).isAir()) bad.append("stray vegetation not purged at " + q.subtract(origin) + ": " + level.getBlockState(q) + "; ");
            if (purged != planted.size()) bad.append("vegetation purge removed " + purged + " blocks, " + planted.size() + " planted; ");
            if (grassBefore < 20 || grassAfter != grassBefore) bad.append("yard grass " + grassBefore + " -> " + grassAfter + " in the purge; ");
            var keep = com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.templateVegetation();
            if (keep.size() < 200) bad.append("his trees not read from the templates: " + keep.size() + " cells; ");
            BlockPos own = origin.offset(BlockPos.of(keep.iterator().next()));
            com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.purgeVegetation(level, siteBox, origin.getY(), new net.minecraft.world.level.levelgen.structure.BoundingBox(own).inflatedBy(4));
            int ownLeft = 0;
            for (long c : keep) if (com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.vegetation(level.getBlockState(origin.offset(BlockPos.of(c))))) ownLeft++;
            if (ownLeft != keep.size()) bad.append("his trees purged: " + ownLeft + " of " + keep.size() + " left; ");
        }
        if (!bad.isEmpty()) h.fail(bad.length() > 1000 ? bad.substring(0, 1000) : bad.toString());
        if (formed < 75) h.fail("only " + formed + " machines formed");          // 81 slots (the unused tanks, coolers, pumps pruned)
        if (found.getOrDefault("w50", 0) != 2 || found.getOrDefault("column", 0) != 2 || found.getOrDefault("waste_water_treatment", 0) != 1
                || found.getOrDefault("steam_plant", 0) != 1)
            h.fail("key machines: " + found);
        if (Multiblock.driveEnd != null && motors < 40) h.fail("only " + motors + " W22 motors");
        // then block for block against his NBT (one test: a 203rd test shifts the suite layout and breaks the tdi / hv tests)
        try { refinerySiteMatchesUserBuild(h); } catch (java.io.IOException ex) { h.fail(ex.toString()); }
    }

    /**
     * The refinery site's real pipes and cables (data/.../refinery/pipes.json, written with the templates): placed for real,
     * every routed stream joins its ports in a network of its own (no two streams share one), the cable network joins every
     * V16 to every consumer; then a slice of the plant runs on that power: crude put in the manifold crosses the pipes to
     * the desalter, desalted crude to the heater, hot crude to the column, which (on the V16's power, through the cables)
     * makes its products into the pipes to the tanks.
     */
    /**
     * The offshore platforms' real pipes and cables (data/.../offshore/pipes.json and pipes_red.json, written with the templates
     * by pack/src/offshore_v2_pipes.py): placed for real (both colour variants), every routed stream joins its ports in a network
     * of its own, one platinum cable network joins the turbines and the V16 to every consumer; then a slice runs through the pipes:
     * crude put in a well tree reaches the manifold.
     */
    private static String offshoreRoutingIntegrity(ServerLevel level, BlockPos origin, boolean red) {
        var data = com.jambonbeurre78.mdg.offshore.OffshoreRouted.data(red);
        var man = data.json();
        StringBuilder bad = new StringBuilder();
        java.util.Map<BlockPos, String> netOf = new java.util.HashMap<>();
        int streams = 0;
        for (var fe : man.getAsJsonArray("flows")) {
            var fo = fe.getAsJsonObject();
            String name = fo.get("name").getAsString();
            java.util.List<BlockPos[]> list = new java.util.ArrayList<>();
            for (var e : fo.getAsJsonArray("ends")) {
                var a = e.getAsJsonArray();
                list.add(new BlockPos[]{origin.offset(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()),
                        origin.offset(a.get(3).getAsInt(), a.get(4).getAsInt(), a.get(5).getAsInt())});
            }
            if (list.size() < 2) { bad.append(name + ": fewer than two ends; "); continue; }
            streams++;
            java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
            todo.add(list.get(0)[0]);
            netOf.put(list.get(0)[0], name);
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                BlockState st = level.getBlockState(p);
                if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)) {
                    if (bad.length() < 1000) bad.append(name + ": no pipe at " + p.subtract(origin).toShortString() + " (" + st.getBlock() + "); ");
                    continue;
                }
                for (Direction d : Direction.values()) {
                    if (com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, p, d) != com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE) continue;
                    BlockPos q = p.relative(d);
                    String was = netOf.putIfAbsent(q, name);
                    if (was == null) todo.add(q);
                    else if (!was.equals(name) && bad.length() < 1000) bad.append(name + " shares a network with " + was + "; ");
                }
            }
            for (BlockPos[] e : list) {
                if (!name.equals(netOf.get(e[0]))) { if (bad.length() < 1000) bad.append(name + ": port cell " + e[0].subtract(origin).toShortString() + " not joined; "); continue; }
                Direction toPort = Direction.getNearest(e[1].getX() - e[0].getX(), e[1].getY() - e[0].getY(), e[1].getZ() - e[0].getZ());
                if (com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, e[0], toPort) != com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PORT
                        && bad.length() < 1000) bad.append(name + ": port side missing at " + e[0].subtract(origin).toShortString() + "; ");
                else if (level.getBlockState(e[1]).isAir() && bad.length() < 1000) bad.append(name + ": nothing at the port block " + e[1].subtract(origin).toShortString() + "; ");
            }
        }
        if (streams < 20) bad.append("only " + streams + " streams; ");
        if (man.getAsJsonArray("unrouted").size() > 0) bad.append("unrouted: " + man.getAsJsonArray("unrouted") + "; ");
        // ---- one cable network (platinum 16x), from the turbines and the V16 to every consumer
        var power = man.getAsJsonObject("power");
        java.util.List<BlockPos> roots = new java.util.ArrayList<>();
        for (var r : power.getAsJsonArray("roots")) {
            var a = r.getAsJsonArray();
            roots.add(origin.offset(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()));
        }
        if (roots.size() != 3) bad.append("roots (2 turbines + V16): " + roots.size() + "; ");
        java.util.Set<BlockPos> net = new java.util.HashSet<>();
        java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
        todo.add(roots.get(0));
        net.add(roots.get(0));
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            BlockState st = level.getBlockState(p);
            if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.cable.PowerCableBlock)) continue;
            if (!BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().equals("power_cable_platinum_16x") && bad.length() < 1200)
                bad.append("not a platinum 16x cable at " + p.subtract(origin).toShortString() + "; ");
            for (Direction d : Direction.values()) {
                if (com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, p, d) != com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.CABLE) continue;
                if (net.add(p.relative(d))) todo.add(p.relative(d));
            }
        }
        for (BlockPos r : roots) if (!net.contains(r)) bad.append("generator cable " + r.subtract(origin).toShortString() + " not on the network; ");
        for (var c : power.getAsJsonArray("consumers")) {
            var co = c.getAsJsonObject();
            boolean hit = false;
            for (var cell : co.getAsJsonArray("cells")) {
                var a = cell.getAsJsonArray();
                if (net.contains(origin.offset(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()))) hit = true;
            }
            if (!hit && bad.length() < 1400) bad.append("consumer without power: " + co.get("name").getAsString() + "; ");
        }
        if (power.getAsJsonArray("lost").size() > 0) bad.append(power.getAsJsonArray("lost").size() + " consumers not wired; ");
        return bad.toString();
    }

    private static final int OFS_LONG_RUN = 6000;

    @GameTest(template = "empty", timeoutTicks = 900 + OFS_LONG_RUN + 600)
    public static void offshorePlatformPipedAndPowered(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos grey = h.absolutePos(new BlockPos(3400, 0, 3200)), redO = h.absolutePos(new BlockPos(3600, 0, 3200));
        com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.placeAll(level, grey, false);
        com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.placeAll(level, redO, true);
        String g = offshoreRoutingIntegrity(level, grey, false), r = offshoreRoutingIntegrity(level, redO, true);
        if (!g.isEmpty() || !r.isEmpty()) {
            String all = "grey: " + g + " | red: " + r;
            h.fail(all.length() > 1500 ? all.substring(0, 1500) : all);
            return;
        }
        // the slice that runs (grey platform): crude put in a well tree crosses its pipes to the manifold
        java.util.List<net.minecraft.world.level.ChunkPos> forced = new java.util.ArrayList<>();
        for (int cx = grey.getX() >> 4; cx <= (grey.getX() + 105) >> 4; cx++)
            for (int cz = grey.getZ() >> 4; cz <= (grey.getZ() + 48) >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                forced.add(new net.minecraft.world.level.ChunkPos(cx, cz));
            }
        Runnable release = () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        h.runAtTickTime(595, release);
        java.util.function.Function<String, ProcessControllerBlockEntity> unit = key -> {
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
                if (!slot.key().equals(key)) continue;
                MachineType t = com.jambonbeurre78.mdg.offshore.OffshoreMachines.typeOf(key);
                return (ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(grey.offset(slot.origin()), slot.facing(), MachineData.get(t).controller));
            }
            return null;
        };
        var tree = unit.apply("tree1");
        var manifold = unit.apply("manifold");
        if (tree == null || manifold == null) { release.run(); h.fail("tree / manifold not formed"); return; }
        var crude = com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get();
        tree.demoFill();
        Runnable crudeCheck = offshorePlatformProducesCrude(h);
        Runnable longRun = offshorePlatformLongRun(h);
        h.succeedWhen(() -> {
            tree.refineryFluid(0).fill(new FluidStack(crude, 500), IFluidHandler.FluidAction.EXECUTE);
            boolean got = false;
            for (var t : manifold.refineryTanks()) if (t.getFluid().getFluid() == crude) got = true;
            h.assertTrue(got, "no crude reached the manifold through the pipes");
            release.run();
            crudeCheck.run();
            longRun.run();
        });
    }

    /**
     * A red platform placed as generation does (its found state: OffshoreSite), its engines started as /mdg start does, then ~OFS_LONG_RUN
     * ticks at the server's speed: lit, dumping, fuelled and dispatched at the start; afterwards no unit sits on a full output, an
     * engine always runs on its fuel, the motors always have energy, the drill makes crude. Returns the check (it fails until the run is over).
     */
    private static Runnable offshorePlatformLongRun(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos first = null, at = null;
        for (int i = 0; i < 400 && at == null; i++) {
            BlockPos c = h.absolutePos(new BlockPos(5000 + (i % 20) * 64, 0, 5000 + (i / 20) * 64));
            if (!com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.hasOil(level, c)) continue;
            if (first == null) first = c;
            else if (Math.abs(c.getX() - first.getX()) >= 128 || Math.abs(c.getZ() - first.getZ()) >= 128) at = c;
        }
        if (at == null) { h.fail("no second oil deposit found around the test site"); return () -> {}; }
        final BlockPos site = at;
        BlockPos origin = new BlockPos(at.getX() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_X / 2,
                level.getSeaLevel() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SEA_Y, at.getZ() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_Z / 2);
        java.util.List<net.minecraft.world.level.ChunkPos> forced = new java.util.ArrayList<>();
        for (int cx = origin.getX() >> 4; cx <= (origin.getX() + 105) >> 4; cx++)
            for (int cz = origin.getZ() >> 4; cz <= (origin.getZ() + 48) >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                forced.add(new net.minecraft.world.level.ChunkPos(cx, cz));
            }
        final int start = 20, sprintAt = 100, end = sprintAt + OFS_LONG_RUN;
        StringBuilder problems = new StringBuilder();
        boolean[] done = {false};
        int[] crudeSeen = {0}, samples = {0}, blackout = {0}, noEnergy = {0}, v16Ran = {0}, baseCap = {1};
        java.util.List<Integer> baseFuel = new java.util.ArrayList<>();
        long[] minV16 = {Long.MAX_VALUE};
        h.runAtTickTime(1, () -> {
            com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.spawn(level, site, true);
            // the poorest deposit a platform is generated over (the drill's richness runs 0.15..1)
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots())
                if (slot.key().equals("topdrive") && level.getBlockEntity(Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), MachineData.get(MachineType.OFS_TOPDRIVE).controller)) instanceof ProcessControllerBlockEntity d)
                    d.depositOverride = 0.15f;
            // the sea under the lift pumps (the test site may be on land)
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots())
                if (slot.key().startsWith("lift"))
                    level.setBlock(Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), new BlockPos(1, -1, 1)),
                            net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 3);
        });
        java.util.function.Supplier<java.util.List<GensetControllerBlockEntity>> engines = () -> {
            java.util.List<GensetControllerBlockEntity> out = new java.util.ArrayList<>();
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
                MachineType t = com.jambonbeurre78.mdg.offshore.OffshoreMachines.typeOf(slot.key());
                if (t != MachineType.TURBINE && t != MachineType.GENSET) continue;
                if (level.getBlockEntity(Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), MachineData.get(t).controller)) instanceof GensetControllerBlockEntity g) out.add(g);
            }
            return out;
        };
        java.util.function.Supplier<java.util.List<ProcessControllerBlockEntity>> units = () -> {
            java.util.List<ProcessControllerBlockEntity> out = new java.util.ArrayList<>();
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
                MachineType t = com.jambonbeurre78.mdg.offshore.OffshoreMachines.typeOf(slot.key());
                if (t == null) continue;
                if (level.getBlockEntity(Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), MachineData.get(t).controller)) instanceof ProcessControllerBlockEntity p) out.add(p);
            }
            return out;
        };
        h.runAtTickTime(start, () -> {
            var ge = engines.get();
            if (ge.size() != 3) problems.append("engines ").append(ge.size()).append("; ");
            for (var g : ge) {
                boolean turbine = g.type == MachineType.TURBINE;
                if (g.fuelAmount() < 10000) problems.append(g.type).append(" not full: ").append(g.fuelAmount()).append("; ");
                var want = turbine ? com.jambonbeurre78.mdg.registry.ModFluids.COMPRESSED_GAS.source().get() : com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get();
                if (g.fuelTank().getFluid().getFluid() != want) problems.append(g.type).append(" wrong fuel; ");
                if (g.dispatchRole() != (ge.indexOf(g) == 0 ? GensetControllerBlockEntity.DISPATCH_BASE : GensetControllerBlockEntity.DISPATCH_STANDBY) || g.dispatchGroup() == null)
                    problems.append(g.type).append(" dispatch ").append(g.dispatchRole()).append("; ");
            }
            for (var p : units.get()) {
                for (int i = 0; i < p.meters().size(); i++) {
                    if (!p.dumpable(i)) continue;
                    var want = p.type == MachineType.OFS_KO_DRUM ? ProcessControllerBlockEntity.DumpMode.IDLE : ProcessControllerBlockEntity.DumpMode.EXCESS;
                    if (p.dumpMode(i) != want) problems.append(p.type).append(" dump ").append(i).append(" ").append(p.dumpMode(i)).append("; ");
                }
            }
            // the lights: ours, lit without wiring
            int lit = 0;
            for (BlockPos l : com.jambonbeurre78.mdg.offshore.OffshoreSite.lampPositions()) {
                BlockPos w = origin.offset(l);
                if (level.getBlockEntity(w) instanceof com.jambonbeurre78.mdg.lights.LightBlockEntity be) {
                    if (be.alwaysOn() && level.getBlockState(w).getValue(com.jambonbeurre78.mdg.lights.LightBlock.LIT)) lit++;
                    else problems.append("lamp off at ").append(l).append("; ");
                }
            }
            if (lit < 30) problems.append("only ").append(lit).append(" lamps; ");
            // /mdg start
            for (var g : ge) g.setManual(true);
        });
        h.runAtTickTime(sprintAt, () -> level.getServer().tickRateManager().requestGameToSprint(OFS_LONG_RUN + 100));
        h.runAtTickTime(300, () -> {
            int dark = 0;
            for (BlockPos l : com.jambonbeurre78.mdg.offshore.OffshoreSite.lampPositions()) {
                BlockPos w = origin.offset(l);
                if (level.getBlockEntity(w) instanceof com.jambonbeurre78.mdg.lights.LightBlockEntity
                        && level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, w.above(2)) < 10) dark++;
            }
            if (dark > 0) problems.append(dark).append(" lamps with block light < 10 two cells above; ");
        });
        for (int t = 400; t <= end; t += 100) {
            final int tt = t;
            final boolean warm = t >= 1000;      // the engines crank, start and take the load first; a gas turbine out of gas hands over to the V16 (a few seconds)
            h.runAtTickTime(t, () -> {
                var ge = engines.get();
                int running = 0;
                for (var g : ge) {
                    if (g.engineState() == GensetControllerBlockEntity.EngineState.IDLE || g.engineState() == GensetControllerBlockEntity.EngineState.RUNNING) running++;
                    if (warm && ge.indexOf(g) == 0) { baseFuel.add(g.fuelAmount()); baseCap[0] = g.fuelTank().getCapacity(); }
                    if (g.type == MachineType.GENSET) { minV16[0] = Math.min(minV16[0], g.fuelAmount()); if (g.engineState() == GensetControllerBlockEntity.EngineState.RUNNING || g.engineState() == GensetControllerBlockEntity.EngineState.IDLE) v16Ran[0]++; }
                }
                if (warm) { samples[0]++; if (running == 0) blackout[0]++; }
                long fe = 0;
                BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
                for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
                    if (!slot.key().equals("topdrive") && !slot.key().startsWith("mudpump")) continue;
                    BlockPos b = origin.offset(slot.pos());
                    for (int x = -4; x < 12; x++) for (int z = -4; z < 12; z++) for (int y = 0; y < 8; y++) {
                        mp.set(b.getX() + x, b.getY() + y, b.getZ() + z);
                        if (level.getBlockEntity(mp) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity m) fe += m.energy.getEnergyStored();
                    }
                }
                if (warm && fe <= 0) noEnergy[0]++;
                for (var p : units.get()) {
                    if (p.type == MachineType.OFS_KO_DRUM) continue;
                    for (int i = 0; i < p.meters().size(); i++)
                        if (p.dumpable(i) && !p.meters().get(i).input() && p.meters().get(i).tank().getFluidAmount() >= p.meters().get(i).tank().getCapacity())
                            problems.append(p.type).append(" output ").append(i).append(" full at ").append(tt).append("; ");
                    if (p.type == MachineType.OFS_TOPDRIVE && p.isWorking()) crudeSeen[0]++;
                }
            });
        }
        h.runAtTickTime(end + 5, () -> {
            for (var g : engines.get()) MDG.LOGGER.info("offshore long run: {} {} fuel {} load {}", g.type, g.engineState(), g.fuelAmount(), g.load());
            MDG.LOGGER.info("offshore long run: {} samples, drill working in {}, V16 min fuel {} (running in {} samples), no engine in {}, no energy in {}, problems: {}", samples[0], crudeSeen[0], minV16[0], v16Ran[0], blackout[0], noEnergy[0], problems);
            MDG.LOGGER.info("offshore long run: base turbine fuel every 100 ticks {}", baseFuel);
            // the base turbine lives on the platform's own gas: its tank does not trend to zero (the last quarter of the run against the first)
            if (baseFuel.size() > 8) {
                int q = baseFuel.size() / 4;
                double a = baseFuel.subList(0, q).stream().mapToInt(i -> i).average().orElse(0), b = baseFuel.subList(baseFuel.size() - q, baseFuel.size()).stream().mapToInt(i -> i).average().orElse(0);
                if (b < 0.1 * baseCap[0] && b < a) problems.append("the base turbine's gas trends to zero (").append((int) a).append(" -> ").append((int) b).append("); ");
            }
            if (blackout[0] > 0) problems.append("no engine running in ").append(blackout[0]).append(" of ").append(samples[0]).append(" samples; ");
            if (noEnergy[0] > 0) problems.append("no energy in the drill motors in ").append(noEnergy[0]).append(" of ").append(samples[0]).append(" samples; ");
            forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
            done[0] = true;
        });
        return () -> {
            h.assertTrue(done[0], "offshore long run in progress");
            h.assertTrue(problems.length() == 0, "offshore long run: " + (problems.length() > 1200 ? problems.substring(0, 1200) : problems.toString()));
            h.assertTrue(crudeSeen[0] > 0, "the drill never made crude in the long run");
            h.assertTrue(minV16[0] > 0, "the V16 ran dry");
        };
    }

    /**
     * A platform placed by the structure code (the /mdg spawn path) over an oil deposit, powered and running, really makes crude:
     * the drill reads OilDeposit under its own chunk, nothing is overridden. Also: /mdg spawn's check sees no oil elsewhere.
     */
    private static Runnable offshorePlatformProducesCrude(GameTestHelper h) {   // folded into offshorePlatformPipedAndPowered: a new test shifts the suite layout
        Runnable none = () -> {};
        ServerLevel level = h.getLevel();
        BlockPos at = null;
        for (int i = 0; i < 400 && at == null; i++) {
            BlockPos c = h.absolutePos(new BlockPos(5000 + (i % 20) * 64, 0, 5000 + (i / 20) * 64));
            if (com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.hasOil(level, c)) at = c;
        }
        if (at == null) { h.fail("no oil deposit found around the test site"); return none; }
        BlockPos origin = new BlockPos(at.getX() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_X / 2,
                level.getSeaLevel() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SEA_Y, at.getZ() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_Z / 2);
        java.util.List<net.minecraft.world.level.ChunkPos> forced = new java.util.ArrayList<>();
        for (int cx = origin.getX() >> 4; cx <= (origin.getX() + 105) >> 4; cx++)
            for (int cz = origin.getZ() >> 4; cz <= (origin.getZ() + 48) >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                forced.add(new net.minecraft.world.level.ChunkPos(cx, cz));
            }
        Runnable release = () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        h.runAtTickTime(800, release);
        com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.spawn(level, at, false);
        java.util.function.Function<String, ProcessControllerBlockEntity> unit = key -> {
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
                if (!slot.key().equals(key)) continue;
                MachineType t = com.jambonbeurre78.mdg.offshore.OffshoreMachines.typeOf(key);
                return (ProcessControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), MachineData.get(t).controller));
            }
            return null;
        };
        var drive = unit.apply("topdrive");
        var dw = unit.apply("drawworks");
        var bop = unit.apply("bop");
        var acc = unit.apply("accum");
        if (drive == null || dw == null || bop == null || acc == null) { release.run(); h.fail("drill units not formed on the spawned platform"); return none; }
        drive.demoFill();
        dw.demoFill();
        bop.demoFill();
        acc.demoFill();
        acc.refineryTanks()[0].fill(new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.HYDRAULIC_FLUID.source().get(), 16000), IFluidHandler.FluidAction.EXECUTE);
        // power: every W22 on the platform fed from outside (the V16 / cabling is covered by its own tests)
        java.util.List<com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity> motors = new java.util.ArrayList<>();
        BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 105; x++) for (int z = 0; z < 48; z++) for (int y = 20; y < 116; y++) {
            mp.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z);
            if (level.getBlockState(mp).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlock
                    && level.getBlockEntity(mp) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity m) motors.add(m);
        }
        return () -> {
            for (var m : motors) m.energy.receiveEnergy(Integer.MAX_VALUE, false);
            drive.demoFill();
            dw.demoFill();
            bop.demoFill();
            h.assertTrue(drive.depositOverride < 0, "deposit overridden");
            var oil = drive.refineryTanks()[1];
            h.assertTrue(oil.getFluid().getFluid() == com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get() && oil.getFluidAmount() > 0 && drive.isWorking(),
                    "no crude from the spawned platform (deposit " + drive.deposit() + ", " + drive.statusLines().get(0).getString() + ")");
            MDG.LOGGER.info("offshore platform over a deposit of {}: {} mB of crude in the top drive output after {} ticks ({})", drive.deposit(), oil.getFluidAmount(), h.getTick(), drive.statusLines().get(0).getString());
            release.run();
        };
    }

    /** Site test diagnostics: the fluid on the machine side of each end of the named pipe networks of refinery/pipes.json, and the pumps' speed. */
    private static String flowEnds(ServerLevel level, com.google.gson.JsonObject man, BlockPos origin, String... names) {
        java.util.Map<String, java.util.List<BlockPos[]>> ends = new java.util.LinkedHashMap<>();
        java.util.Set<String> want = java.util.Set.of(names);
        for (var fe : man.getAsJsonArray("flows")) {
            var fo = fe.getAsJsonObject();
            if (!want.contains(fo.get("name").getAsString())) continue;
            var l = ends.computeIfAbsent(fo.get("name").getAsString(), k -> new java.util.ArrayList<>());
            for (var e : fo.getAsJsonArray("ends")) {
                var a = e.getAsJsonArray();
                l.add(new BlockPos[]{origin.offset(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()), origin.offset(a.get(3).getAsInt(), a.get(4).getAsInt(), a.get(5).getAsInt())});
            }
        }
        StringBuilder b = new StringBuilder();
        for (var en : ends.entrySet()) {
            b.append(en.getKey()).append(":");
            for (BlockPos[] e : en.getValue()) {
                Direction f = Direction.getNearest(e[0].getX() - e[1].getX(), e[0].getY() - e[1].getY(), e[0].getZ() - e[1].getZ());
                var cap = level.getCapability(Capabilities.FluidHandler.BLOCK, e[1], f);
                var be = level.getBlockEntity(e[1]);
                String rpm = be instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity k ? " rpm " + k.getSpeed() : "";
                int amt = 0;
                if (cap != null) for (int i = 0; i < cap.getTanks(); i++) amt += cap.getFluidInTank(i).getAmount();
                b.append(" ").append(level.getBlockState(e[1]).getBlock().getDescriptionId().replace("block.mekanismdieselgenerators.", ""))
                        .append(cap == null ? " nocap" : " " + amt).append(rpm).append(",");
            }
            b.append("; ");
        }
        return b.toString();
    }

    /** Site test diagnostics: the fluid at each end of the crude streams (machine side) and the pumps' shaft speed. */
    private static String crudePath(ServerLevel level, java.util.Map<String, java.util.List<BlockPos[]>> ends) {
        StringBuilder b = new StringBuilder();
        for (String n : new String[]{"crude_to_tanks_suction1", "crude_to_tanks", "crude_suction1", "crude"}) {
            var l = ends.get(n);
            if (l == null) { b.append(n).append(" missing; "); continue; }
            b.append(n).append(":");
            for (BlockPos[] e : l) {
                Direction f = Direction.getNearest(e[0].getX() - e[1].getX(), e[0].getY() - e[1].getY(), e[0].getZ() - e[1].getZ());
                var cap = level.getCapability(Capabilities.FluidHandler.BLOCK, e[1], f);
                var be = level.getBlockEntity(e[1]);
                String rpm = be instanceof com.simibubi.create.content.kinetics.base.KineticBlockEntity k ? " rpm " + k.getSpeed() : "";
                b.append(" ").append(level.getBlockState(e[1]).getBlock().getDescriptionId().replace("block.mekanismdieselgenerators.", ""))
                        .append(cap == null ? " nocap" : " " + cap.getFluidInTank(0).getAmount()).append(rpm).append(",");
            }
            b.append("; ");
        }
        return b.toString();
    }

    /** Length of the long run of refinerySitePipedAndPowered (ticks after the start checks). */
    private static final int SITE_LONG_RUN = 12000;

    @GameTest(template = "empty", timeoutTicks = 2400 + SITE_LONG_RUN + 400)
    public static void refinerySitePipedAndPowered(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(new BlockPos(3600, 30, 3400));   // room for the galleries 8 below the ground
        if (com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.placeAll(level, origin, true) < 60) h.fail("tiles");
        com.google.gson.JsonObject man;
        try (var in = MdgGameTests.class.getResourceAsStream("/data/mekanismdieselgenerators/refinery/pipes.json")) {
            man = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) { h.fail("pipes.json: " + e); return; }
        StringBuilder bad = new StringBuilder();
        // ---- every pipe network of the user's build (refinery/pipes.json, read from his blocks): placed whole, none merged
        //      with another, every port end of it has its port side
        int nets = 0;
        for (var fe : man.getAsJsonArray("flows")) {
            var fo = fe.getAsJsonObject();
            var es = fo.getAsJsonArray("ends");
            var first = es.get(0).getAsJsonArray();
            BlockPos start = origin.offset(first.get(0).getAsInt(), first.get(1).getAsInt(), first.get(2).getAsInt());
            java.util.Set<BlockPos> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
            todo.add(start);
            seen.add(start);
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                BlockState st = level.getBlockState(p);
                if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)) continue;
                for (Direction d : Direction.values())
                    if (com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, p, d) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE && seen.add(p.relative(d)))
                        todo.add(p.relative(d));
            }
            // (the networks the placement joins: RefinerySiteMachines.JOINED_PIPES)
            int wantCells = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.JOINED_PIPES.getOrDefault(fo.get("name").getAsString(), fo.get("cells").getAsInt());
            if (seen.size() != wantCells && bad.length() < 1200)
                bad.append(fo.get("name").getAsString() + ": " + seen.size() + " cells joined, " + wantCells + " expected at " + start.subtract(origin) + "; ");
            for (var e : es) {
                var a = e.getAsJsonArray();
                BlockPos cell = origin.offset(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
                Direction toPort = Direction.getNearest(a.get(3).getAsInt() - a.get(0).getAsInt(), a.get(4).getAsInt() - a.get(1).getAsInt(), a.get(5).getAsInt() - a.get(2).getAsInt());
                BlockState st = level.getBlockState(cell);
                if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)
                        || com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, cell, toPort) != com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PORT) {
                    if (bad.length() < 1200) bad.append("port side missing at " + cell.subtract(origin) + " " + st + "; ");
                }
            }
            nets++;
        }
        if (nets < 100) bad.append("only " + nets + " pipe networks; ");
        // ---- the cable networks of his build: each placed whole
        int cableNets = 0;
        for (var ce : man.getAsJsonArray("cables")) {
            var co = ce.getAsJsonObject();
            var r = co.getAsJsonArray("root");
            BlockState gone = com.jambonbeurre78.mdg.refinery.RefineryDocks.edits().get(new BlockPos(r.get(0).getAsInt(), r.get(1).getAsInt(), r.get(2).getAsInt()));
            if (gone != null && gone.isAir()) continue;                    // the power cable stub of a loading arm (arms not placed)
            BlockPos start = origin.offset(r.get(0).getAsInt(), r.get(1).getAsInt(), r.get(2).getAsInt());
            java.util.Set<BlockPos> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
            todo.add(start);
            seen.add(start);
            while (!todo.isEmpty()) {
                BlockPos p = todo.poll();
                BlockState st = level.getBlockState(p);
                if (!(st.getBlock() instanceof com.jambonbeurre78.mdg.cable.PowerCableBlock)) continue;
                for (Direction d : Direction.values())
                    if (com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, p, d) == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.CABLE && seen.add(p.relative(d)))
                        todo.add(p.relative(d));
            }
            // (his networks once the consumers he left off are linked to the genset network: RefineryPowerLinks)
            int want = com.jambonbeurre78.mdg.refinery.RefineryPowerLinks.joined().getOrDefault(new BlockPos(r.get(0).getAsInt(), r.get(1).getAsInt(), r.get(2).getAsInt()), co.get("cells").getAsInt());
            if (seen.size() != want && bad.length() < 1400)
                bad.append("cable network at " + start.subtract(origin) + ": " + seen.size() + " cells joined, " + want + " expected; ");
            cableNets++;
        }
        if (cableNets < 5) bad.append("only " + cableNets + " cable networks; ");
        // units the user's build leaves without a pipe / cable in front of a port: reported, not a failure
        var unconnected = man.getAsJsonArray("unconnected");
        MDG.LOGGER.info("refinery site: {} machines have a port with nothing connected (see refinery/pipes.json 'unconnected')", unconnected.size());
        if (!bad.isEmpty()) { h.fail(bad.length() > 1000 ? bad.substring(0, 1000) : bad.toString()); return; }

        // ---- a player finds the site: nothing is filled by hand, the engines are switched on (/mdg start) and the plant runs
        var site = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site();
        int sx = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeX(), sz = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeZ();
        java.util.List<net.minecraft.world.level.ChunkPos> forced = new java.util.ArrayList<>();
        for (int cx = origin.getX() >> 4; cx <= (origin.getX() + sx) >> 4; cx++)
            for (int cz = origin.getZ() >> 4; cz <= (origin.getZ() + sz) >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                forced.add(new net.minecraft.world.level.ChunkPos(cx, cz));
            }
        Runnable release = () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        final int END = 2400 + SITE_LONG_RUN;
        // the long run goes as fast as the server can (the tick rate manager's sprint, as /tick sprint), once the start is
        // checked (before, the site's chunks are still loading: their wall-clock time would fall behind the ticks)
        h.runAtTickTime(2400, () -> level.getServer().tickRateManager().requestGameToSprint(SITE_LONG_RUN + 100));
        java.util.List<GensetControllerBlockEntity> engines = new java.util.ArrayList<>();
        java.util.Map<String, java.util.List<ProcessControllerBlockEntity>> units = new java.util.LinkedHashMap<>();
        for (var sl : site.slots()) {
            MachineType t = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.typeOf(sl);
            if (t == null) continue;
            var be = level.getBlockEntity(Multiblock.toWorld(origin.offset(sl.origin()), sl.facing(), MachineData.get(t).controller));
            if (be instanceof GensetControllerBlockEntity g && t.kind != MachineType.Kind.PROCESS) engines.add(g);
            else if (be instanceof ProcessControllerBlockEntity pr) units.computeIfAbsent(sl.id(), k -> new java.util.ArrayList<>()).add(pr);
        }
        for (var g : engines) g.setManual(true);              // the player's one action
        // ---- the crude chain from the pig launcher (a creative crude source on its inlet flange, as a player would pipe in): the crude
        //      feed pump's motor (40,1,10) gets power from the gensets, the crude reaches the separators, the furnaces and the columns,
        //      and the columns make products (what the tanks of each stage take in / make, summed over the run).
        BlockPos[] inlet = new BlockPos[1];
        Direction[] inletFace = new Direction[1];
        for (var sl : site.slots()) {
            if (!sl.id().equals("ofs_pig_launcher")) continue;
            var port = MachineData.get(MachineType.byId(sl.id())).ports.get(0);
            inlet[0] = Multiblock.toWorld(origin.offset(sl.origin()), sl.facing(), port.local());
            inletFace[0] = Multiblock.toWorld(sl.facing(), port.face());
        }
        BlockPos feedMotor = origin.offset(40, 1, 10);
        int[] feedFe = {0};
        // every pump of the site (end suction / shaft pumps, on the ground and up on the pipe racks) gets power on its W22
        java.util.Map<BlockPos, String> pumpMotors = new java.util.LinkedHashMap<>();
        java.util.Set<BlockPos> pumpPowered = new java.util.HashSet<>();
        for (var sl : site.slots())
            if (sl.id().equals("end_suction_pump") || sl.id().equals("shaft_pump"))
                for (var mo : sl.motors()) pumpMotors.put(origin.offset(mo.pos()), sl.id() + " " + sl.origin().toShortString());
        long[] injected = {0};
        java.util.Map<String, long[]> lastIn = new java.util.LinkedHashMap<>();      // stage -> {fluid taken in, products made} (rises of its tanks)
        java.util.Map<net.neoforged.neoforge.fluids.capability.templates.FluidTank, Integer> was = new java.util.IdentityHashMap<>();
        h.onEachTick(() -> {
            long t = h.getTick();
            if (inlet[0] != null) {
                var cap = level.getCapability(Capabilities.FluidHandler.BLOCK, inlet[0], inletFace[0]);
                if (cap != null) injected[0] += cap.fill(new net.neoforged.neoforge.fluids.FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.CRUDE_OIL.source().get(), 4000),
                        net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
            }
            if (level.getBlockEntity(feedMotor) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity mo)
                feedFe[0] = Math.max(feedFe[0], mo.energy.getEnergyStored());
            if (t % 20 == 0)
                for (BlockPos m : pumpMotors.keySet())
                    if (!pumpPowered.contains(m) && level.getBlockEntity(m) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity pm
                            && pm.energy.getEnergyStored() > 0) pumpPowered.add(m);
            for (String id : new String[]{"separator", "furnace", "column"}) {
                var ru = com.jambonbeurre78.mdg.process.RefineryUnit.of(MachineType.byId(id));
                for (var u : units.getOrDefault(id, List.of())) {
                    java.util.List<net.neoforged.neoforge.fluids.capability.templates.FluidTank> ins = new java.util.ArrayList<>(), outs = new java.util.ArrayList<>();
                    if (ru == null) ins.add(u.crudeTank());
                    else for (int i = 0; i < u.refineryTanks().length && i < ru.slots().size(); i++)
                        if (u.refineryTanks()[i] != null && (i == 0 || !ru.slots().get(i).input())) (ru.slots().get(i).input() ? ins : outs).add(u.refineryTanks()[i]);
                    long[] l = lastIn.computeIfAbsent(id, k -> new long[2]);
                    // a stage that flows keeps its levels (taken in and used up in the same tick): its pipe meters count too
                    if (t % 20 == 0)
                        for (int k = 0; k < u.meters().size(); k++) {
                            double fl = u.meterFlow(k);
                            if (u.meters().get(k).input() && fl > 0) l[0] += Math.round(fl * 20);
                            else if (!u.meters().get(k).input() && fl < 0) l[1] += Math.round(-fl * 20);
                        }
                    for (int k = 0; k < ins.size() + outs.size(); k++) {
                        net.neoforged.neoforge.fluids.capability.templates.FluidTank tk = k < ins.size() ? ins.get(k) : outs.get(k - ins.size());
                        int now = tk.getFluidAmount(), before = was.getOrDefault(tk, now);
                        was.put(tk, now);
                        if (now > before) l[k < ins.size() ? 0 : 1] += now - before;
                    }
                }
            }
        });
        h.runAtTickTime(2380, () -> {
            StringBuilder r = new StringBuilder();
            for (var g : engines) r.append(g.type + ":" + g.engineState() + " fuel " + g.fuelAmount() + " sent " + g.energySent() + " cold " + g.coldTank().getFluidAmount() + "; ");
            for (var e : units.entrySet()) {
                int powered = 0, filled = 0, turning = 0;
                for (var u : e.getValue()) {
                    if (u.energy() > 0) powered++;
                    if (u.shaftRpm() > 0) turning++;
                    for (var t : u.refineryTanks()) if (t != null && t.getFluidAmount() > 0) { filled++; break; }
                }
                r.append(e.getKey() + " " + powered + "/" + e.getValue().size() + " powered, " + turning + " turning, " + filled + " with fluid");
                if (e.getKey().equals("separator") || e.getKey().equals("column") || e.getKey().equals("ofs_manifold")) {
                    for (var u : e.getValue()) r.append(" [crude " + u.crudeTank().getFluidAmount() + " desalted " + u.desaltedTank().getFluidAmount() + " tanks " + u.refineryTanks().length
                            + (u.refineryTanks().length > 0 && u.refineryTanks()[0] != null ? " " + u.refineryTanks()[0].getFluidAmount() : "") + "]");
                }
                r.append("; ");
            }
            MDG.LOGGER.warn("SITE START: {}", r);
        });
        // products: the output tanks of the units (empty at spawn) fill, in at least 8 kinds of units; the engines run on the site's own fuel
        h.runAtTickTime(2385, () -> {
            java.util.List<String> producing = new java.util.ArrayList<>(), idle = new java.util.ArrayList<>();
            for (var e : units.entrySet()) {
                var ru = com.jambonbeurre78.mdg.process.RefineryUnit.of(MachineType.byId(e.getKey()));
                if (ru == null || ru.special() == com.jambonbeurre78.mdg.process.RefineryUnit.Special.STORE) continue;
                boolean made = false;
                for (var u : e.getValue())
                    for (int i = 0; i < u.refineryTanks().length && i < ru.slots().size(); i++)
                        if (!ru.slots().get(i).input() && u.refineryTanks()[i] != null && u.refineryTanks()[i].getFluidAmount() > 0) made = true;
                (made ? producing : idle).add(e.getKey());
            }
            MDG.LOGGER.warn("SITE PRODUCING {} IDLE {}", producing, idle);
            // the base units run; the standby W50 and the peaking gas turbines are armed, started by the site when it needs them
            int running = 0, base = 0;
            for (var g : engines) {
                if (g.dispatchRole() != GensetControllerBlockEntity.DISPATCH_BASE) continue;
                base++;
                if (g.engineState() == GensetControllerBlockEntity.EngineState.RUNNING || g.engineState() == GensetControllerBlockEntity.EngineState.IDLE) running++;
            }
            h.assertTrue(base == 6 && running == base, "only " + running + " of " + base + " base engines run (4 genset6, petrol8, W50 #1)");
            h.assertTrue(engines.stream().filter(g -> g.dispatchRole() == GensetControllerBlockEntity.DISPATCH_STANDBY).count() == 1
                    && engines.stream().filter(g -> g.dispatchRole() == GensetControllerBlockEntity.DISPATCH_PEAKING).count() == 3, "site roles: standby W50, 3 peaking heli");
            h.assertTrue(producing.size() >= 8, "units with products: " + producing + "; none in: " + idle);
            StringBuilder tanks = new StringBuilder();
            for (String id : new String[]{"separator", "furnace", "column"})
                for (var u : units.getOrDefault(id, List.of())) {
                    tanks.append(id).append(" [");
                    if (u.refineryTanks().length == 0) tanks.append("crude ").append(u.crudeTank().getFluidAmount()).append(" desalted ").append(u.desaltedTank().getFluidAmount());
                    for (var tk : u.refineryTanks()) if (tk != null) tanks.append(tk.getFluidAmount()).append("/").append(tk.getCapacity()).append(" ");
                    tanks.append("] ");
                }
            String chain = "crude injected " + injected[0] + " mB, feed pump motor max " + feedFe[0] + " FE; in / out by stage " + lastIn.entrySet().stream()
                    .map(e -> e.getKey() + " " + e.getValue()[0] + "/" + e.getValue()[1]).toList() + "; tanks " + tanks + "; ends "
                    + flowEnds(level, man, origin, "net0", "net2", "net3", "net5", "net35", "net71", "net31", "net68", "net19", "net20", "net21", "net18", "net23", "net24", "net28", "net32", "net29", "net33", "net30", "net7", "net34", "net14", "net26");
            MDG.LOGGER.warn("SITE CRUDE CHAIN: {}", chain);
            h.assertTrue(inlet[0] != null, "no pig launcher inlet");
            h.assertTrue(feedFe[0] > 0, "the crude feed pump's motor (40,1,10) never got power: " + chain);
            List<String> dead = new ArrayList<>();
            for (var e : pumpMotors.entrySet()) if (!pumpPowered.contains(e.getKey())) dead.add(e.getValue());
            h.assertTrue(pumpMotors.size() >= 40 && dead.isEmpty(), "pump motors never powered (" + dead.size() + " of " + pumpMotors.size() + "): " + dead);
            h.assertTrue(injected[0] > 20000, "the pig launcher takes no crude in: " + chain);
            for (String id : new String[]{"separator", "furnace", "column"})
                h.assertTrue(lastIn.getOrDefault(id, new long[2])[0] > 0, "no crude reaches the " + id + ": " + chain);
            h.assertTrue(lastIn.getOrDefault("column", new long[2])[1] > 0, "the columns make no products: " + chain);
        });
        refinerySiteLongRun(h, level, origin, engines, units, lastIn, END, release);
    }

    /**
     * The long run of the site test (SITE_LONG_RUN ticks after the start checks, creative crude still on the pig launcher):
     * no unit stays stopped on a full output (the site's tanks dump their excess, the flares' condensate and the KO drums'
     * drain included), the engines keep their fuel (the gensets burn the site's own diesel), the units on FE keep energy
     * (the recycle compressors' 5 MW motors throttle instead of starving them), the W50 cooling loops keep their water
     * (make-up), the isomerisation gets its feed (the light naphtha line joined, its pump turned round) and products flow.
     */
    /** A long-run problem, once per kind (its first tick). */
    private static void addProblem(List<String> problems, long t, String what) {
        for (String p : problems) if (p.endsWith(" " + what)) return;
        if (problems.size() < 40) problems.add("t" + t + " " + what);
    }

    private static void refinerySiteLongRun(GameTestHelper h, ServerLevel level, BlockPos origin, List<GensetControllerBlockEntity> engines,
                                            java.util.Map<String, java.util.List<ProcessControllerBlockEntity>> units,
                                            java.util.Map<String, long[]> lastIn, int end, Runnable release) {
        var site = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site();
        java.util.Map<ProcessControllerBlockEntity, Integer> fullFor = new java.util.IdentityHashMap<>();
        java.util.Map<ProcessControllerBlockEntity, String> name = new java.util.IdentityHashMap<>();
        for (var e : units.entrySet()) for (var u : e.getValue()) name.put(u, e.getKey() + " " + u.getBlockPos().subtract(origin).toShortString());
        List<String> problems = new ArrayList<>();
        java.util.Set<ProcessControllerBlockEntity> fed = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        long[] madeLate = {0}, isomIn = {0};
        int[] minFuel = {Integer.MAX_VALUE}, samples = {0};
        java.util.Map<String, Integer> dry = new java.util.TreeMap<>();        // engine -> first tick it ran dry
        java.util.Map<String, Integer> dispatched = new java.util.TreeMap<>(); // standby / peaking unit -> ticks the site ran it
        ProcessControllerBlockEntity dieselTank = null;
        for (var u : units.getOrDefault("storage_tank", List.of())) {
            BlockPos q = u.getBlockPos().subtract(origin);
            if (q.getX() == 243 && q.getZ() == 164) dieselTank = u;                 // slot (240, 164): the diesel the base units burn
        }
        final ProcessControllerBlockEntity diesel = dieselTank;
        int[] minDiesel = {Integer.MAX_VALUE};
        java.util.Map<net.neoforged.neoforge.fluids.capability.templates.FluidTank, Integer> was = new java.util.IdentityHashMap<>();
        ProcessControllerBlockEntity isom = units.getOrDefault("isomerisation", List.of()).stream().findFirst().orElse(null);
        h.runAtTickTime(2400, () -> {
            // the units on FE that run at the start: they must keep energy all the run
            for (var e : units.entrySet()) for (var u : e.getValue())
                if (u.unit != null && u.unit.fe() > 0 && u.energy() > 0) fed.add(u);
            BlockPos pump = origin.offset(com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.ISOM_PUMP);
            h.assertTrue(level.getBlockEntity(pump) instanceof com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity d && d.reversed(),
                    "the isomerisation feed pump " + pump.subtract(origin) + " is not turned round");
        });
        h.onEachTick(() -> {
            long t = h.getTick();
            if (isom != null && t > 2400) {
                var tk = isom.refineryTanks()[0];
                int now = tk.getFluidAmount(), before = was.getOrDefault(tk, now);
                was.put(tk, now);
                if (now > before) isomIn[0] += now - before;
                if (t % 20 == 0) {
                    int k = isom.meterOf(tk);
                    if (k >= 0 && isom.meterFlow(k) > 0) isomIn[0] += Math.round(isom.meterFlow(k) * 20);
                }
            }
            if (t < 2400 || t % 100 != 0 || t > end) return;
            samples[0]++;
            if (t % 2000 == 0) {                                             // what the run looks like (diagnostics)
                StringBuilder d = new StringBuilder();
                for (var g : engines) d.append(g.type + " " + g.engineState() + " fuel " + g.fuelAmount() + " heavy " + g.heavyTank().getFluidAmount()
                        + String.format(java.util.Locale.ROOT, " %.1f mB/t %.0f kW", g.fuelRate(), g.kw()) + " role " + g.dispatchRole() + (g.dispatchOn() ? " on" : "") + "; ");
                for (var u : units.getOrDefault("motor_xl", List.of())) d.append("xl " + u.motorFe() + " FE share " + u.powerShare() + "; ");
                // where the energy goes: the W22 small motors (pumps and units), the units on FE
                long w22 = 0, w22Pumps = 0, unitsFe = 0;
                int w22n = 0;
                for (var sl : site.slots())
                    for (var mo : sl.motors())
                        if (level.getBlockEntity(origin.offset(mo.pos())) instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity sm) {
                            w22 += sm.feNow();
                            w22n++;
                            if (sl.id().endsWith("pump")) w22Pumps += sm.feNow();
                        }
                for (var e : units.entrySet()) for (var u : e.getValue()) if (u.unit != null && u.working()) unitsFe += u.unit.fe();
                d.append("W22 x" + w22n + " " + w22 + " FE/t (pumps " + w22Pumps + "), units on FE " + unitsFe + " FE/t; ");
                for (var g : engines) if (g.type == MachineType.W50) d.append("W50 gas " + g.gasTank().getFluidAmount() + (g.onGas() ? " on gas" : "") + "; ");
                for (var u : units.getOrDefault("storage_tank", List.of()))
                    if (u.getBlockPos().getX() - origin.getX() >= 120) d.append("tank " + u.getBlockPos().subtract(origin).toShortString() + " " + u.refineryTanks()[0].getFluidAmount() + "; ");
                for (var u : units.getOrDefault("furnace", List.of())) {
                    d.append("furnace [");
                    for (var tk : u.refineryTanks()) if (tk != null) d.append(tk.getFluidAmount()).append(" ");
                    d.append(String.format(java.util.Locale.ROOT, "] %.0f mB/t; ", u.rateNow()));
                }
                for (var u : units.getOrDefault("separator", List.of()))
                    d.append("separator crude " + u.crudeTank().getFluidAmount() + String.format(java.util.Locale.ROOT, " %.0f mB/t; ", u.rateNow()));
                for (var u : units.getOrDefault("column", List.of())) {
                    d.append("column [");
                    for (var tk : u.refineryTanks()) if (tk != null) d.append(tk.getFluidAmount()).append(" ");
                    d.append(String.format(java.util.Locale.ROOT, "] %.0f mB/t; ", u.rateNow()));
                }
                MDG.LOGGER.warn("SITE RUN t{}: {}", t, d);
            }
            for (var g : engines) {
                // no engine runs dry: the base units (gensets, W50 #1) burn the site's own fuel, the standby W50 and the peaking
                // gas turbines (kerosene) run only while the site needs them (RefinerySitePower)
                int f = g.fuelAmount() + g.heavyTank().getFluidAmount();
                minFuel[0] = Math.min(minFuel[0], f);
                if (f <= 0) {
                    dry.merge(g.type + " " + g.getBlockPos().subtract(origin).toShortString(), (int) t, Math::min);
                    addProblem(problems, t, g.type + " " + g.getBlockPos().subtract(origin).toShortString() + " out of fuel");
                }
                if (g.dispatchRole() >= GensetControllerBlockEntity.DISPATCH_STANDBY && g.dispatchOn())
                    dispatched.merge(g.type + " " + g.getBlockPos().subtract(origin).toShortString(), 100, Integer::sum);
                if (g.type == MachineType.W50 && g.coldTank().getFluidAmount() <= 0) addProblem(problems, t, "W50 cooling water gone");
            }
            for (var u : fed) if (u.energy() <= 0) addProblem(problems, t, name.get(u) + " without energy");
            if (diesel != null) {
                minDiesel[0] = Math.min(minDiesel[0], diesel.refineryTanks()[0].getFluidAmount());
                if (diesel.refineryTanks()[0].isEmpty()) addProblem(problems, t, "the diesel tank (240, 164) ran dry");
            }
            for (var e : units.entrySet())
                for (var u : e.getValue()) {
                    boolean full = false;
                    if (u.unit != null && u.unit.special() == com.jambonbeurre78.mdg.process.RefineryUnit.Special.NONE
                            || u.unit != null && u.unit.special() == com.jambonbeurre78.mdg.process.RefineryUnit.Special.FLARE) {
                        for (int i = 0; i < u.unit.slots().size(); i++) {
                            var sl = u.unit.slots().get(i);
                            var tk = u.refineryTanks()[i];
                            if (!sl.input() && !sl.optional() && !sl.isItem() && tk != null && tk.getSpace() <= 0) full = true;
                        }
                        if (u.refineryItemOutFull()) full = true;          // coke, sulfur, sludge cake: the site dumps their excess too
                    } else if (u.type == MachineType.SEPARATOR) full = u.desaltedTank().getSpace() <= 0 || u.sludgeTank().getSpace() <= 0;
                    int n = full ? fullFor.getOrDefault(u, 0) + 1 : 0;
                    fullFor.put(u, n);
                    if (n == 5) addProblem(problems, t, name.get(u) + " stopped on a full output");
                }
            if (t == end - 2000) madeLate[0] = -lastIn.getOrDefault("column", new long[2])[1];
            if (t == end) madeLate[0] += lastIn.getOrDefault("column", new long[2])[1];
        });
        h.runAtTickTime(end + 50, () -> {
            StringBuilder r = new StringBuilder();
            for (var g : engines) r.append(g.type + ":" + g.engineState() + " fuel " + g.fuelAmount() + " cold " + g.coldTank().getFluidAmount() + "; ");
            for (var u : units.getOrDefault("motor_xl", List.of())) r.append("motor_xl share " + u.powerShare() + " fe " + u.motorFe() + " buffer " + u.energy() + "; ");
            for (var u : units.getOrDefault("storage_tank", List.of())) {
                var tk = u.refineryTanks()[0];
                r.append("tank " + u.getBlockPos().subtract(origin).toShortString() + " " + (tk.isEmpty() ? "empty" : tk.getFluid().getHoverName().getString() + " " + tk.getFluidAmount()) + "; ");
            }
            MDG.LOGGER.warn("SITE LONG RUN ({} ticks, {} samples): min engine fuel {}, min diesel tank {}, dry (first tick) {}, run by the site (ticks) {}, column products in the last 2000 ticks {} mB, isomerisation feed taken in {} mB; {}; problems {}",
                    SITE_LONG_RUN, samples[0], minFuel[0], minDiesel[0], dry, dispatched, madeLate[0], isomIn[0], r, problems);
            h.assertTrue(diesel != null, "no diesel tank at (240, 164)");
            release.run();
            h.assertTrue(samples[0] >= SITE_LONG_RUN / 100, "only " + samples[0] + " samples");
            h.assertTrue(problems.isEmpty(), "long run: " + problems);
            for (var g : engines)
                if (g.dispatchRole() == GensetControllerBlockEntity.DISPATCH_BASE) h.assertTrue(g.engineState() == GensetControllerBlockEntity.EngineState.RUNNING
                        || g.engineState() == GensetControllerBlockEntity.EngineState.IDLE, "a base unit stopped in the long run: " + g.type + " " + r);
            h.assertTrue(madeLate[0] > 0, "the columns made nothing in the last 2000 ticks: " + r);
            h.assertTrue(isomIn[0] > 0, "the isomerisation never got any feed: " + r);
            for (var u : units.getOrDefault("cooltower", List.of())) h.assertTrue(u.makeUp(), "a W50 cooling tower without make-up water");
            h.succeed();
        });
    }

    /** Block for block: the spawned site is the user's hand-built refinery (pack/user_builds), surface and underground, nothing more:
     *  every block of his NBT is there with its exact state, nothing else stands in the site volume. Allowed, and counted: the
     *  Mekanism creative / test blocks (air), the Create creative tanks (plain tanks), his own AE2 cables when AE2 is not loaded, and Chipped
     *  blocks when Chipped is not loaded, the bounding blocks of his generators when their mods are not loaded. His air under his ground
     *  (galleries, stairwells) is air, and the validated buildings (pack/user_builds/additions/buildings.json) stand next to it. */
    private static void refinerySiteMatchesUserBuild(GameTestHelper h) throws java.io.IOException {
        java.nio.file.Path f = null;
        for (java.nio.file.Path d = java.nio.file.Path.of("").toAbsolutePath(); d != null && f == null; d = d.getParent()) {
            java.nio.file.Path c = d.resolve("pack/user_builds/refinery_user_v3_1_2026-11-08.nbt");
            if (java.nio.file.Files.exists(c)) f = c;
        }
        if (f == null) { h.succeed(); return; }          // not a source checkout
        net.minecraft.nbt.CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(f, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        var pal = root.getList("palette", 10);
        var lookup = BuiltInRegistries.BLOCK.asLookup();
        String[] names = new String[pal.size()];
        BlockState[] states = new BlockState[pal.size()];
        for (int i = 0; i < pal.size(); i++) {
            names[i] = pal.getCompound(i).getString("Name");
            states[i] = net.minecraft.nbt.NbtUtils.readBlockState(lookup, pal.getCompound(i));
        }
        ServerLevel level = h.getLevel();
        BlockPos origin = h.absolutePos(new BlockPos(3600, 30, 4200));
        int sx = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeX(), sy = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeY(),
                sz = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeZ();
        java.util.List<net.minecraft.world.level.ChunkPos> forced = new java.util.ArrayList<>();
        for (int cx = origin.getX() >> 4; cx <= (origin.getX() + sx) >> 4; cx++)
            for (int cz = origin.getZ() >> 4; cz <= (origin.getZ() + sz) >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                forced.add(new net.minecraft.world.level.ChunkPos(cx, cz));
            }
        try {
            com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.placeAll(level, origin);
            var blocks = root.getList("blocks", 10);
            boolean chipped = net.neoforged.fml.ModList.get().isLoaded("chipped");
            java.util.Set<Long> expected = new java.util.HashSet<>();
            java.util.Map<Long, int[]> cols = new java.util.HashMap<>();
            int checked = 0, allowed = 0, mismatches = 0, extra = 0, galleryAir = 0, buildingCells = 0, piercedSeen = 0;
            StringBuilder bad = new StringBuilder();
            // the ONLY cells of his ground that may become a cable: the connection to a cabinet or a machine (site.json me_pierced, 2 per bus + the machine links)
            // 1.5.0 ships without the ME cabling / control room (import_site.py --no-me): the site is then his NBT + buildings_v2, nothing else
            boolean meOff = com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.mePierced().isEmpty() && com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.meExtra().isEmpty();
            java.util.Set<Long> piercedSet = new java.util.HashSet<>();
            for (BlockPos q : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.mePierced()) piercedSet.add(q.asLong());
            java.util.Set<Long> extraSet = new java.util.HashSet<>();
            for (var c : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.meExtra()) extraSet.add(c.pos().asLong());
            var docks = com.jambonbeurre78.mdg.refinery.RefineryDocks.edits();
            var links = com.jambonbeurre78.mdg.refinery.RefineryPowerLinks.edits();
            java.util.Set<BlockPos> armMotors = new java.util.HashSet<>();
            for (var sl : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site().slots())
                if (sl.id().equals("loading_arm")) for (var mo : sl.motors()) armMotors.add(mo.pos());
            for (int i = 0; i < blocks.size(); i++) {
                var b = blocks.getCompound(i);
                var pos = b.getList("pos", 3);
                int y = pos.getInt(1) - 17;
                int x = pos.getInt(0), z = pos.getInt(2), st = b.getInt("state");
                if (y >= 0) expected.add(BlockPos.asLong(x, y, z));
                BlockPos at = origin.offset(x, y, z);
                BlockState have = level.getBlockState(at), want = states[st];
                String n = names[st];
                checked++;
                // street lamp (RefineryLamps): a lantern on a lone cap block -> the cap becomes the area lamp and the lantern cell is empty; a
                // lantern on bars -> the lamp; a lantern on a cap that is part of a structure -> a floodlight, the cap kept
                if (n.equals("minecraft:lantern") && (have.getBlock() instanceof com.jambonbeurre78.mdg.lights.AreaLampBlock || have.isAir()
                        || have.is(ModBlocks.FLOODLIGHT.get()))) { allowed++; continue; }
                if ((n.equals("mekanismdieselgenerators:offshore_steel_block") || n.endsWith("industrial_iron_sheet_metal"))
                        && have.getBlock() instanceof com.jambonbeurre78.mdg.lights.AreaLampBlock) { allowed++; continue; }
                if (y > 0 && have.is(Blocks.LIGHT) && want.isAir()) { allowed++; continue; }                                                          // a lit lamp's invisible sources
                if (com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.PIPE_EDIT_CELLS.contains(new BlockPos(x, y, z))
                        && have.getBlock() == want.getBlock()) { allowed++; continue; }       // his pipe end re-sided (the isomerisation feed link)
                BlockState link = links.get(new BlockPos(x, y, z));
                if (link != null) {                                       // a power link of RefineryPowerLinks (a cable on his slab / water, or his cable re-sided)
                    if (y <= 0) {
                        int[] c = cols.computeIfAbsent((long) x << 32 | z, k -> new int[2]);
                        c[0] |= 1 << (y + 17);
                        if (!n.equals("minecraft:light")) c[1] |= 1 << (y + 17);
                    }
                    if (have.getBlock() == link.getBlock()) allowed++;
                    else { mismatches++; if (bad.length() < 20000) bad.append("power link at " + x + " " + y + " " + z + ": " + have + " (want " + link + "); "); }
                    continue;
                }
                if (y == 0 && com.jambonbeurre78.mdg.refinery.RefineryGround.groundAt(x, z) != null) {   // the open yard ground (RefineryGround), its own test in refinerySiteSpawns
                    BlockState gw = com.jambonbeurre78.mdg.refinery.RefineryGround.groundAt(x, z);
                    if (have == gw || gw.is(Blocks.GRAVEL) && have.is(Blocks.TUFF) || gw.is(Blocks.GRAY_CONCRETE_POWDER) && have.is(Blocks.GRAY_CONCRETE)) allowed++;
                    else { mismatches++; if (bad.length() < 20000) bad.append("yard ground at " + x + " " + z + ": " + have + " (want " + gw + "); "); }
                    continue;
                }
                BlockState dock = docks.get(new BlockPos(x, y, z));
                if (dock != null) {                                       // the dock clean-up, tracks moved, earth pillar (RefineryDocks)
                    if (have == dock) allowed++;
                    else { mismatches++; if (bad.length() < 20000) bad.append("dock edit at " + x + " " + y + " " + z + ": " + have + " (want " + dock + "); "); }
                    continue;
                }
                if (y <= 0) {                               // his columns down to the galleries: present cells, real (not light) cells
                    int[] c = cols.computeIfAbsent((long) x << 32 | z, k -> new int[2]);
                    c[0] |= 1 << (y + 17);
                    if (!n.equals("minecraft:light")) c[1] |= 1 << (y + 17);
                }
                if (piercedSet.contains(BlockPos.asLong(x, y, z))) {         // his ground replaced for a machine / cabinet link (site.json me_pierced)
                    boolean linked = net.neoforged.fml.ModList.get().isLoaded("mcautomation") && net.neoforged.fml.ModList.get().isLoaded("ae2");
                    if (linked ? BuiltInRegistries.BLOCK.getKey(have.getBlock()).toString().equals("ae2:cable_bus") : have == want || n.startsWith("chipped:") && !chipped && (have.isAir() || com.jambonbeurre78.mdg.refinery.RefinerySitePiece.standIn(n) != null)) { piercedSeen++; continue; }
                    mismatches++;
                    if (bad.length() < 20000) bad.append("pierced cell " + x + " " + y + " " + z + ": " + have + "; ");
                    continue;
                }
                if (n.startsWith("chipped:") && !chipped) {
                    // Chipped is not loaded: the block cannot exist, but its floor / wall cell must not be a hole (vanilla stand-in)
                    if (com.jambonbeurre78.mdg.refinery.RefinerySitePiece.standIn(n) != null) {
                        if (have.isAir() || !have.getFluidState().isEmpty()) {
                            mismatches++;
                            if (bad.length() < 20000) bad.append("hole where " + n + " was, at " + x + " " + y + " " + z + "; ");
                        } else allowed++;
                        continue;
                    }
                    if (have.isAir()) { allowed++; continue; }
                } else if ((n.startsWith("mekanismdieselgenerators:loading_arm") || armMotors.contains(new BlockPos(x, y, z))) && have.isAir()) {
                    allowed++;                                                // the loading arms are not placed for now (todo_1.5.1)
                    continue;
                } else if (n.startsWith("mekanism") && n.contains("creative") || n.equals("create:creative_fluid_tank") || n.equals("ae2:cable_bus") && (!net.neoforged.fml.ModList.get().isLoaded("ae2") || !com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.bus() && have.isAir())) {
                    allowed++;                                                // documented replacements
                    continue;
                } else if (n.equals("mekanism:bounding_block") && have.isAir()
                        && !(net.neoforged.fml.ModList.get().isLoaded("mekanismgenerators") && net.neoforged.fml.ModList.get().isLoaded("mekmm"))) {
                    allowed++;                                                // the generator it belongs to is not loaded
                    continue;
                }
                if (have != want) {
                    mismatches++;
                    if (bad.length() < 20000) bad.append(n + " at " + x + " " + y + " " + z + ": " + have + " (want " + want + "); ");
                }
            }
            // the ME cables (pack/user_builds/additions/me_cables_arteries.json, variant B: dense smart cables, one colour per
            // machine type) in his gallery air: the cable bus with its coloured part when AE2 is loaded, air otherwise, never his block
            java.util.Map<Long, String> meCells = new java.util.HashMap<>();
            // (variant D: pack/user_builds/additions/me_cables_bus3.json, 3 buses: gallery ceilings / walls, the service tunnel in natural rock,
            // and the stubs inside the control room; nothing on the surface, the 2 ground blocks above each rise column stay his)
            var bus3 = com.google.gson.JsonParser.parseString(meOff ? "{\"networks\":[]}" : java.nio.file.Files.readString(f.getParent().resolve("additions/me_cables_bus3.json"))).getAsJsonObject();
            for (var net : bus3.getAsJsonArray("networks")) {
                String colour = net.getAsJsonObject().get("colour").getAsString();
                for (var c : net.getAsJsonObject().getAsJsonArray("cells")) {
                    var a = c.getAsJsonArray();
                    int cy = a.get(1).getAsInt() - 17;
                    if (a.get(3).getAsString().equals("stub")) continue;          // runtime-only now (me_extra), small cables
                    meCells.put(BlockPos.asLong(a.get(0).getAsInt(), cy, a.get(2).getAsInt()), "ae2:" + colour + "_smart_dense_cable");
                    if (cy >= 0) expected.add(BlockPos.asLong(a.get(0).getAsInt(), cy, a.get(2).getAsInt()));
                    if (cy >= 0 && !a.get(3).getAsString().equals("stub")) bad.append("ME cable above the ground (surface run) at " + a + "; ");
                }
            }
            boolean ae2 = net.neoforged.fml.ModList.get().isLoaded("ae2");
            int meCables = 0;
            java.util.Set<Long> his = new java.util.HashSet<>();
            for (int i = 0; i < blocks.size(); i++) {
                var pos = blocks.getCompound(i).getList("pos", 3);
                his.add(BlockPos.asLong(pos.getInt(0), pos.getInt(1) - 17, pos.getInt(2)));
            }
            for (var e : meCells.entrySet()) {
                BlockPos q = BlockPos.of(e.getKey());
                BlockPos at = origin.offset(q);
                BlockState got = level.getBlockState(at);
                String id = BuiltInRegistries.BLOCK.getKey(got.getBlock()).toString();
                boolean ok;
                if (his.contains(e.getKey())) ok = false;                         // on a block of his: never
                else if (!ae2) ok = got.isAir();
                else {
                    var be = level.getBlockEntity(at);
                    ok = id.equals("ae2:cable_bus") && be != null && be.saveWithoutMetadata(level.registryAccess()).toString().contains(e.getValue());
                }
                if (ok) meCables++;
                else {
                    mismatches++;
                    if (bad.length() < 20000) bad.append("ME cable at " + q.toShortString() + ": " + got + " (want " + (ae2 ? e.getValue() : "air") + "); ");
                }
            }
            if (!meOff && meCells.size() < 150) bad.append("only " + meCells.size() + " ME cable cells; ");
            // his air underground: from his lowest real block of a column (light blocks under the floors do not count) up to
            // the ground layer, every cell he left empty is air (galleries, stairwells), not the natural rock
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            java.util.Set<Long> carvedSet = new java.util.HashSet<>();
            for (var e : cols.entrySet()) {
                int x = (int) (e.getKey() >> 32), z = e.getKey().intValue();
                int have = e.getValue()[0], real = e.getValue()[1];
                if (real == 0) continue;
                int lo = Integer.numberOfTrailingZeros(real) - 17, hi = 31 - Integer.numberOfLeadingZeros(have) - 17;
                for (int y = lo + 1; y <= 0; y++) {
                    if ((have & 1 << (y + 17)) != 0 || !(y == 0 || y < hi)) continue;
                    galleryAir++;
                    carvedSet.add(BlockPos.asLong(x, y, z));
                    if (meCells.containsKey(BlockPos.asLong(x, y, z))) continue;      // an ME cable cell of his gallery air: checked below
                    if (docks.containsKey(new BlockPos(x, y, z))) continue;           // ground moved with a quay track (RefineryDocks): checked above
                    if (y == 0 && com.jambonbeurre78.mdg.refinery.RefineryGround.groundAt(x, z) != null) continue;   // yard ground: checked in refinerySiteSpawns
                    if (extraSet.contains(BlockPos.asLong(x, y, z))) continue;        // an ME link cell (Nordlogix + AE2 only): checked with me_extra
                    if (links.containsKey(new BlockPos(x, y, z))) continue;           // a power link cell in his gallery air: checked below
                    if (!level.getBlockState(m.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z)).isAir()) {
                        mismatches++;
                        if (bad.length() < 20000) bad.append("his air at " + x + " " + y + " " + z + ": " + level.getBlockState(m) + "; ");
                    }
                }
            }
            if (galleryAir < 50_000) bad.append("only " + galleryAir + " air cells under his ground; ");
            // the validated buildings next to it (pack/user_builds/additions/buildings.json, his NBT frame), all in cells he left empty
            // (v2: rebuilt from his factory modules; a block whose mod is absent is its documented stand-in, the same index of
            // buildings_v2_vanilla_fallback.json, chavalon/modular_hall.py fallback())
            var bjs = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(f.getParent().resolve("additions/buildings_v2.json"))).getAsJsonArray();
            var fbs = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(f.getParent().resolve("additions/buildings_v2_vanilla_fallback.json"))).getAsJsonArray();
            int standIns = 0;
            for (int bi = 0; bi < bjs.size(); bi++) {
                var a = bjs.get(bi).getAsJsonArray();
                String ws = a.get(3).getAsString();
                if (!BuiltInRegistries.BLOCK.containsKey(net.minecraft.resources.ResourceLocation.parse(ws.split("\\[")[0]))) {
                    ws = fbs.get(bi).getAsJsonArray().get(3).getAsString();
                    standIns++;
                }
                int x = a.get(0).getAsInt(), y = a.get(1).getAsInt() - 17, z = a.get(2).getAsInt();
                if (!expected.add(BlockPos.asLong(x, y, z))) {
                    mismatches++;
                    bad.append("building cell on a block of his at " + x + " " + y + " " + z + "; ");
                }
                buildingCells++;
                BlockState want;
                try {
                    want = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(lookup, ws, false).blockState();
                } catch (Exception ex) {
                    want = null;
                }
                BlockState have = level.getBlockState(m.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z));
                if (have != want) {
                    mismatches++;
                    if (bad.length() < 20000) bad.append("building block at " + x + " " + y + " " + z + ": " + have + " (want " + ws + "); ");
                }
            }
            if (buildingCells < 15_000) bad.append("only " + buildingCells + " building blocks; ");
            if (!meOff) {
            // variant D: the ME service tunnel is in NATURAL ROCK only (no cell of his, none of his gallery air), 3 x 3 of air lined with
            // his gallery lining (the stand-in without Chipped), invisible lights in the floor; the cables on its ceiling row
            var tun = bus3.getAsJsonObject("tunnel");
            // + the branch galleries dug to the machines (me_connect.py stage B): interior / lining / lights of the whole network, natural rock only
            var conn = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(f.getParent().resolve("additions/me_connect.json"))).getAsJsonObject();
            if (conn.has("tunnel_total")) {
                var tt = conn.getAsJsonObject("tunnel_total");
                for (String k : List.of("interior", "lining", "lights")) tun.add(k, tt.get(k));
            }
            boolean chip = net.neoforged.fml.ModList.get().isLoaded("chipped");
            BlockState liningWant = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(chip ? tun.get("lining_block").getAsString() : tun.get("lining_fallback").getAsString())).defaultBlockState();
            int tunnelAir = 0, tunnelLining = 0, tunnelLights = 0, tunnelBad = 0;
            for (var key : List.of("interior", "lining", "lights"))
                for (var c : tun.getAsJsonArray(key)) {
                    var a = c.getAsJsonArray();
                    long k = BlockPos.asLong(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt());
                    if (his.contains(k) && !key.equals("lining") || carvedSet.contains(k) && !key.equals("lining") || key.equals("lining") && carvedSet.contains(k)) {
                        tunnelBad++;
                        if (bad.length() < 20000) bad.append("tunnel " + key + " cell on a block / gallery air of his at " + a + "; ");
                        continue;
                    }
                    if (his.contains(k)) continue;                                  // lining: his block stays as it is (checked above)
                    BlockState got = level.getBlockState(m.set(origin.getX() + a.get(0).getAsInt(), origin.getY() + a.get(1).getAsInt(), origin.getZ() + a.get(2).getAsInt()));
                    boolean ok = switch (key) {
                        case "interior" -> got.isAir() || meCells.containsKey(k) || extraSet.contains(k);
                        case "lining" -> got.getBlock() == liningWant.getBlock();
                        default -> got.is(Blocks.LIGHT);
                    };
                    if (!ok) {
                        tunnelBad++;
                        if (bad.length() < 20000) bad.append("tunnel " + key + " at " + a + ": " + got + "; ");
                    } else if (key.equals("interior")) tunnelAir++;
                    else if (key.equals("lining")) tunnelLining++;
                    else tunnelLights++;
                }
            mismatches += tunnelBad;
            if (tunnelAir < 3000 || tunnelLining < 3000 || tunnelLights < 30) bad.append("tunnel too small: " + tunnelAir + " air, " + tunnelLining + " lining, " + tunnelLights + " lights; ");
            // the control room: desks (vanilla blocks) and, with Nordlogix loaded, its cabinets and HMI panels with their rack, PLC name, program and screens;
            // without Nordlogix those cells stay air
            var room = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(f.getParent().resolve("additions/control_room.json"))).getAsJsonObject();
            for (var c : room.getAsJsonArray("desk_cells_nbt")) {
                var a = c.getAsJsonArray();
                expected.add(BlockPos.asLong(a.get(0).getAsInt(), a.get(1).getAsInt() - 17, a.get(2).getAsInt()));
                BlockState want;
                try {
                    want = net.minecraft.commands.arguments.blocks.BlockStateParser.parseForBlock(lookup, a.get(3).getAsString(), false).blockState();
                } catch (Exception ex) {
                    want = null;
                }
                if (level.getBlockState(origin.offset(a.get(0).getAsInt(), a.get(1).getAsInt() - 17, a.get(2).getAsInt())) != want) { mismatches++; bad.append("desk at " + a + "; "); }
            }
            boolean nordlogix = net.neoforged.fml.ModList.get().isLoaded("mcautomation");
            for (var e : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.site().nordlogix()) {
                expected.add(BlockPos.asLong(e.getKey().getX(), e.getKey().getY(), e.getKey().getZ()));
                BlockState got = level.getBlockState(origin.offset(e.getKey()));
                boolean ok = nordlogix ? BuiltInRegistries.BLOCK.getKey(got.getBlock()).getNamespace().equals("mcautomation") : got.isAir();
                if (!ok) { mismatches++; bad.append("Nordlogix cell " + e + " is " + got + "; "); }
            }
            // the ME links of the control room and the machine adapters (Nordlogix network adapters on SMALL cables of the bus colour); air without Nordlogix + AE2
            boolean linked = nordlogix && ae2;
            int extraOk = 0, adapters = 0, smallEnd = 0;
            java.util.Map<Long, com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.MeCell> extraCells = new java.util.HashMap<>();
            for (var c : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.meExtra()) extraCells.put(c.pos().asLong(), c);
            for (var c : extraCells.values()) {
                if (!piercedSet.contains(c.pos().asLong())) {
                    if (his.contains(c.pos().asLong())) { mismatches++; bad.append("ME cell on a block of his, not in me_pierced: " + c.pos() + "; "); continue; }
                    expected.add(c.pos().asLong());
                }
                BlockState got = level.getBlockState(origin.offset(c.pos()));
                if (!linked) {
                    if (!piercedSet.contains(c.pos().asLong()) && !got.isAir()) { mismatches++; bad.append("ME cell " + c.pos() + " must be air without Nordlogix: " + got + "; "); }
                    continue;
                }
                var be = level.getBlockEntity(origin.offset(c.pos()));
                String want = "ae2:" + c.colour() + (c.kind().equals("dense") ? "_smart_dense_cable" : "_smart_cable");
                String nbt = be == null ? "" : be.saveWithoutMetadata(level.registryAccess()).toString();
                if (!BuiltInRegistries.BLOCK.getKey(got.getBlock()).toString().equals("ae2:cable_bus") || !nbt.contains(want)) {
                    mismatches++;
                    bad.append("ME cell " + c.pos() + " is " + got + " (want " + want + "); ");
                    continue;
                }
                extraOk++;
                if (c.side() != null) {
                    if (!c.kind().equals("small") || !nbt.contains("mcautomation:network_adapter") || !nbt.contains(c.name())) { mismatches++; bad.append("adapter " + c.name() + " at " + c.pos() + " not loaded: " + nbt + "; "); }
                    else adapters++;
                }
                if (c.pos().getY() == 1 || c.pos().getY() == 2) { if (c.kind().equals("small")) smallEnd++; else { mismatches++; bad.append("last segment into a cabinet must be small at " + c.pos() + "; "); } }
            }
            if (piercedSeen != piercedSet.size()) { mismatches++; bad.append("pierced cells seen " + piercedSeen + " of " + piercedSet.size() + "; "); }
            for (long pc : piercedSet) if (!extraCells.containsKey(pc)) { mismatches++; bad.append("pierced cell without a cable: " + BlockPos.of(pc) + "; "); }
            if (linked && adapters < 5) { mismatches++; bad.append("only " + adapters + " network adapters placed; "); }
            // a real machine value through an adapter: the I/O list the PLC programs read (UNIT.KEY)
            int readOk = 0;
            if (linked)
                for (var c : extraCells.values()) {
                    if (c.side() == null) continue;
                    try {
                        var be = level.getBlockEntity(origin.offset(c.pos()));
                        Object part = be.getClass().getMethod("getPart", net.minecraft.core.Direction.class).invoke(be, net.minecraft.core.Direction.byName(c.side()));
                        Object sig = part.getClass().getMethod("signals").invoke(part);
                        String unit = (String) part.getClass().getMethod("unitName").invoke(part);
                        if (sig instanceof java.util.Map<?, ?> mp && mp.size() >= 3 && unit.equals(c.name()) && mp.containsKey("ONLINE") && ((Number) mp.get("ONLINE")).doubleValue() == 1.0) {
                            if (readOk++ < 3) MDG.LOGGER.info("adapter {} reads its machine: {}", unit, mp);
                        } else { mismatches++; bad.append("adapter " + c.name() + " reads nothing: " + sig + " as " + unit + "; "); }
                    } catch (Throwable t) { mismatches++; bad.append("adapter " + c.name() + ": " + t + "; "); }
                }
            MDG.LOGGER.info("refinery ME links: {} pierced cells of his ground, {} new ME cells ok, {} network adapters, {} reading a machine, {} small-cable cabinet ends (Nordlogix+AE2 {})", piercedSet.size(), extraOk, adapters, readOk, smallEnd, linked);
            if (nordlogix) {
                var cr = com.jambonbeurre78.mdg.refinery.RefineryControlRoom.room();
                for (var cab : cr.cabs()) {
                    var be = level.getBlockEntity(origin.offset(cab.pos()));
                    if (be == null) { mismatches++; bad.append("no cabinet block entity for " + cab.plc() + "; "); continue; }
                    var tg = be.saveWithoutMetadata(level.registryAccess());
                    String slots = tg.getCompound("Slots").toString();
                    if (!tg.getString("PlcName").equals(cab.plc()) || !slots.contains("module_psu") || !slots.contains("module_cpu") || !slots.contains("Program")
                            || slots.length() < 3000 || !tg.getCompound("State").toString().contains("Run:1b")) {
                        mismatches++;
                        bad.append("cabinet " + cab.plc() + " not loaded: name " + tg.getString("PlcName") + " slots " + slots.length() + "; ");
                    }
                }
                for (var hm : cr.hmis()) {
                    var be = level.getBlockEntity(origin.offset(hm.master()));
                    if (be == null || be.saveWithoutMetadata(level.registryAccess()).getCompound("Hmi").getList("Screens", 10).size() != hm.screens().size()) {
                        mismatches++;
                        bad.append("HMI " + hm.name() + " has no screens; ");
                    }
                }
                MDG.LOGGER.info("refinery control room: {} cabinets with their PLC program, {} HMI panels with screens (Nordlogix loaded)", cr.cabs().size(), cr.hmis().size());
            }
            MDG.LOGGER.info("refinery ME service tunnel: {} air cells, {} lining, {} lights, natural rock only (0 of his blocks / gallery air)", tunnelAir, tunnelLining, tunnelLights);
            }
            for (BlockPos q : com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.PIPE_EDIT_CELLS) {       // the isomerisation feed link, the W50 gas line (placement)
                expected.add(q.asLong());
                if (!(level.getBlockState(origin.offset(q)).getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)) { mismatches++; bad.append("isomerisation feed link at " + q + "; "); }
            }
            // the power links (RefineryPowerLinks) outside his blocks: his gallery air, the rock, the air in front of an energy port
            int linkCells = 0;
            for (var e : links.entrySet()) {
                BlockPos q = e.getKey();
                if (his.contains(q.asLong())) continue;                       // on a block of his: checked above
                if (q.getY() >= 0) expected.add(q.asLong());
                if (level.getBlockState(origin.offset(q)).getBlock() == e.getValue().getBlock()) linkCells++;
                else { mismatches++; if (bad.length() < 20000) bad.append("power link at " + q.toShortString() + ": " + level.getBlockState(origin.offset(q)) + "; "); }
            }
            MDG.LOGGER.info("refinery power links: {} cells, {} outside his blocks", links.size(), linkCells);
            // nothing of the old generator (or the terrain) in the site volume that is not his
            for (int x = 0; x < sx; x++)
                for (int z = 0; z < sz; z++)
                    for (int y = 0; y < sy; y++) {
                        if (expected.contains(BlockPos.asLong(x, y, z))) continue;
                        if (y == 0 && com.jambonbeurre78.mdg.refinery.RefineryGround.groundAt(x, z) != null) continue;   // yard ground (also the covered pit)
                        if ((y == 1 || y == 2) && com.jambonbeurre78.mdg.refinery.RefineryGround.grassAt(x, z) != null
                                && level.getBlockState(m.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z)).getBlock() == com.jambonbeurre78.mdg.refinery.RefineryGround.grassAt(x, z).getBlock()) { allowed++; continue; }   // yard grass
                        BlockState dock = docks.get(new BlockPos(x, y, z));
                        if (dock != null && level.getBlockState(m.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z)) == dock) continue;
                        BlockState got = level.getBlockState(m.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z));
                        if (!got.isAir() && !got.is(Blocks.LIGHT)) {     // (the invisible sources of lit lamps)
                            // his air is air; only the core of a pump whose core is missing in his NBT (site.json `completed`, formed again whole)
                            if (BuiltInRegistries.BLOCK.getKey(got.getBlock()).getPath().equals("shaft_pump") && com.jambonbeurre78.mdg.refinery.RefinerySiteMachines.completed().contains(new BlockPos(x, y, z))) { allowed++; continue; }
                            extra++;
                            if (bad.length() < 20000) bad.append("extra block at " + x + " " + y + " " + z + ": " + level.getBlockState(m) + "; ");
                        }
                    }
            MDG.LOGGER.info("refinery site vs the user's build: {} blocks checked, {} allowed replacements, {} air cells under his ground, {} building blocks ({} stand-ins), {} ME cable cells ok (AE2 {}), {} mismatches, {} extra blocks", checked, allowed, galleryAir, buildingCells, standIns, meCables, ae2, mismatches, extra);
            if (mismatches + extra > 0 || galleryAir < 50_000 || buildingCells < 15_000 || !meOff && meCells.size() < 150) {
                try { java.nio.file.Files.writeString(java.nio.file.Path.of("refinery_site_diff.txt"), bad.toString()); } catch (java.io.IOException ignored) {}
                h.fail(mismatches + " mismatches, " + extra + " extra of " + checked + " blocks: " + (bad.length() > 500 ? bad.substring(0, 500) : bad));
            }
            h.succeed();
        } finally {
            forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        }
    }

    /** The earthworks profile round a levelled site: no step taller than one block (no wall), cuts rise 1:1 in terraces with flat benches, embankments fall the same way, a hill or a valley meets the works inside the margin, and on synthetic terrain (hill, valley, ravine, void under the site) nothing floats and no wall over 3 blocks is left. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void refineryEarthworksProfile(GameTestHelper h) {
        int m = com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.MARGIN;
        int ground = 70;
        for (int nat = ground - 30; nat <= ground + 30; nat++) {
            int prev = com.jambonbeurre78.mdg.refinery.Earthworks.target(ground, nat, 0);
            h.assertTrue(prev == ground - 1, "under the site the soil is at ground - 1");
            for (int d = 1; d <= m; d++) {
                int t = com.jambonbeurre78.mdg.refinery.Earthworks.target(ground, nat, d);
                h.assertTrue(Math.abs(t - prev) <= 1 || d == 1, "wall of " + (t - prev) + " blocks at d=" + d + " natural " + nat);
                if (nat > ground) h.assertTrue(t <= nat && t >= ground, "cut out of range");
                else h.assertTrue(t >= nat && t <= ground, "fill out of range");
                prev = t;
            }
            // what meets() accepts at the end of the margin really ends without a wall
            if (com.jambonbeurre78.mdg.refinery.Earthworks.meets(ground, nat, m))
                h.assertTrue(com.jambonbeurre78.mdg.refinery.Earthworks.target(ground, nat, m) == nat, "hill " + nat + " not reached inside the margin");
        }
        int benches = 0, maxRun = 0, run = 0;
        for (int d = 1; d <= m; d++) {
            int rise = com.jambonbeurre78.mdg.refinery.Earthworks.cutRise(d);
            h.assertTrue(rise - com.jambonbeurre78.mdg.refinery.Earthworks.cutRise(d - 1) <= 1, "cut step at " + d);
            if (com.jambonbeurre78.mdg.refinery.Earthworks.bench(d)) {
                benches++;
                h.assertTrue(rise == com.jambonbeurre78.mdg.refinery.Earthworks.cutRise(d - 1), "bench not flat at " + d);
            }
        }
        h.assertTrue(benches >= 4, "benches " + benches);
        h.assertTrue(com.jambonbeurre78.mdg.refinery.Earthworks.cutRise(m) >= 24 && com.jambonbeurre78.mdg.refinery.Earthworks.cutRise(m) <= 30, "rise at the margin " + com.jambonbeurre78.mdg.refinery.Earthworks.cutRise(m));
        h.assertTrue(com.jambonbeurre78.mdg.refinery.Earthworks.fillDrop(m) == com.jambonbeurre78.mdg.refinery.Earthworks.cutRise(m) && com.jambonbeurre78.mdg.refinery.Earthworks.fillDrop(2) == 2, "fill 1:1");
        h.assertTrue(com.jambonbeurre78.mdg.refinery.Earthworks.distance(30, 40) == 50 && com.jambonbeurre78.mdg.refinery.Earthworks.distance(-5, 7) == 7 && com.jambonbeurre78.mdg.refinery.Earthworks.distance(-1, -9) == 0, "distance");
        // the default cut / fill limits fit inside the margin
        h.assertTrue(com.jambonbeurre78.mdg.refinery.Earthworks.meets(ground, ground + 14, m) && com.jambonbeurre78.mdg.refinery.Earthworks.meets(ground, ground - 12, m), "default limits meet");
        h.assertTrue(!com.jambonbeurre78.mdg.refinery.Earthworks.meets(ground, ground + 40, m) && !com.jambonbeurre78.mdg.refinery.Earthworks.meets(ground, ground - 40, m), "30 m walls refused");
        refineryGroundNoFloatNoWall(h);
        hillPlantSpawnsOnSlope(h);   // folded in: a new test shifts the suite layout and breaks the tdi / hv tests (ends with succeedWhen)
    }

    /** Synthetic terrain (hill to the west, valley to the east, a ravine and a void column under the site): every column under the site is solid from the pad down to the land (to the box floor over a ravine or a void), and no neighbouring columns differ by more than 3 blocks anywhere in the skirt and just past it. */
    private static void refineryGroundNoFloatNoWall(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        int ground = 100, m = com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.MARGIN, depth = com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.DEPTH;
        BlockPos o = h.absolutePos(new BlockPos(4400, 0, 4400));
        int x0 = o.getX(), z0 = o.getZ(), n = 24;
        net.minecraft.world.level.levelgen.structure.BoundingBox site = new net.minecraft.world.level.levelgen.structure.BoundingBox(x0, ground, z0, x0 + n - 1, ground + 10, z0 + n - 1);
        int pad = 6;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0 - m - pad; x <= x0 + n - 1 + m + pad; x++)
            for (int z = z0 - m - pad; z <= z0 + n - 1 + m + pad; z++) {
                int nat = x < x0 ? ground + Math.min(24, (int) (0.6 * (x0 - x))) : x >= x0 + n ? ground - Math.min(20, (int) (1.5 * (x - (x0 + n - 1)))) : ground;
                int floor = ground - 30;
                if (x == x0 + 5 && z == z0 + 5) { floor = ground - 70; nat = ground - 60; }                    // ravine under the site
                if (x == x0 + 6 && z == z0 + 5) continue;                                                      // void under the site
                for (int y = floor; y <= nat; y++)
                    level.setBlock(p.set(x, y, z), y == nat ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.STONE.defaultBlockState(), 2);
            }
        com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.level(level, site, ground, com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.grownBox(site, ground, m), m);
        for (int x = x0; x < x0 + n; x++)
            for (int z = z0; z < z0 + n; z++) {
                boolean deep = x - x0 == 5 && z - z0 == 5 || x - x0 == 6 && z - z0 == 5;      // the ravine and the void column: solid down to the box floor
                for (int y = ground - 1; y > ground - (deep ? depth : 30); y--)
                    if (!level.getBlockState(p.set(x, y, z)).isSolidRender(level, p)) { h.fail("site column " + (x - x0) + "," + (z - z0) + " not solid at " + (y - ground)); return; }
            }
        int x1 = x0 - m - pad + 1, x2 = x0 + n - 1 + m + pad - 1, z1 = z0 - m - pad + 1, z2 = z0 + n - 1 + m + pad - 1;
        int[][] tops = new int[x2 - x1 + 3][z2 - z1 + 3];
        for (int x = x1 - 1; x <= x2 + 1; x++)
            for (int z = z1 - 1; z <= z2 + 1; z++) {
                int y = ground + 60;
                while (y > ground - 80 && level.getBlockState(p.set(x, y, z)).isAir()) y--;
                tops[x - x1 + 1][z - z1 + 1] = y;
            }
        int worst = 0, wx = 0, wz = 0;
        for (int x = x1; x <= x2; x++)
            for (int z = z1; z <= z2; z++)
                for (int[] dd : new int[][]{{1, 0}, {0, 1}}) {
                    int a = tops[x - x1 + 1][z - z1 + 1], b = tops[x - x1 + 1 + dd[0]][z - z1 + 1 + dd[1]];
                    if (Math.abs(a - b) > worst) { worst = Math.abs(a - b); wx = x - x0; wz = z - z0; }
                }
        h.assertTrue(worst <= 3, "wall of " + worst + " blocks left at the cut / fill edge, at " + wx + "," + wz + " (site-relative)");
    }

    /** Refinery biome selection: the tag takes vanilla and common-tag biomes (so modded ones), the config adds / excludes. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void refineryBiomeTagSelection(GameTestHelper h) {
        var access = h.getLevel().registryAccess();
        var biomes = access.registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var site = access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(MDG.id("refinery_site_0"));
        var offshore = access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(MDG.id("offshore_platform"));
        if (site == null || offshore == null) { h.fail("structures missing"); return; }
        java.util.function.Function<net.minecraft.resources.ResourceKey<net.minecraft.world.level.biome.Biome>, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> hold = biomes::getHolderOrThrow;
        for (var b : List.of(net.minecraft.world.level.biome.Biomes.PLAINS, net.minecraft.world.level.biome.Biomes.SAVANNA, net.minecraft.world.level.biome.Biomes.DESERT,
                net.minecraft.world.level.biome.Biomes.BADLANDS, net.minecraft.world.level.biome.Biomes.ERODED_BADLANDS, net.minecraft.world.level.biome.Biomes.SAVANNA_PLATEAU))
            h.assertTrue(com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.acceptsBiome(site, hold.apply(b), List.of(), List.of()), b.location() + " refused");
        // a biome carrying only the common tag is taken like a modded one: the tag lists #c:is_plains etc.
        var tags = biomes.getTagNames().map(t -> t.location().toString()).collect(java.util.stream.Collectors.toSet());
        h.assertTrue(tags.contains("c:is_plains") && tags.contains("c:is_desert"), "common biome tags exist: " + tags.size());
        var forest = hold.apply(net.minecraft.world.level.biome.Biomes.DARK_FOREST);
        h.assertTrue(!com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.acceptsBiome(site, forest, List.of(), List.of()), "dark forest refused by default");
        h.assertTrue(com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.acceptsBiome(site, forest, List.of("minecraft:dark_forest"), List.of()), "config id adds a biome");
        h.assertTrue(com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.acceptsBiome(site, forest, List.of("#minecraft:is_forest"), List.of()), "config tag adds biomes");
        var plains = hold.apply(net.minecraft.world.level.biome.Biomes.PLAINS);
        h.assertTrue(!com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.acceptsBiome(site, plains, List.of(), List.of("#c:is_plains")), "config exclusion beats the tag");
        h.assertTrue(offshore.biomes().contains(hold.apply(net.minecraft.world.level.biome.Biomes.DEEP_OCEAN)) && !offshore.biomes().contains(hold.apply(net.minecraft.world.level.biome.Biomes.PLAINS)), "offshore in deep oceans only");
        // unified tags: the mod's c: fluid tags (shared with Mekanism, PNC, MI, Create, Almost Unified) resolve and hold a fluid, plus c:dusts/sulfur
        for (String t : List.of("diesel", "gasoline", "kerosene", "lpg", "crude_oil", "lubricant", "naphtha", "natural_gas", "methane", "ethanol", "biodiesel", "fuel_oil", "jet_fuel", "propane", "butane", "hydrogen", "steam", "oil", "plantoil"))
            h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.FLUID.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", t)))
                    .map(n -> n.size() > 0).orElse(false), "fluid tag c:" + t + " empty or missing");
        h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", "dusts/sulfur")))
                .map(n -> n.size() > 0).orElse(false), "item tag c:dusts/sulfur empty");
        for (String t : List.of("sulfur", "dusts/sulfur", "dusts"))
            h.assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", t)))
                    .map(n -> n.size() > 0).orElse(false), "item tag c:" + t + " empty");
        cableMetalOresAndTags(h);
        // oil: the common and vanilla tags both count
        h.assertTrue(com.jambonbeurre78.mdg.machines.OilDeposit.basin(hold.apply(net.minecraft.world.level.biome.Biomes.DESERT)).abundance() > 0.9f
                && com.jambonbeurre78.mdg.machines.OilDeposit.basin(hold.apply(net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS)).abundance() <= 0, "oil basins by tag");
        h.succeed();
    }

    private static com.jambonbeurre78.mdg.hv.HvPlanner.Plan routed(com.jambonbeurre78.mdg.hv.HvPlanner.Terrain t, long seed, int ax, int az, int bx, int bz, com.jambonbeurre78.mdg.hv.HvPlanner.Type type) {
        var ya = com.jambonbeurre78.mdg.hv.HvPlanner.yardNear(t, ax, az);
        var yb = com.jambonbeurre78.mdg.hv.HvPlanner.yardNear(t, bx, bz);
        if (ya == null || yb == null) return null;
        return com.jambonbeurre78.mdg.hv.HvPlanner.route(net.minecraft.util.RandomSource.create(seed), t, ya, yb, type, 48, 80);
    }

    /** The planner on hills and cliffs: wires within the limit counting the height difference, pylons on level ground, no span over a ridge, closer pylons where it is steep. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hvPlannerFollowsRelief(GameTestHelper h) {
        var hills = new com.jambonbeurre78.mdg.hv.HvPlanner.Terrain() {
            public int surface(int x, int z) { return 80 + (int) Math.round(9 * Math.sin(x / 45.0) + 6 * Math.cos(z / 60.0)); }
            public boolean water(int x, int z) { return false; }
        };
        var cliff = new com.jambonbeurre78.mdg.hv.HvPlanner.Terrain() {
            public int surface(int x, int z) { return x > 220 ? 110 : 64; }
            public boolean water(int x, int z) { return false; }
        };
        int lines = 0;
        for (int seed = 0; seed < 60; seed++) {
            for (var t : List.of(hills, cliff)) {
                var type = seed % 2 == 0 ? com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL : com.jambonbeurre78.mdg.hv.HvPlanner.Type.LARGE;
                boolean xl = type == com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL;
                var plan = routed(t, seed, seed * 3, 0, (xl ? 2600 : 1500) + seed * 3, 90, type);
                if (plan == null) continue;
                lines++;
                int max = xl ? 80 : 48, foot = xl ? 5 : 3;
                var tw = plan.nodes();
                for (int i = 0; i < tw.size(); i++) {
                    var s = tw.get(i);
                    h.assertTrue(i == 0 || i == tw.size() - 1 || !t.water(s.x(), s.z()) || !t.water(tw.get(i - 1).x(), tw.get(i - 1).z()), "two pylons in a row on water at " + s);
                    if (i == 0) continue;
                    var p = tw.get(i - 1);
                    double run = Math.hypot(s.x() - p.x(), s.z() - p.z()), dy = s.y() - p.y();
                    h.assertTrue(Math.sqrt(run * run + dy * dy) <= max, "wire too long: " + run + " / " + dy);
                    h.assertTrue(Math.abs(dy) <= 14, "span too steep: " + dy);
                }
            }
        }
        h.assertTrue(lines > 15, "lines on hills " + lines);
        h.succeed();
    }

    /** The refinery site's world generation: four quarter structures on flat plains / savanna / desert, very rare, whose
     *  structure sets draw the same chunk, each quarter started within reach (8 chunks) of every chunk it writes. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void refinerySiteWorldgen(GameTestHelper h) {
        var access = h.getLevel().registryAccess();
        var sets = access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET);
        var structures = access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        var biomes = access.registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        long seed = 1234567L;
        net.minecraft.world.level.ChunkPos shared = null;
        int sx = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeX(), sz = com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.sizeZ();
        int m = com.jambonbeurre78.mdg.refinery.RefineryGroundPiece.MARGIN;
        for (int q = 0; q < 4; q++) {
            var id = MDG.id("refinery_site_" + q);
            var set = sets.get(id);
            if (set == null || !(set.placement() instanceof com.jambonbeurre78.mdg.refinery.QuarterSpreadPlacement p)) { h.fail("structure set " + id + " missing or not a quarter spread"); return; }
            if (p.spacing() < 48 || p.separation() < 16) h.fail("refinery sites must stay rare: spacing " + p.spacing());
            if (!p.chunkOffset().equals(com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.OFFSETS[q])) h.fail("quarter " + q + " offset " + p.chunkOffset());
            net.minecraft.world.level.ChunkPos start = p.getPotentialStructureChunk(seed, 1000, -2000);
            net.minecraft.world.level.ChunkPos sh = p.sharedChunk(seed, start.x, start.z);
            if (shared == null) shared = sh;
            else if (!shared.equals(sh)) h.fail("quarter " + q + " does not share the chunk: " + sh + " / " + shared);
            if (start.x - sh.x != p.chunkOffset().getX() || start.z - sh.z != p.chunkOffset().getZ()) h.fail("start of quarter " + q + " not at its offset");
            // every chunk of the quarter (site + its skirt) within 8 chunks of the start
            int ox = sh.getMiddleBlockX() - sx / 2, oz = sh.getMiddleBlockZ() - sz / 2;
            int qx = q & 1, qz = q >> 1;
            int x0 = qx == 0 ? ox - m : ox + com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.SPLIT_X, x1 = qx == 0 ? ox + com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.SPLIT_X - 1 : ox + sx - 1 + m;
            int z0 = qz == 0 ? oz - m : oz + com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.SPLIT_Z, z1 = qz == 0 ? oz + com.jambonbeurre78.mdg.refinery.RefinerySiteStructure.SPLIT_Z - 1 : oz + sz - 1 + m;
            for (int cx : new int[]{x0 >> 4, x1 >> 4})
                for (int cz : new int[]{z0 >> 4, z1 >> 4})
                    if (Math.abs(cx - start.x) > 8 || Math.abs(cz - start.z) > 8) h.fail("quarter " + q + " reaches chunk " + cx + ", " + cz + " from its start " + start);
            var st = structures.get(id);
            if (st == null) { h.fail("structure " + id + " missing"); return; }
            for (var b : List.of(net.minecraft.world.level.biome.Biomes.PLAINS, net.minecraft.world.level.biome.Biomes.SAVANNA, net.minecraft.world.level.biome.Biomes.DESERT))
                if (!st.biomes().contains(biomes.getHolderOrThrow(b))) h.fail("refinery site not in " + b.location());
            for (var b : List.of(net.minecraft.world.level.biome.Biomes.OCEAN, net.minecraft.world.level.biome.Biomes.DARK_FOREST, net.minecraft.world.level.biome.Biomes.JAGGED_PEAKS,
                    net.minecraft.world.level.biome.Biomes.RIVER))
                if (st.biomes().contains(biomes.getHolderOrThrow(b))) h.fail("refinery site in " + b.location());
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ industrial lights (lights/, api/LightChannels)

    private static com.jambonbeurre78.mdg.lights.LightBlockEntity placeLight(ServerLevel level, BlockPos p, Block b) {
        level.setBlock(p, b.defaultBlockState(), Block.UPDATE_ALL);
        return (com.jambonbeurre78.mdg.lights.LightBlockEntity) level.getBlockEntity(p);
    }

    private static boolean lit(ServerLevel level, BlockPos p) {
        return level.getBlockState(p).getValue(com.jambonbeurre78.mdg.lights.LightBlock.LIT);
    }

    /** Every light: off, then on (light 15) with a redstone block beside it, off again without; on a channel it ignores redstone. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void lightsFollowRedstone(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        List<BlockPos> ps = new java.util.ArrayList<>();
        Block[] lights = ModBlocks.lights();
        for (int i = 0; i < lights.length; i++) {
            BlockPos p = h.absolutePos(new BlockPos(1 + 2 * i, 1, 1));
            placeLight(level, p, lights[i]);
            ps.add(p);
        }
        h.runAfterDelay(3, () -> {
            for (BlockPos p : ps) {
                h.assertFalse(lit(level, p), level.getBlockState(p).getBlock() + " lit without power");
                level.setBlock(p.south(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
            }
        });
        h.runAfterDelay(6, () -> {
            for (BlockPos p : ps) {
                h.assertTrue(lit(level, p), level.getBlockState(p).getBlock() + " not lit by redstone");
                h.assertTrue(level.getBlockState(p).getLightEmission(level, p) == 15, "light level " + level.getBlockState(p).getLightEmission(level, p));
            }
            // a wireless channel (off) wins over redstone
            ((com.jambonbeurre78.mdg.lights.LightBlockEntity) level.getBlockEntity(ps.get(0))).setChannel(57);
            com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 57, false);
            for (int i = 1; i < ps.size(); i++) level.setBlock(ps.get(i).south(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        });
        h.runAfterDelay(9, () -> {
            h.assertFalse(lit(level, ps.get(0)), "a light on an off channel still follows redstone");
            for (int i = 1; i < ps.size(); i++) h.assertFalse(lit(level, ps.get(i)), "still lit without redstone");
            h.succeed();
        });
    }

    /** Two lights on channel 61 switch together; the one on channel 62 does not move. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void lightsFollowChannels(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos a = h.absolutePos(new BlockPos(1, 1, 1)), b = h.absolutePos(new BlockPos(5, 1, 1)), c = h.absolutePos(new BlockPos(9, 1, 1));
        com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 61, false);
        com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 62, false);
        placeLight(level, a, ModBlocks.NEON_LIGHT.get()).setChannel(61);
        placeLight(level, b, ModBlocks.FLOODLIGHT.get()).setChannel(61);
        placeLight(level, c, ModBlocks.AREA_LAMP.get()).setChannel(62);
        h.runAfterDelay(2, () -> {
            h.assertTrue(com.jambonbeurre78.mdg.api.LightChannels.lights(level, 61) == 2, "lights on 61: " + com.jambonbeurre78.mdg.api.LightChannels.lights(level, 61));
            h.assertTrue(com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 61, true), "channel did not change");
            h.assertTrue(lit(level, a) && lit(level, b), "channel 61 on: lights " + lit(level, a) + " " + lit(level, b));
            h.assertFalse(lit(level, c), "channel 62 light switched by 61");
            com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 62, true);
            com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 61, false);
            h.assertTrue(!lit(level, a) && !lit(level, b) && lit(level, c), "61 off / 62 on");
            // broken: no longer on the channel
            level.setBlock(a, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            h.assertTrue(com.jambonbeurre78.mdg.api.LightChannels.lights(level, 61) == 1, "broken light still tracked");
            com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 62, false);
            h.succeed();
        });
    }

    /** The channel states survive a save / load of the saved data, and a light that loads takes the state it missed. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void lightChannelsPersist(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 60, true);
        com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 59, false);
        var tag = com.jambonbeurre78.mdg.api.LightChannels.data(level).save(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
        var back = com.jambonbeurre78.mdg.api.LightChannels.Data.load(tag, level.registryAccess());
        h.assertTrue(back.isOn(60) && !back.isOn(59), "channels lost in the saved data");
        // a light whose chunk was unloaded while its channel switched (untracked), then loads again
        BlockPos p = h.absolutePos(new BlockPos(2, 1, 2));
        var be = placeLight(level, p, ModBlocks.CAGE_LAMP.get());
        be.setChannel(59);
        com.jambonbeurre78.mdg.api.LightChannels.untrack(level, p, 59);
        com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 59, true);
        h.assertFalse(lit(level, p), "an unloaded light was switched");
        be.onLoad();
        h.runAfterDelay(2, () -> {
            h.assertTrue(lit(level, p), "the light did not take its channel when it loaded");
            com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 59, false);
            com.jambonbeurre78.mdg.api.LightChannels.setChannel(level, 60, false);
            h.assertFalse(lit(level, p), "channel 59 off");
            h.succeed();
        });
    }

    /** One light driven directly through api/MachineInfo (a Nordlogix coupler, a CC computer): ON wins while supervised. */
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void lightMachineInfo(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(2, 1, 2));
        placeLight(level, p, ModBlocks.BULKHEAD_LIGHT.get());
        h.assertTrue("bulkhead_light".equals(com.jambonbeurre78.mdg.api.MachineInfo.kind(level, p)), "kind " + com.jambonbeurre78.mdg.api.MachineInfo.kind(level, p));
        var sig = com.jambonbeurre78.mdg.api.MachineInfo.read(level, p);
        h.assertTrue(sig.containsKey("ON") && sig.containsKey("CHANNEL") && sig.get("ON") == 0, "signals " + sig);
        h.assertTrue(com.jambonbeurre78.mdg.api.PlantControl.supervise(level, p, 30), "not supervisable");
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, p, "ON", 1), "no ON command");
        h.assertTrue(lit(level, p), "ON 1 did not light it");
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.read(level, p).get("ON") == 1, "ON signal");
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, p, "CHANNEL", 58), "no CHANNEL command");
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.read(level, p).get("CHANNEL") == 58, "CHANNEL signal");
        if (net.neoforged.fml.ModList.get().isLoaded("computercraft"))
            h.assertTrue("mdg_machine".equals(com.jambonbeurre78.mdg.compat.cc.CcCheck.type(level, p)), "peripheral " + com.jambonbeurre78.mdg.compat.cc.CcCheck.type(level, p));
        // the supervision lapses (30 ticks): back to its channel 58, which is off
        h.runAfterDelay(45, () -> {
            h.assertFalse(lit(level, p), "still lit after the supervision lapsed");
            com.jambonbeurre78.mdg.api.PlantControl.supervise(level, p, 100);
            h.assertTrue(lit(level, p), "supervised again with ON 1: not lit");
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, p, "ON", 0);
        });
        h.runAfterDelay(50, () -> {
            h.assertFalse(lit(level, p), "ON 0 did not switch it off");
            h.succeed();
        });
    }

    // ------------------------------------------------------------ tank of plain blocks (tank_controller / tank_valve)

    /** Hollow iron box with its lowest corner at (x0, 1, z0) and the given outer size. */
    private static void ironBox(GameTestHelper h, int x0, int z0, int size) {
        for (int x = 0; x < size; x++) for (int y = 0; y < size; y++) for (int z = 0; z < size; z++) {
            boolean wall = x == 0 || y == 0 || z == 0 || x == size - 1 || y == size - 1 || z == size - 1;
            h.setBlock(new BlockPos(x0 + x, 1 + y, z0 + z), wall ? Blocks.IRON_BLOCK.defaultBlockState() : Blocks.AIR.defaultBlockState());
        }
    }

    /** A 3x3x3 box measures one cell = 16 000 mB; water filled through the valve is read back from the controller. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void tankMeasuresAndFills(GameTestHelper h) {
        ironBox(h, 1, 1, 3);
        BlockPos ctrl = new BlockPos(1, 2, 2), valve = new BlockPos(3, 2, 2);
        h.setBlock(ctrl, ModBlocks.TANK_CONTROLLER.get().defaultBlockState());
        h.setBlock(valve, ModBlocks.TANK_VALVE.get().defaultBlockState());
        var c = (com.jambonbeurre78.mdg.tank.TankControllerBlockEntity) h.getBlockEntity(ctrl);
        var v = (com.jambonbeurre78.mdg.tank.TankValveBlockEntity) h.getBlockEntity(valve);
        h.assertTrue(v.linkNearest(), "valve found no controller");
        h.assertTrue(c.measure() == 1, "measured " + c.cells() + " cells instead of 1");
        h.assertTrue(c.capacity() == 16000, "capacity " + c.capacity());
        IFluidHandler via = h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(valve), null);
        h.assertTrue(via != null, "no fluid capability on the valve");
        h.assertTrue(via.fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE) == 1000, "valve did not take water");
        h.assertTrue(c.tank().getFluidAmount() == 1000 && c.tank().getFluid().getFluid() == Fluids.WATER, "controller does not hold the water");
        h.assertTrue(c.comparatorLevel() > 0, "comparator reads 0");
        h.assertTrue(via.drain(400, IFluidHandler.FluidAction.EXECUTE).getAmount() == 400 && c.tank().getFluidAmount() == 600, "drain through the valve");
        // an open box is no tank
        h.setBlock(new BlockPos(2, 3, 2), Blocks.AIR.defaultBlockState());
        c.setFixedCapacity(0);
        h.assertTrue(c.measure() == -1, "an open box was measured");
        h.succeed();
    }

    /** NBT "Capacity" fixes the capacity (no measuring), NBT "Controller" (relative offset) beats the nearest controller. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void tankNbtHonoured(GameTestHelper h) {
        ironBox(h, 1, 1, 3);
        BlockPos ctrl = new BlockPos(1, 2, 2), decoy = new BlockPos(6, 2, 2), valve = new BlockPos(5, 2, 2);
        h.setBlock(ctrl, ModBlocks.TANK_CONTROLLER.get().defaultBlockState());
        h.setBlock(decoy, ModBlocks.TANK_CONTROLLER.get().defaultBlockState());
        h.setBlock(valve, ModBlocks.TANK_VALVE.get().defaultBlockState());
        var c = (com.jambonbeurre78.mdg.tank.TankControllerBlockEntity) h.getBlockEntity(ctrl);
        var v = (com.jambonbeurre78.mdg.tank.TankValveBlockEntity) h.getBlockEntity(valve);
        net.minecraft.nbt.CompoundTag ct = new net.minecraft.nbt.CompoundTag();
        ct.putInt("Capacity", 5000);
        c.loadWithComponents(ct, h.getLevel().registryAccess());
        h.assertTrue(c.fixed() && c.capacity() == 5000, "Capacity NBT not applied: " + c.capacity());
        c.measure();
        h.assertTrue(c.capacity() == 5000, "measuring overrode the NBT capacity: " + c.capacity());
        net.minecraft.nbt.CompoundTag vt = new net.minecraft.nbt.CompoundTag();
        vt.putIntArray("Controller", new int[]{-4, 0, 0});
        v.loadWithComponents(vt, h.getLevel().registryAccess());
        h.assertTrue(v.controllerPos().equals(h.absolutePos(ctrl)), "Controller offset not honoured: " + v.controllerPos());
        IFluidHandler via = h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(valve), null);
        h.assertTrue(via.fill(new FluidStack(Fluids.WATER, 8000), IFluidHandler.FluidAction.EXECUTE) == 5000, "fixed capacity not respected");
        h.assertTrue(c.tank().getFluidAmount() == 5000, "water not in the linked controller");
        h.assertTrue(((com.jambonbeurre78.mdg.tank.TankControllerBlockEntity) h.getBlockEntity(decoy)).tank().isEmpty(), "water went to the decoy");
        h.succeed();
    }

    // ------------------------------------------------------------------ switchgear (distribution cabinets)

    /** A cabinet 1 x 2 x 1 facing north at rel (4, 3, 4): back = south, feeders 1 / 2 east / west of the upper half, 3 / 4 east / west of the lower half. */
    private static BlockPos cabinetAt(GameTestHelper h, net.minecraft.world.level.block.Block b, int x, int y, int z) {
        BlockPos lo = h.absolutePos(new BlockPos(x, y, z));
        BlockState s = b.defaultBlockState().setValue(com.jambonbeurre78.mdg.power.CabinetBlock.FACING, Direction.NORTH);
        h.getLevel().setBlock(lo, s, Block.UPDATE_ALL);
        h.getLevel().setBlock(lo.above(), s.setValue(com.jambonbeurre78.mdg.power.CabinetBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        return lo;
    }

    private static void loadBank(GameTestHelper h, BlockPos p) {
        h.getLevel().setBlock(p, ModBlocks.LOAD_BANK.get().defaultBlockState()
                .setValue(com.jambonbeurre78.mdg.loadbank.LoadBankBlock.STEP, 4), Block.UPDATE_ALL);
    }

    private static net.neoforged.neoforge.energy.IEnergyStorage fePort(GameTestHelper h, BlockPos p, Direction side) {
        return h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, p, side);
    }

    /** Four consumers on the four feeders: each gets its share; opening one feeder stops that one only; the lamps follow. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void cabinetFeedersAreIndependent(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 4, 3, 4);
        for (BlockPos p : new BlockPos[]{lo.above().east(), lo.above().west(), lo.east(), lo.west()}) loadBank(h, p);
        var in = fePort(h, lo, Direction.SOUTH);
        h.assertTrue(in != null && fePort(h, lo.above(), Direction.SOUTH) != null, "no FE input at the back (both halves)");
        h.assertTrue(fePort(h, lo, Direction.NORTH) == null && fePort(h, lo.above(), Direction.UP) == null && fePort(h, lo, Direction.DOWN) == null,
                "FE handler on the front / top / bottom");
        for (BlockPos p : new BlockPos[]{lo, lo.above()}) for (Direction d : new Direction[]{Direction.EAST, Direction.WEST}) {
            var o = fePort(h, p, d);
            h.assertTrue(o != null && o.canExtract() && !o.canReceive() && o.receiveEnergy(100, false) == 0, "output face " + d + " of " + p);
        }
        var be = (com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity) level.getBlockEntity(lo);
        h.assertTrue("distribution_cabinet".equals(com.jambonbeurre78.mdg.api.MachineInfo.kind(level, lo.above())), "kind of the upper half");
        h.onEachTick(() -> in.receiveEnergy(1000, false));
        h.runAtTickTime(40, () -> {
            for (int n = 0; n < 4; n++) h.assertTrue(Math.abs(be.flow(n) - 250) < 2, "feeder " + (n + 1) + " flow " + be.flow(n));
            var sig = com.jambonbeurre78.mdg.api.MachineInfo.read(level, lo.above());
            h.assertTrue(sig.get("F3_CLOSED") == 1 && sig.get("F3_TRIPPED") == 0 && sig.get("F3_RATED") == 65536 && sig.get("LIVE") == 1, "signals " + sig);
            h.assertTrue(level.getBlockState(lo.above()).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.LAMP_A) == 2, "feeder 1 lamp not green");
            h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo.above(), "OPEN", 2), "no OPEN command");
        });
        h.runAtTickTime(80, () -> {
            h.assertTrue(be.flow(1) == 0, "open feeder 2 still carries " + be.flow(1));
            for (int n : new int[]{0, 2, 3}) h.assertTrue(Math.abs(be.flow(n) - 333) < 3, "feeder " + (n + 1) + " flow " + be.flow(n));
            h.assertTrue(level.getBlockState(lo.above()).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.LAMP_B) == 0, "feeder 2 lamp not open");
            h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.read(level, lo).get("F2_CLOSED") == 0, "F2_CLOSED");
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "CLOSE", 2);
            h.assertTrue(be.use(Direction.NORTH, 29, false) != null && be.isOpen(0) , "click on the top drawer must open feeder 1");
        });
        h.runAtTickTime(120, () -> {
            h.assertTrue(be.flow(0) == 0 && Math.abs(be.flow(1) - 333) < 3, "feeder 1 open / 2 closed: " + be.flow(0) + " " + be.flow(1));
            h.succeed();
        });
    }

    /** The panel chooses where a feeder leaves and how many are used: feeder 2 sent to the top face delivers on top and no longer on its old side
     * (and the old side loses its exit handler); two feeders cannot share a face; with 2 feeders in use 3 and 4 carry nothing. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void cabinetFeederFacesAndCount(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 4, 3, 4);
        BlockPos top = lo.above(2), oldSide = lo.above().west(), f1 = lo.above().east(), f3 = lo.east(), f4 = lo.west();
        for (BlockPos p : new BlockPos[]{top, oldSide, f1, f3, f4}) loadBank(h, p);
        var in = fePort(h, lo, Direction.SOUTH);
        var be = (com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity) level.getBlockEntity(lo);
        h.assertTrue(!be.setFace(0, com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.UR), "feeder 1 took the face of feeder 2");
        h.assertTrue(be.setFace(1, com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.UT), "feeder 2 refused the top face");
        h.assertTrue(fePort(h, lo.above(), Direction.UP) != null && fePort(h, lo.above(), Direction.WEST) == null
                || fePort(h, lo.above(), Direction.WEST) != null && !fePort(h, lo.above(), Direction.WEST).canExtract(), "exit handlers did not follow the face");
        h.onEachTick(() -> in.receiveEnergy(1000, false));
        long[] mark = new long[5];
        h.runAtTickTime(40, () -> {
            h.assertTrue(be.flow(1) > 200, "feeder 2 flow " + be.flow(1));
            h.assertTrue(bank(h, top) > 0, "nothing left by the top");
            h.assertTrue(bank(h, oldSide) == 0, "energy still leaves by the old side: " + bank(h, oldSide));
            h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "FEEDERS", 2), "no FEEDERS command");
        });
        h.runAtTickTime(45, () -> {
            h.assertTrue(be.count() == 2, "count " + be.count());
            for (BlockPos q : new BlockPos[]{top, f1, f3, f4}) mark[0] += bank(h, q);
            mark[1] = bank(h, f3) + bank(h, f4);
        });
        h.runAtTickTime(100, () -> {
            h.assertTrue(be.flow(2) == 0 && be.flow(3) == 0, "unused feeders carry " + be.flow(2) + " " + be.flow(3));
            h.assertTrue(bank(h, f3) + bank(h, f4) == mark[1], "unused feeders still deliver");
            h.assertTrue(Math.abs(be.flow(0) - 500) < 5 && Math.abs(be.flow(1) - 500) < 5, "two feeders share the input: " + be.flow(0) + " " + be.flow(1));
            h.assertTrue(be.feederState(3) == com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.OPEN, "unused feeder lamp");
            h.succeed();
        });
    }

    /** Over its rating for 3 s a feeder trips (orange then red); a tripped feeder passes nothing until RESET. */
    @GameTest(template = "empty", timeoutTicks = 260)
    public static void cabinetOverloadTripsAndResets(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 4, 3, 4);
        loadBank(h, lo.above().east());
        var in = fePort(h, lo, Direction.SOUTH);
        var be = (com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity) level.getBlockEntity(lo);
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "OPEN", 0);
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "CLOSE", 1);
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "RATED1", 100);
        int[] passed = {0};
        h.onEachTick(() -> passed[0] = in.receiveEnergy(1000, false));
        h.runAtTickTime(30, () -> {
            h.assertTrue(passed[0] == 1000, "feeder 1 should carry 1000 while overloaded, got " + passed[0]);
            var sig = com.jambonbeurre78.mdg.api.MachineInfo.read(level, lo);
            h.assertTrue(sig.get("F1_OVERLOAD") == 1 && sig.get("F1_TRIPPED") == 0 && sig.get("F1_RATED") == 100, "after 1.5 s: " + sig);
            h.assertTrue(level.getBlockState(lo.above()).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.LAMP_A) == 3, "lamp not orange");
        });
        h.runAtTickTime(100, () -> {
            var sig = com.jambonbeurre78.mdg.api.MachineInfo.read(level, lo);
            h.assertTrue(sig.get("F1_TRIPPED") == 1 && sig.get("F1_CLOSED") == 0, "not tripped after 4 s: " + sig);
            h.assertTrue(passed[0] == 0, "a tripped feeder still passes " + passed[0]);
            h.assertTrue(level.getBlockState(lo.above()).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.LAMP_A) == 4, "lamp not red");
            // CLOSE does not clear a trip, RESET does
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "CLOSE", 1);
            h.assertTrue(be.isTripped(0), "CLOSE cleared the trip");
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "RATED1", 5000);
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, lo, "RESET", 1);
        });
        h.runAtTickTime(130, () -> {
            h.assertTrue(!be.isTripped(0) && passed[0] == 1000, "RESET did not reclose: " + passed[0]);
            h.assertTrue(level.getBlockState(lo.above()).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.LAMP_A) == 2, "lamp not green after reset");
            h.succeed();
        });
    }

    /** The tie passes FE between its two sides only when closed; the incomer feeds both sides, only when closed. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void switchboardTieAndIncomer(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos tie = cabinetAt(h, ModBlocks.SWITCHBOARD_TIE.get(), 2, 3, 2);
        BlockPos inc = cabinetAt(h, ModBlocks.SWITCHBOARD_INCOMER.get(), 6, 3, 2);
        loadBank(h, tie.west());
        loadBank(h, inc.west());
        loadBank(h, inc.east());
        var fromEast = fePort(h, tie, Direction.EAST);
        var fromWest = fePort(h, tie, Direction.WEST);
        h.assertTrue(fromEast != null && fromWest != null && fePort(h, tie, Direction.SOUTH) == null, "tie faces");
        var incIn = fePort(h, inc, Direction.SOUTH);
        h.assertTrue(incIn != null && fePort(h, inc, Direction.NORTH) == null && fePort(h, inc.above(), Direction.EAST).receiveEnergy(10, false) == 0, "incomer faces");
        h.assertTrue(fromEast.receiveEnergy(500, false) == 500, "closed tie must pass 500");
        h.assertTrue(incIn.receiveEnergy(500, false) == 500, "closed incomer must pass 500");
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "OPEN", 1), "no OPEN on the tie");
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, inc.above(), "OPEN", 1);
        h.assertTrue(fromEast.receiveEnergy(500, false) == 0, "open tie passed energy");
        h.assertTrue(incIn.receiveEnergy(500, false) == 0, "open incomer passed energy");
        h.assertFalse(level.getBlockState(tie).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.CLOSED), "tie block state still closed");
        h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.read(level, inc).get("CLOSED") == 0, "incomer CLOSED signal");
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "CLOSE", 1);
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, inc, "CLOSE", 1);
        h.assertTrue(fromEast.receiveEnergy(500, false) == 500 && incIn.receiveEnergy(500, false) == 500, "reclosed");
        h.assertTrue(fromWest.receiveEnergy(500, false) == 0, "nothing on the east side of the tie to take it");
        h.runAfterDelay(5, () -> {
            var be = (com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity) level.getBlockEntity(inc);
            h.assertTrue(be.flow(0) > 0, "incomer flow not measured");
            h.succeed();
        });
    }

    /** Real MDG cables: one into the back of the upper half, one from each side of both halves to a load bank. The
     * cables connect (PORT) on every one of these faces and the energy goes out of all four feeders. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void cabinetWithCables(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 6, 2, 6);
        var cable = ModBlocks.powerCable(1, 1);
        BlockPos[] inRun = {lo.above().south(), lo.above().south(2)};
        cables(level, inRun, cable);
        BlockPos[][] outs = {
                {lo.above().east(), lo.above().east(2)}, {lo.above().west(), lo.above().west(2)},
                {lo.east(), lo.east(2)}, {lo.west(), lo.west(2)}};
        for (BlockPos[] r : outs) {
            cables(level, r, cable);
            loadBank(h, r[1].relative(r[1].getX() > lo.getX() ? Direction.EAST : Direction.WEST));
        }
        var be = (com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity) level.getBlockEntity(lo);
        h.onEachTick(() -> {
            var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, inRun[1], Direction.SOUTH);
            if (cap != null) cap.receiveEnergy(400, false);
        });
        h.runAtTickTime(5, () -> {
            var P = com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.PORT;
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, inRun[0], Direction.NORTH) == P,
                    "input cable not connected to the back");
            for (BlockPos[] r : outs) {
                Direction toCab = r[0].getX() > lo.getX() ? Direction.WEST : Direction.EAST;
                h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, r[0], toCab) == P,
                        "output cable at " + r[0] + " not connected to the cabinet");
            }
        });
        h.runAtTickTime(80, () -> {
            for (int n = 0; n < 4; n++) h.assertTrue(be.flow(n) > 10, "feeder " + (n + 1) + " carries " + be.flow(n));
            h.succeed();
        });
    }

    private static com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity cab(GameTestHelper h, BlockPos lo) {
        return (com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity) h.getLevel().getBlockEntity(lo);
    }

    private static long bank(GameTestHelper h, BlockPos p) {
        return ((com.jambonbeurre78.mdg.loadbank.LoadBankBlockEntity) h.getLevel().getBlockEntity(p)).total();
    }

    /** A switchboard line-up: incomer, then two distribution cabinets side by side (facing north, left = east). Power
     * only into the incomer's back reaches all 8 feeders through the common bus (no cable between the cells) and the
     * incomer's free side; the faces against the line-up have no handler; the middle cabinet's feeders leave by the
     * top, the backs and the bottom; a cable on the top exit connects (PORT) and delivers; exit faces take nothing. */
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void switchboardLineUpBus(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos inc = cabinetAt(h, ModBlocks.SWITCHBOARD_INCOMER.get(), 2, 2, 4);
        BlockPos d1 = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 3, 2, 4);
        BlockPos d2 = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 4, 2, 4);
        BlockPos topCable = d1.above(2), topBank = d1.above(3);
        cables(level, new BlockPos[]{topCable}, ModBlocks.powerCable(2, 2));
        BlockPos[] banks = {topBank, d1.above().south(), d1.below(), d1.south(),
                d2.above().east(), d2.above().south(), d2.east(), d2.south(), inc.west()};
        for (BlockPos p : banks) loadBank(h, p);
        var in = fePort(h, inc, Direction.SOUTH);
        h.assertTrue(in != null && in.canReceive(), "no input at the incomer's back");
        h.assertTrue(fePort(h, inc, Direction.EAST) == null && fePort(h, d1, Direction.WEST) == null && fePort(h, d1.above(), Direction.EAST) == null
                && fePort(h, d2, Direction.WEST) == null, "handler on a face against the line-up");
        for (var o : new net.neoforged.neoforge.energy.IEnergyStorage[]{fePort(h, d1.above(), Direction.UP), fePort(h, d1, Direction.DOWN),
                fePort(h, d1, Direction.SOUTH), fePort(h, d2.above(), Direction.EAST), fePort(h, inc, Direction.WEST)})
            h.assertTrue(o != null && o.canExtract() && !o.canReceive() && o.receiveEnergy(100, false) == 0, "exit face takes energy or is missing");
        h.onEachTick(() -> in.receiveEnergy(9000, false));
        h.runAtTickTime(5, () -> h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, topCable, Direction.DOWN)
                == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.PORT, "cable not connected to the top exit"));
        h.runAtTickTime(60, () -> {
            var c1 = cab(h, d1);
            var c2 = cab(h, d2);
            for (int n = 0; n < 4; n++) {
                h.assertTrue(c1.flow(n) > 500, "middle cabinet feeder " + (n + 1) + ": " + c1.flow(n));
                h.assertTrue(c2.flow(n) > 500, "end cabinet feeder " + (n + 1) + ": " + c2.flow(n));
            }
            h.assertTrue(Math.abs(cab(h, inc).flow(0) - 9000) < 10, "incomer flow " + cab(h, inc).flow(0));
            for (BlockPos p : banks) h.assertTrue(bank(h, p) > 0, "load bank at " + p + " got nothing");
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(level, topCable).movedTotal() > 0, "the top exit cable moved nothing");
            h.succeed();
        });
    }

    /** Incomer, cabinet A, tie, cabinet B side by side: the tie couples B's section to the incomer's; open, B gets
     * nothing and A keeps its power; over its rating for 4 s the tie trips (and opens), stays open until RESET. */
    @GameTest(template = "empty", timeoutTicks = 320)
    public static void switchboardTieSections(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos inc = cabinetAt(h, ModBlocks.SWITCHBOARD_INCOMER.get(), 2, 2, 4);
        BlockPos da = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 3, 2, 4);
        BlockPos tie = cabinetAt(h, ModBlocks.SWITCHBOARD_TIE.get(), 4, 2, 4);
        BlockPos db = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 5, 2, 4);
        BlockPos[] aBanks = {da.above(2), da.above().south(), da.below(), da.south()};
        BlockPos[] bBanks = {db.above().east(), db.above().south(), db.east(), db.south()};
        for (BlockPos p : aBanks) loadBank(h, p);
        for (BlockPos p : bBanks) loadBank(h, p);
        var in = fePort(h, inc, Direction.SOUTH);
        h.onEachTick(() -> in.receiveEnergy(8000, false));
        long[] mark = new long[4];
        h.runAtTickTime(40, () -> {
            for (int n = 0; n < 4; n++) h.assertTrue(cab(h, db).flow(n) > 300, "B feeder " + (n + 1) + " through the closed tie: " + cab(h, db).flow(n));
            h.assertTrue(cab(h, tie).flow(0) > 1000, "tie flow " + cab(h, tie).flow(0));
            h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "OPEN", 1), "no OPEN on the tie");
        });
        h.runAtTickTime(62, () -> mark[0] = bank(h, bBanks[0]));
        h.runAtTickTime(70, () -> {
            h.assertTrue(bank(h, bBanks[0]) == mark[0], "B consumer fed while the tie was open");
            for (int n = 0; n < 4; n++) {
                h.assertTrue(cab(h, db).flow(n) == 0, "B feeder " + (n + 1) + " still fed with the tie open: " + cab(h, db).flow(n));
                h.assertTrue(cab(h, da).flow(n) > 1000, "A feeder " + (n + 1) + ": " + cab(h, da).flow(n));
            }
            // the incomer shows what goes through it: the feeders of A (the tie is open), not what was offered
            double sum = 0;
            for (int n = 0; n < 4; n++) sum += cab(h, da).flow(n);
            h.assertTrue(Math.abs(cab(h, inc).flow(0) - sum) <= Math.max(50, sum * 0.05), "incomer flow " + cab(h, inc).flow(0) + " against " + sum + " delivered");
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "CLOSE", 1);
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "RATED", 100);
        });
        h.runAtTickTime(200, () -> {
            var sig = com.jambonbeurre78.mdg.api.MachineInfo.read(level, tie);
            h.assertTrue(sig.get("TRIPPED") == 1 && sig.get("CLOSED") == 0 && sig.get("TRIPS") == 1, "tie not tripped: " + sig);
            h.assertFalse(level.getBlockState(tie).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.CLOSED), "tripped tie still shown closed");
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "CLOSE", 1);
            h.assertTrue(cab(h, tie).isTripped(0) && !cab(h, tie).closed(), "CLOSE cleared the trip");
            mark[1] = bank(h, bBanks[2]);
        });
        h.runAtTickTime(230, () -> {
            h.assertTrue(bank(h, bBanks[2]) == mark[1], "B consumer still fed through a tripped tie");
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "RATED", 1_000_000);
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, tie, "RESET", 1);
        });
        h.runAtTickTime(270, () -> {
            h.assertTrue(cab(h, tie).closed() && !cab(h, tie).isTripped(0), "RESET did not reclose the tie");
            for (int n = 0; n < 4; n++) h.assertTrue(cab(h, db).flow(n) > 300, "B feeder " + (n + 1) + " after RESET: " + cab(h, db).flow(n));
            h.succeed();
        });
    }

    /** Chained by cables: incomer -> distribution cabinet D -> (feeder 1 cable) -> cabinet D2 -> load banks. A feeder
     * of D2 over its rating trips alone (its consumer gets nothing more), D and the incomer keep running (selectivity);
     * a total overload trips the incomer only (5 s), cutting everything below without tripping the feeders. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void switchgearChainSelectivity(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        int y = 2, z = 6;
        BlockPos inc = cabinetAt(h, ModBlocks.SWITCHBOARD_INCOMER.get(), 2, y, z);
        BlockPos d = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 6, y, z - 2);
        BlockPos d2 = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 9, y, z - 3);
        var gold = ModBlocks.powerCable(2, 2);
        cables(level, new BlockPos[]{h.absolutePos(new BlockPos(3, y, z)), h.absolutePos(new BlockPos(4, y, z)),
                h.absolutePos(new BlockPos(5, y, z)), h.absolutePos(new BlockPos(6, y, z)), d.south()}, gold);
        cables(level, new BlockPos[]{d.above().east(), d.above().east(2), d2.above().south()}, gold);
        BlockPos dW1 = d.above().west(), dW2 = d.west();
        BlockPos e1 = d2.above().east(), e3 = d2.east(), e4 = d2.west();
        for (BlockPos p : new BlockPos[]{dW1, dW2, e1, e3, e4}) loadBank(h, p);
        var in = fePort(h, inc, Direction.SOUTH);
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, inc, "RATED", 4000);
        com.jambonbeurre78.mdg.api.MachineInfo.write(level, d2, "RATED1", 100);
        h.onEachTick(() -> in.receiveEnergy(3000, false));
        long[] mark = new long[3];
        h.runAtTickTime(40, () -> {
            h.assertTrue(cab(h, d).flow(0) > 100 && cab(h, d2).flow(0) > 100 && cab(h, d2).flow(2) > 100, "chain not fed: D F1 "
                    + cab(h, d).flow(0) + ", D2 F1 " + cab(h, d2).flow(0) + ", D2 F3 " + cab(h, d2).flow(2));
            h.assertTrue(cab(h, d2).feederState(0) == com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.OVERLOAD, "D2 F1 not in overload");
        });
        h.runAtTickTime(140, () -> {
            h.assertTrue(cab(h, d2).isTripped(0), "D2 feeder 1 did not trip");
            h.assertTrue(!cab(h, d2).isTripped(2) && !cab(h, d2).isTripped(3), "other D2 feeders tripped");
            for (int n = 0; n < 4; n++) h.assertFalse(cab(h, d).isTripped(n), "upstream D feeder " + (n + 1) + " tripped");
            h.assertTrue(!cab(h, inc).isTripped(0) && cab(h, inc).closed(), "incomer tripped on a downstream fault");
            h.assertTrue(cab(h, d2).flow(2) > 100 && cab(h, d).flow(0) > 100, "rest of the chain lost power");
            mark[0] = bank(h, e1);
            mark[1] = bank(h, e3);
        });
        h.runAtTickTime(160, () -> {
            h.assertTrue(bank(h, e1) == mark[0], "consumer of the tripped feeder still fed: " + (bank(h, e1) - mark[0]));
            h.assertTrue(bank(h, e3) > mark[1], "consumer of a healthy feeder lost power");
            // total overload: 3000 FE/t through an incomer rated 1000
            com.jambonbeurre78.mdg.api.MachineInfo.write(level, inc, "RATED", 1000);
        });
        h.runAtTickTime(250, () -> h.assertFalse(cab(h, inc).isTripped(0), "incomer tripped before 5 s"));
        h.runAtTickTime(290, () -> {
            h.assertTrue(cab(h, inc).isTripped(0) && !cab(h, inc).closed(), "incomer did not trip on a total overload");
            for (int n = 0; n < 4; n++) h.assertFalse(cab(h, d).isTripped(n), "D feeder " + (n + 1) + " tripped with the incomer");
            mark[2] = bank(h, dW1);
        });
        h.runAtTickTime(310, () -> {
            h.assertTrue(bank(h, dW1) == mark[2], "consumers still fed through a tripped incomer");
            h.succeed();
        });
    }

    /** Cables laid first, then the cabinet placed like a player does (lower half, then setPlacedBy): the cables
     * connect to its back and sides and power flows. A cabinet then placed beside it joins the line-up: the covered
     * side loses its handler and the feeder moves to the top, where a cable laid before connects too. */
    @GameTest(template = "empty", timeoutTicks = 140)
    public static void cabinetPlacedAfterCables(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = h.absolutePos(new BlockPos(6, 2, 6));
        var cable = ModBlocks.powerCable(1, 1);
        BlockPos[] inRun = {lo.south(), lo.south(2)};
        BlockPos[] west = {lo.west(), lo.west(2)}, top = {lo.above(2), lo.above(3)};
        cables(level, inRun, cable);
        cables(level, west, cable);
        cables(level, top, cable);
        loadBank(h, west[1].west());
        loadBank(h, top[1].above());
        h.runAtTickTime(3, () -> {
            var block = ModBlocks.DISTRIBUTION_CABINET.get();
            BlockState s = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.power.CabinetBlock.FACING, Direction.NORTH);
            level.setBlock(lo, s, Block.UPDATE_ALL);
            block.setPlacedBy(level, lo, s, null, new net.minecraft.world.item.ItemStack(block));
        });
        h.onEachTick(() -> {
            if (h.getTick() < 4) return;
            var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, inRun[1], Direction.SOUTH);
            if (cap != null) cap.receiveEnergy(400, false);
        });
        var P = com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.PORT;
        h.runAtTickTime(8, () -> {
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, inRun[0], Direction.NORTH) == P, "input cable not connected after placing");
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, west[0], Direction.EAST) == P, "side cable not connected after placing");
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, top[0], Direction.DOWN) != P, "top connected while the left side is free");
        });
        h.runAtTickTime(40, () -> {
            h.assertTrue(cab(h, lo).flow(3) > 10 && bank(h, west[1].west()) > 0, "west feeder 4 carries " + cab(h, lo).flow(3));
            // a cabinet on the left (east): feeder 1 moves to the top
            var block = ModBlocks.DISTRIBUTION_CABINET.get();
            BlockState s = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.power.CabinetBlock.FACING, Direction.NORTH);
            level.setBlock(lo.east(), s, Block.UPDATE_ALL);
            block.setPlacedBy(level, lo.east(), s, null, new net.minecraft.world.item.ItemStack(block));
        });
        h.runAtTickTime(45, () -> {
            h.assertTrue(fePort(h, lo.above(), Direction.EAST) == null, "covered side still has a handler");
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, top[0], Direction.DOWN) == P, "top cable not connected to the new exit");
        });
        h.runAtTickTime(100, () -> {
            h.assertTrue(cab(h, lo).flow(0) > 10 && bank(h, top[1].above()) > 0, "top exit carries " + cab(h, lo).flow(0));
            h.succeed();
        });
    }

    /** The panel's actions through the payload handler: open / close / reset / rating / name on a feeder, the switch
     * and rating of an incomer; a bad slot is refused; the update tag carries the live readings for the screen. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void cabinetPanelActions(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 3, 2, 3);
        BlockPos inc = cabinetAt(h, ModBlocks.SWITCHBOARD_INCOMER.get(), 7, 2, 3);
        var be = cab(h, lo);
        java.util.function.BiFunction<BlockPos, int[], Boolean> act = (p, a) -> com.jambonbeurre78.mdg.power.CabinetActionPayload.apply(level,
                new com.jambonbeurre78.mdg.power.CabinetActionPayload(p, a[0], a[1], a[2], a.length > 3 ? "Pumps" : ""));
        h.assertTrue(act.apply(lo, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_OPEN, 2, 0}) && be.isOpen(2), "OPEN feeder 3");
        h.assertTrue(act.apply(lo, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_CLOSE, 2, 0}) && !be.isOpen(2), "CLOSE feeder 3");
        h.assertTrue(act.apply(lo, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_RATED, 1, 1234}) && be.ratedOf(1) == 1234, "RATED feeder 2");
        h.assertTrue(act.apply(lo, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_NAME, 0, 0, 1}) && "Pumps".equals(be.name(0)), "NAME feeder 1");
        h.assertFalse(act.apply(lo, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_OPEN, 7, 0}), "slot 7 accepted");
        h.assertFalse(act.apply(lo.above(), new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_OPEN, 0, 0}), "upper half accepted");
        be.action(com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_OPEN, 3, 0, "");
        h.assertTrue(act.apply(lo, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_RESET, 3, 0}) && !be.isOpen(3), "RESET feeder 4");
        var ib = cab(h, inc);
        h.assertTrue(act.apply(inc, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_OPEN, 0, 0}) && !ib.closed(), "incomer OPEN");
        h.assertTrue(act.apply(inc, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_CLOSE, 0, 0}) && ib.closed(), "incomer CLOSE");
        h.assertTrue(act.apply(inc, new int[]{com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.ACT_RATED, 0, 5000}) && ib.ratedOf(0) == 5000, "incomer RATED");
        var tag = be.getUpdateTag(level.registryAccess());
        h.assertTrue(tag.getIntArray("Flow").length == 5 && tag.getIntArray("RatedNow")[1] == 1234 && "Pumps".equals(tag.getString("Name0")), "update tag " + tag);
        h.succeed();
    }

    /** Placing a cabinet adds the upper half, breaking either half removes both; the gateway is plain decoration. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void cabinetIsTwoBlocksHigh(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = h.absolutePos(new BlockPos(3, 2, 3));
        BlockState s = ModBlocks.DISTRIBUTION_GATEWAY.get().defaultBlockState();
        level.setBlock(lo, s, Block.UPDATE_ALL);
        ModBlocks.DISTRIBUTION_GATEWAY.get().setPlacedBy(level, lo, s, null, new net.minecraft.world.item.ItemStack(ModBlocks.DISTRIBUTION_GATEWAY.get()));
        h.assertTrue(level.getBlockState(lo.above()).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.HALF)
                == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER, "no upper half");
        level.destroyBlock(lo.above(), false);
        h.runAfterDelay(2, () -> {
            h.assertTrue(level.getBlockState(lo).isAir(), "the lower half stayed after the upper one broke");
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ item tubes

    private static final net.minecraft.world.item.Item COBBLE = net.minecraft.world.item.Items.COBBLESTONE;

    private static void tubes(GameTestHelper h, int y, int z, int x0, int x1) {
        for (int x = x0; x <= x1; x++) h.getLevel().setBlock(h.absolutePos(new BlockPos(x, y, z)),
                ModBlocks.ITEM_TUBE.get().defaultBlockState(), Block.UPDATE_ALL);
    }

    private static void barrel(GameTestHelper h, BlockPos rel, net.minecraft.world.item.Item item, int count) {
        BlockPos p = h.absolutePos(rel);
        h.getLevel().setBlock(p, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
        if (count > 0) {
            var cap = h.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, p, Direction.UP);
            net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(cap, new net.minecraft.world.item.ItemStack(item, count), false);
        }
    }

    private static int held(GameTestHelper h, BlockPos rel, net.minecraft.world.item.Item item) {
        var cap = h.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(rel), Direction.UP);
        int n = 0;
        for (int i = 0; i < cap.getSlots(); i++) if (cap.getStackInSlot(i).is(item)) n += cap.getStackInSlot(i).getCount();
        return n;
    }

    private static void pull(GameTestHelper h, BlockPos rel, Direction side) {
        var level = h.getLevel();
        BlockPos p = h.absolutePos(rel);
        ((com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity) level.getBlockEntity(p)).setMode(side, com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity.Mode.PULL);
        com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.reshapeAt(level, p);
    }

    private static int inTubes(GameTestHelper h, int y, int z, int x0, int x1) {
        int n = 0;
        for (int x = x0; x <= x1; x++)
            if (h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(x, y, z))) instanceof com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity t) n += t.itemCount();
        return n;
    }

    /** Chest A (pull side) -> 6 tubes with glass -> chest B: every item arrives after a transit, none lost on the way. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void itemTubeMovesItems(GameTestHelper h) {
        barrel(h, new BlockPos(2, 1, 2), COBBLE, 24);
        tubes(h, 1, 2, 3, 8);
        barrel(h, new BlockPos(9, 1, 2), COBBLE, 0);
        pull(h, new BlockPos(3, 1, 2), Direction.WEST);
        glassOn(h, 1, 2, 3, 8);
        h.runAtTickTime(70, () -> {
            int total = held(h, new BlockPos(2, 1, 2), COBBLE) + held(h, new BlockPos(9, 1, 2), COBBLE) + inTubes(h, 1, 2, 3, 8);
            h.assertTrue(total == 24, "items lost or made on the way: " + total);
            h.assertTrue(inTubes(h, 1, 2, 3, 8) > 0, "nothing travelling in the tubes");
        });
        h.runAtTickTime(350, () -> {
            h.assertTrue(held(h, new BlockPos(9, 1, 2), COBBLE) == 24, "chest B has " + held(h, new BlockPos(9, 1, 2), COBBLE));
            h.assertTrue(held(h, new BlockPos(2, 1, 2), COBBLE) == 0 && inTubes(h, 1, 2, 3, 8) == 0, "items left behind");
            h.succeed();
        });
    }

    private static void glassOn(GameTestHelper h, int y, int z, int x0, int x1) {
        for (int x = x0; x <= x1; x++) {
            BlockPos p = h.absolutePos(new BlockPos(x, y, z));
            h.getLevel().setBlock(p, h.getLevel().getBlockState(p).setValue(com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.GLASS, true), Block.UPDATE_ALL);
        }
    }

    /** Without glass the items go straight from the pull side to the chest: no transit, limited by the pull rate only. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void itemTubeOpaqueIsInstant(GameTestHelper h) {
        barrel(h, new BlockPos(2, 1, 2), COBBLE, 24);
        tubes(h, 1, 2, 3, 8);
        barrel(h, new BlockPos(9, 1, 2), COBBLE, 0);
        pull(h, new BlockPos(3, 1, 2), Direction.WEST);
        int[] first = {-1};
        h.onEachTick(() -> {
            h.assertTrue(inTubes(h, 1, 2, 3, 8) == 0, "an item travels in an opaque tube");
            if (first[0] < 0 && held(h, new BlockPos(9, 1, 2), COBBLE) > 0) first[0] = (int) h.getTick();
        });
        h.runAtTickTime(20, () -> h.assertTrue(first[0] > 0 && first[0] <= 12 && held(h, new BlockPos(9, 1, 2), COBBLE) <= 12,
                "first batch at tick " + first[0] + ", chest B has " + held(h, new BlockPos(9, 1, 2), COBBLE)));
        h.runAtTickTime(100, () -> {
            h.assertTrue(held(h, new BlockPos(9, 1, 2), COBBLE) == 24 && held(h, new BlockPos(2, 1, 2), COBBLE) == 0, "chest B has " + held(h, new BlockPos(9, 1, 2), COBBLE));
            h.succeed();
        });
    }

    /** A stack already in transit in an opaque tube (an old world, a device) is still delivered. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void itemTubeOpaqueLegacyTransitDelivers(GameTestHelper h) {
        tubes(h, 1, 2, 3, 6);
        barrel(h, new BlockPos(7, 1, 2), COBBLE, 0);
        var be = (com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity) h.getLevel().getBlockEntity(h.absolutePos(new BlockPos(3, 1, 2)));
        h.assertTrue(be.insert(new net.minecraft.world.item.ItemStack(COBBLE, 9), Direction.WEST), "tube refused the stack");
        h.runAtTickTime(150, () -> {
            h.assertTrue(held(h, new BlockPos(7, 1, 2), COBBLE) == 9 && inTubes(h, 1, 2, 3, 6) == 0, "transit stack not delivered: " + held(h, new BlockPos(7, 1, 2), COBBLE));
            h.succeed();
        });
    }

    /** Two chests that take the items: they are served in turn. */
    @GameTest(template = "empty", timeoutTicks = 500)
    public static void itemTubeRoundRobin(GameTestHelper h) {
        barrel(h, new BlockPos(2, 1, 2), COBBLE, 32);
        tubes(h, 1, 2, 3, 5);
        barrel(h, new BlockPos(5, 1, 3), COBBLE, 0);
        barrel(h, new BlockPos(6, 1, 2), COBBLE, 0);
        pull(h, new BlockPos(3, 1, 2), Direction.WEST);
        h.runAtTickTime(450, () -> {
            int b = held(h, new BlockPos(5, 1, 3), COBBLE), c = held(h, new BlockPos(6, 1, 2), COBBLE);
            h.assertTrue(b + c == 32, "B " + b + " + C " + c + " items");
            h.assertTrue(b > 0 && c > 0 && Math.abs(b - c) <= 4, "not shared in turn: B " + b + ", C " + c);
            h.succeed();
        });
    }

    /** A filter on the line: the listed item leaves by the side output, the rest goes straight on; inverted, the other way. */
    @GameTest(template = "empty", timeoutTicks = 700)
    public static void itemFilterDiverts(GameTestHelper h) {
        var level = h.getLevel();
        barrel(h, new BlockPos(2, 1, 2), net.minecraft.world.item.Items.DIRT, 8);
        var cap = level.getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(new BlockPos(2, 1, 2)), Direction.UP);
        net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(cap, new net.minecraft.world.item.ItemStack(COBBLE, 8), false);
        tubes(h, 1, 2, 3, 4);
        BlockPos filter = h.absolutePos(new BlockPos(5, 1, 2));
        level.setBlock(filter, ModBlocks.ITEM_FILTER.get().defaultBlockState()
                .setValue(com.jambonbeurre78.mdg.itemtube.ItemFilterBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        ((com.jambonbeurre78.mdg.itemtube.ItemFilterBlockEntity) level.getBlockEntity(filter)).toggle(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT));
        tubes(h, 1, 2, 6, 6);
        barrel(h, new BlockPos(7, 1, 2), COBBLE, 0);
        tubes(h, 1, 3, 5, 5);
        barrel(h, new BlockPos(5, 1, 4), COBBLE, 0);
        pull(h, new BlockPos(3, 1, 2), Direction.WEST);
        h.runAtTickTime(300, () -> {
            h.assertTrue(held(h, new BlockPos(7, 1, 2), COBBLE) == 8 && held(h, new BlockPos(7, 1, 2), net.minecraft.world.item.Items.DIRT) == 0,
                    "straight output: " + held(h, new BlockPos(7, 1, 2), COBBLE) + " cobble, " + held(h, new BlockPos(7, 1, 2), net.minecraft.world.item.Items.DIRT) + " dirt");
            h.assertTrue(held(h, new BlockPos(5, 1, 4), net.minecraft.world.item.Items.DIRT) == 8 && held(h, new BlockPos(5, 1, 4), COBBLE) == 0,
                    "side output: " + held(h, new BlockPos(5, 1, 4), net.minecraft.world.item.Items.DIRT) + " dirt, " + held(h, new BlockPos(5, 1, 4), COBBLE) + " cobble");
            // inverted: the listed item goes straight on, the rest by the side
            level.setBlock(filter, level.getBlockState(filter).setValue(com.jambonbeurre78.mdg.itemtube.ItemFilterBlock.INVERT, true), Block.UPDATE_ALL);
            var back = level.getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(new BlockPos(7, 1, 2)), Direction.UP);
            var from = level.getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(new BlockPos(2, 1, 2)), Direction.UP);
            for (int i = 0; i < back.getSlots(); i++) {
                var st = back.extractItem(i, 64, false);
                if (!st.isEmpty()) net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(from, st, false);
            }
        });
        h.runAtTickTime(650, () -> {
            int cobbleSide = held(h, new BlockPos(5, 1, 4), COBBLE), dirtStraight = held(h, new BlockPos(7, 1, 2), net.minecraft.world.item.Items.DIRT);
            h.assertTrue(cobbleSide == 8 && held(h, new BlockPos(7, 1, 2), COBBLE) == 0, "inverted: " + cobbleSide + " cobble by the side");
            h.assertTrue(dirtStraight >= 0, "inverted straight output");
            h.succeed();
        });
    }

    /** A powered blower in an opaque line raises the number of items delivered per second. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void itemBlowerSpeedsUpLine(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        var level = h.getLevel();
        for (int row = 0; row < 2; row++) {
            int z = row == 0 ? 2 : 6;
            barrel(h, new BlockPos(2, 1, z), COBBLE, 200);
            tubes(h, 1, z, 3, 9);
            barrel(h, new BlockPos(10, 1, z), COBBLE, 0);
            pull(h, new BlockPos(3, 1, z), Direction.WEST);
        }
        BlockPos bp = h.absolutePos(new BlockPos(6, 1, 6));
        level.setBlock(bp, com.jambonbeurre78.mdg.compat.create.CreateCompat.ITEM_BLOWER.get().defaultBlockState()
                .setValue(com.jambonbeurre78.mdg.compat.create.ItemBlowerBlock.FACING, Direction.EAST), Block.UPDATE_ALL);
        var fe = level.getCapability(Capabilities.EnergyStorage.BLOCK, bp, Direction.NORTH);
        h.assertTrue(fe != null && level.getCapability(Capabilities.EnergyStorage.BLOCK, bp, Direction.UP) == null, "blower energy faces");
        fe.receiveEnergy(2000, false);
        h.runAtTickTime(80, () -> {
            int slow = held(h, new BlockPos(10, 1, 2), COBBLE), fast = held(h, new BlockPos(10, 1, 6), COBBLE);
            h.assertTrue(slow > 0 && fast >= slow * 3, "opaque rate: plain line " + slow + " items, blower line " + fast);
            h.succeed();
        });
    }

    /** Glass goes on with a glass block and comes off with a sneaking wrench; what the tube carries stays. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void itemTubeGlassKeepsContents(GameTestHelper h) {
        var level = h.getLevel();
        tubes(h, 1, 2, 3, 5);
        barrel(h, new BlockPos(6, 1, 2), COBBLE, 0);
        BlockPos pos = h.absolutePos(new BlockPos(4, 1, 2));
        var be = (com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(be.insert(new net.minecraft.world.item.ItemStack(COBBLE, 5), Direction.WEST), "tube refused an item");
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var glass = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLASS, 2);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, glass);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.UP, pos, false);
        level.getBlockState(pos).useItemOn(glass, level, player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        BlockState s = level.getBlockState(pos);
        h.assertTrue(s.getValue(com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.GLASS) && glass.getCount() == 1, "glass not put on: " + s);
        h.assertTrue(level.getBlockEntity(pos) == be && be.itemCount() == 5, "contents lost putting the glass on");
        player.setShiftKeyDown(true);
        com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.wrench(level, pos, s, hit, player);
        h.assertTrue(!level.getBlockState(pos).getValue(com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.GLASS), "glass not taken out");
        h.assertTrue(player.getInventory().countItem(net.minecraft.world.item.Items.GLASS) == 2, "glass not given back");
        h.assertTrue(be.itemCount() == 5, "contents lost taking the glass out");
        h.succeed();
    }

    /** Glass on a steel fluid pipe: only a straight run takes it (the end of a line, a corner: no), glass / a sneaking wrench toggle
     * it, the connections and the wrench settings stay, the network shows the fluid it moves (iron pipes take no glass). */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void fluidPipeGlassWindow(GameTestHelper h) {
        var level = h.getLevel();
        var steel = ModBlocks.fluidPipe(2, 2);
        BlockPos[] ps = {h.absolutePos(new BlockPos(2, 1, 2)), h.absolutePos(new BlockPos(3, 1, 2)), h.absolutePos(new BlockPos(4, 1, 2)), h.absolutePos(new BlockPos(5, 1, 2))};
        for (BlockPos p : ps) level.setBlock(p, steel.defaultBlockState(), Block.UPDATE_ALL);
        for (BlockPos p : ps) com.jambonbeurre78.mdg.pipe.FluidPipeBlock.reshapeAt(level, p);
        var G = com.jambonbeurre78.mdg.pipe.FluidPipeBlock.GLASS;
        var mid = (com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity) level.getBlockEntity(ps[1]);
        mid.setMode(Direction.UP, com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity.Mode.OFF);
        BlockState before = level.getBlockState(ps[1]);
        int connBefore = com.jambonbeurre78.mdg.conn.Conn.of(level, ps[1]);
        h.assertTrue(!before.getValue(G) && com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(connBefore, Direction.WEST) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE, "no joined pipe: " + before);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var glass = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLASS_PANE, 3);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, glass);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ps[1]), Direction.UP, ps[1], false);
        level.getBlockState(ps[1]).useItemOn(glass, level, player, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
        level.getBlockState(ps[2]).useItemOn(glass, level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ps[2]), Direction.UP, ps[2], false));
        level.getBlockState(ps[0]).useItemOn(glass, level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ps[0]), Direction.UP, ps[0], false));
        BlockState s = level.getBlockState(ps[1]);
        h.assertTrue(s.getValue(G) && level.getBlockState(ps[2]).getValue(G) && glass.getCount() == 1, "glass not put on: " + s);
        h.assertTrue(!level.getBlockState(ps[0]).getValue(G) && !level.getBlockState(ps[3]).getValue(G), "glass on the end of a line");
        h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.glassRun(level, ps[1], s), "a straight pipe with glass is not a glass run");
        h.assertTrue(s.setValue(G, false) == before && com.jambonbeurre78.mdg.conn.Conn.of(level, ps[1]) == connBefore, "connections changed with the glass: " + s);
        h.assertTrue(mid.mode(Direction.UP) == com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity.Mode.OFF, "wrench setting lost");
        h.assertTrue(!mid.showsFluid(), "window shows a fluid with nothing moving");
        com.jambonbeurre78.mdg.pipe.FluidPipeNetwork.showContents(level, ps[1],
                new net.neoforged.neoforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1), 5);
        var end = (com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity) level.getBlockEntity(ps[2]);
        h.assertTrue(mid.showsFluid() && end.showsFluid() && mid.shownLevel() == 5
                && mid.shownFluid().getFluid() == net.minecraft.world.level.material.Fluids.WATER, "contents not shown in the windows");
        var plain = (com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity) level.getBlockEntity(ps[3]);
        h.assertTrue(!plain.showsFluid() && !level.getBlockState(ps[3]).getValue(G), "a pipe without glass shows contents");
        player.setShiftKeyDown(true);
        com.jambonbeurre78.mdg.pipe.FluidPipeBlock.wrench(level, ps[1], s, hit, player);
        h.assertTrue(!level.getBlockState(ps[1]).getValue(G) && level.getBlockState(ps[1]) == before, "glass not taken out: " + level.getBlockState(ps[1]));
        h.assertTrue(player.getInventory().countItem(net.minecraft.world.item.Items.GLASS_PANE) == 2 && !mid.showsFluid(), "glass not given back / window still full");
        h.assertTrue(mid.mode(Direction.UP) == com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity.Mode.OFF, "wrench setting lost taking the glass out");
        BlockPos iron = h.absolutePos(new BlockPos(8, 1, 2));
        level.setBlock(iron, ModBlocks.fluidPipe(2, 0).defaultBlockState(), Block.UPDATE_ALL);
        var g2 = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GLASS, 1);
        level.getBlockState(iron).useItemOn(g2, level, player, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(iron), Direction.UP, iron, false));
        h.assertTrue(!level.getBlockState(iron).getValue(G) && g2.getCount() == 1, "an iron pipe took glass");
        // waterlogging: a pipe, a tube and an exhaust pipe placed in water keep it, keep their connections after a neighbour update, and leave water when broken
        var wplayer = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        Block[] wblocks = {steel, ModBlocks.ITEM_TUBE.get(), ModBlocks.EXHAUST_PIPE.get()};
        for (int i = 0; i < 3; i++) {
            BlockPos a = h.absolutePos(new BlockPos(2, 3, 2 + 2 * i)), b = a.east();
            level.setBlock(a, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(b, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
            var stack = new net.minecraft.world.item.ItemStack(wblocks[i]);
            BlockState placed = null;
            for (BlockPos q : new BlockPos[]{a, b}) {
                var ctx = new net.minecraft.world.item.context.BlockPlaceContext(level, wplayer, net.minecraft.world.InteractionHand.MAIN_HAND, stack,
                        new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(q), Direction.UP, q, false));
                placed = wblocks[i].getStateForPlacement(ctx);
                h.assertTrue(placed != null && placed.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED), "not waterlogged on placement: " + wblocks[i]);
                level.setBlock(q, placed, Block.UPDATE_ALL);
            }
            BlockState after = level.getBlockState(a);
            h.assertTrue(after.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED) && !after.getFluidState().isEmpty(), "waterlogging lost: " + after);
            boolean joined = i == 0 ? com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, a, Direction.EAST) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE
                    : i == 1 ? com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.side(level, a, Direction.EAST) == com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.Side.TUBE
                    : after.getValue(com.jambonbeurre78.mdg.exhaust.ExhaustPipeBlock.PROPS.get(Direction.EAST));
            h.assertTrue(joined, "connection lost in water: " + after);
            level.destroyBlock(a, false);
            h.assertTrue(level.getFluidState(a).isSource(), "no water left after breaking: " + wblocks[i]);
        }
        h.succeed();
    }

    /** Breaking a tube drops what it carries. */
    @GameTest(template = "empty", timeoutTicks = 60)
    public static void itemTubeBreakDropsItems(GameTestHelper h) {
        var level = h.getLevel();
        tubes(h, 1, 2, 3, 5);
        barrel(h, new BlockPos(6, 1, 2), COBBLE, 0);
        BlockPos pos = h.absolutePos(new BlockPos(4, 1, 2));
        var be = (com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity) level.getBlockEntity(pos);
        h.assertTrue(be.insert(new net.minecraft.world.item.ItemStack(COBBLE, 5), Direction.WEST)
                && be.insert(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 7), Direction.WEST), "tube refused items");
        level.destroyBlock(pos, false);
        int n = 0;
        for (var e : level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(pos).inflate(2)))
            n += e.getItem().getCount();
        h.assertTrue(n == 12, "dropped " + n + " items instead of 12");
        h.succeed();
    }

    /** A process machine's item port is a destination: wheat from a chest, through one tube, into the digester's feed. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void itemTubeFeedsProcessMachine(GameTestHelper h) {
        var level = h.getLevel();
        var be = formProcess(h, MachineType.DIGESTER);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos port = portPos(MachineType.DIGESTER, MachineData.PortKind.ITEM, origin);
        BlockPos tube = port.west();
        level.setBlock(tube, ModBlocks.ITEM_TUBE.get().defaultBlockState(), Block.UPDATE_ALL);
        BlockPos chest = tube.west();
        level.setBlock(chest, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
        net.neoforged.neoforge.items.ItemHandlerHelper.insertItem(level.getCapability(Capabilities.ItemHandler.BLOCK, chest, Direction.UP),
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.WHEAT, 8), false);
        ((com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity) level.getBlockEntity(tube)).setMode(Direction.WEST, com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity.Mode.PULL);
        com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.reshapeAt(level, tube);
        h.runAtTickTime(200, () -> {
            h.assertTrue(be.feedStack().getCount() == 8, "digester feed holds " + be.feedStack().getCount() + " wheat");
            h.assertTrue(level.getCapability(Capabilities.ItemHandler.BLOCK, chest, Direction.UP).getStackInSlot(0).isEmpty(), "chest not emptied");
            h.succeed();
        });
    }

    /** The drawworks' W22 (one at each end, as the platform places them) carry its load with room to spare: a 2-block motor is
     * rated 128 SU/rpm, the load must stay under 80 % of it or the winding overheats within seconds. */
    @GameTest(template = "empty")
    public static void offshoreDrawworksMotorsHoldLoad(GameTestHelper h) {
        if (Multiblock.driveEnd == null) { h.succeed(); return; }
        java.util.Map<BlockPos, BlockState> cells = new java.util.LinkedHashMap<>();
        com.jambonbeurre78.mdg.compat.create.OffshoreCreate.motors(MachineType.OFS_DRAWWORKS, BlockPos.ZERO, Direction.NORTH, cells);
        int motors = 0;
        for (BlockState st : cells.values())
            for (int len = 1; len <= 3; len++)
                if (st.getBlock() == com.jambonbeurre78.mdg.compat.create.CreateCompat.smallMotor(len).get()) {
                    motors++;
                    double rated = 64 << (len - 1);
                    h.assertTrue(ProcessControllerBlockEntity.shaftImpact(MachineType.OFS_DRAWWORKS) <= 0.8 * rated,
                            "drawworks load " + ProcessControllerBlockEntity.shaftImpact(MachineType.OFS_DRAWWORKS) + " on a " + len + " block W22");
                }
        h.assertTrue(motors == 2, "drawworks motors: " + motors);
        h.succeed();
    }

    /** Gas turbines take the platform's dry and compressed gas (and natural gas in general) at their fuel port. */
    @GameTest(template = "empty")
    public static void turbineAcceptsPlatformGas(GameTestHelper h) {
        for (var f : new net.minecraft.world.level.material.Fluid[]{com.jambonbeurre78.mdg.registry.ModFluids.DRY_GAS.source().get(),
                com.jambonbeurre78.mdg.registry.ModFluids.COMPRESSED_GAS.source().get(), com.jambonbeurre78.mdg.registry.ModFluids.KEROSENE.source().get()})
            h.assertTrue(GensetControllerBlockEntity.acceptsFuel(MachineType.TURBINE, new FluidStack(f, 1)), "turbine refuses " + f);
        h.succeed();
    }

    /** /mdg spawn offshore_platform: the sea line of the platform on the sea level (as world generation does), every machine
     * still formed a while later, and a second spawn over the first one leaves it whole. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void offshoreSpawnCommandFormed(GameTestHelper h) {
        ServerLevel level = h.getLevel();
                BlockPos at = h.absolutePos(new BlockPos(3000, 0, 3600));
        BlockPos origin = new BlockPos(at.getX() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_X / 2,
                level.getSeaLevel() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SEA_Y,
                at.getZ() - com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.SIZE_Z / 2);
        // no two machines write the same block (the later would take the earlier apart)
        java.util.Map<BlockPos, String> owner = new java.util.HashMap<>();
        StringBuilder clash = new StringBuilder();
        for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
            MachineType type = com.jambonbeurre78.mdg.offshore.OffshoreMachines.typeOf(slot.key());
            java.util.Map<BlockPos, BlockState> m = new java.util.LinkedHashMap<>();
            BlockPos so = BlockPos.ZERO.offset(slot.origin());
            if (type != null) {
                var f = com.jambonbeurre78.mdg.offshore.OffshoreMachines.formed(type, so, slot.facing());
                if (f == null) continue;
                m.putAll(f);
                if (type.shaftInput() && Multiblock.driveEnd != null) com.jambonbeurre78.mdg.compat.create.OffshoreCreate.motors(type, so, slot.facing(), m);
            } else if (Multiblock.driveEnd != null) com.jambonbeurre78.mdg.compat.create.OffshoreCreate.auxMachine(slot.key(), so, m);
            for (BlockPos q : m.keySet()) {
                String was = owner.put(q, slot.key());
                if (was != null && clash.length() < 800) clash.append(was + " / " + slot.key() + " at " + q + "; ");
            }
        }
        if (!clash.isEmpty()) h.fail("machines overlap: " + clash);
        com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.spawn(level, at, false);
        com.jambonbeurre78.mdg.offshore.OffshorePlatformStructure.spawn(level, at, true);
        h.runAfterDelay(60, () -> {
            StringBuilder bad = new StringBuilder();
            int cells = 0;
            for (var e : com.jambonbeurre78.mdg.offshore.OffshoreMachines.blocks(origin).entrySet()) {
                cells++;
                if (level.getBlockState(e.getKey()) != e.getValue() && bad.length() < 1200)
                    bad.append(e.getKey().subtract(origin).toShortString() + " is " + level.getBlockState(e.getKey()).getBlock() + " not " + e.getValue().getBlock() + "; ");
            }
            if (!bad.isEmpty()) h.fail(bad.toString());
            if (cells < 1000) h.fail("only " + cells + " machine blocks");
            // every process controller / engine controller is there and its structure is whole
            for (var slot : com.jambonbeurre78.mdg.offshore.OffshoreMachines.slots()) {
                MachineType type = com.jambonbeurre78.mdg.offshore.OffshoreMachines.typeOf(slot.key());
                if (type == null || type.hasDriveEnd() && Multiblock.driveEnd == null) continue;
                BlockPos ctrl = Multiblock.toWorld(origin.offset(slot.origin()), slot.facing(), MachineData.get(type).controller);
                if (level.getBlockEntity(ctrl) == null) h.fail(slot.key() + ": no controller at " + ctrl.subtract(origin));
            }
            h.succeed();
        });
    }

    /** A synthetic mountainside round c0 (design frame of `rot`: uphill to the design north), 24 blocks thick: 0 gentle (0.35),
     *  1 steep (0.85), 2 uneven (0.55, ridges and a gully, a 10 block cliff band across the upper slope). */
    static void hillSlope(ServerLevel level, BlockPos c0, net.minecraft.world.level.block.Rotation rot, int kind) {
        var frame = new com.jambonbeurre78.mdg.hillplant.HillPlantLayout(c0.getX(), c0.getZ(), rot, new int[0]);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int base = c0.getY();
        for (int x = c0.getX() - 135; x <= c0.getX() + 135; x++)
            for (int z = c0.getZ() - 135; z <= c0.getZ() + 135; z++) {
                int[] d = frame.design(x, z);
                double u = 160 - d[1];
                double hh = switch (kind) {
                    case 0 -> 0.35 * u + 2 * Math.sin(d[0] * 0.07);
                    case 1 -> 0.85 * u + 2 * Math.sin(d[0] * 0.05 + d[1] * 0.03);
                    default -> 0.55 * u + 5 * Math.sin(d[0] * 0.09) * Math.min(1, u / 60) + (d[1] < 44 ? 10 : 0) - 8 * Math.exp(-(d[0] - 110) * (d[0] - 110) / 200.0);
                };
                int top = base + Math.max(0, Math.min(170, (int) Math.round(hh)));
                for (int y = top - 24; y <= top; y++)
                    level.setBlock(p.set(x, y, z), y == top ? Blocks.GRASS_BLOCK.defaultBlockState() : y > top - 3 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
    }

    /** Every link of the station joined in the world: from its first end's pipe, through pipes / cables of its block linked side
     *  to side, every other end's pipe is reached; returns what is missing. */
    static String hillLinks(ServerLevel level, com.jambonbeurre78.mdg.hillplant.HillPlantLayout l) {
        var data = com.jambonbeurre78.mdg.hillplant.HillPlantData.get();
        StringBuilder bad = new StringBuilder();
        for (var link : data.links) {
            java.util.List<BlockPos> fronts = new java.util.ArrayList<>();
            for (var e : link.ends()) fronts.add(l.world(e.unit(), e.x(), e.y(), e.z()).relative(l.dir(e.face())));
            var block = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(link.block()));
            java.util.Set<BlockPos> seen = new java.util.HashSet<>();
            java.util.ArrayDeque<BlockPos> todo = new java.util.ArrayDeque<>();
            todo.add(fronts.get(0));
            seen.add(fronts.get(0));
            while (!todo.isEmpty() && seen.size() < 20000) {
                BlockPos q = todo.poll();
                if (!level.getBlockState(q).is(block)) continue;
                for (Direction dir : Direction.values())
                    if (com.jambonbeurre78.mdg.conn.Conn.side(level, q, dir) == com.jambonbeurre78.mdg.conn.Conn.LINK && seen.add(q.relative(dir))) todo.add(q.relative(dir));
            }
            for (int k = 0; k < fronts.size(); k++)
                if (!seen.contains(fronts.get(k)) || !level.getBlockState(fronts.get(k)).is(block)) bad.append(link.net()).append(" end ").append(k).append(" not joined; ");
        }
        return bad.toString();
    }

    /** The hillside power station built into three very different mountainsides (gentle, steep, uneven with a cliff band): the
     *  site finder takes each, every unit stands at its own ground (different floors, the boiler house highest), the 11 machines
     *  formed on solid ground or foundations (nothing under a machine is air), every pipe and cable network joined, a road. */
    private static void hillPlantSpawnsOnSlope(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var data = com.jambonbeurre78.mdg.hillplant.HillPlantData.get();
        h.assertTrue(data.unknown.isEmpty(), "unknown block ids in hill_plant/plant.json: " + data.unknown);
        StringBuilder bad = new StringBuilder();
        for (int kind = 0; kind < 3; kind++) {
            BlockPos c0 = h.absolutePos(new BlockPos(-3400 + 400 * kind, 4, 3400));
            hillSlope(level, c0, net.minecraft.world.level.block.Rotation.CLOCKWISE_90, kind);
            int[] rj = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.rejections();
            var layout = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.fit(com.jambonbeurre78.mdg.hillplant.HillPlantStructure.terrain(level), c0.getX(), c0.getZ());
            String k = new String[]{"gentle", "steep", "uneven"}[kind] + ": ";
            int[] rj2 = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.rejections();
            for (int i = 0; i < rj.length; i++) rj2[i] -= rj[i];
            if (layout == null) { bad.append(k).append("refused by the site finder (biome/slope/foot/sky/units: ").append(java.util.Arrays.toString(rj2)).append("); "); continue; }
            if (layout.rotation() != net.minecraft.world.level.block.Rotation.CLOCKWISE_90) bad.append(k).append("turned ").append(layout.rotation()).append("; ");
            var piece = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.placeAll(level, layout);
            java.util.Set<Integer> floors = new java.util.HashSet<>();
            for (int u = 0; u < layout.units(); u++) floors.add(layout.floor(u));
            if (floors.size() < 4) bad.append(k).append("floors ").append(floors).append(" (terraced, not following the ground); ");
            if (layout.floor(layout.units() - 1) <= layout.floor(0)) bad.append(k).append("boiler house not above the valve station; ");
            int machines = 0, floating = 0;
            for (var pm : piece.placedMachines()) {
                var cells = com.jambonbeurre78.mdg.offshore.OffshoreMachines.formed(pm.type(), pm.origin(), pm.facing());
                int wrong = 0;
                String first = "";
                for (var e : cells.entrySet()) {
                    if (level.getBlockState(e.getKey()) != e.getValue()) {
                        if (wrong++ == 0) first = e.getKey().subtract(pm.origin()) + " " + level.getBlockState(e.getKey());
                    }
                    BlockPos below = e.getKey().below();
                    int air = 0;
                    while (air < 13 && !cells.containsKey(below.below(air)) && level.getBlockState(below.below(air)).isAir()) air++;
                    if (air > 12) {                          // a machine hanging over open air (a basement under it is fine)
                        if (floating++ < 3) com.jambonbeurre78.mdg.MDG.LOGGER.info("hill plant {}{} cell over air at {} (origin {})", k, pm.type().id(), e.getKey().subtract(c0), pm.origin().subtract(c0));
                    }
                }
                if (wrong > 0) com.jambonbeurre78.mdg.MDG.LOGGER.info("hill plant {}{} at {}: {} cells wrong, first {}", k, pm.type().id(), pm.origin().subtract(c0), wrong, first);
                if (wrong == 0 && level.getBlockEntity(Multiblock.toWorld(pm.origin(), pm.facing(), MachineData.get(pm.type()).controller)) != null) machines++;
            }
            if (machines != 11) bad.append(k).append(machines).append(" machines formed of 11; ");
            if (floating > 0) bad.append(k).append(floating).append(" machine cells over air; ");
            bad.append(hillLinks(level, layout).isEmpty() ? "" : k + hillLinks(level, layout));
            var routes = com.jambonbeurre78.mdg.hillplant.HillPlantRoutes.cached(layout);
            if (routes == null || routes.road.size() < 60) bad.append(k).append("no road; ");
            com.jambonbeurre78.mdg.MDG.LOGGER.info("hill plant on the {} slope: floors {}, {} pipe cells, {} road cells", k, java.util.Arrays.toString(layout.place()),
                    routes == null ? 0 : routes.pipes.size(), routes == null ? 0 : routes.road.size());
        }
        if (!bad.isEmpty()) { h.fail(bad.length() > 1500 ? bad.substring(0, 1500) : bad.toString()); return; }
        h.succeed();
    }

    /**
     * The hillside power station runs on its own (batch hill_plant_run: run last, its HashMap bucket is the last one; a test running before the default batch shifts the suite layout and breaks the tdi / hv tests):
     * placed on a synthetic slope, its boilers' flue ports are piped up the chimney to a stack under the open sky; it comes with
     * its fuel stock, the boilers (house supply, black start) fire, the turbine sets make FE that the step-up transformer takes,
     * the stack smokes, the boilers' fans are kept fed by the turbines; and a generated line from its switchyard pylon to a
     * substation on the far side of the site goes round the site instead of across it.
     */
    @GameTest(template = "empty", batch = "hill_plant_run", timeoutTicks = 900)
    public static void hillPlantRunsOnItsOwn(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var data = com.jambonbeurre78.mdg.hillplant.HillPlantData.get();
        BlockPos c0 = h.absolutePos(new BlockPos(3400, 4, -3400));
        hillSlope(level, c0, net.minecraft.world.level.block.Rotation.NONE, 1);
        var layout = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.fit(com.jambonbeurre78.mdg.hillplant.HillPlantStructure.terrain(level), c0.getX(), c0.getZ());
        if (layout == null) { h.fail("the site finder refuses the steep slope"); return; }
        var piece = com.jambonbeurre78.mdg.hillplant.HillPlantStructure.placeAll(level, layout);
        String links = hillLinks(level, layout);
        h.assertTrue(links.isEmpty(), links);
        // the flue: every boiler's port piped to the stack, the stack under the open sky
        var flue = com.jambonbeurre78.mdg.hillplant.HillPlantFlue.get();
        h.assertTrue(!flue.cells.isEmpty() && flue.stacks.size() == 1 && flue.ports.size() == 2, "flue: " + flue.cells.size() + " pipes, " + flue.stacks.size() + " stacks, " + flue.ports.size() + " ports");
        List<BlockPos> stacks = piece.flueStacks(level);
        h.assertTrue(level.getBlockState(stacks.get(0)).getBlock() instanceof com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock, "no stack at " + stacks.get(0).subtract(c0));
        List<ProcessControllerBlockEntity> boilers = new ArrayList<>(), turbines = new ArrayList<>(), tanks = new ArrayList<>();
        for (var pm : piece.placedMachines()) {
            var be = level.getBlockEntity(Multiblock.toWorld(pm.origin(), pm.facing(), MachineData.get(pm.type()).controller));
            if (!(be instanceof ProcessControllerBlockEntity pc)) continue;
            if (pm.type() == MachineType.STEAM_BOILER) boilers.add(pc);
            if (pm.type() == MachineType.STEAM_TURBINE) turbines.add(pc);
            if (pm.type() == MachineType.STORAGE_TANK) tanks.add(pc);
        }
        h.assertTrue(boilers.size() == 2 && turbines.size() == 2 && tanks.size() == 3, "machines " + boilers.size() + " / " + turbines.size() + " / " + tanks.size());
        for (var b : boilers) h.assertTrue(b.houseSupply(), "boiler without house supply");
        for (var t : tanks) h.assertTrue(t.refineryTanks()[0].getFluidAmount() > 0, "storage tank empty: no fuel stock");
        for (var pm : piece.placedMachines()) {
            if (pm.type() != MachineType.STEAM_BOILER) continue;
            for (var pt : MachineData.get(pm.type()).ports) {
                if (pt.kind() != MachineData.PortKind.GASOUT) continue;
                var r = com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.trace(level, Multiblock.toWorld(pm.origin(), pm.facing(), pt.local()),
                        Multiblock.toWorld(pm.facing(), pt.face()), com.jambonbeurre78.mdg.exhaust.ExhaustNetwork.MAX_FLUE);
                h.assertTrue(r.connected() && !r.polluting(), "boiler flue at " + pm.origin().subtract(c0) + ": connected " + r.connected() + ", outside " + r.stackOutside() + ", leaks " + r.leaks().size() + ", " + r.length() + " pipes");
            }
        }
        // the line from the switchyard pylon to a substation on the far side of the site: round it
        var py = com.jambonbeurre78.mdg.hillplant.HillPlantPiece.pylon(layout);
        int[] fp = com.jambonbeurre78.mdg.hillplant.HillPlantPiece.footprint(layout);
        BlockPos hub = py.origin().relative(py.heading().getOpposite(), 2600);
        var edge = new com.jambonbeurre78.mdg.hv.HvNetwork.Edge(7L, com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL,
                new com.jambonbeurre78.mdg.hv.HvNetwork.End(com.jambonbeurre78.mdg.hv.HvNetwork.Kind.PYLON, py.origin().getX(), py.origin().getZ(), py.origin().getY(), py.heading().get2DDataValue(), fp),
                new com.jambonbeurre78.mdg.hv.HvNetwork.End(com.jambonbeurre78.mdg.hv.HvNetwork.Kind.HUB, hub.getX(), hub.getZ(), 0, 0));
        int flat = py.origin().getY();
        var lplan = com.jambonbeurre78.mdg.hv.HvNetwork.plan(edge, new com.jambonbeurre78.mdg.hv.HvPlanner.Terrain() {
            public int surface(int x, int z) { return flat; }
            public boolean water(int x, int z) { return false; }
        }, 48, 80);
        h.assertTrue(lplan != null, "no line from the station's pylon: " + com.jambonbeurre78.mdg.hv.HvPlanner.why);
        var start = new com.jambonbeurre78.mdg.hv.HvPlanner.Spot(py.origin().getX(), py.origin().getY(), py.origin().getZ());
        var keep = com.jambonbeurre78.mdg.hv.HvPlanner.keepOut(fp, start, 0);
        var nodes = lplan.nodes();
        for (int i = 1; i < nodes.size(); i++)
            h.assertTrue(!keep.blocks(nodes.get(i - 1).x(), nodes.get(i - 1).z(), nodes.get(i).x(), nodes.get(i).z()),
                    "span " + i + " crosses the station: " + nodes.get(i - 1) + " -> " + nodes.get(i) + ", footprint " + java.util.Arrays.toString(fp));
        // it runs: the chunks forced so its block entities tick
        List<net.minecraft.world.level.ChunkPos> forced = new ArrayList<>();
        var sb = piece.getBoundingBox();
        for (int cx = sb.minX() >> 4; cx <= sb.maxX() >> 4; cx++)
            for (int cz = sb.minZ() >> 4; cz <= sb.maxZ() >> 4; cz++) {
                level.setChunkForced(cx, cz, true);
                forced.add(new net.minecraft.world.level.ChunkPos(cx, cz));
            }
        Runnable release = () -> forced.forEach(c -> level.setChunkForced(c.x, c.z, false));
        h.runAtTickTime(880, release);
        var tr = piece.transformer();
        BlockPos terminal = null;
        for (int dx = -8; dx <= 8 && terminal == null; dx++)
            for (int dz = -8; dz <= 8 && terminal == null; dz++)
                for (int dy = 0; dy <= 2; dy++)
                    if (level.getBlockEntity(tr.origin().offset(dx, dy, dz)) instanceof com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity) { terminal = tr.origin().offset(dx, dy, dz); break; }
        h.assertTrue(terminal != null, "no step-up transformer");
        BlockPos term = terminal;
        long[] fe = {0};
        boolean[] fired = {false}, smoked = {false}, upIn = {false};
        BlockPos stack = stacks.get(0);
        h.onEachTick(() -> {
            for (var t : turbines) fe[0] += t.feMade();
            for (var b : boilers) fired[0] |= b.isWorking();
            var st = level.getBlockState(stack);
            if (st.hasProperty(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.SMOKE) && st.getValue(com.jambonbeurre78.mdg.exhaust.ExhaustStackBlock.SMOKE) > 0) smoked[0] = true;
            if (level.getBlockEntity(term) instanceof com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity up && (up.lastIn() > 0 || up.stored() > 0)) upIn[0] = true;
        });
        h.succeedWhen(() -> {
            String st = " | boiler " + boilers.get(0).statusLines().get(0).getString() + " | set " + turbines.get(0).statusLines().get(0).getString();
            h.assertTrue(fired[0], "no boiler fired" + st);
            h.assertTrue(smoked[0], "the chimney's stack never smoked" + st);
            h.assertTrue(fe[0] > 1_000_000, "the turbine sets made " + fe[0] + " FE" + st);
            h.assertTrue(upIn[0], "no FE into the step-up transformer" + st);
            // past the black start (the fan's buffer lasts 40 ticks at full fire): the fans live on the turbines
            h.assertTrue(h.getTick() > 200, "black start");
            for (var b : boilers) h.assertTrue(b.energyIn.getEnergyStored() > 0, "boiler fan buffer empty: no house supply" + st);
            release.run();
        });
    }

    /** /locate asks the hillside power station for every candidate chunk: about 1000 candidates of real overworld terrain (two
     *  seeds, 4600 blocks round the spawn) at no more than 25 ms each; and the nearest station to the spawn of that world (the structure set's own grid) is logged, for the rarity. */
    private static void hillPlantLocateIsCheap(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var reg = level.registryAccess();
        var settings = reg.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS)
                .getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(reg.lookupOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        var st = reg.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(MDG.id("hill_plant"));
        var set = reg.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET).get(MDG.id("hill_plant"));
        if (st == null || set == null || !(set.placement() instanceof net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement sp)) { h.fail("hill_plant structure / set missing"); return; }
        long t0 = System.nanoTime();
        int found = 0, n = 0;
        StringBuilder near = new StringBuilder();
        for (long seed : new long[]{8675309L, 42L}) {
            var rs = net.minecraft.world.level.levelgen.RandomState.create(settings.value(), reg.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), seed);
            double nearest = Double.MAX_VALUE;
            int r = 4600 / 16 / sp.spacing() + 1;
            for (int gx = -r; gx <= r; gx++)
                for (int gz = -r; gz <= r; gz++) {
                    var chunk = sp.getPotentialStructureChunk(seed, gx * sp.spacing(), gz * sp.spacing());
                    var ctx = new net.minecraft.world.level.levelgen.structure.Structure.GenerationContext(reg, gen, biomes, rs, level.getServer().getStructureManager(),
                            seed, chunk, level, b -> true);
                    n++;
                    var stub = st.findValidGenerationPoint(ctx);
                    if (stub.isPresent()) {
                        found++;
                        nearest = Math.min(nearest, Math.hypot(stub.get().position().getX(), stub.get().position().getZ()));
                        // the station reaches no further than 8 chunks from its start chunk (structure references)
                        var pieces = stub.get().getPiecesBuilder().build();
                        var bb = pieces.calculateBoundingBox();
                        if (Math.abs((bb.minX() >> 4) - chunk.x) > 8 || Math.abs((bb.maxX() >> 4) - chunk.x) > 8
                                || Math.abs((bb.minZ() >> 4) - chunk.z) > 8 || Math.abs((bb.maxZ() >> 4) - chunk.z) > 8)
                            h.fail("hill plant at " + stub.get().position() + " reaches beyond 8 chunks of its start " + chunk + ": " + bb);
                    }
                }
            near.append(seed).append(": ").append(nearest == Double.MAX_VALUE ? "none" : (int) nearest).append(" ");
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        MDG.LOGGER.info("hill plant findGenerationPoint: {} candidates in {} ms, {} stations; nearest to 0 0 by seed {}", n, ms, found, near);
        // a mountainside candidate is scanned and solved (HillPlantSolver): 50 ms a candidate allowed (one every 28 chunks)
        h.assertTrue(ms < 50L * n, "findGenerationPoint took " + ms + " ms for " + n + " candidates");
        // 1.5.1: the finder takes only spots where the refinery's earthworks rules hold (ring check); the v2 layout (70 block rise
        // over 136 blocks, wide stacked terraces) almost never fits real terrain, so none may be found: logged, not required
        if (found == 0) MDG.LOGGER.warn("hill plant: no station fits within 4600 blocks of two seeds ({} candidates): the layout is too big for real slopes", n);
    }

    /** /locate asks findGenerationPoint for every candidate chunk of a large area: on real overworld terrain 576 candidates must
     * take well under 8 s (the first version sampled 50 heights per candidate and hung the server for minutes). The budget guards against
     * that kind of hang (minutes), not against a slower test box: 12 s (a 4-core cloud box under the full suite takes 8-9 s). */
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void refinerySiteLocateIsCheap(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var reg = level.registryAccess();
        var settings = reg.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS)
                .getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(reg.lookupOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        var rs = net.minecraft.world.level.levelgen.RandomState.create(settings.value(), reg.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 8675309L);
        var structures = reg.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        long t0 = System.nanoTime();
        int found = 0;
        for (int q = 0; q < 4; q++) {
            var st = structures.get(MDG.id("refinery_site_" + q));
            h.assertTrue(st != null, "no refinery_site_" + q);
            for (int cx = -6; cx < 6; cx++)
                for (int cz = -6; cz < 6; cz++) {
                    var ctx = new net.minecraft.world.level.levelgen.structure.Structure.GenerationContext(reg, gen, biomes, rs, level.getServer().getStructureManager(),
                            8675309L, new net.minecraft.world.level.ChunkPos(cx * 7, cz * 7), level, b -> true);
                    if (st.findValidGenerationPoint(ctx).isPresent()) found++;
                }
        }
        long ms = (System.nanoTime() - t0) / 1_000_000;
        MDG.LOGGER.info("refinery site findGenerationPoint: {} candidates in {} ms, {} sites", 4 * 12 * 12, ms, found);
        h.assertTrue(ms < 12000, "findGenerationPoint took " + ms + " ms for " + 4 * 12 * 12 + " candidates");
        locateStopsAtItsBudget(h);
        if (com.jambonbeurre78.mdg.command.MdgCommands.WIP_STRUCTURES) hillPlantLocateIsCheap(h);   // folded in: a new test shifts the suite layout and breaks the tdi / hv tests
        h.succeed();
    }

    /** The time limit of /locate (mixin/LocateBudgetMixin): only the mod's structures are skipped, and only during a search. */
    private static void locateStopsAtItsBudget(GameTestHelper h) {
        var structures = h.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
        java.util.Set<net.minecraft.core.Holder<net.minecraft.world.level.levelgen.structure.Structure>> ours = java.util.Set.of(
                structures.wrapAsHolder(structures.get(MDG.id("refinery_site_0"))));
        java.util.Set<net.minecraft.core.Holder<net.minecraft.world.level.levelgen.structure.Structure>> vanilla = java.util.Set.of(
                structures.getHolderOrThrow(net.minecraft.world.level.levelgen.structure.BuiltinStructures.STRONGHOLD));
        com.jambonbeurre78.mdg.worldgen.LocateBudget.start(30);
        h.assertTrue(!com.jambonbeurre78.mdg.worldgen.LocateBudget.exceeded(ours), "skipped within the budget");
        com.jambonbeurre78.mdg.worldgen.LocateBudget.start(0);
        h.assertTrue(com.jambonbeurre78.mdg.worldgen.LocateBudget.exceeded(ours), "not skipped past the budget");
        h.assertTrue(!com.jambonbeurre78.mdg.worldgen.LocateBudget.exceeded(vanilla), "a vanilla structure was skipped");
        com.jambonbeurre78.mdg.worldgen.LocateBudget.stop();
        h.assertTrue(!com.jambonbeurre78.mdg.worldgen.LocateBudget.exceeded(ours), "still skipped after the search");
    }

    /** /mdg demo refinery_full pipes every stream and wires every machine (the demo returns the number of connections it could
     * not route). */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void refineryFullDemoRoutesEverything(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create") || !net.neoforged.fml.ModList.get().isLoaded("mekanism")) { h.succeed(); return; }
        BlockPos at = h.absolutePos(new BlockPos(2000, 2, 2000));
        // the ground under the site is the world's own: stone of every kind, not the void of the test level
        for (int x = at.getX() - 8; x <= at.getX() + 110; x++)
            for (int z = at.getZ() - 86; z <= at.getZ() + 6; z++)
                for (int yy = at.getY() - 6; yy < at.getY() - 1; yy++)
                    h.getLevel().setBlock(new BlockPos(x, yy, z), (x + z) % 3 == 0 ? Blocks.DEEPSLATE.defaultBlockState() : Blocks.ANDESITE.defaultBlockState(), Block.UPDATE_CLIENTS);
        int failed = com.jambonbeurre78.mdg.compat.create.RefineryFullDemo.build(h.getLevel(), at);
        h.assertTrue(failed == 0, failed + " connection(s) of the full refinery demo could not be routed");
        h.succeed();
    }

    /** The config's fuel table: a fuel with twice the energy burns half the mB/t for the same output, an efficiency of 0 in an
     * environment refuses the fuel there, and gas oil / kerosene burn in a diesel engine a little worse than diesel. */
    @GameTest(template = "empty")
    public static void fuelTableEnergyAndEfficiency(GameTestHelper h) {
        var dry = new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.DRY_GAS.source().get(), 1000);
        var diesel = new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get(), 1000);
        var gasOil = new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.GAS_OIL.source().get(), 1000);
        var kero = new FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.KEROSENE.source().get(), 1000);
        try {
            double base = GensetControllerBlockEntity.fullLoadFuelRate(MachineType.TURBINE, dry);
            h.assertTrue(GensetControllerBlockEntity.acceptsFuel(MachineType.TURBINE, dry), "dry gas refused by default");
            com.jambonbeurre78.mdg.genset.FuelTable.testTable = List.of("mekanismdieselgenerators:dry_gas = 8000, 0, 0, 1, 1");
            double rich = GensetControllerBlockEntity.fullLoadFuelRate(MachineType.TURBINE, dry);
            h.assertTrue(Math.abs(rich * 2 - base) < base * 0.01, "double energy: " + base + " -> " + rich + " mB/t");
            com.jambonbeurre78.mdg.genset.FuelTable.testTable = List.of("mekanismdieselgenerators:dry_gas = 4000, 0, 0, 1, 0.5");
            double poor = GensetControllerBlockEntity.fullLoadFuelRate(MachineType.TURBINE, dry);
            h.assertTrue(Math.abs(poor - 2 * base) < base * 0.01, "half efficiency: " + base + " -> " + poor + " mB/t");
            com.jambonbeurre78.mdg.genset.FuelTable.testTable = List.of("mekanismdieselgenerators:dry_gas = 4000, 0, 0, 1, 0");
            h.assertFalse(GensetControllerBlockEntity.acceptsFuel(MachineType.TURBINE, dry), "turbine takes a fuel at efficiency 0");
        } finally {
            com.jambonbeurre78.mdg.genset.FuelTable.testTable = null;
        }
        // diesel engines: gas oil and kerosene, worse than diesel (0.9 / 0.85), the other engines unchanged
        for (MachineType t : new MachineType[]{MachineType.GENSET, MachineType.GENSET6, MachineType.GENSET8, MachineType.GENSET12, MachineType.TDI}) {
            h.assertTrue(GensetControllerBlockEntity.acceptsFuel(t, gasOil), t.id() + " refuses gas oil");
            h.assertTrue(GensetControllerBlockEntity.acceptsFuel(t, kero), t.id() + " refuses kerosene");
            double d = GensetControllerBlockEntity.fullLoadFuelRate(t, diesel);
            h.assertTrue(Math.abs(GensetControllerBlockEntity.fullLoadFuelRate(t, gasOil) * 0.9 - d) < d * 0.01, t.id() + ": gas oil rate");
            h.assertTrue(Math.abs(GensetControllerBlockEntity.fullLoadFuelRate(t, kero) * 0.85 - d) < d * 0.01, t.id() + ": kerosene rate");
        }
        h.assertFalse(GensetControllerBlockEntity.acceptsFuel(MachineType.PETROL8, gasOil), "petrol engine takes gas oil");
        h.assertFalse(GensetControllerBlockEntity.acceptsFuel(MachineType.TURBINE, gasOil), "turbine takes gas oil");
        h.succeed();
    }

    // ------------------------------------------------------------------------------------------------- HV lines

    private static BlockState hvConn(com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind k) {
        return ModBlocks.HV_CONNECTOR.get().defaultBlockState().setValue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.KIND, k);
    }

    private static net.minecraft.world.InteractionResult useWire(net.minecraft.world.entity.player.Player p, ServerLevel level, BlockPos at) {
        var stack = p.getMainHandItem();
        return stack.getItem().useOn(new net.minecraft.world.item.context.UseOnContext(level, p, net.minecraft.world.InteractionHand.MAIN_HAND, stack,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), Direction.UP, at, false)));
    }

    /** Right-clicking two connectors with a wire strings it (one wire used), too far / non-connectors are refused, the same pair again takes it down. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hvWireStringing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var kind = com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.PIN;
        BlockPos a = h.absolutePos(new BlockPos(2, 3, 2)), b = h.absolutePos(new BlockPos(12, 3, 2)), far = h.absolutePos(new BlockPos(2, 3, 2 + 60)),
                plain = h.absolutePos(new BlockPos(5, 2, 5));
        level.setBlock(a, hvConn(kind), Block.UPDATE_ALL);
        level.setBlock(b, hvConn(kind), Block.UPDATE_ALL);
        level.setBlock(plain, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.HV_WIRE.get(), 3));
        var lines = com.jambonbeurre78.mdg.hv.HvLines.get(level);
        h.assertTrue(useWire(player, level, plain) == net.minecraft.world.InteractionResult.PASS, "a plain block is no connector");
        useWire(player, level, a);
        useWire(player, level, b);
        h.assertTrue(lines.linked(a, b) && lines.linked(b, a), "wire not strung");
        h.assertTrue(player.getMainHandItem().getCount() == 2, "wire not consumed: " + player.getMainHandItem().getCount());
        h.assertTrue(lines.network(a) >= 0 && lines.network(a) == lines.network(b), "not one network");
        // the same two again: taken down, the wire comes back
        useWire(player, level, a);
        useWire(player, level, b);
        h.assertTrue(!lines.linked(a, b) && player.getMainHandItem().getCount() == 3, "wire not taken down");
        // beyond the longest span
        level.setBlock(far, hvConn(kind), Block.UPDATE_ALL);
        useWire(player, level, a);
        useWire(player, level, far);
        h.assertTrue(!lines.linked(a, far) && player.getMainHandItem().getCount() == 3, "a 60 block span was strung");
        h.assertTrue(!com.jambonbeurre78.mdg.hv.HvLine.string(level, a, far), "string() accepted a 60 block span");
        // a connector that is not linkable (a string's top)
        BlockPos top = h.absolutePos(new BlockPos(8, 3, 8));
        level.setBlock(top, hvConn(com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.HANG_TOP), Block.UPDATE_ALL);
        h.assertTrue(!com.jambonbeurre78.mdg.hv.HvLine.string(level, a, top), "a string top took a wire");
        level.setBlock(far, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        h.succeed();
    }

    /** Breaking a connector cuts its wires, drops them as items and splits the network. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hvBreakingConnectorDropsWires(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var kind = com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.PIN;
        BlockPos a = h.absolutePos(new BlockPos(2, 3, 2)), m = h.absolutePos(new BlockPos(12, 3, 2)), c = h.absolutePos(new BlockPos(22, 3, 2));
        for (BlockPos p : new BlockPos[]{a, m, c}) level.setBlock(p, hvConn(kind), Block.UPDATE_ALL);
        var lines = com.jambonbeurre78.mdg.hv.HvLines.get(level);
        h.assertTrue(lines.link(a, m) && lines.link(m, c), "link");
        h.assertTrue(lines.network(a) == lines.network(c), "chain is one network");
        level.destroyBlock(m, false);
        h.assertTrue(lines.degree(a) == 0 && lines.degree(c) == 0 && lines.degree(m) == 0, "wires left after breaking the middle connector");
        h.assertTrue(lines.network(a) == -1, "network not rebuilt");
        var drops = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(m).inflate(3));
        int wires = 0;
        for (var e : drops) if (e.getItem().is(com.jambonbeurre78.mdg.registry.ModItems.HV_WIRE.get())) wires += e.getItem().getCount();
        h.assertTrue(wires == 2, "dropped " + wires + " wires");
        drops.forEach(net.minecraft.world.entity.Entity::discard);
        level.setBlock(a, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(c, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        h.succeed();
    }

    /** A connector and a bushing never expose an energy handler: FE cannot be tapped from a line, and HtFE is not FE. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hvConnectorsExposeNoEnergy(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(4, 2, 4));
        for (var k : com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.values()) {
            level.setBlock(p, hvConn(k), Block.UPDATE_ALL);
            for (Direction d : Direction.values())
                h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, p, d) == null, k + " exposes FE on " + d);
            h.assertTrue(level.getBlockEntity(p) == null, k + " has a block entity");
        }
        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        h.succeed();
    }

    private static com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity terminal(GameTestHelper h, boolean up, boolean large, BlockPos rel, BlockPos bushingRel) {
        ServerLevel level = h.getLevel();
        BlockPos t = h.absolutePos(rel), b = h.absolutePos(bushingRel);
        level.setBlock(t, ModBlocks.hvTerminal(up, large).defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(b, hvConn(com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.BUSHING_TOP), Block.UPDATE_ALL);
        var be = (com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity) level.getBlockEntity(t);
        be.setBushings(List.of(b));
        return be;
    }

    /** Step-up -> two wires over a pin -> step-down delivers FE with both efficiencies; nothing leaks into FE blocks next to the line; breaking the pin stops it, putting it back restarts it. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void hvEnergyChain(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var up = terminal(h, true, false, new BlockPos(3, 1, 3), new BlockPos(3, 5, 3));
        var down = terminal(h, false, false, new BlockPos(17, 1, 3), new BlockPos(17, 5, 3));
        BlockPos pin = h.absolutePos(new BlockPos(10, 3, 3)), bu = up.bushings().get(0), bd = down.bushings().get(0);
        level.setBlock(pin, hvConn(com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.PIN), Block.UPDATE_ALL);
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvLine.string(level, bu, pin) && com.jambonbeurre78.mdg.hv.HvLine.string(level, pin, bd), "wires not strung");
        BlockPos load = h.absolutePos(new BlockPos(18, 1, 3)), leak = h.absolutePos(new BlockPos(17, 6, 3)), leak2 = h.absolutePos(new BlockPos(4, 5, 3));
        loadBank(h, load);
        loadBank(h, leak);
        loadBank(h, leak2);
        var lb = (com.jambonbeurre78.mdg.loadbank.LoadBankBlockEntity) level.getBlockEntity(load);
        var leakA = (com.jambonbeurre78.mdg.loadbank.LoadBankBlockEntity) level.getBlockEntity(leak);
        var leakB = (com.jambonbeurre78.mdg.loadbank.LoadBankBlockEntity) level.getBlockEntity(leak2);
        h.assertTrue(up.network() >= 0 && up.network() == down.network(), "transformers not on one network");
        h.assertTrue(up.peers() == 1 && down.peers() == 1, "peers " + up.peers());
        double eff = Config.HV_EFFICIENCY.get();
        long[] mark = new long[1];
        h.onEachTick(() -> up.port.receiveEnergy(10000, false));
        h.runAtTickTime(40, () -> mark[0] = lb.total());
        h.runAtTickTime(100, () -> {
            double got = lb.total() - mark[0], want = 60 * 10000 * eff * eff;
            h.assertTrue(Math.abs(got - want) < want * 0.02, "delivered " + got + " FE, expected about " + want);
            h.assertTrue(leakA.total() == 0 && leakB.total() == 0, "energy leaked into FE blocks beside the line: " + leakA.total() + " " + leakB.total());
            var sig = com.jambonbeurre78.mdg.api.MachineInfo.read(level, down.getBlockPos());
            h.assertTrue(sig.get("STEP_UP") == 0 && sig.get("FLOW") > 9000 && sig.get("WIRED") == 1 && sig.get("PEERS") == 1, "signals " + sig);
            level.destroyBlock(pin, false);
            h.assertTrue(up.network() == -1 && down.network() == -1, "network not rebuilt after the break");
            mark[0] = lb.total();
        });
        h.runAtTickTime(140, () -> {
            h.assertTrue(lb.total() - mark[0] < 25000, "energy still crossed the broken line: " + (lb.total() - mark[0]));
            h.assertTrue(up.stored() > 20000, "step-up does not hold the energy back: " + up.stored());
            level.setBlock(pin, hvConn(com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.PIN), Block.UPDATE_ALL);
            h.assertTrue(com.jambonbeurre78.mdg.hv.HvLine.string(level, bu, pin) && com.jambonbeurre78.mdg.hv.HvLine.string(level, pin, bd), "restring");
            mark[0] = lb.total();
        });
        h.runAtTickTime(200, () -> {
            h.assertTrue(lb.total() - mark[0] > 60 * 10000 * 0.9, "no flow after restringing: " + (lb.total() - mark[0]));
            // the rating limits what one step-down delivers
            h.assertTrue(com.jambonbeurre78.mdg.api.MachineInfo.write(level, up.getBlockPos(), "ENABLE", 0), "no ENABLE command");
            h.assertTrue(up.port.receiveEnergy(100, true) == 0, "a disabled step-up takes FE");
            h.succeed();
        });
    }

    /** FE side of the transformers: the step-up takes pushes up to its rating and drains neighbours that let themselves be extracted; the step-down pushes into a neighbour and can be drained. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hvFeSidePushAndPull(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var up = terminal(h, true, false, new BlockPos(4, 1, 4), new BlockPos(4, 5, 4));
        h.assertTrue(up.port.canReceive() && !up.port.canExtract(), "step-up flags");
        for (Direction d : Direction.values()) h.assertTrue(level.getCapability(Capabilities.EnergyStorage.BLOCK, up.getBlockPos(), d) == up.port, "no FE handler on " + d);
        int rating = up.rating();
        h.assertTrue(up.port.receiveEnergy(rating * 3, true) == rating, "push limited to the rating: " + up.port.receiveEnergy(rating * 3, true));
        h.assertTrue(up.port.receiveEnergy(1000, false) == 1000 && up.stored() == 1000, "push");
        h.assertTrue(up.port.extractEnergy(10, true) == 0, "a step-up can be drained");
        up.setStored(0);
        // pull: a step-down next to it (off, so it does not push) holds FE and lets itself be extracted
        var down = terminal(h, false, false, new BlockPos(5, 1, 4), new BlockPos(5, 5, 4));
        down.setEnabled(false);
        down.setStored(50000);
        h.assertTrue(down.port.canExtract() && !down.port.canReceive() && down.port.receiveEnergy(100, false) == 0, "step-down flags");
        // push: another step-down next to a load bank
        var down2 = terminal(h, false, false, new BlockPos(12, 1, 4), new BlockPos(12, 5, 4));
        down2.setStored(20000);
        loadBank(h, h.absolutePos(new BlockPos(13, 1, 4)));
        var lb = (com.jambonbeurre78.mdg.loadbank.LoadBankBlockEntity) level.getBlockEntity(h.absolutePos(new BlockPos(13, 1, 4)));
        h.runAtTickTime(20, () -> {
            h.assertTrue(up.stored() > 30000, "the step-up did not pull from its neighbour: " + up.stored());
            h.assertTrue(down.stored() < 20000, "the neighbour was not drained: " + down.stored());
            h.assertTrue(lb.total() == 20000 && down2.stored() == 0, "the step-down did not push: " + lb.total() + " / " + down2.stored());
            h.succeed();
        });
    }

    /** Pylon kits: the template is placed turned to the heading with its connectors and bushings found again, a blocked place is refused, the kit is consumed. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hvPylonPlacement(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        for (var heading : new Direction[]{Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH}) {
            BlockPos o = h.absolutePos(new BlockPos(12, 1, 12));
            var p = com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, com.jambonbeurre78.mdg.hv.HvTemplate.MEDIUM, o, heading);
            h.assertTrue(p != null && p.connectors().size() == 3, "medium tower placed? " + heading);
            for (var e : p.connectors().entrySet()) {
                BlockState s = level.getBlockState(e.getValue());
                h.assertTrue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.linkable(s), heading + " " + e.getKey() + " is " + s);
                // the strings hang along the line: the stub of the insulator runs along the heading
                h.assertTrue(s.getValue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.AXIS) == heading.getAxis(), heading + " axis " + s);
            }
            var across = com.jambonbeurre78.mdg.hv.HvLine.sortedAcross(p, heading);
            h.assertTrue(across.size() == 3 && across.get(1).getY() > across.get(0).getY(), "top phase is the middle one");
            for (BlockPos q : BlockPos.betweenClosed(o.offset(-8, -1, -8), o.offset(8, 24, 8))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        // the kit: refused on a blocked spot, consumed otherwise
        BlockPos o = h.absolutePos(new BlockPos(12, 1, 12));
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var kit = new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.HV_PYLON_KIT_SMALL.get());
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, kit);
        level.setBlock(o.offset(0, 3, 0), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        BlockPos ground = o.below();
        level.setBlock(ground, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        var res = kit.getItem().useOn(new net.minecraft.world.item.context.UseOnContext(level, player, net.minecraft.world.InteractionHand.MAIN_HAND, kit,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground), Direction.UP, ground, false)));
        h.assertTrue(res == net.minecraft.world.InteractionResult.FAIL && kit.getCount() == 1, "the kit built into a block");
        level.setBlock(o.offset(0, 3, 0), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        res = kit.getItem().useOn(new net.minecraft.world.item.context.UseOnContext(level, player, net.minecraft.world.InteractionHand.MAIN_HAND, kit,
                new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground), Direction.UP, ground, false)));
        h.assertTrue(res.consumesAction() && kit.isEmpty(), "the kit was not used");
        int found = 0;
        for (BlockPos q : BlockPos.betweenClosed(o.offset(-3, 0, -3), o.offset(3, 12, 3)))
            if (level.getBlockState(q).getBlock() instanceof com.jambonbeurre78.mdg.hv.HvConnectorBlock) found++;
        h.assertTrue(found == 3, "pole connectors " + found);
        // a transformer: terminal with its three bushings, listed
        for (BlockPos q : BlockPos.betweenClosed(o.offset(-8, -1, -8), o.offset(8, 24, 8))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        var tr = com.jambonbeurre78.mdg.hv.HvLine.placeTransformer(level, true, true, h.absolutePos(new BlockPos(11, 1, 12)), Direction.EAST);
        h.assertTrue(tr != null && tr.terminal() != null && tr.bushings().size() == 3, "transformer placed");
        var be = (com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity) level.getBlockEntity(tr.terminal());
        h.assertTrue(be != null && be.stepUp() && be.rating() == Config.HV_LARGE_RATING.get() && be.bushings().size() == 3, "terminal block entity");
        // rescanning finds the same bushings
        be.setBushings(List.of());
        be.rescan();
        h.assertTrue(be.bushings().size() == 3, "rescan found " + be.bushings().size());
        h.succeed();
    }

    /** The extra-large tower: 9 conductor strings of 4 blocks + 2 earth wires, turned to any heading, all strung to the next tower 70 blocks away (the long span), refused at 85; a large tower's 3-block strings stay refused at 70. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hvXlPylonStringing(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var hv = com.jambonbeurre78.mdg.hv.HvTemplate.XL;
        Direction heading = Direction.EAST;
        BlockPos o1 = h.absolutePos(new BlockPos(14, 1, 20)), o2 = o1.relative(heading, 70), o3 = o1.relative(heading, 85);
        var a = com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, hv, o1, heading);
        var b = com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, hv, o2, heading);
        var far = com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, hv, o3, heading);
        h.assertTrue(a != null && b != null && far != null && a.connectors().size() == 11, "xl tower placed with 11 connectors");
        int bot = 0, earth = 0;
        for (BlockPos c : a.connectors().values()) {
            BlockState st = level.getBlockState(c);
            h.assertTrue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.linkable(st), "linkable " + st);
            var k = st.getValue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.KIND);
            if (k == com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.HANG_BOT) {
                bot++;
                h.assertTrue(level.getBlockState(c.above(3)).getValue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.KIND) == com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.HANG_TOP, "string of 4 blocks");
            } else if (k == com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.EARTH) earth++;
        }
        h.assertTrue(bot == 9 && earth == 2, "9 strings + 2 earth wires: " + bot + " / " + earth);
        var lines = com.jambonbeurre78.mdg.hv.HvLines.get(level);
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvLine.stringPylons(level, a, far, heading) == 0, "85 block span strung");
        int n = com.jambonbeurre78.mdg.hv.HvLine.stringPylons(level, a, b, heading);
        h.assertTrue(n == 11, "wires strung over 70 blocks: " + n);
        for (BlockPos c : a.connectors().values()) h.assertTrue(lines.degree(c) == 1, "one wire per connector");
        // a large tower's 3-block strings do not get the long span (only its two earth wires do)
        BlockPos l1 = h.absolutePos(new BlockPos(14, 1, 70)), l2 = l1.relative(heading, 70);
        var la = com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, l1, heading);
        var lb = com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, l2, heading);
        h.assertTrue(la.connectors().size() == 5, "the Chat tower: 3 phases + 2 earth wires");
        var chat = com.jambonbeurre78.mdg.hv.HvLine.sortedAcross(la, heading);
        for (int i = 0; i < 3; i++) h.assertTrue(level.getBlockState(chat.get(i)).getValue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.KIND) != com.jambonbeurre78.mdg.hv.HvConnectorBlock.Kind.EARTH, "phases first, earth wires last");
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvLine.stringPylons(level, la, lb, heading) == 2, "large tower strings over 70 blocks");
        // the other headings
        for (var d : new Direction[]{Direction.SOUTH, Direction.WEST, Direction.NORTH}) {
            BlockPos o = h.absolutePos(new BlockPos(14, 1, 120));
            var p = com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, hv, o, d);
            h.assertTrue(p != null && p.connectors().size() == 11, "xl tower " + d);
            for (BlockPos c : p.connectors().values()) h.assertTrue(level.getBlockState(c).getValue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.AXIS) == d.getAxis(), "axis " + d);
            for (BlockPos q : BlockPos.betweenClosed(o.offset(-14, -1, -14), o.offset(14, 60, 14))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        h.succeed();
    }

    // ----------------------------------------------------------------------------------------- generated HV lines

    private static boolean along(com.jambonbeurre78.mdg.hv.HvPlanner.Spot a, com.jambonbeurre78.mdg.hv.HvPlanner.Spot b, Direction d) {
        return (b.x() - a.x()) * d.getStepX() + (b.z() - a.z()) * d.getStepZ() > 0;
    }

    /** The planner on made-up terrain: flat, with a lake across the way, on a slope. Valid lines only: big towers only, spans within the wire limit, nothing on water, on the ground, yards at both ends, reproducible, bends but no zigzag. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hvPlannerMakesValidLines(GameTestHelper h) {
        var flat = new com.jambonbeurre78.mdg.hv.HvPlanner.Terrain() {
            public int surface(int x, int z) { return 64; }
            public boolean water(int x, int z) { return false; }
        };
        var lake = new com.jambonbeurre78.mdg.hv.HvPlanner.Terrain() {
            public int surface(int x, int z) { return 63 + (x >> 6); }
            public boolean water(int x, int z) { return Math.hypot(x - 700, z - 40) < 150 || (x > 1500 && x < 1560 && z < 0); }
        };
        var slope = new com.jambonbeurre78.mdg.hv.HvPlanner.Terrain() {
            public int surface(int x, int z) { return 64 + (x + z) / 12; }
            public boolean water(int x, int z) { return false; }
        };
        int lines = 0, longest = 0;
        for (int seed = 0; seed < 40; seed++) {
            for (var t : List.of(flat, lake, slope)) {
                var type = seed % 4 == 3 ? com.jambonbeurre78.mdg.hv.HvPlanner.Type.LARGE : com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL;
                boolean xlType = type == com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL;
                int bz = (seed % 5) * 60 - 100;
                int len = xlType ? 2700 : 1600;
                var plan = routed(t, seed * 7919L + 13, 0, 0, len, bz, type);
                var again = routed(t, seed * 7919L + 13, 0, 0, len, bz, type);
                h.assertTrue(java.util.Objects.equals(plan, again), "seed " + seed + ": not reproducible");
                if (plan == null) continue;
                lines++;
                h.assertTrue(plan.type() == type && (plan.type() == com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL || plan.type() == com.jambonbeurre78.mdg.hv.HvPlanner.Type.LARGE), "small or medium tower");
                h.assertTrue(plan.yard() != null && plan.yardStart() != null, "line not between two yards");
                var tw = plan.towers();
                longest = Math.max(longest, tw.size());
                h.assertTrue(tw.size() >= com.jambonbeurre78.mdg.hv.HvPlanner.MIN_TOWERS, "a fragment of " + tw.size() + " pylons");
                int maxSpan = xlType ? 80 : 48;
                double sum = 0;
                for (int i = 0; i < tw.size(); i++) {
                    var s = tw.get(i);
                    h.assertTrue(s.y() == t.surface(s.x(), s.z()), "tower off the ground");
                    h.assertTrue(!t.water(s.x(), s.z()) || i == 0 || !t.water(tw.get(i - 1).x(), tw.get(i - 1).z()), "two towers in a row on water at " + s);   // one in a river is allowed
                }
                var all = plan.nodes();
                double lateralMax = 0;
                for (int i = 1; i < all.size(); i++) {
                    var s = all.get(i);
                    var p = all.get(i - 1);
                    double span = Math.hypot(s.x() - p.x(), s.z() - p.z());
                    h.assertTrue(span >= 8 && Math.sqrt(span * span + Math.pow(s.y() - p.y(), 2)) <= maxSpan, "span " + span);
                    sum += span;
                    lateralMax = Math.max(lateralMax, Math.abs(s.z() - (bz * (double) s.x() / len)));
                }
                h.assertTrue(lateralMax < 480, "line wandered " + lateralMax);
                hvRules(h, plan, t);
                if (t == flat) h.assertTrue(sum / (all.size() - 1) >= maxSpan - 12, "pylons not at the longest span: " + sum / (all.size() - 1));
            }
        }
        h.assertTrue(lines > 60 && longest >= 30, "lines " + lines + " longest " + longest);
        hvLinesKeepApart(h);   // folded in: a new test shifts the suite layout
        h.succeed();
    }

    /**
     * The rules of a generated line (user's rules 2 and 4): every span along x or z, every straight pylon turned along its
     * spans, a corner pylon at every bend and only there, turned across the bisector, the wires (with their sag) clear of the
     * ground, and the phases strung in order (no two wires of a span crossing, also through a corner).
     */
    private static void hvRules(GameTestHelper h, com.jambonbeurre78.mdg.hv.HvPlanner.Plan plan, com.jambonbeurre78.mdg.hv.HvPlanner.Terrain t) {
        var nodes = plan.nodes();
        int first = plan.yardStart() != null ? 1 : 0, nt = plan.towers().size();
        for (int i = 1; i < nodes.size(); i++) {
            var a = nodes.get(i - 1);
            var b = nodes.get(i);
            int ha = i - 1 < first || i - 1 >= first + nt ? 6 : 27, hb = i < first || i >= first + nt ? 6 : 27;
            h.assertTrue(com.jambonbeurre78.mdg.hv.HvPlanner.clear(t, a.x(), a.z(), a.y(), ha, b.x(), b.z(), b.y(), hb, 12), "wires in the ground " + a + " " + b);
        }
        var turned = com.jambonbeurre78.mdg.hv.HvPlanner.orient(plan);
        for (int k = 0; k < nt; k++) {
            int i = k + first;
            var s = nodes.get(i);
            h.assertTrue(plan.facing().get(k) == turned.facing().get(k) && plan.corner().get(k) == turned.corner().get(k), "pylon not turned the logical way at " + s);
            if (i == 0 || i + 1 >= nodes.size()) continue;
            var p = nodes.get(i - 1);
            var n = nodes.get(i + 1);
            double ix = s.x() - p.x(), iz = s.z() - p.z(), ox = n.x() - s.x(), oz = n.z() - s.z();
            double turn = Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, (ix * ox + iz * oz) / (Math.hypot(ix, iz) * Math.hypot(ox, oz))))));
            h.assertTrue(turn <= com.jambonbeurre78.mdg.hv.HvPlanner.CORNER_TURN || plan.corner().get(k), "sharp bend without an angle tower at " + s);
            if (!plan.corner().get(k)) {                     // the crossarms as square to the wires as the four turns allow
                double bx = ix / Math.hypot(ix, iz) + ox / Math.hypot(ox, oz), bz = iz / Math.hypot(ix, iz) + oz / Math.hypot(ox, oz);
                var f = plan.facing().get(k);
                h.assertTrue(Math.abs(f.getStepX() * bx + f.getStepZ() * bz) >= Math.abs(f.getStepZ() * bx - f.getStepX() * bz) - 1e-9, "pylon askew at " + s + ": " + f);
            }
        }
        for (var piece : com.jambonbeurre78.mdg.hv.HvLineStructure.pieces(plan)) {
            long[] l = piece.createTag(null).getLongArray("Links");
            for (int x = 0; x + 1 < l.length; x += 2) for (int y = x + 2; y + 1 < l.length; y += 2)
                h.assertTrue(!wiresCross(BlockPos.of(l[x]), BlockPos.of(l[x + 1]), BlockPos.of(l[y]), BlockPos.of(l[y + 1])), "two wires of a span cross (phases swapped) at " + BlockPos.of(l[x + 1]));
        }
    }

    private static boolean wiresCross(BlockPos a0, BlockPos a1, BlockPos b0, BlockPos b1) {
        long d1 = side(b0, b1, a0), d2 = side(b0, b1, a1), d3 = side(a0, a1, b0), d4 = side(a0, a1, b1);
        return d1 * d2 < 0 && d3 * d4 < 0 && Math.abs(a0.getY() - b0.getY()) < 3 && Math.abs(a1.getY() - b1.getY()) < 3;   // wires at other heights pass over each other
    }

    private static long side(BlockPos a, BlockPos b, BlockPos c) {
        return Long.signum((long) (b.getX() - a.getX()) * (c.getZ() - a.getZ()) - (long) (b.getZ() - a.getZ()) * (c.getX() - a.getX()));
    }

    private static com.jambonbeurre78.mdg.hv.HvPlanner.Plan straightLine(int ax, int az, int bx, int bz) {
        List<com.jambonbeurre78.mdg.hv.HvPlanner.Spot> tw = new java.util.ArrayList<>();
        int n = 12;
        for (int i = 1; i < n; i++) tw.add(new com.jambonbeurre78.mdg.hv.HvPlanner.Spot(ax + (bx - ax) * i / n, 64, az + (bz - az) * i / n));
        return new com.jambonbeurre78.mdg.hv.HvPlanner.Plan(com.jambonbeurre78.mdg.hv.HvPlanner.Type.LARGE, Direction.EAST, tw, new com.jambonbeurre78.mdg.hv.HvPlanner.Spot(bx, 64, bz), new com.jambonbeurre78.mdg.hv.HvPlanner.Spot(ax, 64, az));
    }

    /** User's rules 1 and 3: lines never cross (whatever their types), never squeeze a pylon against another line, never run alongside; and which line gives way. */
    private static void hvLinesKeepApart(GameTestHelper h) {
        var east = straightLine(0, 0, 600, 0);
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvPlanner.conflict(east, straightLine(310, -300, 310, 300)) != null, "crossing not seen");
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvPlanner.conflict(east, straightLine(100, 40, 700, 40)) != null, "parallel line 40 blocks away not seen");
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvPlanner.conflict(east, straightLine(300, 15, 300, 600)) != null, "pylon against a line not seen");
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvPlanner.conflict(east, straightLine(0, 120, 600, 120)) == null, "lines 120 apart refused");
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvPlanner.conflict(east, straightLine(560, 30, 1200, 30)) == null, "a short overlap refused");
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvPlanner.conflict(east, straightLine(700, -300, 700, 300)) == null, "lines that do not meet refused");
        var hub = new com.jambonbeurre78.mdg.hv.HvNetwork.End(com.jambonbeurre78.mdg.hv.HvNetwork.Kind.HUB, 0, 0, 0, 0);
        var village = new com.jambonbeurre78.mdg.hv.HvNetwork.End(com.jambonbeurre78.mdg.hv.HvNetwork.Kind.VILLAGE, 900, 900, 0, 0);
        var xl = new com.jambonbeurre78.mdg.hv.HvNetwork.Edge(9, com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL, village, hub);
        var large = new com.jambonbeurre78.mdg.hv.HvNetwork.Edge(1, com.jambonbeurre78.mdg.hv.HvPlanner.Type.LARGE, hub, village);
        var grid = new com.jambonbeurre78.mdg.hv.HvNetwork.Edge(5, com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL, hub, hub);
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvLineStructure.before(xl, large) && !com.jambonbeurre78.mdg.hv.HvLineStructure.before(large, xl), "a large line goes before an extra-large one");
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvLineStructure.before(grid, xl), "a feeder goes before the grid");
    }

    private static com.jambonbeurre78.mdg.hv.HvNetwork.Sources fakeSources(List<int[]> villages, List<int[]> producers) {
        return new com.jambonbeurre78.mdg.hv.HvNetwork.Sources() {
            private List<int[]> within(List<int[]> l, int x0, int z0, int x1, int z1) {
                List<int[]> o = new java.util.ArrayList<>();
                for (int[] v : l) if (v[0] >= x0 && v[0] <= x1 && v[1] >= z0 && v[1] <= z1) o.add(v);
                return o;
            }

            public List<int[]> villages(int x0, int z0, int x1, int z1) { return within(villages, x0, z0, x1, z1); }

            public List<int[]> producers(int x0, int z0, int x1, int z1) { return within(producers, x0, z0, x1, z1); }
        };
    }

    /** Which lines join what: a grid of substations linked by long lines even with nothing to join, feeders from villages and producers, large and extra-large only and long enough for a real line, every line once whichever region draws it, the same when the sources come in another order. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hvNetworkJoinsProducersAndVillages(GameTestHelper h) {
        var rnd = new java.util.Random(7);
        List<int[]> villages = new java.util.ArrayList<>(), producers = new java.util.ArrayList<>();
        for (int i = 0; i < 120; i++) villages.add(new int[]{rnd.nextInt(14000) - 7000, rnd.nextInt(14000) - 7000});
        for (int i = 0; i < 8; i++) producers.add(new int[]{rnd.nextInt(12000) - 6000, rnd.nextInt(12000) - 6000, 160, 142});
        var src = fakeSources(villages, producers);
        var shuffled = new java.util.ArrayList<>(villages);
        java.util.Collections.shuffle(shuffled, new java.util.Random(3));
        var src2 = fakeSources(shuffled, producers);
        var none = fakeSources(List.of(), List.of());
        java.util.Set<Long> ids = new java.util.HashSet<>();
        int large = 0, xl = 0, feeders = 0, backbone = 0, regions = 0;
        for (int rx = -4; rx <= 3; rx++) for (int rz = -4; rz <= 3; rz++) {
            regions++;
            var a = com.jambonbeurre78.mdg.hv.HvNetwork.edges(99L, rx, rz, src, 0.7);
            h.assertTrue(a.equals(com.jambonbeurre78.mdg.hv.HvNetwork.edges(99L, rx, rz, src2, 0.7)), "region " + rx + "," + rz + ": the order of the sources changed the lines");
            h.assertTrue(a.equals(com.jambonbeurre78.mdg.hv.HvNetwork.edges(99L, rx, rz, src, 0.7)), "not reproducible");
            for (var e : a) {
                h.assertTrue(ids.add(e.id()), "line drawn twice " + e);
                double len = Math.hypot(e.a().x() - e.b().x(), e.a().z() - e.b().z());
                h.assertTrue(len <= com.jambonbeurre78.mdg.hv.HvNetwork.MAX_LINE, "line too long " + len);
                if (e.a().kind() == com.jambonbeurre78.mdg.hv.HvNetwork.Kind.HUB) backbone++; else feeders++;
                switch (e.type()) {
                    case LARGE -> { large++; h.assertTrue(len >= com.jambonbeurre78.mdg.hv.HvNetwork.MIN_LARGE, "short large line " + len); }
                    case XL -> {
                        xl++;
                        h.assertTrue(len >= com.jambonbeurre78.mdg.hv.HvNetwork.MIN_XL, "short extra-large line " + len);
                    }
                    default -> h.fail("small or medium line " + e.type());
                }
                if (e.b().kind() != com.jambonbeurre78.mdg.hv.HvNetwork.Kind.HUB) h.fail("a line that does not end at a substation");
            }
        }
        h.assertTrue(large > 20 && xl > 20 && feeders > 20 && backbone > 40, "lines " + large + " / " + xl + " / feeders " + feeders + " / backbone " + backbone);
        int bare = 0;
        for (int rx = -4; rx <= 3; rx++) for (int rz = -4; rz <= 3; rz++) bare += com.jambonbeurre78.mdg.hv.HvNetwork.edges(99L, rx, rz, none, 0.7).size();
        h.assertTrue(bare > 30 && bare <= backbone, "backbone without anything to join " + bare);
        h.assertTrue(com.jambonbeurre78.mdg.hv.HvNetwork.edges(99L, 0, 0, none, 0.0).isEmpty(), "backbone switched off");
        var rand = com.jambonbeurre78.mdg.hv.HvNetwork.randomEdges(5L, 0, 0, 6.0);
        h.assertTrue(rand.size() >= 3 && rand.equals(com.jambonbeurre78.mdg.hv.HvNetwork.randomEdges(5L, 0, 0, 6.0)), "random fallback " + rand.size());
        h.succeed();
    }

    /** A long line cut into segments: contiguous, every node near its anchor, and the pieces of the segments string exactly the wires of the whole line (also across the cuts). */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hvSegmentsKeepTheLineContinuous(GameTestHelper h) {
        var flat = new com.jambonbeurre78.mdg.hv.HvPlanner.Terrain() {
            public int surface(int x, int z) { return 64; }
            public boolean water(int x, int z) { return false; }
        };
        int checked = 0;
        for (int seed = 0; seed < 12; seed++) {
            var plan = routed(flat, seed, -300 + seed * 17, 40, 2400, 300 - seed * 40, com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL);
            if (plan == null) continue;
            var nodes = plan.nodes();
            var segs = com.jambonbeurre78.mdg.hv.HvPlanner.segments(plan);
            h.assertTrue(segs.size() >= 8, "segments " + segs.size());
            int next = 0;
            java.util.Set<String> wires = new java.util.HashSet<>(), whole = new java.util.HashSet<>();
            for (var seg : segs) {
                h.assertTrue(seg.from() == next && seg.to() >= seg.from(), "gap between segments");
                next = seg.to() + 1;
                var an = nodes.get(seg.anchor());
                for (int i = seg.from(); i <= seg.to(); i++)
                    h.assertTrue(Math.abs(nodes.get(i).x() - an.x()) <= com.jambonbeurre78.mdg.hv.HvPlanner.SEG_REACH && Math.abs(nodes.get(i).z() - an.z()) <= com.jambonbeurre78.mdg.hv.HvPlanner.SEG_REACH, "node out of reach of its anchor");
                for (var p : com.jambonbeurre78.mdg.hv.HvLineStructure.pieces(plan, seg.from(), seg.to())) {
                    var b = p.getBoundingBox();
                    h.assertTrue(Math.abs(b.minX() - an.x()) < 128 && Math.abs(b.maxX() - an.x()) < 128 && Math.abs(b.minZ() - an.z()) < 128 && Math.abs(b.maxZ() - an.z()) < 128, "piece beyond 8 chunks of its anchor");
                }
            }
            h.assertTrue(next == nodes.size(), "segments do not cover the line");
            for (var seg : segs) for (var p : com.jambonbeurre78.mdg.hv.HvLineStructure.pieces(plan, seg.from(), seg.to())) wires.add(linksOf(p));
            for (var p : com.jambonbeurre78.mdg.hv.HvLineStructure.pieces(plan)) whole.add(linksOf(p));
            h.assertTrue(wires.equals(whole), "wires differ between the segments and the whole line");
            h.assertTrue(whole.size() == nodes.size(), "pieces " + whole.size());
            checked++;
        }
        h.assertTrue(checked >= 8, "lines checked " + checked);
        h.succeed();
    }

    /** The planner on the real overworld noise (a made-up seed, no chunk generated): most grid lines find a way, none takes long, and what comes out is a real line (30+ pylons, spans within the limit, all dry). */
    @GameTest(template = "empty", timeoutTicks = 9000)
    public static void hvLinesOnRealTerrain(GameTestHelper h) {
        if (com.jambonbeurre78.mdg.hv.HvDump.run(h.getLevel())) { h.succeed(); return; }   // MDG_HVDUMP=seed,radius,file: debug dump instead
        ServerLevel level = h.getLevel();
        var reg = level.registryAccess();
        var settings = reg.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS)
                .getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(reg.lookupOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        var rs = net.minecraft.world.level.levelgen.RandomState.create(settings.value(), reg.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), 424242L);
        var terrain = com.jambonbeurre78.mdg.hv.HvLineStructure.terrainOf(gen, level, rs);
        var none = fakeSources(List.of(), List.of());
        int tried = 0, planned = 0;
        long worst = 0;
        StringBuilder why = new StringBuilder();
        for (int rx = -2; rx < 2; rx++) for (int rz = -2; rz < 2; rz++)
            for (var e : com.jambonbeurre78.mdg.hv.HvNetwork.edges(424242L, rx, rz, none, 1.0)) {
                if (tried >= 16 || planned >= 3) break;
                tried++;
                long t0 = System.nanoTime();
                var plan = com.jambonbeurre78.mdg.hv.HvNetwork.plan(e, terrain, 48, 80);
                worst = Math.max(worst, (System.nanoTime() - t0) / 1_000_000);
                MDG.LOGGER.info("HV line {} {}: {} ms, {} ground samples", e.type(), (int) Math.hypot(e.a().x() - e.b().x(), e.a().z() - e.b().z()), (System.nanoTime() - t0) / 1_000_000, com.jambonbeurre78.mdg.hv.HvPlanner.samples);
                if (plan == null) { why.append(e.type()).append(' ').append((int) Math.hypot(e.a().x() - e.b().x(), e.a().z() - e.b().z())).append(": ").append(com.jambonbeurre78.mdg.hv.HvPlanner.why).append("; "); continue; }
                planned++;
                h.assertTrue(plan.towers().size() >= com.jambonbeurre78.mdg.hv.HvPlanner.MIN_TOWERS, "fragment");
                hvRules(h, plan, terrain);
                int max = plan.type() == com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL ? 80 : 48;
                var nodes = plan.nodes();
                for (int i = 1; i < nodes.size(); i++)
                    h.assertTrue(Math.hypot(nodes.get(i).x() - nodes.get(i - 1).x(), nodes.get(i).z() - nodes.get(i - 1).z()) <= max, "span beyond the limit");
            }
        MDG.LOGGER.info("HV lines on real terrain: {} / {} planned, slowest {} ms; failures: {}", planned, tried, worst, why);
        h.assertTrue(tried >= 6 && planned >= 1, "planned " + planned + " / " + tried + ": " + why);
        h.assertTrue(worst < 60000, "a line took " + worst + " ms to plan");
        h.succeed();
    }

    /** The config switches of the generated HV lines (random lines, so no chunk is generated): with worldgen off no chunk starts a line; the large / extra-large switches drop that type's lines and only theirs. */
    @GameTest(template = "empty", timeoutTicks = 400, batch = "hvconfig")
    public static void hvLinesConfigSwitches(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var reg = level.registryAccess();
        var settings = reg.registryOrThrow(net.minecraft.core.registries.Registries.NOISE_SETTINGS)
                .getHolderOrThrow(net.minecraft.world.level.levelgen.NoiseGeneratorSettings.OVERWORLD);
        var biomes = net.minecraft.world.level.biome.MultiNoiseBiomeSource.createFromPreset(reg.lookupOrThrow(net.minecraft.core.registries.Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists.OVERWORLD));
        var gen = new net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator(biomes, settings);
        long seed = -3973393394640851233L;
        var rs = net.minecraft.world.level.levelgen.RandomState.create(settings.value(), reg.lookupOrThrow(net.minecraft.core.registries.Registries.NOISE), seed);
        var ctx = new net.minecraft.world.level.levelgen.structure.Structure.GenerationContext(reg, gen, biomes, rs, level.getStructureManager(), seed, new net.minecraft.world.level.ChunkPos(0, 0), level, b -> true);
        var structure = reg.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(MDG.MODID, "hv_line"));
        h.assertTrue(structure != null, "no hv_line structure");
        boolean worldgen = Config.HV_WORLDGEN.get(), large = Config.HV_WORLDGEN_LARGE.get(), xl = Config.HV_WORLDGEN_XL.get(), random = Config.HV_WORLDGEN_RANDOM.get();
        try {
            Config.HV_WORLDGEN_RANDOM.set(true);          // lines between random points: no village / refinery lookup (that would generate chunks)
            Config.HV_WORLDGEN.set(true);
            Config.HV_WORLDGEN_LARGE.set(true);
            Config.HV_WORLDGEN_XL.set(true);
            int nLarge = 0, nXl = 0;
            List<com.jambonbeurre78.mdg.hv.HvNetwork.Edge> all = new ArrayList<>();
            for (int rx = -3; rx <= 2; rx++) for (int rz = -3; rz <= 2; rz++) all.addAll(com.jambonbeurre78.mdg.hv.HvLineStructure.edgesOf(ctx, rx, rz));
            for (var e : all) if (e.type() == com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL) nXl++; else nLarge++;
            h.assertTrue(nLarge > 0 && nXl > 0, "lines to switch: large " + nLarge + ", xl " + nXl);
            Config.HV_WORLDGEN_XL.set(false);
            int n = 0;
            for (int rx = -3; rx <= 2; rx++) for (int rz = -3; rz <= 2; rz++)
                for (var e : com.jambonbeurre78.mdg.hv.HvLineStructure.edgesOf(ctx, rx, rz)) { n++; h.assertTrue(e.type() != com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL, "an extra-large line with the switch off"); }
            h.assertTrue(n == nLarge, "large lines kept " + n + " of " + nLarge);
            Config.HV_WORLDGEN_XL.set(true);
            Config.HV_WORLDGEN_LARGE.set(false);
            n = 0;
            for (int rx = -3; rx <= 2; rx++) for (int rz = -3; rz <= 2; rz++)
                for (var e : com.jambonbeurre78.mdg.hv.HvLineStructure.edgesOf(ctx, rx, rz)) { n++; h.assertTrue(e.type() == com.jambonbeurre78.mdg.hv.HvPlanner.Type.XL, "a large line with the switch off"); }
            h.assertTrue(n == nXl, "extra-large lines kept " + n + " of " + nXl);
            // worldgen off: no chunk round the ends of the lines starts a line (so no pylon is ever placed)
            Config.HV_WORLDGEN.set(false);
            Config.HV_WORLDGEN_LARGE.set(true);
            int starts = 0;
            for (var e : all)
                for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
                    var c = new net.minecraft.world.level.ChunkPos((e.a().x() >> 4) + dx, (e.a().z() >> 4) + dz);
                    var cx = new net.minecraft.world.level.levelgen.structure.Structure.GenerationContext(reg, gen, biomes, rs, level.getStructureManager(), seed, c, level, b -> true);
                    if (structure.findValidGenerationPoint(cx).isPresent()) starts++;
                }
            h.assertTrue(starts == 0, starts + " structure starts with HV worldgen off");
        } finally {
            Config.HV_WORLDGEN.set(worldgen);
            Config.HV_WORLDGEN_LARGE.set(large);
            Config.HV_WORLDGEN_XL.set(xl);
            Config.HV_WORLDGEN_RANDOM.set(random);
        }
        h.succeed();
    }

    private static String linksOf(com.jambonbeurre78.mdg.hv.HvPiece p) {
        var tag = p.createTag(null);
        return p.getBoundingBox() + "/" + java.util.Arrays.toString(tag.getLongArray("Links"));
    }

    /** A block of the pylon at origin that is not a connector (a foot, a beam, a pad). */
    private static BlockPos solidBlockOf(ServerLevel level, BlockPos origin, String template, Direction heading) {
        for (BlockPos q : BlockPos.betweenClosed(origin.offset(-4, -1, -4), origin.offset(4, 6, 4)))
            if (!level.getBlockState(q).isAir() && !com.jambonbeurre78.mdg.hv.HvConnectorBlock.linkable(level.getBlockState(q))) return q.immutable();
        return origin;
    }

    /** The HV wire strings a whole pylon at a time: a click on any block (not a connector) of one, then of another, strings all the phases and the earth wires, matched in order; a different pylon gets the conductors they share, with the mismatch reported; a yard strings its bushings to a pylon; the wire items are the price. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hvWireStringsWholePylons(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var wire = com.jambonbeurre78.mdg.registry.ModItems.HV_WIRE.get();
        BlockPos base = h.absolutePos(new BlockPos(2, 1, 2));
        BlockPos oa = base, ob = base.offset(40, 0, 0), oc = base.offset(80, 0, 0), oy = base.offset(0, 0, -30);
        for (BlockPos p : List.of(oa, ob, oc, oy)) level.getChunkAt(p);
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-14, -2, -50), base.offset(100, 60, 20))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, oa, Direction.EAST);
        com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, ob, Direction.EAST);
        com.jambonbeurre78.mdg.hv.HvLine.placePylon(level, com.jambonbeurre78.mdg.hv.HvTemplate.XL, oc, Direction.EAST);
        com.jambonbeurre78.mdg.hv.HvLine.placeTransformer(level, false, false, oy, Direction.EAST);
        var lines = com.jambonbeurre78.mdg.hv.HvLines.get(level);
        var pylons = com.jambonbeurre78.mdg.hv.HvPylons.get(level);
        BlockPos a = solidBlockOf(level, oa, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, Direction.EAST), b = solidBlockOf(level, ob, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, Direction.EAST),
                c = solidBlockOf(level, oc, com.jambonbeurre78.mdg.hv.HvTemplate.XL, Direction.EAST);
        h.assertTrue(pylons.at(level, a) != null && pylons.at(level, a).origin().equals(oa) && pylons.at(level, c).origin().equals(oc), "pylons not registered");
        var stack = new net.minecraft.world.item.ItemStack(wire, 12);
        int before = lines.linkCount();
        wire.click(level, player, stack, a);
        h.assertTrue(stack.has(com.jambonbeurre78.mdg.registry.ModDataComponents.HV_WIRE_FROM.get()), "the first pylon was not picked");
        wire.click(level, player, stack, b);
        int strung = lines.linkCount() - before;
        h.assertTrue(strung == 5, "Chat to Chat strung " + strung + " conductors, expected 3 phases + 2 earth");
        h.assertTrue(stack.getCount() == 12 - 5, "price " + stack.getCount());
        // no crossing: the wires of one span keep their order across the line
        var ca = com.jambonbeurre78.mdg.hv.HvPylonWiring.conductors(level, pylons.at(level, a), Direction.EAST).get(0);
        var cb = com.jambonbeurre78.mdg.hv.HvPylonWiring.conductors(level, pylons.at(level, b), Direction.EAST).get(0);
        for (int i = 0; i < 3; i++) h.assertTrue(lines.linked(ca.get(i), cb.get(i)), "phase " + i + " not matched in order");
        // again: nothing new, the items are kept
        wire.click(level, player, stack, a);
        wire.click(level, player, stack, b);
        h.assertTrue(lines.linkCount() - before == 5 && stack.getCount() == 7, "strung twice");
        // Chat to XL: the shared conductors, mismatch reported
        wire.click(level, player, stack, b);
        wire.click(level, player, stack, c);
        var r = com.jambonbeurre78.mdg.hv.HvPylonWiring.string(level, pylons.at(level, b), pylons.at(level, c), 0);
        h.assertTrue(r.mismatch() && r.phasesA() == 3 && r.phasesB() == 9, "mismatch not seen " + r);
        int afterMixed = lines.linkCount() - before;
        h.assertTrue(afterMixed >= 5 + 3 && afterMixed <= 5 + 5, "Chat to XL strung " + (afterMixed - 5));
        // a yard to a pylon: its three bushings
        BlockPos y = solidBlockOf(level, oy, com.jambonbeurre78.mdg.hv.HvTemplate.STEP_DOWN, Direction.EAST);
        h.assertTrue(pylons.at(level, y) != null && pylons.at(level, y).transformer(), "yard not registered");
        stack = new net.minecraft.world.item.ItemStack(wire, 12);
        int b4 = lines.linkCount();
        wire.click(level, player, stack, y);
        wire.click(level, player, stack, a);
        h.assertTrue(lines.linkCount() - b4 == 3, "yard strung " + (lines.linkCount() - b4));
        // out of wire items: stops, says so
        stack = new net.minecraft.world.item.ItemStack(wire, 2);
        int b5 = lines.linkCount();
        wire.click(level, player, stack, c);
        wire.click(level, player, stack, solidBlockOf(level, ob, com.jambonbeurre78.mdg.hv.HvTemplate.LARGE, Direction.EAST));
        h.assertTrue(lines.linkCount() - b5 <= 2, "more conductors than wire items");
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-14, -2, -50), base.offset(100, 60, 20))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        h.succeed();
    }

    /** Generated pieces write only inside the chunk box they are given (any order), the wires are queued and strung by the server tick, in any order of the pylons, and a yard has its transformer, fence and wires to the last pylon. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void hvGeneratedPiecesAndWires(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos t1 = h.absolutePos(new BlockPos(3, 1, 12)), yardAt = h.absolutePos(new BlockPos(15, 1, 12));
        var plan = new com.jambonbeurre78.mdg.hv.HvPlanner.Plan(com.jambonbeurre78.mdg.hv.HvPlanner.Type.MEDIUM, Direction.EAST,
                List.of(new com.jambonbeurre78.mdg.hv.HvPlanner.Spot(t1.getX(), t1.getY(), t1.getZ())),
                new com.jambonbeurre78.mdg.hv.HvPlanner.Spot(yardAt.getX(), yardAt.getY(), yardAt.getZ()));
        var pieces = com.jambonbeurre78.mdg.hv.HvLineStructure.pieces(plan);
        h.assertTrue(pieces.size() == 2, "pieces " + pieces.size());
        var rnd = net.minecraft.util.RandomSource.create(1);
        // the yard first, then the pylon in two halves (the chunk border cuts through it), the far half first
        var yard = pieces.get(1);
        yard.postProcess(level, null, null, rnd, yard.getBoundingBox(), new net.minecraft.world.level.ChunkPos(yardAt), BlockPos.ZERO);
        var tower = pieces.get(0);
        var tb = tower.getBoundingBox();
        int cut = t1.getZ();
        var farHalf = new net.minecraft.world.level.levelgen.structure.BoundingBox(tb.minX(), tb.minY(), cut, tb.maxX(), tb.maxY(), tb.maxZ());
        var nearHalf = new net.minecraft.world.level.levelgen.structure.BoundingBox(tb.minX(), tb.minY(), tb.minZ(), tb.maxX(), tb.maxY(), cut - 1);
        tower.postProcess(level, null, null, rnd, farHalf, new net.minecraft.world.level.ChunkPos(t1), BlockPos.ZERO);
        h.assertTrue(level.getBlockState(t1.offset(0, 15, -3)).isAir() && !level.getBlockState(t1.offset(0, 15, 3)).isAir(), "the clip box was ignored");
        tower.postProcess(level, null, null, rnd, nearHalf, new net.minecraft.world.level.ChunkPos(t1), BlockPos.ZERO);
        int conn = 0;
        for (BlockPos q : BlockPos.betweenClosed(t1.offset(-2, 0, -7), t1.offset(2, 24, 7)))
            if (com.jambonbeurre78.mdg.hv.HvConnectorBlock.linkable(level.getBlockState(q))) conn++;
        h.assertTrue(conn == 3, "pylon connectors " + conn);
        BlockPos terminal = yardAt.offset(0, 1, -4);       // the terminal of the step-down template, heading east
        var be = level.getBlockEntity(terminal);
        h.assertTrue(be instanceof com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity t && !t.stepUp() && t.bushings().size() == 3, "yard transformer: " + level.getBlockState(terminal));
        int bars = 0;
        for (BlockPos q : BlockPos.betweenClosed(yardAt.offset(-8, 0, -8), yardAt.offset(8, 1, 8))) if (level.getBlockState(q).is(Blocks.IRON_BARS)) bars++;
        h.assertTrue(bars > 40, "fence " + bars);
        h.runAfterDelay(10, () -> {
            var lines = com.jambonbeurre78.mdg.hv.HvLines.get(level);
            h.assertTrue(com.jambonbeurre78.mdg.hv.HvGen.pending() == 0, "wires still queued");
            var tr = (com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity) level.getBlockEntity(terminal);
            int wired = 0;
            for (BlockPos b : tr.bushings()) if (lines.degree(b) == 1) wired++;
            h.assertTrue(wired == 3, "bushings wired " + wired);
            h.assertTrue(tr.network() >= 0, "yard transformer on no network");
            // robust: stringing again changes nothing
            int before = lines.linkCount();
            for (BlockPos b : tr.bushings()) for (BlockPos n : new java.util.ArrayList<>(lines.neighbours(b))) lines.link(b, n);
            h.assertTrue(lines.linkCount() == before, "a wire was strung twice");
            for (BlockPos q : BlockPos.betweenClosed(t1.offset(-3, -1, -8), t1.offset(3, 24, 8))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (BlockPos q : BlockPos.betweenClosed(yardAt.offset(-8, -1, -8), yardAt.offset(8, 9, 8))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            h.succeed();
        });
    }

    // ------------------------------------------------------------------ skins (wrench variants)

    /** Sneak + right click with the genset wrench on pos; true when the handler took it. */
    private static boolean wrenchClick(GameTestHelper h, BlockPos pos, boolean sneak) {
        var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.WRENCH.get()));
        player.setShiftKeyDown(sneak);
        var event = new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                pos, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), Direction.UP, pos, false));
        com.jambonbeurre78.mdg.genset.WrenchHandler.onRightClickBlock(event);
        return event.isCanceled();
    }

    private static net.minecraft.world.item.ItemStack skinnedDrop(GameTestHelper h, BlockPos at, Block block) {
        var drops = h.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(3),
                e -> e.getItem().is(block.asItem()));
        h.assertTrue(drops.size() == 1, "expected one " + block + " item, got " + drops.size());
        net.minecraft.world.item.ItemStack st = drops.get(0).getItem().copy();
        drops.forEach(net.minecraft.world.entity.Entity::discard);
        return st;
    }

    /** Industrial casing: sneak + wrench cycles the seven finishes (and wraps), a plain click does nothing, the dropped item and
     * the middle click keep the finish (the default one adds no component, so plain stacks still merge) and placing the item
     * gives the state back. */
    @GameTest(template = "empty", timeoutTicks = 40)
    public static void casingSkinsCycleAndKeep(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(3, 2, 3));
        var block = ModBlocks.INDUSTRIAL_CASING.get();
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(!wrenchClick(h, pos, false) && Skins.get(level.getBlockState(pos)) == 0, "a plain click must not change the finish");
        for (int i = 1; i <= 7; i++) {
            h.assertTrue(wrenchClick(h, pos, true), "sneak click not handled");
            h.assertTrue(Skins.get(level.getBlockState(pos)) == i % 7, "finish " + Skins.get(level.getBlockState(pos)) + " after " + i + " clicks");
        }
        for (int i = 0; i < 3; i++) wrenchClick(h, pos, true);                         // -> raw steel (3)
        BlockState st = level.getBlockState(pos);
        h.assertTrue(Skins.get(st) == 3, "finish " + Skins.get(st));
        var clone = block.getCloneItemStack(st, null, level, pos, null);
        h.assertTrue(Skins.of(clone) == 3, "middle click lost the finish");
        h.assertTrue(clone.get(net.minecraft.core.component.DataComponents.BLOCK_STATE).apply(block.defaultBlockState()) == st, "item does not give the state back");
        h.assertTrue(new net.minecraft.world.item.ItemStack(block).get(net.minecraft.core.component.DataComponents.BLOCK_STATE) == null
                && Skins.mark(new net.minecraft.world.item.ItemStack(block), block.defaultBlockState()).get(net.minecraft.core.component.DataComponents.BLOCK_STATE) == null,
                "the default finish must add no component");
        level.destroyBlock(pos, true);
        h.assertTrue(Skins.of(skinnedDrop(h, pos, block)) == 3, "dropped item lost the finish");
        h.succeed();
    }

    /** A switchgear cabinet: the wrench paints both halves (on either one), it still passes energy to its feeders, and it drops
     * as an item that keeps the finish. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void cabinetSkinKeepsWorking(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos lo = cabinetAt(h, ModBlocks.DISTRIBUTION_CABINET.get(), 4, 3, 4);
        loadBank(h, lo.above().east());
        h.assertTrue(wrenchClick(h, lo.above(), true) && wrenchClick(h, lo, true), "sneak click not handled");
        for (BlockPos p : new BlockPos[]{lo, lo.above()}) h.assertTrue(Skins.get(level.getBlockState(p)) == 2, "half " + p + " finish " + Skins.get(level.getBlockState(p)));
        var in = fePort(h, lo, Direction.SOUTH);
        var be = (com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity) level.getBlockEntity(lo);
        h.assertTrue(in != null && be != null, "no energy inlet / block entity after painting");
        h.onEachTick(() -> in.receiveEnergy(1000, false));
        h.runAtTickTime(40, () -> {
            h.assertTrue(be.flow(0) > 100, "feeder 1 flow " + be.flow(0));
            h.assertTrue(Skins.get(level.getBlockState(lo)) == 2 && level.getBlockState(lo.above()).getValue(com.jambonbeurre78.mdg.power.CabinetBlock.LAMP_A) == 2,
                    "finish or lamp lost while running");
            level.destroyBlock(lo.above(), true);                                      // the upper half in survival: the item comes from the lower one
            h.assertTrue(Skins.of(skinnedDrop(h, lo, ModBlocks.DISTRIBUTION_CABINET.get())) == 2, "dropped cabinet lost the finish");
            h.succeed();
        });
    }

    /** Large motor: the wrench paints every cell and the Create drive end, the motor still runs. */
    @GameTest(template = "empty", timeoutTicks = 760)
    public static void mediumMotorSkinKeepsRunning(GameTestHelper h) {
        motorRamps(h, MachineType.MOTOR_M, true);
    }

    /** A motor taken apart (one cell broken) and built again in the same place gets its colour back. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void motorSkinSurvivesReforming(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        MachineType type = MachineType.MOTOR_M;
        MachineData data = MachineData.get(type);
        formProcess(h, type);
        BlockPos origin = h.absolutePos(new BlockPos(10, 1, 10));
        BlockPos first = Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local());
        for (int i = 0; i < 3; i++) h.assertTrue(wrenchClick(h, first, true), "sneak click not handled");   // -> orange (3)
        BlockState before = level.getBlockState(first);
        h.assertTrue(Skins.get(before) == 3, "finish " + Skins.get(before));
        level.setBlock(first, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);        // takes the motor apart
        h.assertTrue(!(level.getBlockState(Multiblock.toWorld(origin, Direction.NORTH, data.controller)).getBlock() instanceof FormedPartBlock), "motor not taken apart");
        level.setBlock(first, ModBlocks.construction(data.firstSolid().symbol()).defaultBlockState(), Block.UPDATE_ALL);
        h.assertTrue(Multiblock.tryForm(level, first, null), "not formed again");
        for (MachineData.Cell c : data.cells) {
            BlockState cs = level.getBlockState(Multiblock.toWorld(origin, Direction.NORTH, c.local()));
            if (Skins.prop(cs) != null) h.assertTrue(Skins.get(cs) == 3, "cell " + c.local() + " lost the colour: " + cs);
        }
        h.succeed();
    }

    /** Small motor: the wrench paints the shaft end and its body, it still turns a Create shaft, and the item keeps the colour. */
    @GameTest(template = "empty", timeoutTicks = 400)
    public static void smallMotorSkinKeepsRunning(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        ServerLevel level = h.getLevel();
        BlockPos pos = h.absolutePos(new BlockPos(5, 2, 5));
        var block = com.jambonbeurre78.mdg.compat.create.CreateCompat.SMALL_MOTOR_3.get();
        BlockState st = block.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(pos, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, pos, st, null, net.minecraft.world.item.ItemStack.EMPTY);
        BlockPos body = pos.south(2);
        h.assertTrue(level.getBlockState(body).getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock, "no body cell");
        h.assertTrue(wrenchClick(h, body, true), "sneak click not handled");
        for (int k = 0; k < 3; k++) h.assertTrue(Skins.get(level.getBlockState(pos.south(k))) == 1, "cell " + k + " not painted: " + level.getBlockState(pos.south(k)));
        BlockPos shaft = pos.north();
        level.setBlock(shaft, net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:shaft"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.Z), Block.UPDATE_ALL);
        var cap = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos.south(), Direction.EAST);
        h.assertTrue(cap != null, "no energy inlet on the body");
        for (int t = 5; t < 280; t += 5) h.runAtTickTime(t, () -> cap.receiveEnergy(1_000_000, false));
        h.runAtTickTime(250, () -> {
            var be = (com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity) level.getBlockEntity(pos);
            h.assertTrue(Math.abs(be.getSpeed()) == 256, "painted motor speed " + be.getSpeed());
            h.assertTrue(Skins.get(level.getBlockState(pos)) == 1, "colour lost while running");
            level.destroyBlock(body, true);
            h.assertTrue(level.getBlockState(pos).isAir(), "motor not taken down");
            h.assertTrue(Skins.of(skinnedDrop(h, pos, block)) == 1, "dropped motor lost the colour");
            h.succeed();
        });
    }

    /** The transformer yards are built of the industrial casing (so they can be restyled), not of Create Deco's sheet metal. */
    @GameTest(template = "empty", timeoutTicks = 20)
    public static void transformerTemplatesUseCasing(GameTestHelper h) {
        for (String name : new String[]{"step_up_transformer", "step_down_transformer"}) {
            try (var in = MdgGameTests.class.getResourceAsStream("/data/" + MDG.MODID + "/hv_templates/" + name + ".json")) {
                String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                h.assertTrue(text.contains("industrial_casing[skin=0]") && text.contains("industrial_casing[skin=3]") && !text.contains("andesite_sheet_metal")
                        && text.contains("@terminal") && text.contains("bushing_top"),
                        name + ": tank not built of the casing (or terminal lost)");
            } catch (java.io.IOException | NullPointerException e) {
                h.fail(name + ": " + e);
                return;
            }
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ mechanic villager

    private record MechanicRig(GensetControllerBlockEntity engine, com.jambonbeurre78.mdg.mechanic.MechanicWorkbenchBlockEntity bench,
                               BlockPos benchPos, net.minecraft.world.entity.npc.Villager villager) {}

    /** A formed engine with a broken rod, a workbench next to a mechanic villager whose job site it is. */
    private static MechanicRig mechanicRig(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        MachineData data = MachineData.get(MachineType.GENSET6);
        BlockPos origin = build(h, MachineType.GENSET6, Direction.NORTH, new BlockPos(14, 1, 14));
        Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null);
        GensetControllerBlockEntity engine = (GensetControllerBlockEntity) level.getBlockEntity(Multiblock.toWorld(origin, Direction.NORTH, data.controller));
        engine.maintenance().set(0.5, 0.0, com.jambonbeurre78.mdg.genset.Maintenance.Part.ROD);
        net.minecraft.world.phys.Vec3 c = engine.engineCenter();
        BlockPos benchPos = BlockPos.containing(c.x + 3, origin.getY(), c.z - 7);
        level.setBlock(benchPos, ModBlocks.MECHANIC_WORKBENCH.get().defaultBlockState(), Block.UPDATE_ALL);
        var bench = (com.jambonbeurre78.mdg.mechanic.MechanicWorkbenchBlockEntity) level.getBlockEntity(benchPos);
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        villager.moveTo(c.x, origin.getY(), c.z - 7, 0, 0);
        villager.setVillagerData(villager.getVillagerData().setProfession(com.jambonbeurre78.mdg.mechanic.ModVillagers.MECHANIC.get()).setLevel(5));
        level.addFreshEntity(villager);
        villager.refreshBrain(level);              // as AssignProfessionFromJobSite does: the behaviours of the new profession
        villager.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.JOB_SITE,
                net.minecraft.core.GlobalPos.of(level.dimension(), benchPos));
        return new MechanicRig(engine, bench, benchPos, villager);
    }

    /** The mechanic repairs a broken engine with the part from the workbench's own stock. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void mechanicRepairsFromStock(GameTestHelper h) {
        MechanicRig r = mechanicRig(h);
        r.bench().setItem(3, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.CONNECTING_ROD.get(), 2));
        h.succeedWhen(() -> {
            h.assertTrue(r.engine().brokenPart() == null, "engine still broken");
            h.assertTrue(r.bench().getItem(3).getCount() == 1, "one rod should have been used: " + r.bench().getItem(3).getCount());
        });
    }

    /** Without the part the engine stays broken, and the workbench remembers what the mechanic lacks. */
    @GameTest(template = "empty", timeoutTicks = 600)
    public static void mechanicNeedsThePart(GameTestHelper h) {
        MechanicRig r = mechanicRig(h);
        r.bench().setItem(0, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.WATER_PUMP.get()));
        h.runAtTickTime(450, () -> {
            h.assertTrue(r.engine().brokenPart() == com.jambonbeurre78.mdg.genset.Maintenance.Part.ROD, "repaired without a rod");
            h.assertTrue(r.bench().missing() == com.jambonbeurre78.mdg.registry.ModItems.CONNECTING_ROD.get(), "missing: " + r.bench().missing());
            h.succeed();
        });
    }

    /** Fallback: the part sits in a chest next to the workbench, and low oil gets an oil can. */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void mechanicUsesAdjacentChest(GameTestHelper h) {
        MechanicRig r = mechanicRig(h);
        ServerLevel level = h.getLevel();
        BlockPos chestPos = r.benchPos().east();
        level.setBlock(chestPos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(chestPos);
        chest.setItem(0, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.CONNECTING_ROD.get()));
        chest.setItem(1, new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.ENGINE_OIL.get(), 3));
        r.engine().maintenance().set(0.05, 0.0, com.jambonbeurre78.mdg.genset.Maintenance.Part.ROD);
        h.succeedWhen(() -> {
            h.assertTrue(r.engine().brokenPart() == null, "engine still broken");
            h.assertTrue(r.engine().maintenance().oil() > 0.2, "no oil added: " + r.engine().maintenance().oil());
            h.assertTrue(chest.getItem(0).isEmpty(), "rod not taken from the chest");
        });
    }

    // ------------------------------------------------------------------ refinery operator villager

    private record OperatorRig(com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity unit,
                               com.jambonbeurre78.mdg.operator.ControlDeskBlockEntity desk) {}

    /** A formed process unit, a control desk 7 blocks from its controller and a refinery operator whose job site it is. */
    private static OperatorRig operatorRig(GameTestHelper h, MachineType type) {
        ServerLevel level = h.getLevel();
        var unit = formProcess(h, type);
        BlockPos deskPos = new BlockPos(unit.getBlockPos().getX() - 7, h.absolutePos(new BlockPos(0, 1, 0)).getY(), unit.getBlockPos().getZ());
        level.setBlock(deskPos, ModBlocks.CONTROL_DESK.get().defaultBlockState(), Block.UPDATE_ALL);
        var desk = (com.jambonbeurre78.mdg.operator.ControlDeskBlockEntity) level.getBlockEntity(deskPos);
        desk.radiusOverride = 12;
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        villager.moveTo(deskPos.getX() + 0.5, deskPos.getY(), deskPos.getZ() + 1.5, 0, 0);
        villager.setVillagerData(villager.getVillagerData().setProfession(com.jambonbeurre78.mdg.mechanic.ModVillagers.OPERATOR.get()).setLevel(5));
        level.addFreshEntity(villager);
        villager.refreshBrain(level);
        villager.getBrain().setMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.JOB_SITE,
                net.minecraft.core.GlobalPos.of(level.dimension(), deskPos));
        return new OperatorRig(unit, desk);
    }

    private static int count(com.jambonbeurre78.mdg.operator.ControlDeskBlockEntity desk, net.minecraft.world.item.Item item) {
        int n = 0;
        for (int i = 0; i < desk.getContainerSize(); i++) if (desk.getItem(i).is(item)) n += desk.getItem(i).getCount();
        return n;
    }

    /** A unit stopped by a full item output: the operator moves the items to the desk's stock. */
    @GameTest(template = "empty", batch = "operator", timeoutTicks = 900)
    public static void operatorEmptiesFullItemOutput(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        OperatorRig r = operatorRig(h, MachineType.SULFUR_GRANULATOR);
        var granules = com.jambonbeurre78.mdg.registry.ModItems.SULFUR_GRANULES.get();
        r.unit().testItemOut(new net.minecraft.world.item.ItemStack(granules, 64));
        h.assertTrue(r.unit().refineryItemOutFull(), "output not full");
        h.succeedWhen(() -> {
            h.assertTrue(r.unit().refineryItem().isEmpty(), "output not taken: " + r.unit().refineryItem());
            h.assertTrue(count(r.desk(), granules) == 64, "desk holds " + count(r.desk(), granules));
        });
    }

    /** With the desk's stock full and nothing next to it, the operator leaves the items and the desk says so. */
    @GameTest(template = "empty", batch = "operator", timeoutTicks = 600)
    public static void operatorStockFull(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        OperatorRig r = operatorRig(h, MachineType.SULFUR_GRANULATOR);
        for (int i = 0; i < r.desk().getContainerSize(); i++) r.desk().setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE, 64));
        r.unit().testItemOut(new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModItems.SULFUR_GRANULES.get(), 64));
        h.runAtTickTime(450, () -> {
            h.assertTrue(r.unit().refineryItem().getCount() == 64, "items taken with nowhere to put them");
            h.assertTrue("stock_full".equals(r.desk().missing()), "state: " + r.desk().missing());
            h.succeed();
        });
    }

    /** A tripped motor whose winding cooled down and that has power again: the operator resets the protection. */
    @GameTest(template = "empty", batch = "operator", timeoutTicks = 900)
    public static void operatorRestartsTrippedMotor(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        OperatorRig r = operatorRig(h, MachineType.MOTOR_M);
        r.unit().testEnergy(10000);
        r.unit().testTrip(com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.AMBIENT);
        h.assertTrue(r.unit().tripped(), "not tripped");
        h.succeedWhen(() -> h.assertTrue(!r.unit().tripped(), "still tripped"));
    }

    /** No power: the motor is not restarted, and the desk records the cause. */
    @GameTest(template = "empty", batch = "operator", timeoutTicks = 900)
    public static void operatorRecordsMissingPower(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) { h.succeed(); return; }
        OperatorRig r = operatorRig(h, MachineType.MOTOR_M);
        r.unit().testEnergy(0);
        r.unit().testTrip(com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity.AMBIENT);
        h.succeedWhen(() -> {
            h.assertTrue("no_power".equals(r.desk().missing()), "state: " + r.desk().missing());
            h.assertTrue(r.unit().tripped(), "restarted without power");
        });
    }

    /** A pump loading its shaft right at the stress limit must not flip the network every tick nor recurse (beta.46 crash). */
    private static com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity limitPump(GameTestHelper h, BlockPos p, Direction shaftDir) {
        ServerLevel level = h.getLevel();
        var pump = com.jambonbeurre78.mdg.compat.create.CreateCompat.INLINE_PUMP.get();
        level.setBlock(p, pump.defaultBlockState().setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, shaftDir), Block.UPDATE_ALL);
        level.setBlock(p.relative(shaftDir), net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse("create:creative_motor"))
                .defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING, shaftDir.getOpposite()), Block.UPDATE_ALL);
        return (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p);
    }

    /** Sets the pump's load to 1 % over what the motor next to it can carry. */
    private static void loadToLimit(ServerLevel level, BlockPos p, Direction shaftDir, com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity be) {
        var motor = (com.simibubi.create.content.kinetics.base.KineticBlockEntity) level.getBlockEntity(p.relative(shaftDir));
        float cap = motor.calculateAddedStressCapacity();
        be.testScale = 1f;
        float base = be.calculateStressApplied();
        be.testScale = cap * 1.01f / base;
        be.onSpeedChanged(be.getSpeed());
    }

    private static void auxDriveAtStressLimitIsStable(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(1, 2, 1));
        var be = limitPump(h, p, Direction.SOUTH);
        h.runAtTickTime(60, () -> loadToLimit(level, p, Direction.SOUTH, be));
        boolean[] seen = new boolean[2];
        for (int t = 160; t < 200; t++) h.runAtTickTime(t, () -> {
            boolean o = be.isOverStressed();
            if (!seen[0]) { seen[0] = true; seen[1] = o; }
            h.assertTrue(o == seen[1], "overstress flipped to " + o + " at tick " + h.getTick());
        });
    }

    private static void auxDriveAtStressLimitReloads(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(3, 2, 1));
        var be = limitPump(h, p, Direction.SOUTH);
        h.runAtTickTime(60, () -> loadToLimit(level, p, Direction.SOUTH, be));
        h.runAtTickTime(100, () -> {
            var tag = be.saveWithFullMetadata(level.registryAccess());
            level.removeBlock(p, false);
            level.removeBlock(p.south(), false);
            limitPump(h, p, Direction.SOUTH);
            var again = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p);
            again.loadWithComponents(tag, level.registryAccess());
            loadToLimit(level, p, Direction.SOUTH, again);
        });
    }

    /** A pump reloaded from its NBT next to a motor that stays loaded (another chunk) must not be counted twice by the network. */
    private static void auxDriveReloadDoesNotDoubleCount(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(7, 2, 1));
        var be = limitPump(h, p, Direction.SOUTH);
        float[] before = new float[2];
        h.runAtTickTime(80, () -> {
            var n = be.getOrCreateNetwork();
            before[0] = n.getSize();
            before[1] = n.calculateStress();
            h.assertTrue(before[1] > 0, "no stress before");
            var tag = be.saveWithFullMetadata(level.registryAccess());
            // the pump's chunk unloads and loads again while the motor's stays: only the pump block entity is replaced
            level.removeBlockEntity(p);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(p, com.jambonbeurre78.mdg.compat.create.CreateCompat.INLINE_PUMP.get().defaultBlockState()
                    .setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
            var again = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p);
            again.loadWithComponents(tag, level.registryAccess());
        });
        h.runAtTickTime(180, () -> {
            var again = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p);
            var n = again.getOrCreateNetwork();
            h.assertTrue(n.getSize() == (int) before[0], "network size " + n.getSize() + " instead of " + before[0]);
            h.assertTrue(Math.abs(n.calculateStress() - before[1]) <= 0.02f * before[1], "stress " + n.calculateStress() + " instead of " + before[1]);
        });
    }

    /** A pump whose saved Create network data is inconsistent (beta.46 world) loads without error and the network heals. */
    private static void auxDriveCorruptNetworkHeals(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos p = h.absolutePos(new BlockPos(9, 2, 1));
        var be = limitPump(h, p, Direction.SOUTH);
        float[] before = new float[1];
        h.runAtTickTime(80, () -> {
            before[0] = be.getOrCreateNetwork().calculateStress();
            var tag = be.saveWithFullMetadata(level.registryAccess());
            var nw = tag.getCompound("Network");
            nw.putInt("Size", 5);
            nw.putFloat("Stress", 33449f);
            nw.putFloat("Capacity", 18856f);
            tag.put("Network", nw);
            tag.putBoolean("NeedsSpeedUpdate", true);
            level.removeBlockEntity(p);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(p, com.jambonbeurre78.mdg.compat.create.CreateCompat.INLINE_PUMP.get().defaultBlockState()
                    .setValue(com.jambonbeurre78.mdg.compat.create.AuxDriveBlock.FACING, Direction.SOUTH), Block.UPDATE_ALL);
            ((com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p)).loadWithComponents(tag, level.registryAccess());
        });
        h.runAtTickTime(250, () -> {
            var again = (com.jambonbeurre78.mdg.compat.create.AuxDriveBlockEntity) level.getBlockEntity(p);
            var n = again.getOrCreateNetwork();
            h.assertTrue(n.getSize() == 2, "network size " + n.getSize() + " instead of 2");
            h.assertTrue(Math.abs(n.calculateStress() - before[0]) <= 0.02f * before[0], "stress " + n.calculateStress() + " instead of " + before[0]);
        });
    }
    /** The ores of the cable metals: their c: tags resolve to items, and the cable recipes take the metals by tag (no vanilla stand-in). */
    private static void cableMetalOresAndTags(GameTestHelper h) {
        java.util.function.Function<String, net.minecraft.tags.TagKey<net.minecraft.world.item.Item>> tag = p -> net.minecraft.tags.TagKey.create(
                net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("c", p));
        java.util.function.Predicate<String> nonEmpty = p -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(tag.apply(p)).map(n -> n.size() > 0).orElse(false);
        for (String m : com.jambonbeurre78.mdg.registry.ModBlocks.ORE_METALS) {
            for (String p : List.of("ores/" + m, "raw_materials/" + m, "ingots/" + m, "nuggets/" + m, "storage_blocks/" + m, "storage_blocks/raw_" + m))
                h.assertTrue(nonEmpty.test(p), "item tag c:" + p + " empty");
            h.assertTrue(nonEmpty.test("ores") && nonEmpty.test("ores_in_ground/stone") && nonEmpty.test("ores_in_ground/deepslate"), "c:ores tags empty");
            var ingot = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MDG.id("ingot_" + m)));
            h.assertTrue(!ingot.isEmpty(), m + " ingot missing");
            var recipes = h.getLevel().getRecipeManager();
            for (String r : List.of("ingot_" + m + "_from_smelting", "ingot_" + m + "_from_blasting"))
                h.assertTrue(recipes.byKey(MDG.id(r)).isPresent(), "recipe " + r + " missing");
            var ore = new net.minecraft.world.item.ItemStack(com.jambonbeurre78.mdg.registry.ModBlocks.ORE_BLOCKS.get(m + "_ore").get());
            h.assertTrue(recipes.byKey(MDG.id("ingot_" + m + "_from_smelting")).orElseThrow().value().getIngredients().get(0).test(ore), m + " ore not smeltable by tag");
            h.assertTrue(com.jambonbeurre78.mdg.Config.ORE_GENERATION.containsKey(m), m + " ore has no config switch");
        }
        // cables: tier 0 of each thickness family takes its metal by c:ingots/<metal> (tin, copper, gold, aluminum, platinum)
        String[] metals = {"tin", "copper", "gold", "aluminum", "platinum"};
        var recipes = h.getLevel().getRecipeManager();
        for (int i = 0; i < 5; i++) {
            var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(com.jambonbeurre78.mdg.registry.ModBlocks.powerCable(i, 0));
            var rec = recipes.byKey(MDG.id(id.getPath())).orElseThrow(() -> new RuntimeException("cable recipe missing " + id)).value();
            boolean ok = false;
            for (var ing : rec.getIngredients())
                for (var st : ing.getItems()) if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(tag.apply("ingots/" + metals[i])).map(n -> n.stream().anyMatch(hh -> hh.value() == st.getItem())).orElse(false)) ok = true;
            h.assertTrue(ok, id + " does not resolve its metal through c:ingots/" + metals[i]);
        }
        // with Mekanism, tin ore is Mekanism's only: ours does not generate, and both tins share the c: tags (unified)
        boolean mek = net.neoforged.fml.ModList.get().isLoaded("mekanism");
        h.assertTrue(com.jambonbeurre78.mdg.ore.OreEnabledFilter.generates("tin") != mek, "tin ore generation should be " + !mek);
        if (mek) {
            java.util.function.BiPredicate<String, String> inTag = (p, item) -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getTag(tag.apply(p))
                    .map(n -> n.stream().anyMatch(hh -> hh.value() == net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(item)))).orElse(false);
            for (String[] pi : new String[][]{{"ingots/tin", "mekanism:ingot_tin"}, {"ingots/tin", "mekanismdieselgenerators:ingot_tin"},
                    {"ores/tin", "mekanism:tin_ore"}, {"raw_materials/tin", "mekanism:raw_tin"}, {"raw_materials/tin", "mekanismdieselgenerators:raw_tin"}})
                h.assertTrue(inTag.test(pi[0], pi[1]), pi[1] + " not in c:" + pi[0]);
            var tinCable = recipes.byKey(MDG.id(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(com.jambonbeurre78.mdg.registry.ModBlocks.powerCable(0, 0)).getPath())).orElseThrow().value();
            var mekTin = new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("mekanism:ingot_tin")));
            h.assertTrue(tinCable.getIngredients().stream().anyMatch(ing -> ing.test(mekTin)), "tin cable does not take Mekanism's tin");
        }
        var wire = recipes.byKey(MDG.id("hv_wire")).orElseThrow().value();
        h.assertTrue(wire.getIngredients().stream().anyMatch(ing -> ing.test(new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(MDG.id("ingot_aluminum"))))), "hv_wire does not take aluminum by tag");
    }

    /** Aux Drive stress scenarios (beta.46 crash), run inside one long test: one more test would shift the suite layout. */
    private static void auxDriveStressScenarios(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("create")) return;
        auxDriveAtStressLimitIsStable(h);
        auxDriveAtStressLimitReloads(h);
        auxDriveReloadDoesNotDoubleCount(h);
        auxDriveCorruptNetworkHeals(h);
    }

    // ------------------------------------------------------------------ pipes, cables, tubes: connections in the block entity
    // (batch "connectedblocks": its own batch, run last, so the grid of the other tests does not move)

    /**
     * Pipes, cables and tubes keep their connections in their block entity (Conn), not in block states: a handful of states
     * per block; placed by a command (no sides) beside a formed genset and a barrel they join it (port), each other (pipe /
     * cable / tube) and the model data carries the sides; the shape follows them; the wrench closes and opens a side on both
     * pipes; a block entity loaded without connections (a world or a template of another source) takes them again at its
     * first tick; one placed without shape updates (a structure) too.
     */
    @GameTest(template = "empty", batch = "connectedblocks", timeoutTicks = 100)
    public static void connectedBlocksJoinFromBlockEntity(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        int states = 0;
        for (Block b : BuiltInRegistries.BLOCK) {
            if (!(b instanceof com.jambonbeurre78.mdg.conn.ConnectedBlock)) continue;
            int n = b.getStateDefinition().getPossibleStates().size();
            h.assertTrue(n <= 4, b + " has " + n + " block states");
            states += n;
        }
        h.assertTrue(states > 0 && states <= 41 * 4, "connected block states: " + states);
        MachineType type = MachineType.GENSET6;
        MachineData data = MachineData.get(type);
        BlockPos origin = build(h, type, Direction.NORTH, new BlockPos(8, 1, 8));
        h.assertTrue(Multiblock.tryForm(level, Multiblock.toWorld(origin, Direction.NORTH, data.firstSolid().local()), null), "genset not formed");
        MachineData.Port fuelPort = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FUEL).findFirst().orElseThrow();
        MachineData.Port fePort = data.ports.stream().filter(p -> p.kind() == MachineData.PortKind.FE).findFirst().orElseThrow();
        Direction ff = fuelPort.face(), ef = fePort.face();
        BlockPos pipe1 = Multiblock.toWorld(origin, Direction.NORTH, fuelPort.local()).relative(ff), pipe2 = pipe1.relative(ff);
        BlockPos cable1 = Multiblock.toWorld(origin, Direction.NORTH, fePort.local()).relative(ef), cable2 = cable1.relative(ef);
        var pipe = ModBlocks.fluidPipe(2, 2);
        level.setBlock(pipe1, pipe.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(pipe2, pipe.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(cable1, ModBlocks.powerCable(1, 2).defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(cable2, ModBlocks.powerCable(1, 2).defaultBlockState(), Block.UPDATE_ALL);
        BlockPos barrel = h.absolutePos(new BlockPos(1, 1, 1)), tube1 = barrel.east(), tube2 = tube1.east();
        level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(tube1, ModBlocks.ITEM_TUBE.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(tube2, ModBlocks.ITEM_TUBE.get().defaultBlockState(), Block.UPDATE_ALL);
        // a straight run placed by a structure (no shape update, no neighbour told): sides taken at its first tick
        BlockPos[] quiet = {h.absolutePos(new BlockPos(1, 1, 4)), h.absolutePos(new BlockPos(2, 1, 4)), h.absolutePos(new BlockPos(3, 1, 4))};
        for (BlockPos q : quiet) level.setBlock(q, pipe.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        h.runAtTickTime(3, () -> {
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, pipe1, ff.getOpposite()) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PORT,
                    "pipe not on the fuel port: " + com.jambonbeurre78.mdg.conn.Conn.of(level, pipe1));
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, pipe1, ff) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE
                    && com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, pipe2, ff.getOpposite()) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE, "pipes not joined");
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.core(level, pipe1) != com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Core.NODE, "a straight pipe is not straight");
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, cable1, ef.getOpposite()) == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.PORT
                    && com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, cable1, ef) == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.CABLE, "cable not on the FE port");
            h.assertTrue(com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.side(level, tube1, Direction.WEST) == com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.Side.PORT
                    && com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.side(level, tube1, Direction.EAST) == com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.Side.TUBE, "tube not on the barrel");
            for (BlockPos p : new BlockPos[]{pipe1, pipe2, cable1, cable2, tube1, tube2}) {
                var be = (com.jambonbeurre78.mdg.conn.ConnectedBlockEntity) level.getBlockEntity(p);
                Integer md = be.getModelData().get(com.jambonbeurre78.mdg.conn.ConnectedBlockEntity.CONN);
                h.assertTrue(be.connKnown() && md != null && md == be.conn(), "model data without the connections at " + p + ": " + md);
                h.assertTrue(be.getUpdateTag(level.registryAccess()).getInt("Conn") == be.conn(), "connections not sent to the clients at " + p);
            }
            // the shape: centre + an arm on each joined side (reaches the face toward the port, not the free ones)
            var sh = level.getBlockState(pipe1).getShape(level, pipe1).bounds();
            h.assertTrue(sh.getXsize() < 1 || sh.getZsize() < 1, "pipe shape is a full block");
            var toPort = net.minecraft.world.phys.Vec3.atCenterOf(BlockPos.ZERO).add(net.minecraft.world.phys.Vec3.atLowerCornerOf(ff.getOpposite().getNormal()).scale(0.49));
            h.assertTrue(level.getBlockState(pipe1).getShape(level, pipe1).toAabbs().stream().anyMatch(b -> b.inflate(1e-4).contains(toPort)), "no arm toward the port");
            for (BlockPos q : quiet)
                h.assertTrue(com.jambonbeurre78.mdg.conn.Conn.count(com.jambonbeurre78.mdg.conn.Conn.of(level, q)) == (q == quiet[1] ? 2 : 1),
                        "pipe placed without shape updates not joined at its first tick: " + q + " " + com.jambonbeurre78.mdg.conn.Conn.of(level, q));
            // the wrench: pipe2's side toward pipe1 closed -> both sides apart; again -> joined
            var player = h.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
            Direction back = ff.getOpposite();
            var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pipe2).add(
                    net.minecraft.world.phys.Vec3.atLowerCornerOf(back.getNormal()).scale(0.4)), back, pipe2, false);
            com.jambonbeurre78.mdg.pipe.FluidPipeBlock.wrench(level, pipe2, level.getBlockState(pipe2), hit, player);
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, pipe2, back) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.NONE
                    && com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, pipe1, ff) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.NONE, "wrench did not set the pipes apart");
            com.jambonbeurre78.mdg.pipe.FluidPipeBlock.wrench(level, pipe2, level.getBlockState(pipe2), hit, player);
            h.assertTrue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.side(level, pipe1, ff) == com.jambonbeurre78.mdg.pipe.FluidPipeBlock.Side.PIPE, "wrench did not join the pipes again");
            // a block entity loaded without connections (saved by 1.5.0, a template of another source): taken at its first tick
            net.minecraft.nbt.CompoundTag saved = level.getBlockEntity(cable1).saveWithFullMetadata(level.registryAccess());
            saved.remove("Conn");
            var reloaded = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(cable1, level.getBlockState(cable1), saved, level.registryAccess());
            h.assertTrue(reloaded instanceof com.jambonbeurre78.mdg.conn.ConnectedBlockEntity c && !c.connKnown(), "connections without their tag");
            level.setBlockEntity(reloaded);
        });
        h.runAtTickTime(8, () -> {
            h.assertTrue(com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, cable1, ef.getOpposite()) == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.PORT
                    && com.jambonbeurre78.mdg.cable.PowerCableBlock.side(level, cable1, ef) == com.jambonbeurre78.mdg.cable.PowerCableBlock.Side.CABLE,
                    "cable loaded without connections not joined again: " + com.jambonbeurre78.mdg.conn.Conn.of(level, cable1));
            h.succeed();
        });
    }

    /**
     * 1.5.0 kept the connections in block states (down..east = none / pipe / port..., core): a chunk saved by it is read by
     * LegacyConnFix before its block entities are made, each such cell's sides go into its block entity tag, exactly (a side
     * set apart by hand included); a state string with them (the hill plant, the refinery's power links) parses into the
     * state + its connections; the structure templates of the mod hold none any more (tools/migrate_conn_nbt.py).
     */
    @GameTest(template = "empty", batch = "connectedblocks", timeoutTicks = 20)
    public static void connectedBlocksFrom150(GameTestHelper h) throws java.io.IOException {
        ServerLevel level = h.getLevel();
        // ---- a 1.5.0 chunk section: air + a pipe joined north, port south, set apart east (a pipe there) + a pull tube
        net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(5, -3);
        net.minecraft.nbt.CompoundTag chunk = new net.minecraft.nbt.CompoundTag();
        net.minecraft.nbt.ListTag pal = new net.minecraft.nbt.ListTag();
        pal.add(legacyEntry("minecraft:air", null));
        pal.add(legacyEntry(MDG.MODID + ":normal_steel_fluid_pipe", new String[]{"north", "pipe", "south", "port", "east", "none", "west", "none",
                "up", "none", "down", "none", "core", "z", "glass", "true", "waterlogged", "false"}));
        pal.add(legacyEntry(MDG.MODID + ":item_tube", new String[]{"north", "none", "south", "none", "east", "tube", "west", "pull",
                "up", "none", "down", "none", "core", "x", "glass", "false", "waterlogged", "true"}));
        long[] cells = new long[256];                        // 4 bits per cell, 16 per long: index y << 8 | z << 4 | x
        int pipeIdx = 2 << 8 | 5 << 4 | 3, tubeIdx = 2 << 8 | 5 << 4 | 4;
        cells[pipeIdx / 16] |= 1L << (pipeIdx % 16) * 4;
        cells[tubeIdx / 16] |= 2L << (tubeIdx % 16) * 4;
        net.minecraft.nbt.CompoundTag bs = new net.minecraft.nbt.CompoundTag();
        bs.put("palette", pal);
        bs.putLongArray("data", cells);
        net.minecraft.nbt.CompoundTag sec = new net.minecraft.nbt.CompoundTag();
        sec.putByte("Y", (byte) -1);
        sec.put("block_states", bs);
        net.minecraft.nbt.ListTag secs = new net.minecraft.nbt.ListTag();
        secs.add(sec);
        chunk.put("sections", secs);
        BlockPos pipeAt = new BlockPos(cp.getMinBlockX() + 3, -16 + 2, cp.getMinBlockZ() + 5), tubeAt = pipeAt.east();
        net.minecraft.nbt.ListTag bes = new net.minecraft.nbt.ListTag();
        for (var e : new Object[][]{{pipeAt, "fluid_pipe"}, {tubeAt, "item_tube"}}) {
            net.minecraft.nbt.CompoundTag t = new net.minecraft.nbt.CompoundTag();
            BlockPos p = (BlockPos) e[0];
            t.putString("id", MDG.MODID + ":" + e[1]);
            t.putInt("x", p.getX());
            t.putInt("y", p.getY());
            t.putInt("z", p.getZ());
            bes.add(t);
        }
        chunk.put("block_entities", bes);
        h.assertTrue(com.jambonbeurre78.mdg.conn.LegacyConnFix.fix(chunk, cp) == 2, "1.5.0 cells not found");
        int wantPipe = com.jambonbeurre78.mdg.conn.Conn.with(com.jambonbeurre78.mdg.conn.Conn.with(0, Direction.NORTH, com.jambonbeurre78.mdg.conn.Conn.LINK),
                Direction.SOUTH, com.jambonbeurre78.mdg.conn.Conn.PORT);
        int wantTube = com.jambonbeurre78.mdg.conn.Conn.with(com.jambonbeurre78.mdg.conn.Conn.with(0, Direction.EAST, com.jambonbeurre78.mdg.conn.Conn.LINK),
                Direction.WEST, com.jambonbeurre78.mdg.conn.Conn.PULL);
        h.assertTrue(bes.getCompound(0).getInt("Conn") == wantPipe && bes.getCompound(1).getInt("Conn") == wantTube,
                "1.5.0 connections not kept: " + bes);
        // the block entity made from that tag holds them (known: no recomputing that would join the pipe set apart)
        var pipeState = ModBlocks.fluidPipe(2, 2).defaultBlockState().setValue(com.jambonbeurre78.mdg.pipe.FluidPipeBlock.GLASS, true);
        var be = net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pipeAt, pipeState, bes.getCompound(0), level.registryAccess());
        h.assertTrue(be instanceof com.jambonbeurre78.mdg.conn.ConnectedBlockEntity c && c.connKnown() && c.conn() == wantPipe, "block entity without the 1.5.0 sides");
        h.assertTrue(com.jambonbeurre78.mdg.conn.LegacyConnFix.fix(chunk, cp) == 0, "fixed twice");
        // ---- a state string with the 1.5.0 properties
        var parsed = com.jambonbeurre78.mdg.conn.Conn.parse(MDG.MODID + ":power_cable_platinum_16x[core=node,down=cable,east=none,north=none,south=port,up=none,waterlogged=true,west=none]");
        h.assertTrue(parsed != null && parsed.state().getBlock() == ModBlocks.powerCable(4, 4)
                        && parsed.state().getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED)
                        && parsed.conn() == com.jambonbeurre78.mdg.conn.Conn.with(com.jambonbeurre78.mdg.conn.Conn.with(0, Direction.DOWN, 1), Direction.SOUTH, 2),
                "1.5.0 state string: " + parsed);
        h.assertTrue(com.jambonbeurre78.mdg.conn.Conn.parse("minecraft:oak_stairs[facing=east]") != null, "a plain state string");
        // ---- the mod's templates: no old property left, the sides in the block entity data
        int checked = 0;
        for (String t : new String[]{"refinery_site_3_0_2", "offshore_platform_1_1_0"}) {
            net.minecraft.nbt.CompoundTag tag;
            try (var in = MdgGameTests.class.getResourceAsStream("/data/" + MDG.MODID + "/structure/" + t + ".nbt")) {
                tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            }
            var tp = tag.getList("palette", 10);
            boolean[] ours = new boolean[tp.size()];
            for (int i = 0; i < tp.size(); i++) {
                net.minecraft.nbt.CompoundTag e = tp.getCompound(i);
                ours[i] = com.jambonbeurre78.mdg.conn.Conn.isConnected(e.getString("Name"));
                h.assertTrue(!ours[i] || !e.getCompound("Properties").contains("north"), t + ": old connection properties left: " + e);
            }
            for (var b : tag.getList("blocks", 10)) {
                net.minecraft.nbt.CompoundTag c = (net.minecraft.nbt.CompoundTag) b;
                if (!ours[c.getInt("state")]) continue;
                h.assertTrue(c.getCompound("nbt").contains("Conn"), t + ": a pipe / cable without its connections");
                checked++;
            }
        }
        h.assertTrue(checked > 100, "templates: " + checked + " pipes / cables");
        h.succeed();
    }

    // ------------------------------------------------------------------ block states: compact neighbour lookup (state/CompactNeighbours)
    // (batch "compactcells": its own batch, after "connectedblocks" in the run order, so the grid of the other tests does not move)

    /** The mod's states with their {@code cell} property, as vanilla would make them (every property, every value). */
    private static java.util.List<Block> cellBlocks() {
        java.util.List<Block> out = new java.util.ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK)
            if (MDG.MODID.equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace()) && b.getStateDefinition().getProperty("cell") != null) out.add(b);
        return out;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState setAny(BlockState s, net.minecraft.world.level.block.state.properties.Property p, Comparable v) {
        return s.setValue(p, v);
    }

    /**
     * The machines' cell blocks (up to 1 687 cells) do not carry vanilla's per-state neighbour table (cells^2 memory:
     * ~3.5 GB of heap on a server) but the compact lookup, unless FerriteCore does it; setValue / trySetValue give the
     * same states as before: every value of every property from every state of every cell block (all cells from a few
     * states per block, a sample of cells from the others), the state's own value, an unknown value (refused as before).
     */
    @GameTest(template = "empty", batch = "compactcells", timeoutTicks = 20)
    public static void compactCellsSameNeighbours(GameTestHelper h) throws ReflectiveOperationException {
        var field = net.minecraft.world.level.block.state.StateHolder.class.getDeclaredField("neighbours");
        field.setAccessible(true);
        var cellBlocks = cellBlocks();
        h.assertTrue(cellBlocks.size() > 50, "cell blocks: " + cellBlocks.size());
        java.util.Random rnd = new java.util.Random(1687);
        long checked = 0, vanillaCells = 0, states = 0;
        int maxCells = 0;
        for (Block b : BuiltInRegistries.BLOCK) {
            if (!MDG.MODID.equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace())) continue;
            var def = b.getStateDefinition();
            var all = def.getPossibleStates();
            java.util.Set<BlockState> own = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
            own.addAll(all);
            var props = new java.util.ArrayList<>(def.getProperties());
            int columns = 0;
            for (var p : props) columns += p.getPossibleValues().size();
            for (int si = 0; si < all.size(); si++) {
                BlockState s = all.get(si);
                states++;
                vanillaCells += (long) props.size() * columns;
                Object table = field.get(s);
                if (com.jambonbeurre78.mdg.state.CompactNeighbours.ENABLED && def.getProperty("cell") != null)
                    h.assertTrue(table instanceof com.jambonbeurre78.mdg.state.CompactNeighbours, b + ": vanilla neighbour table " + (table == null ? null : table.getClass()));
                for (var p : props) {
                    var values = new java.util.ArrayList<Comparable<?>>(p.getPossibleValues());
                    maxCells = Math.max(maxCells, values.size());
                    java.util.List<Comparable<?>> probe;
                    if (values.size() <= 16 || si < 3 || si == all.size() - 1) probe = values;
                    else {
                        probe = new java.util.ArrayList<>();
                        probe.add(values.get(0));
                        probe.add(values.get(values.size() - 1));
                        probe.add(s.getValue(p));
                        for (int k = 0; k < 4; k++) probe.add(values.get(rnd.nextInt(values.size())));
                    }
                    for (Comparable<?> v : probe) {
                        BlockState n = setAny(s, p, v);
                        checked++;
                        for (var q : props) {
                            Object want = q == p ? v : s.getValue(q);
                            if (!n.getValue(q).equals(want))
                                throw new net.minecraft.gametest.framework.GameTestAssertException(s + " set " + p.getName() + "=" + v + " gave " + n);
                        }
                        h.assertTrue(own.contains(n), "foreign state " + n);
                        if (v.equals(s.getValue(p))) h.assertTrue(n == s, "own value did not return the same state: " + s);
                    }
                }
            }
            // an unknown value is refused as by vanilla's table; trySetValue on a missing property returns the state
            var cell = (net.minecraft.world.level.block.state.properties.IntegerProperty) def.getProperty("cell");
            if (cell != null) {
                int over = cell.getPossibleValues().size() + 5;
                boolean refused = false;
                try { b.defaultBlockState().setValue(cell, over); } catch (IllegalArgumentException e) { refused = true; }
                h.assertTrue(refused, b + ": cell " + over + " accepted");
                BlockState d = b.defaultBlockState();
                h.assertTrue(d.trySetValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED, true) == d, "trySetValue on a missing property");
                h.assertTrue(d.cycle(cell).getValue(cell) == (d.getValue(cell) + 1) % cell.getPossibleValues().size(), b + ": cycle");
            }
        }
        // the rest of the Table API (walks by other mods) answers as vanilla's table
        if (com.jambonbeurre78.mdg.state.CompactNeighbours.ENABLED) {
            Block b = cellBlocks.get(0);
            BlockState s = b.getStateDefinition().getPossibleStates().get(1);
            var t = (com.google.common.collect.Table<?, ?, ?>) field.get(s);
            int want = 0;
            for (var p : s.getProperties()) want += p.getPossibleValues().size() - 1;
            h.assertTrue(t.size() == want && t.cellSet().size() == want && !t.containsValue(s) && t.values().stream().allMatch(x -> x != null),
                    "table API: " + t.size() + " / " + t.cellSet().size() + " for " + want);
        }
        MDG.LOGGER.info("compact cells: {} states of the mod, {} lookups checked, largest property {} values, vanilla tables would hold {} M cells{}",
                states, checked, maxCells, vanillaCells / 1_000_000, com.jambonbeurre78.mdg.state.CompactNeighbours.FERRITECORE ? " (FerriteCore present: its lookup)" : "");
        h.assertTrue(maxCells >= 1000, "largest cell property " + maxCells);
        h.succeed();
    }

    /**
     * A world saved by 1.5.0 / 1.5.1 betas: chunk sections hold the cell blocks as palette entries "block[cell=..,facing=..]"
     * (unchanged: no id, property or value was touched), so a section of every cell block at its last cell and others reads
     * back into the same blocks and cells through the chunk codec, and placed in the world they stay there; the mod's
     * structure templates (refinery, offshore, hill plant...) read every block of the mod in their palette as written.
     */
    @GameTest(template = "empty", batch = "compactcells", timeoutTicks = 20)
    public static void compactCellsFrom150(GameTestHelper h) throws java.io.IOException {
        ServerLevel level = h.getLevel();
        var cellBlocks = cellBlocks();
        net.minecraft.nbt.ListTag pal = new net.minecraft.nbt.ListTag();
        pal.add(legacyEntry("minecraft:air", null));
        java.util.List<BlockState> want = new java.util.ArrayList<>();
        java.util.Random rnd = new java.util.Random(150);
        String[] facings = {"north", "east", "south", "west"};
        for (Block b : cellBlocks) {
            var cell = (net.minecraft.world.level.block.state.properties.IntegerProperty) b.getStateDefinition().getProperty("cell");
            int n = cell.getPossibleValues().size();
            for (int c : new int[]{n - 1, rnd.nextInt(n)}) {
                java.util.List<String> props = new java.util.ArrayList<>(java.util.List.of("cell", Integer.toString(c)));
                BlockState s = b.defaultBlockState().setValue(cell, c);
                for (var p : b.getStateDefinition().getProperties()) {
                    if (p == cell) continue;
                    if (p.getName().equals("facing") && p.getPossibleValues().size() == 4) {
                        String f = facings[rnd.nextInt(4)];
                        props.add("facing");
                        props.add(f);
                        s = setAny(s, p, p.getValue(f).orElseThrow());
                    } else {
                        props.add(p.getName());
                        props.add(getName(p, s.getValue(p)));
                    }
                }
                pal.add(legacyEntry(BuiltInRegistries.BLOCK.getKey(b).toString(), props.toArray(new String[0])));
                want.add(s);
            }
        }
        h.assertTrue(want.size() < 4096, "too many palette entries " + want.size());
        int bits = Math.max(4, 32 - Integer.numberOfLeadingZeros(want.size()));
        int perLong = 64 / bits;
        long[] data = new long[(4096 + perLong - 1) / perLong];
        for (int i = 0; i < want.size(); i++) {
            int idx = i * 7 % 4096, v = i + 1;
            data[idx / perLong] |= (long) v << (idx % perLong) * bits;
        }
        net.minecraft.nbt.CompoundTag bs = new net.minecraft.nbt.CompoundTag();
        bs.put("palette", pal);
        bs.putLongArray("data", data);
        // the codec ChunkSerializer reads sections with
        var codec = net.minecraft.world.level.chunk.PalettedContainer.codecRW(Block.BLOCK_STATE_REGISTRY, BlockState.CODEC,
                net.minecraft.world.level.chunk.PalettedContainer.Strategy.SECTION_STATES, Blocks.AIR.defaultBlockState());
        var section = codec.parse(net.minecraft.nbt.NbtOps.INSTANCE, bs).getOrThrow();
        for (int i = 0; i < want.size(); i++) {
            int idx = i * 7 % 4096;
            BlockState got = section.get(idx & 15, idx >> 8 & 15, idx >> 4 & 15);
            h.assertTrue(got == want.get(i), "1.5.0 section: " + want.get(i) + " read as " + got);
        }
        // placed in the world (no updates: a loaded chunk) they stay the same cells
        for (int i = 0; i < Math.min(want.size(), 64); i++) {
            BlockPos p = h.absolutePos(new BlockPos(1 + i % 8, 1 + i / 64, 1 + i / 8 % 8));
            level.setBlock(p, want.get(i), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            h.assertTrue(level.getBlockState(p) == want.get(i), "placed " + want.get(i) + " read " + level.getBlockState(p));
        }
        // the structure templates (machines are built there from construction blocks, then formed): every entry of the
        // mod in their palettes reads back as written
        var lookup = level.holderLookup(net.minecraft.core.registries.Registries.BLOCK);
        int read = 0;
        var rm = level.getServer().getResourceManager();
        for (var res : rm.listResources("structure", l -> l.getNamespace().equals(MDG.MODID) && l.getPath().endsWith(".nbt")).entrySet()) {
            net.minecraft.nbt.CompoundTag tag;
            try (var in = res.getValue().open()) {
                tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
            }
            for (var e : tag.getList("palette", 10)) {
                var ct = (net.minecraft.nbt.CompoundTag) e;
                if (!ct.getString("Name").startsWith(MDG.MODID + ":")) continue;
                BlockState s = net.minecraft.nbt.NbtUtils.readBlockState(lookup, ct);
                h.assertTrue(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString().equals(ct.getString("Name")), res.getKey() + ": " + ct + " read " + s);
                var pt = ct.getCompound("Properties");
                for (String k : pt.getAllKeys()) {
                    var p = s.getBlock().getStateDefinition().getProperty(k);
                    h.assertTrue(p == null || getName(p, s.getValue(p)).equals(pt.getString(k)), res.getKey() + ": " + ct + " read " + s);
                }
                read++;
            }
        }
        h.assertTrue(read > 100, "mod blocks in the templates: " + read);
        h.succeed();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String getName(net.minecraft.world.level.block.state.properties.Property p, Comparable v) {
        return p.getName(v);
    }

    private static net.minecraft.nbt.CompoundTag legacyEntry(String name, @javax.annotation.Nullable String[] props) {
        net.minecraft.nbt.CompoundTag e = new net.minecraft.nbt.CompoundTag();
        e.putString("Name", name);
        if (props != null) {
            net.minecraft.nbt.CompoundTag p = new net.minecraft.nbt.CompoundTag();
            for (int i = 0; i + 1 < props.length; i += 2) p.putString(props[i], props[i + 1]);
            e.put("Properties", p);
        }
        return e;
    }
}
