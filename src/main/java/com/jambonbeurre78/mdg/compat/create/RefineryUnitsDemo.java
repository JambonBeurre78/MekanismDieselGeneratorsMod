package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.process.RefineryUnit;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * /mdg demo refinery_units: the 15 refinery units in a row north of the player, fronts towards the player, each with its
 * motors on its Create shafts (3 block W22 motors; the 5 MW synchronous motor on the recycle compressor), filled once
 * (/mdg fuel) so they run for a while. A showroom, not a working chain (the units are not piped together).
 */
public final class RefineryUnitsDemo {
    private RefineryUnitsDemo() {}

    public static int build(ServerLevel level, BlockPos p) {
        List<MachineType> types = new ArrayList<>();
        types.add(MachineType.SEPARATOR);
        for (RefineryUnit u : RefineryUnit.ALL) if (!u.type().id().startsWith("ofs_")) types.add(u.type());
        Direction facing = Direction.SOUTH;
        int cursor = p.getX() - 60, z0 = p.getZ() - 12, y = p.getY();
        // clear and floor the site, as long as the whole row
        int rowLen = 0;
        for (MachineType t : types) {
            int w = 0;
            for (MachineData.Cell c : MachineData.get(t).cells) w = Math.max(w, c.local().getX() + 1);
            rowLen += w + 3;
        }
        for (int x = cursor - 4; x <= cursor + rowLen + 4; x += 4)
            for (int z = z0 - 22; z <= z0 + 4; z += 4) {
                BlockPos a = new BlockPos(x, y, z);
                for (BlockPos q : BlockPos.betweenClosed(a, a.offset(3, 30, 3))) level.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                for (BlockPos q : BlockPos.betweenClosed(a.below(), a.offset(3, -1, 3))) level.setBlock(q, Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        int n = 0;
        for (MachineType t : types) {
            MachineData data = MachineData.get(t);
            int w = 0, h = 0, d = 0;
            for (MachineData.Cell c : data.cells) {
                w = Math.max(w, c.local().getX() + 1);
                h = Math.max(h, c.local().getY() + 1);
                d = Math.max(d, c.local().getZ() + 1);
            }
            boolean below = t.shaftInput() && t.driveSide() == Direction.DOWN;
            BlockPos origin = new BlockPos(cursor + w - 1, y + (below ? 3 : 0), z0);
            for (MachineData.Cell c : data.cells)
                level.setBlock(Multiblock.toWorld(origin, facing, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
            if (!Multiblock.formAt(level, t, origin, facing, null)) continue;
            n++;
            motors(level, t, origin, facing);
            cursor += w + 3;
        }
        return n;
    }

    /**
     * The motors of a formed machine on every drive end: a small W22 (as long as fits inside the machine, for a motor built
     * into the skid, else 3 blocks), the 5 MW synchronous motor for the recycle compressor. Returns the blocks of the
     * motors (to wire them).
     */
    public static List<List<BlockPos>> motors(ServerLevel level, MachineType t, BlockPos origin, Direction facing) {
        List<List<BlockPos>> out = new ArrayList<>();
        MachineData data = MachineData.get(t);
        int w = 0, h = 0, d = 0;
        for (MachineData.Cell c : data.cells) {
            w = Math.max(w, c.local().getX() + 1);
            h = Math.max(h, c.local().getY() + 1);
            d = Math.max(d, c.local().getZ() + 1);
        }
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != Multiblock.DRIVE_END) continue;
            BlockPos drive = Multiblock.toWorld(origin, facing, c.local());
            Direction side = Multiblock.toWorld(facing, t.driveSide());
            if (t == MachineType.RECYCLE_COMPRESSOR) {
                out.add(xlMotor(level, drive, side));
                continue;
            }
            int len = 0;
            BlockPos lc = c.local();
            Direction ls = t.driveSide();
            for (int k = 1; k <= 3; k++) {
                BlockPos q = lc.relative(ls, k);
                if (q.getX() < 0 || q.getY() < 0 || q.getZ() < 0 || q.getX() >= w || q.getY() >= h || q.getZ() >= d) break;
                len = k;
            }
            if (len == 0) len = 3;
            SmallMotorBlock m = CreateCompat.smallMotor(len).get();
            BlockPos at = drive.relative(side);
            BlockState st = m.defaultBlockState().setValue(SmallMotorBlock.FACING, side.getOpposite());
            level.setBlock(at, st, Block.UPDATE_ALL);
            m.setPlacedBy(level, at, st, null, new ItemStack(m));
            List<BlockPos> cells = new ArrayList<>();
            for (int k = 0; k < len; k++) cells.add(at.relative(side, k));
            out.add(cells);
        }
        return out;
    }

    /** The 5 MW synchronous motor behind the recycle compressor, its drive end against the compressor's; returns its cells. */
    private static List<BlockPos> xlMotor(ServerLevel level, BlockPos drive, Direction side) {
        MachineData xd = MachineData.get(MachineType.MOTOR_XL);
        BlockPos dl = null;
        for (MachineData.Cell c : xd.cells) if (c.symbol() == Multiblock.DRIVE_END) dl = c.local();
        if (dl == null) return List.of();
        Direction f = side.getOpposite();          // its front (drive end) towards the compressor
        BlockPos origin = drive.relative(side).subtract(dl.rotate(Multiblock.rotation(f)));
        for (MachineData.Cell c : xd.cells)
            level.setBlock(Multiblock.toWorld(origin, f, c.local()), ModBlocks.constructionState(c.symbol()), Block.UPDATE_ALL);
        Multiblock.formAt(level, MachineType.MOTOR_XL, origin, f, null);
        List<BlockPos> cells = new ArrayList<>();
        for (MachineData.Cell c : xd.cells) cells.add(Multiblock.toWorld(origin, f, c.local()));
        return cells;
    }
}
