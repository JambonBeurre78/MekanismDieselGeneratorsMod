package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.machines.FuelMachineBlock;
import com.jambonbeurre78.mdg.machines.FuelMachineBlockEntity;
import com.jambonbeurre78.mdg.machines.FuelSpec;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * /mdg demo refinery_full: a whole refinery north-east of the player, piped and wired, powered by two V16 gensets that burn
 * the refinery's own diesel. Pumpjacks on a desert patch -> separator -> furnace -> distillation column; the residue to the
 * vacuum column (its gas drawn off by the vacuum pump), vacuum residue to the coker, vacuum gas oil to the FCC; naphtha to
 * the reformer and the blending unit, the reformer's hydrogen through the recycle compressor (5 MW motor) to the
 * hydrotreater with the gas oils; its sour gas to the Claus unit; every spare gas to the furnace burners and the flare;
 * kerosene, heavy fuel, gasoline and sludge into storage tanks, diesel into the day tank that feeds the V16s. Our fluid
 * pipes are routed automatically, never touching another stream (pipes side by side join into one network); Mekanism
 * cables run from the V16s to every machine on energy and every motor. Needs Create and Mekanism.
 */
public final class RefineryFullDemo {
    private final ServerLevel level;
    private final int px, y, pz;
    private final Direction facing = Direction.SOUTH;
    /** Pipe / reserved cell -> stream; -1 = an unused port's cell (no pipe may stand there). */
    private final Map<BlockPos, Integer> owner = new HashMap<>();
    private final Map<String, Integer> streams = new LinkedHashMap<>();
    private final List<List<BlockPos>> consumers = new ArrayList<>();
    private final Set<BlockPos> cables = new HashSet<>();
    private final List<BlockPos> cableRoots = new ArrayList<>();
    private int minX, maxX, minZ, maxZ;
    private int failed;
    private final List<BlockPos> underSlots = new ArrayList<>();
    /** Motors standing under a machine: their cable comes to the cell under them. */
    private final Map<List<BlockPos>, BlockPos> underGoal = new HashMap<>();
    /** Owner of a cell kept for a cable (no pipe there). */
    private static final int CABLE_SLOT = -3;
    private int lastExpanded;

    private RefineryFullDemo(ServerLevel level, BlockPos p) {
        this.level = level;
        this.px = p.getX();
        this.y = p.getY();
        this.pz = p.getZ();
        minX = px - 4;
        maxX = px + 104;
        minZ = pz - 82;
        maxZ = pz + 2;
    }

    /** Builds it; returns the number of connections that could not be routed (0 = all piped). */
    public static int build(ServerLevel level, BlockPos p) {
        RefineryFullDemo d = new RefineryFullDemo(level, p);
        d.run();
        return d.failed;
    }

    // ------------------------------------------------------------------ layout

    private record Unit(MachineType type, BlockPos origin) {
        BlockPos port(int i) {
            MachineData.Port p = MachineData.get(type).ports.get(i);
            return Multiblock.toWorld(origin, Direction.SOUTH, p.local()).relative(Multiblock.toWorld(Direction.SOUTH, p.face()));
        }
    }

    private static int width(MachineType t) {
        int w = 0;
        for (MachineData.Cell c : MachineData.get(t).cells) w = Math.max(w, c.local().getX() + 1);
        return w;
    }

