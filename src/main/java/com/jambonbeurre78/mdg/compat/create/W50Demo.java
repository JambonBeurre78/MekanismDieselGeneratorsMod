package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.pipe.FluidPipeBlock;
import com.jambonbeurre78.mdg.pipe.FluidPipeBlockEntity;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * /mdg demo w50: a whole Wartsila plant north of the player, for testing and pictures. An I6 black-start genset feeds
 * (Mekanism cables) three small motors; they turn the starting air compressor (air -> the W50's air port), a water pump
 * drawing from a water source block (-> its cold port; hot water into a Create tank) and the lube oil pump (oil out ->
 * pump -> oil in). Fuel and gas are put in by hand, the air receivers are empty: the compressor has to fill them.
 */
public final class W50Demo {
    private W50Demo() {}

    public static void build(ServerLevel level, BlockPos p) {
        int X = p.getX(), Y = p.getY(), Z = p.getZ();
        // clear the site
        for (int x = X - 12; x <= X + 22; x++)
            for (int z = Z - 28; z <= Z + 18; z++)
                for (int y = Y; y <= Y + 12; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        // the engine, its free end towards the player (as /mdg spawn w50 looking north)
        MachineType type = MachineType.W50;
        MachineData data = MachineData.get(type);
        Direction facing = Direction.SOUTH;
        BlockPos origin = p.north(3).east(2);
        for (MachineData.Cell c : data.cells)
            level.setBlock(Multiblock.toWorld(origin, facing, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        Multiblock.formAt(level, type, origin, facing, null);
        BlockPos outlet = Multiblock.toWorld(origin, facing, data.outlet);
        for (int i = 1; i <= 3; i++) level.setBlock(outlet.above(i), ModBlocks.EXHAUST_PIPE.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(outlet.above(4), ModBlocks.EXHAUST_STACK.get().defaultBlockState(), Block.UPDATE_ALL);
        for (int i = 1; i <= 4; i++) {
            BlockPos q = outlet.above(i);
            level.setBlock(q, Block.updateFromNeighbourShapes(level.getBlockState(q), level, q), Block.UPDATE_ALL);
        }

        // starting air: compressor east of the fuel side, its outlet facing west, pipe to the air port
        pipes(level, List.of(new BlockPos(X + 3, Y, Z - 8), new BlockPos(X + 4, Y, Z - 8), new BlockPos(X + 5, Y, Z - 8),
                new BlockPos(X + 5, Y + 1, Z - 8)), ModBlocks.fluidPipe(2, 2));
        BlockPos compO = new BlockPos(X + 8, Y, Z - 8);
        machine(level, CreateCompat.AIR_COMPRESSOR.get(), compO, Direction.NORTH);
        motor(level, new BlockPos(X + 7, Y + 1, Z - 10), Direction.SOUTH);

        // cooling water: pump drawing from a water source block in a glass box, pipes to the cold port
        BlockPos water = new BlockPos(X + 3, Y + 1, Z);
        for (BlockPos g : new BlockPos[]{water.below(), water.west(), water.east(), water.north(), water.above()})
            level.setBlock(g, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(water, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        machine(level, CreateCompat.SHAFT_PUMP.get(), new BlockPos(X + 2, Y, Z + 1), Direction.SOUTH);
        motor(level, new BlockPos(X + 3, Y + 1, Z + 3), Direction.NORTH);
        pipes(level, List.of(new BlockPos(X + 5, Y + 2, Z + 1), new BlockPos(X + 5, Y + 2, Z), new BlockPos(X + 5, Y + 2, Z - 1),
                new BlockPos(X + 5, Y + 1, Z - 1), new BlockPos(X + 5, Y, Z - 1), new BlockPos(X + 5, Y, Z - 2),
                new BlockPos(X + 4, Y, Z - 2), new BlockPos(X + 3, Y, Z - 2), new BlockPos(X + 2, Y, Z - 2), new BlockPos(X + 1, Y, Z - 2)),
                ModBlocks.fluidPipe(2, 2));
        // hot water into a Create tank right on the hot port (3 high: 24 buckets)
        BlockState tank = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("create:fluid_tank")).defaultBlockState();
        for (int i = 0; i < 3; i++) level.setBlock(new BlockPos(X, Y + i, Z - 2), tank, Block.UPDATE_ALL);

        // lube oil loop: oil out and oil in joined, to the pump's inlet and back from its outlet
        machine(level, CreateCompat.SHAFT_PUMP.get(), new BlockPos(X - 4, Y, Z + 1), Direction.SOUTH);
        motor(level, new BlockPos(X - 3, Y + 1, Z + 3), Direction.NORTH);
        pipes(level, List.of(new BlockPos(X - 1, Y, Z - 2), new BlockPos(X - 2, Y, Z - 2), new BlockPos(X - 2, Y, Z - 1),
                new BlockPos(X - 2, Y, Z), new BlockPos(X - 3, Y, Z), new BlockPos(X - 3, Y + 1, Z),
                new BlockPos(X - 1, Y + 2, Z + 1), new BlockPos(X - 1, Y + 1, Z + 1), new BlockPos(X - 1, Y, Z + 1),
                new BlockPos(X - 1, Y, Z), new BlockPos(X - 1, Y, Z - 1)));
        // the water and oil pipes must not feed the hot water tank between them
        close(level, new BlockPos(X - 1, Y, Z - 2), Direction.EAST);
        close(level, new BlockPos(X + 1, Y, Z - 2), Direction.WEST);

        // black start: an I6 genset south-east, cables to the three motors
        MachineType bs = MachineType.GENSET6;
        MachineData bd = MachineData.get(bs);
        Direction bf = Direction.SOUTH;
        BlockPos bo = new BlockPos(X + 14, Y, Z + 6);
        for (MachineData.Cell c : bd.cells)
            level.setBlock(Multiblock.toWorld(bo, bf, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        Multiblock.formAt(level, bs, bo, bf, null);
        BlockPos bOut = Multiblock.toWorld(bo, bf, bd.outlet);
        level.setBlock(bOut.above(), ModBlocks.EXHAUST_STACK.get().defaultBlockState(), Block.UPDATE_ALL);
        MachineData.Port fe = bd.ports.stream().filter(q -> q.kind() == MachineData.PortKind.FE).findFirst().orElseThrow();
        BlockPos feAt = Multiblock.toWorld(bo, bf, fe.local()).relative(Multiblock.toWorld(bf, fe.face()));
        // a cable end right behind each motor's body
        BlockPos[] motorBacks = {new BlockPos(X + 7, Y + 1, Z - 13), new BlockPos(X + 3, Y + 1, Z + 6), new BlockPos(X - 3, Y + 1, Z + 6)};
        BlockState cable = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("mekanism:basic_universal_cable")).defaultBlockState();
        if (!cable.isAir()) for (BlockPos m : motorBacks) cables(level, feAt, m, cable);

        // fuel and gas by hand, air receivers empty
        if (level.getBlockEntity(Multiblock.toWorld(origin, facing, data.controller)) instanceof GensetControllerBlockEntity w) {
            w.fuelPort.fill(new FluidStack(ModFluids.DIESEL.source().get(), 400_000), IFluidHandler.FluidAction.EXECUTE);
            w.gasPort.fill(new FluidStack(ModFluids.METHANE.get(), 600_000), IFluidHandler.FluidAction.EXECUTE);
            w.starterTest(0);
            w.setManual(true);      // starts by itself once the compressor has filled the air receivers
        }
        if (level.getBlockEntity(Multiblock.toWorld(bo, bf, bd.controller)) instanceof GensetControllerBlockEntity g) {
            g.fuelPort.fill(new FluidStack(ModFluids.DIESEL.source().get(), 100_000), IFluidHandler.FluidAction.EXECUTE);
            g.fillStarter();
            g.setManual(true);
        }
    }

    private static void machine(ServerLevel level, AuxDriveBlock block, BlockPos origin, Direction shaft) {
        block.build(level, origin, shaft, block.defaultBlockState().setValue(AuxDriveBlock.FACING, shaft));
    }

    /** A 3 block small motor whose shaft end is at drive, shaft towards `shaft` (into the machine). */
    private static void motor(ServerLevel level, BlockPos drive, Direction shaft) {
        SmallMotorBlock m = CreateCompat.SMALL_MOTOR_3.get();
        BlockState st = m.defaultBlockState().setValue(SmallMotorBlock.FACING, shaft);
        level.setBlock(drive, st, Block.UPDATE_ALL);
        m.setPlacedBy(level, drive, st, null, new ItemStack(m));
        for (int k = 0; k < 3; k++) level.setBlock(drive.relative(shaft.getOpposite(), k).below(), Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static void pipes(ServerLevel level, List<BlockPos> run) {
        pipes(level, run, ModBlocks.fluidPipe(2, 2));
    }

    private static void pipes(ServerLevel level, List<BlockPos> run, FluidPipeBlock pipe) {
        for (BlockPos q : run) level.setBlock(q, pipe.defaultBlockState(), Block.UPDATE_ALL);
        for (BlockPos q : run) level.setBlock(q, Block.updateFromNeighbourShapes(level.getBlockState(q), level, q), Block.UPDATE_ALL);
        for (BlockPos q : run) level.neighborChanged(q, pipe, q);
    }

    private static void close(ServerLevel level, BlockPos pos, Direction side) {
        if (level.getBlockEntity(pos) instanceof FluidPipeBlockEntity be) {
            be.setMode(side, FluidPipeBlockEntity.Mode.OFF);
            level.neighborChanged(pos, level.getBlockState(pos).getBlock(), pos);
        }
    }

    /** Cables from a to b: up to a free height, across in x then z, down, on air cells only. */
    private static void cables(ServerLevel level, BlockPos a, BlockPos b, BlockState cable) {
        List<BlockPos> path = new ArrayList<>();
        int top = Math.max(a.getY(), b.getY()) + 5;
        BlockPos c = a;
        path.add(c);
        while (c.getY() < top) path.add(c = c.above());
        while (c.getX() != b.getX()) path.add(c = c.relative(c.getX() < b.getX() ? Direction.EAST : Direction.WEST));
        while (c.getZ() != b.getZ()) path.add(c = c.relative(c.getZ() < b.getZ() ? Direction.SOUTH : Direction.NORTH));
        while (c.getY() > b.getY()) path.add(c = c.below());
        for (BlockPos q : path) if (level.getBlockState(q).isAir() || level.getBlockState(q).is(cable.getBlock())) level.setBlock(q, cable, Block.UPDATE_ALL);
    }
}
