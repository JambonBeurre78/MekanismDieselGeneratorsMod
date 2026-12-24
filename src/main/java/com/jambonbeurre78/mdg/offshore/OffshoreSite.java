package com.jambonbeurre78.mdg.offshore;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.lights.AreaLampBlock;
import com.jambonbeurre78.mdg.lights.FloodlightBlock;
import com.jambonbeurre78.mdg.lights.LightBlock;
import com.jambonbeurre78.mdg.lights.LightBlockEntity;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import com.jambonbeurre78.mdg.registry.ModFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

import javax.annotation.Nullable;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What a generated offshore platform comes with, like the refinery site (templates untouched, written at placement, in both
 * world generation and /mdg spawn): every unit and tank dumps its excess (so nothing stalls with no export line connected: the
 * surplus crude and gas are destroyed, except the flare KO drum, which would otherwise pump the wet gas away from the glycol
 * unit), the engines and the units come full (the V16 with diesel, the gas turbines with compressed gas, the units' inputs, the
 * accumulator), the power plant is dispatched like the refinery's (RefinerySitePower: the turbines burn the platform's own gas as
 * base units, the V16 is the standby unit, started when they cannot carry the load), the decks are lit by always-on lights of
 * ours (data/.../offshore/lamps.json, computed by tools/offshore_lamps.py), and the pocket of sea bed over the buried subsea
 * risers' flanges is cleared so that the player can reach them.
 *
 * The platform lives on its own gas: the compressed gas of its train is a dense fuel (data map fuel_energy: 64 000 FE/mB, the gas
 * is compressed to a fraction of its volume), the separators give 20 % of the crude as wet gas, the big turbine idles on 6 % of its
 * full-load fuel, and only one turbine is a base unit.
 */
public final class OffshoreSite {
    private OffshoreSite() {}

    private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** The subsea riser flanges (platform frame, y = 1): the oil and gas export lines, per colour variant. */
    private static final int[][] FLANGES_GREY = {{71, 1, 45}, {71, 1, 2}}, FLANGES_RED = {{66, 1, 35}, {66, 1, 12}};

    private record Lamp(BlockPos pos, boolean floodlight, Direction facing) {}

    private static List<Lamp> lamps;