    /** A multiblock with its front (south) at z = front, its west side at x0, raised by `raise`. */
    private Unit unit(MachineType t, int x0, int front, int raise) {
        BlockPos origin = new BlockPos(x0 + width(t) - 1, y + raise, front);
        MachineData data = MachineData.get(t);
        for (MachineData.Cell c : data.cells)
            level.setBlock(Multiblock.toWorld(origin, facing, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        Multiblock.formAt(level, t, origin, facing, null);
        boolean under = t.shaftInput() && t.driveSide() == Direction.DOWN;
        if (under) {
            // the motor stands in a pit under the machine, a cable under it
            for (MachineData.Cell c : data.cells) {
                if (c.symbol() != Multiblock.DRIVE_END) continue;
                BlockPos dr = Multiblock.toWorld(origin, facing, c.local());
                for (int k = 1; k <= 4; k++) level.setBlock(dr.below(k), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                underSlots.add(dr.below(4));
            }
        }
        List<List<BlockPos>> mot = RefineryUnitsDemo.motors(level, t, origin, facing);
        if (under) {
            for (int k = 0; k < mot.size() && k < underSlots.size(); k++) {
                BlockPos slot = underSlots.get(underSlots.size() - mot.size() + k);
                owner.put(slot, CABLE_SLOT);
                underGoal.put(mot.get(k), slot);
            }
        }
        consumers.addAll(mot);
        Unit u = new Unit(t, origin);
        // every port's cell is kept clear (an unused one: no pipe there, it would join its stream)
        for (int i = 0; i < data.ports.size(); i++) owner.putIfAbsent(u.port(i), -1);
        var ru = com.jambonbeurre78.mdg.process.RefineryUnit.of(t);
        if (ru != null && ru.fe() > 0) {
            // its cable comes to the front of the control panel: that cell is kept for it
            BlockPos ctrl = Multiblock.toWorld(origin, facing, data.controller);
            consumers.add(List.of(ctrl));
            owner.put(ctrl.relative(facing), CABLE_SLOT);
        }
        return u;
    }

    private void run() {
        // site: cleared, a stone floor, desert under the pumpjacks
        for (int x = minX - 2; x <= maxX + 2; x += 8)
            for (int z = minZ - 2; z <= maxZ + 2; z += 8) {
                BlockPos a = new BlockPos(x, y, z);
                for (BlockPos q : BlockPos.betweenClosed(a, a.offset(7, 30, 7))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (BlockPos q : BlockPos.betweenClosed(a.below(), a.offset(7, -1, 7)))
                    level.setBlock(q, Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        run("fill %d %d %d %d %d %d minecraft:sand", px - 1, y - 1, pz - 13, px + 22, y - 1, pz - 6);
        run("fillbiome %d %d %d %d %d %d minecraft:desert", px - 1, y - 4, pz - 13, px + 22, y + 12, pz - 6);

        // row 1: crude to hot crude, the columns, the vacuum pump and the flare
        int f1 = pz - 8;
        List<BlockPos> jackOut = new ArrayList<>();
        for (int k = 0; k < 4; k++) jackOut.addAll(pumpjack(px + 6 * k + 1, f1 - 1));
        Unit sep = unit(MachineType.SEPARATOR, px + 28, f1, 0);
        Unit fur = unit(MachineType.FURNACE, px + 38, f1, 0);
        Unit col = unit(MachineType.COLUMN, px + 50, f1, 0);
        Unit vac = unit(MachineType.VACUUM_COLUMN, px + 62, f1, 0);
        Unit vpu = unit(MachineType.VACUUM_PUMP, px + 74, f1, 0);
        Unit fla = unit(MachineType.FLARE, px + 84, f1, 0);
        // row 2: conversion units
        int f2 = pz - 30;
        Unit ref = unit(MachineType.REFORMER, px, f2, 0);
        Unit rcp = unit(MachineType.RECYCLE_COMPRESSOR, px + 12, f2, 0);
        Unit hyd = unit(MachineType.HYDROTREATER, px + 24, f2, 0);
        Unit cla = unit(MachineType.CLAUS, px + 35, f2, 0);
        Unit fcc = unit(MachineType.FCC, px + 48, f2, 0);
        Unit cok = unit(MachineType.COKER, px + 63, f2, 0);
        Unit ble = unit(MachineType.BLENDING, px + 76, f2, 0);
        // row 3: product tanks, the diesel day tank and the two V16s
        int f3 = pz - 58;
        // every 10 blocks: the tanks are 7 wide with a port in the middle of each side, so one tank's outlet and the next
        // one's inlet must not stand side by side (their pipes would join into one network)
        Unit tKero = unit(MachineType.STORAGE_TANK, px, f3, 0);
        Unit tHeavy = unit(MachineType.STORAGE_TANK, px + 10, f3, 0);
        Unit tGaso = unit(MachineType.STORAGE_TANK, px + 20, f3, 0);
        Unit tSludge = unit(MachineType.STORAGE_TANK, px + 30, f3, 0);
        Unit tDiesel = unit(MachineType.STORAGE_TANK, px + 40, f3, 0);
        Unit v16a = genset(px + 50, f3);
        Unit v16b = genset(px + 62, f3);
        // shaft pumps on the long transfers (each on its W22): crude, gasoline to its tank, diesel to the V16s
        BlockPos[] pCrude = pump(px + 22, pz - 3);
        BlockPos[] pGaso = pump(px + 19, f3 + 3);
        BlockPos[] pDiesel = pump(px + 43, f3 + 3);
        // item outputs into chests
        chest(cok.port(2));
        chest(cla.port(1));

        // the streams (outputs first: a stream is grown from its first end)
        stream("crude_suction", jackOut, List.of(pCrude[0]));
        stream("crude", List.of(pCrude[1]), List.of(sep.port(0)));
        stream("desalted", List.of(sep.port(1)), List.of(fur.port(0)));
        stream("sludge", List.of(sep.port(2)), List.of(tSludge.port(0)));
        stream("hot_crude", List.of(fur.port(2)), List.of(col.port(0)));
        stream("residue", List.of(col.port(1)), List.of(vac.port(0)));
        stream("naphtha", List.of(col.port(2)), List.of(ref.port(0), ble.port(1)));
        stream("kerosene", List.of(col.port(3)), List.of(tKero.port(0)));
        stream("diesel", List.of(col.port(4), hyd.port(2)), List.of(tDiesel.port(0)));
        stream("gas_oil", List.of(col.port(5), vac.port(2), cok.port(1)), List.of(hyd.port(0)));
        stream("heavy_fuel", List.of(col.port(6), vac.port(4)), List.of(tHeavy.port(0)));
        stream("vacuum_gas", List.of(vac.port(5)), List.of(vpu.port(0)));
        stream("fuel_gas", List.of(col.port(7), vpu.port(1), cla.port(2), fcc.port(2)), List.of(fur.port(1), fla.port(0)));
        stream("vacuum_residue", List.of(vac.port(1)), List.of(cok.port(0)));
        stream("vgo", List.of(vac.port(3)), List.of(fcc.port(0)));
        stream("reformate", List.of(ref.port(1)), List.of(ble.port(0)));
        stream("hydrogen", List.of(ref.port(2)), List.of(rcp.port(0)));
        stream("compressed_h2", List.of(rcp.port(1)), List.of(hyd.port(1)));
        stream("sour_gas", List.of(hyd.port(3)), List.of(cla.port(0)));
        stream("gasoline", List.of(fcc.port(1), ble.port(2)), List.of(pGaso[0]));
        stream("gasoline_out", List.of(pGaso[1]), List.of(tGaso.port(0)));
        stream("diesel_suction", List.of(tDiesel.port(1)), List.of(pDiesel[0]));
        stream("day_tank", List.of(pDiesel[1]), List.of(fuelPort(v16a), fuelPort(v16b)));

        routeAll();

        // power: from the V16s' FE ports to every machine on energy and every motor
        wire();

        // first fill and start: the chain then feeds the V16s itself
        for (int x = px; x <= px + 100; x += 40)
            for (int z = pz - 70; z <= pz; z += 35) run("execute positioned %d %d %d run mdg fuel", x, y, z);
        for (Unit v : List.of(v16a, v16b)) {
            if (level.getBlockEntity(Multiblock.toWorld(v.origin, facing, MachineData.get(MachineType.GENSET).controller)) instanceof GensetControllerBlockEntity g) {
                g.clearFuelUnless(com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get());   // the refinery's own diesel
                g.fuelPort.fill(new net.neoforged.neoforge.fluids.FluidStack(com.jambonbeurre78.mdg.registry.ModFluids.DIESEL.source().get(), 1_000_000),
                        net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                g.fillStarter();
            }
            BlockPos c = Multiblock.toWorld(v.origin, facing, MachineData.get(MachineType.GENSET).controller);
            run("execute positioned %d %d %d run mdg start 3", c.getX(), c.getY(), c.getZ());
        }
    }

    // ------------------------------------------------------------------ pumpjacks, V16s, chests

    /** A pumpjack whose bottom middle block is at (x, y, z), front south, with upgrades; returns its output port cells. */
    private List<BlockPos> pumpjack(int x, int z) {
        FuelMachineBlock block = (FuelMachineBlock) BuiltInRegistries.BLOCK.get(com.jambonbeurre78.mdg.MDG.id("oil_pumpjack"));
        BlockPos main = new BlockPos(x, y, z);
        BlockState st = block.defaultBlockState().setValue(FuelMachineBlock.FACING, facing);
        level.setBlock(main, st, Block.UPDATE_ALL);
        block.setPlacedBy(level, main, st, null, new ItemStack(block));
        List<BlockPos> outs = new ArrayList<>();
        List<BlockPos> cells = new ArrayList<>();
        for (int i = 0; i < block.cells().size(); i++) cells.add(block.cellPos(main, facing, i));
        consumers.add(cells);
        if (level.getBlockEntity(main) instanceof FuelMachineBlockEntity be) {
            be.upgradeHandler().setStackInSlot(0, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("mekanism:upgrade_speed")), 6));
            be.upgradeHandler().setStackInSlot(1, new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("mekanism:upgrade_energy")), 8));
            for (int i = 0; i < be.spec.ports().size(); i++) {
                FuelSpec.Port p = be.spec.ports().get(i);
                BlockPos cell = Multiblock.toWorld(main, facing, p.cell()).relative(Multiblock.toWorld(facing, p.face()));
                if (be.mode(i) >= 0 && outs.isEmpty()) outs.add(cell);       // one crude outlet per pumpjack
                else owner.putIfAbsent(cell, be.mode(i) == FuelMachineBlockEntity.MODE_IN ? CABLE_SLOT : -1);   // its input ports take the cable
            }
        }
        return outs;
    }

    private Unit genset(int x0, int front) {
        MachineType t = MachineType.GENSET;
        BlockPos origin = new BlockPos(x0 + width(t) - 1, y, front);
        MachineData data = MachineData.get(t);
        for (MachineData.Cell c : data.cells)
            level.setBlock(Multiblock.toWorld(origin, facing, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        Multiblock.formAt(level, t, origin, facing, null);
        BlockPos out = Multiblock.toWorld(origin, facing, data.outlet);
        level.setBlock(out.above(), ModBlocks.EXHAUST_STACK.get().defaultBlockState(), Block.UPDATE_ALL);
        Unit u = new Unit(t, origin);
        for (int i = 0; i < data.ports.size(); i++) {
            BlockPos c = u.port(i);
            if (data.ports.get(i).kind() == MachineData.PortKind.FE) cableRoots.add(c);
            else owner.putIfAbsent(c, -1);
        }
        return u;
    }

    /** A shaft pump (3 x 3 x 2, shaft south) with its W22 behind it; returns its inlet and outlet cells. */
    private BlockPos[] pump(int x0, int z0) {
        BlockPos o = new BlockPos(x0, y, z0);
        AuxDriveBlock drive = CreateCompat.SHAFT_PUMP.get();
        drive.build(level, o, Direction.SOUTH, drive.defaultBlockState().setValue(AuxDriveBlock.FACING, Direction.SOUTH));
        BlockPos d = AuxMachine.cellPos(o, AuxMachine.DRIVE, Direction.SOUTH);
        SmallMotorBlock m = CreateCompat.SMALL_MOTOR_3.get();
        BlockPos at = d.south();
        BlockState st = m.defaultBlockState().setValue(SmallMotorBlock.FACING, Direction.NORTH);
        level.setBlock(at, st, Block.UPDATE_ALL);
        m.setPlacedBy(level, at, st, null, new ItemStack(m));
        consumers.add(List.of(at, at.south(), at.south(2)));
        BlockPos in = AuxMachine.cellPos(o, AuxMachine.cell(1, 1, 0), Direction.SOUTH).north();
        BlockPos out = AuxMachine.cellPos(o, AuxMachine.cell(2, 2, 0), Direction.SOUTH).east();
        return new BlockPos[]{in, out};
    }

    private BlockPos fuelPort(Unit genset) {
        MachineData data = MachineData.get(MachineType.GENSET);
        for (int i = 0; i < data.ports.size(); i++)
            if (data.ports.get(i).kind() == MachineData.PortKind.FUEL) return genset.port(i);
        throw new IllegalStateException("no fuel port");
    }

    private void chest(BlockPos at) {
        level.setBlock(at, Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);
        owner.put(at, -2);
    }

    // ------------------------------------------------------------------ pipe routing

    private record Stream(String name, int id, List<BlockPos> ends) {}

    private final List<Stream> pending = new ArrayList<>();

    /** A stream to pipe: every end is reserved at once (routed later, so no earlier pipe runs past its ports). */
    private void stream(String name, List<BlockPos> from, List<BlockPos> to) {
        int id = streams.computeIfAbsent(name, k -> streams.size() + 1);
        List<BlockPos> ends = new ArrayList<>(from);
        ends.addAll(to);
        for (BlockPos e : ends) owner.put(e, id);
        pending.add(new Stream(name, id, ends));
    }

    /**
     * Routes the streams, the shortest first (they have the least room to go round); each one grows from its first end to
     * every other one. If some cannot be routed, everything is pulled up and routed again with those first (a few tries).
     */
    private void routeAll() {
        pending.sort((a, b) -> Integer.compare(span(a.ends), span(b.ends)));
        List<Stream> order = new ArrayList<>(pending);
        for (int attempt = 0; attempt < 6; attempt++) {
            List<Stream> bad = new ArrayList<>();
            Map<Stream, List<BlockPos>> laid = new HashMap<>();
            for (Stream st : order) {
                List<BlockPos> cells = new ArrayList<>();
                Set<BlockPos> tree = new HashSet<>();
                tree.add(st.ends.get(0));
                boolean ok = true;
                for (int i = 1; i < st.ends.size(); i++) {
                    List<BlockPos> path = route(tree, Set.of(st.ends.get(i)), st.id, false);
                    if (path == null) {
                        ok = false;
                        continue;
                    }
                    for (BlockPos q : path) {
                        tree.add(q);
                        if (!st.ends.contains(q)) {
                            owner.put(q, st.id);
                            cells.add(q);
                        }
                    }
                }
                laid.put(st, cells);
                if (!ok) bad.add(st);
            }
            if (bad.isEmpty() || attempt == 5) {
                for (Stream st : order) {
                    for (BlockPos e : st.ends) place(e);
                    for (BlockPos q : laid.get(st)) place(q);
                }
                failed += bad.size();
                for (Stream st : bad) com.jambonbeurre78.mdg.MDG.LOGGER.warn("refinery demo: could not route {}", st.name);
                return;
            }
            // pull it all up and try again, the failed streams first
            for (List<BlockPos> cells : laid.values()) for (BlockPos q : cells) owner.remove(q);
            List<Stream> next = new ArrayList<>(bad);
            for (Stream st : order) if (!bad.contains(st)) next.add(st);
            order = next;
        }
    }

    private String around(BlockPos c, int id) {
        StringBuilder b = new StringBuilder();
        for (Direction d : Direction.values()) {
            BlockPos q = c.relative(d);
            b.append(d.getName().charAt(0)).append('=').append(free(q, id, false, Set.of()) ? "ok" : owner.get(q) + ":" + level.getBlockState(q).getBlock().getDescriptionId().replace("block.", "")).append(' ');
        }
        return b.toString();
    }

    private static int span(List<BlockPos> ends) {
        int s = 0;
        for (BlockPos e : ends) s = Math.max(s, e.distManhattan(ends.get(0)));
        return s;
    }

    private void place(BlockPos q) {
        var pipe = ModBlocks.fluidPipe(2, 2);
        level.setBlock(q, pipe.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(q, Block.updateFromNeighbourShapes(level.getBlockState(q), level, q), Block.UPDATE_ALL);
        for (Direction d : Direction.values()) {
            BlockPos n = q.relative(d);
            if (level.getBlockState(n).getBlock() instanceof com.jambonbeurre78.mdg.pipe.FluidPipeBlock)
                level.setBlock(n, Block.updateFromNeighbourShapes(level.getBlockState(n), level, n), Block.UPDATE_ALL);
        }
    }

    private boolean inBox(BlockPos q) {
        return q.getX() >= minX && q.getX() <= maxX && q.getZ() >= minZ && q.getZ() <= maxZ && q.getY() >= y && q.getY() <= y + 28;
    }

    /** Ground a cable may be laid through (under the floor, to the motors standing in their pits). */
    private boolean ground(BlockPos q) {
        if (q.getX() < minX || q.getX() > maxX || q.getZ() < minZ || q.getZ() > maxZ || q.getY() < y - 4 || q.getY() >= y) return false;
        // whatever the world has under the site (andesite, deepslate, gravel, ores...): the cable is laid through it, but not
        // through a machine, a pipe or a fluid
        BlockState st = level.getBlockState(q);
        return st.isAir() || st.getFluidState().isEmpty() && !st.hasBlockEntity();
    }

    /** Whether stream `id` (or the cables, id 0) may use cell q. */
    private boolean free(BlockPos q, int id, boolean cable, Set<BlockPos> goals) {
        if (goals.contains(q)) return true;
        if (cable && q.getY() < y) return ground(q) && !cables.contains(q) && !owner.containsKey(q);
        if (!inBox(q)) return false;
        Integer o = owner.get(q);
        if (o != null && (cable || o != id)) return false;
        if (cables.contains(q)) return false;
        if (o == null && !level.getBlockState(q).isAir()) return false;
        if (cable) return true;
        // a pipe beside another stream's pipe (or its port end) would join it
        for (Direction d : Direction.values()) {
            Integer on = owner.get(q.relative(d));
            if (on != null && on > 0 && on != id) return false;
        }
        return true;
    }

    /** Shortest path (few turns, kept low) from any cell of `from` to one of `goals`; null if none. */
    private List<BlockPos> route(Set<BlockPos> from, Set<BlockPos> goals, int id, boolean cable) {
        record Node(BlockPos pos, int cost) {}
        Map<BlockPos, Integer> best = new HashMap<>();
        Map<BlockPos, BlockPos> prev = new HashMap<>();
        Map<BlockPos, Direction> dirOf = new HashMap<>();
        PriorityQueue<Node> pq = new PriorityQueue<>((a, b) -> Integer.compare(a.cost, b.cost));
        for (BlockPos s : from) {
            best.put(s, 0);
            pq.add(new Node(s, 0));
        }
        int expanded = 0;
        while (!pq.isEmpty()) {
            Node n = pq.poll();
            if (best.getOrDefault(n.pos, Integer.MAX_VALUE) < n.cost) continue;
            if (goals.contains(n.pos)) {
                List<BlockPos> path = new ArrayList<>();
                BlockPos p = n.pos;
                while (p != null && !from.contains(p)) {
                    path.add(p);
                    p = prev.get(p);
                }
                return path;
            }
            lastExpanded = ++expanded;
            if (expanded > 3_000_000) return null;
            Direction last = dirOf.get(n.pos);
            for (Direction d : Direction.values()) {
                BlockPos q = n.pos.relative(d);
                if (!free(q, id, cable, goals)) continue;
                int c = n.cost + 1 + (last != null && last != d ? 3 : 0) + (d.getAxis() == Direction.Axis.Y ? 1 : 0)
                        + (q.getY() >= y ? (q.getY() - y) / 4 : 2);
                if (c < best.getOrDefault(q, Integer.MAX_VALUE)) {
                    best.put(q, c);
                    prev.put(q, n.pos);
                    dirOf.put(q, d);
                    pq.add(new Node(q, c));
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ cables

    private void wire() {
        BlockState cable = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mekanism:elite_universal_cable")).defaultBlockState();
        if (cable.isAir()) return;
        Set<BlockPos> tree = new HashSet<>();
        for (BlockPos r : cableRoots) {
            tree.add(r);
            cables.add(r);
            level.setBlock(r, cable, Block.UPDATE_ALL);
        }
        // the roots joined first (both V16s on one grid), then every consumer from the grid
        for (List<BlockPos> cells : consumers) {
            Set<BlockPos> goals = new HashSet<>();
            BlockPos ug = underGoal.get(cells);
            if (ug != null) {
                List<BlockPos> path = route(tree, Set.of(ug), 0, true);
                if (path == null) { failed++; continue; }
                for (BlockPos q : path) {
                    tree.add(q);
                    cables.add(q);
                    level.setBlock(q, cable, Block.UPDATE_ALL);
                }
                continue;
            }
            for (BlockPos c : cells)
                for (Direction d : Direction.values()) {
                    BlockPos n = c.relative(d);
                    if (tree.contains(n)) { goals.clear(); break; }
                    Integer on = owner.get(n);
                    if (inBox(n) && level.getBlockState(n).isAir() && (on == null || on == CABLE_SLOT) && !cables.contains(n)
                            && level.getCapability(Capabilities.EnergyStorage.BLOCK, c, d) != null) goals.add(n);
                }
            if (goals.isEmpty()) {
                if (!cells.stream().anyMatch(c -> java.util.Arrays.stream(Direction.values()).anyMatch(d -> tree.contains(c.relative(d))))) {
                    failed++;
                    com.jambonbeurre78.mdg.MDG.LOGGER.warn("refinery demo: no free side to wire {}", cells.get(0));
                }
                continue;
            }
            List<BlockPos> path = route(tree, goals, 0, true);
            if (path == null) {
                failed++;
                continue;
            }
            for (BlockPos q : path) {
                tree.add(q);
                cables.add(q);
                level.setBlock(q, cable, Block.UPDATE_ALL);
            }
        }
    }

    private void run(String fmt, Object... args) {
        var src = level.getServer().createCommandSourceStack().withLevel(level).withPermission(4).withSuppressedOutput()
                .withPosition(net.minecraft.world.phys.Vec3.atCenterOf(new BlockPos(px, y, pz)));
        level.getServer().getCommands().performPrefixedCommand(src, String.format(java.util.Locale.ROOT, fmt, args));
    }
}