    private static synchronized List<Lamp> lamps() {
        if (lamps != null) return lamps;
        List<Lamp> out = new ArrayList<>();
        try (InputStream in = OffshoreSite.class.getResourceAsStream("/data/mekanismdieselgenerators/offshore/lamps.json")) {
            JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (JsonElement e : root.getAsJsonArray("lamps")) {
                JsonArray a = e.getAsJsonArray();
                out.add(new Lamp(new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()),
                        a.get(3).getAsString().equals("floodlight"), Direction.byName(a.get(4).getAsString())));
            }
        } catch (Exception ex) {
            throw new IllegalStateException("offshore/lamps.json", ex);
        }
        return lamps = List.copyOf(out);
    }

    /** The lights of the platform (platform frame), for the tests. */
    public static List<BlockPos> lampPositions() {
        List<BlockPos> out = new ArrayList<>();
        for (Lamp l : lamps()) out.add(l.pos());
        return out;
    }

    /** Applies everything to the blocks inside `limit` (all of them when null); called once the machines are written. */
    static void apply(LevelAccessor level, BlockPos platformOrigin, @Nullable BoundingBox limit, boolean red) {
        prefill(level, platformOrigin, limit);
        lights(level, platformOrigin, limit);
        clearFlanges(level, platformOrigin, limit, red);
    }

    /** Engines and units come full, every unit dumps its excess, the turbines are the base units and the V16 the standby unit. */
    private static void prefill(LevelAccessor level, BlockPos platformOrigin, @Nullable BoundingBox limit) {
        for (OffshoreMachines.Slot slot : OffshoreMachines.slots()) {
            MachineType type = OffshoreMachines.typeOf(slot.key());
            if (type == null) continue;
            BlockPos ctrl = Multiblock.toWorld(platformOrigin.offset(slot.origin()), slot.facing(), MachineData.get(type).controller);
            if (limit != null && !limit.isInside(ctrl)) continue;
            var be = level.getBlockEntity(ctrl);
            if (be instanceof GensetControllerBlockEntity g) {
                com.jambonbeurre78.mdg.command.MdgCommands.fillGenset(g);
                // the platform's own fuel: diesel for the V16, the compressed gas of its train for the turbines
                var own = (type == MachineType.TURBINE ? ModFluids.COMPRESSED_GAS : ModFluids.DIESEL).source().get();
                if (g.isFuelFluid(own)) {
                    g.clearFuelUnless(own);
                    g.fuelPort.fill(new FluidStack(own, 1_000_000), IFluidHandler.FluidAction.EXECUTE);
                }
                // one turbine carries the base load on the platform's own gas (two idling ones would burn more than it makes); the second turbine
                // and then the V16 are standby units, started in that order when the load is high or the base turbine runs short of gas
                g.setDispatch(slot.key().equals("turb1") ? GensetControllerBlockEntity.DISPATCH_BASE : GensetControllerBlockEntity.DISPATCH_STANDBY, platformOrigin);
                if (g.coldTank().getCapacity() > 0)
                    g.coldTank().fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, g.coldTank().getCapacity()), IFluidHandler.FluidAction.EXECUTE);
            } else if (be instanceof ProcessControllerBlockEntity p) {
                p.prefill(null);
                if (type == MachineType.OFS_ACCUMULATOR)
                    p.refineryTanks()[0].fill(new FluidStack(ModFluids.HYDRAULIC_FLUID.source().get(), p.refineryTanks()[0].getCapacity()), IFluidHandler.FluidAction.EXECUTE);
                // the flare KO drum stays as it is: in Dump mode it would be a permanent sink pumping the wet gas away from the glycol unit
                if (type != MachineType.OFS_KO_DRUM) p.setAllDump(ProcessControllerBlockEntity.DumpMode.EXCESS);
            }
        }
    }

    /** The always-on lights of the decks: only on a free cell with a floor under it (never cuts a block of the structure). */
    private static void lights(LevelAccessor level, BlockPos platformOrigin, @Nullable BoundingBox limit) {
        for (Lamp l : lamps()) {
            BlockPos p = platformOrigin.offset(l.pos());
            if (limit != null && !limit.isInside(p)) continue;
            if (!level.getBlockState(p).isAir() || level.getBlockState(p.below()).isAir()) continue;
            BlockState st = l.floodlight()
                    ? ModBlocks.FLOODLIGHT.get().defaultBlockState().setValue(LightBlock.LIT, true)
                            .setValue(FloodlightBlock.FACE, AttachFace.FLOOR).setValue(FloodlightBlock.FACING, l.facing())
                    : ModBlocks.AREA_LAMP.get().defaultBlockState().setValue(LightBlock.LIT, true).setValue(AreaLampBlock.FACING, l.facing());
            level.setBlock(p, st, FLAGS);
            if (level.getBlockEntity(p) instanceof LightBlockEntity be) be.setAlwaysOn(true);
        }
    }

    private static boolean natural(BlockState st) {
        return st.is(BlockTags.SAND) || st.is(BlockTags.DIRT) || st.is(BlockTags.BASE_STONE_OVERWORLD) || st.is(Blocks.GRAVEL)
                || st.is(Blocks.CLAY) || st.is(Blocks.SANDSTONE) || st.is(Blocks.PACKED_ICE) || st.is(Blocks.BLUE_ICE);
    }

    /** The sea bed around the two subsea flanges (3 x 3 columns, up to the sea) is dug out and flooded when it buries them. */
    private static void clearFlanges(LevelAccessor level, BlockPos platformOrigin, @Nullable BoundingBox limit, boolean red) {
        BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
        int top = level.getSeaLevel() - 1;
        for (int[] f : red ? FLANGES_RED : FLANGES_GREY)
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    for (int y = platformOrigin.getY(); y <= top; y++) {
                        q.set(platformOrigin.getX() + f[0] + dx, y, platformOrigin.getZ() + f[2] + dz);
                        if (limit != null && !limit.isInside(q)) continue;
                        if (natural(level.getBlockState(q))) level.setBlock(q, Blocks.WATER.defaultBlockState(), FLAGS);
                    }
    }
}
