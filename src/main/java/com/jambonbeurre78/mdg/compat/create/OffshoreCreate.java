package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.offshore.OffshoreMachines;
import com.jambonbeurre78.mdg.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;

/** The Create side of the offshore platform's machines: their W22 motors in the skid notches and the mod's own pumps / compressors. */
public final class OffshoreCreate {
    private OffshoreCreate() {}

    /** Motors of a shaft driven machine, on every drive end, on the side that is outside the machine. */
    public static void motors(MachineType t, BlockPos origin, Direction facing, Map<BlockPos, BlockState> out) {
        MachineData data = MachineData.get(t);
        int w = 0, h = 0, d = 0;
        for (MachineData.Cell c : data.cells) {
            w = Math.max(w, c.local().getX() + 1);
            h = Math.max(h, c.local().getY() + 1);
            d = Math.max(d, c.local().getZ() + 1);
        }
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != Multiblock.DRIVE_END) continue;
            Direction ls = t.driveSide();
            BlockPos next = c.local().relative(ls);
            if (data.cells.stream().anyMatch(o -> o.local().equals(next))) ls = ls.getOpposite();      // the twin drive end (drawworks)
            BlockPos drive = Multiblock.toWorld(origin, facing, c.local());
            Direction side = Multiblock.toWorld(facing, ls);
            if (t == MachineType.OFS_INJECTION_PUMP) {
                bigMotor(MachineType.MOTOR_M, drive, side, out);
                continue;
            }
            int len = 0;
            for (int k = 1; k <= 3; k++) {
                BlockPos q = c.local().relative(ls, k);
                if (q.getX() < 0 || q.getY() < 0 || q.getZ() < 0 || q.getX() >= w || q.getY() >= h || q.getZ() >= d) break;
                len = k;
            }
            smallMotor(len == 0 ? 3 : len, drive.relative(side), side, out);
        }
    }

    /** A small W22 whose drive end is at `at`, its body going on in the direction `side`. */
    public static void smallMotor(int len, BlockPos at, Direction side, Map<BlockPos, BlockState> out) {
        out.put(at, CreateCompat.smallMotor(len).get().defaultBlockState().setValue(SmallMotorBlock.FACING, side.getOpposite()));
        for (int k = 1; k < len; k++)
            out.put(at.relative(side, k), CreateCompat.SMALL_MOTOR_BODY.get().defaultBlockState()
                    .setValue(SmallMotorBodyBlock.FACING, side.getOpposite()).setValue(SmallMotorBodyBlock.SIZE, len).setValue(SmallMotorBodyBlock.PART, k));
    }

    /** A motor / engine multiblock behind a drive end: its own drive end against it, its front towards it. */
    private static void bigMotor(MachineType type, BlockPos drive, Direction side, Map<BlockPos, BlockState> out) {
        MachineData md = MachineData.get(type);
        BlockPos dl = null;
        for (MachineData.Cell c : md.cells) if (c.symbol() == Multiblock.DRIVE_END) dl = c.local();
        if (dl == null) return;
        Direction f = side.getOpposite();
        BlockPos origin = drive.relative(side).subtract(dl.rotate(Multiblock.rotation(f)));
        Map<BlockPos, BlockState> m = OffshoreMachines.formed(type, origin, f);
        if (m != null) out.putAll(m);
    }

    /** A one-block pump placed the other way round (suction and discharge faces swapped); false if there is none at pos. */
    public static boolean reversePump(net.minecraft.world.level.LevelAccessor level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof AuxDriveBlockEntity d) || !d.machine().single()) return false;
        d.setReversed(true);
        return true;
    }

    /** The mod's own shaft pump / air compressor (3 x 3 x 2, id shaft_pump / air_compressor) from its origin cell, shaft
     * pointing `shaft`; no motor (the refinery site lists them). */
    public static void auxMachine(String id, BlockPos origin, Direction shaft, Map<BlockPos, BlockState> out) {
        if (id.equals("inline_pump") || id.equals("end_suction_pump")) {   // one block, its W22 is a motor of the slot
            out.put(origin, (id.equals("inline_pump") ? CreateCompat.INLINE_PUMP : CreateCompat.END_SUCTION_PUMP).get()
                    .defaultBlockState().setValue(AuxDriveBlock.FACING, shaft));
            return;
        }
        AuxDriveBlock drive = switch (id) {
            case "shaft_pump" -> CreateCompat.SHAFT_PUMP.get();
            case "air_compressor" -> CreateCompat.AIR_COMPRESSOR.get();
            default -> null;
        };
        if (drive == null) return;
        out.put(AuxMachine.cellPos(origin, AuxMachine.DRIVE, shaft), drive.defaultBlockState().setValue(AuxDriveBlock.FACING, shaft));
        for (int c = 0; c < AuxMachine.CELLS; c++) {
            if (c == AuxMachine.DRIVE) continue;
            out.put(AuxMachine.cellPos(origin, c, shaft), drive.partBlock().defaultBlockState()
                    .setValue(AuxPartBlock.FACING, shaft).setValue(AuxPartBlock.CELL, c));
        }
    }

    /** The mod's own shaft pump / air compressor (3 x 3 x 2) at the front of its slot, shaft pointing the slot's long way,
     * with a W22 behind it (on a steel pedestal) or, for the firewater pumps, a diesel engine. */
    public static void auxMachine(String key, BlockPos origin, Map<BlockPos, BlockState> out) {
        String k = key.replaceAll("[0-9]+$", "");
        AuxDriveBlock drive = switch (k) {
            case "expump", "fire" -> CreateCompat.SHAFT_PUMP.get();
            case "air" -> CreateCompat.AIR_COMPRESSOR.get();
            default -> null;
        };
        if (drive == null) return;
        Direction shaft = Direction.SOUTH;
        out.put(AuxMachine.cellPos(origin, AuxMachine.DRIVE, shaft), drive.defaultBlockState().setValue(AuxDriveBlock.FACING, shaft));
        for (int c = 0; c < AuxMachine.CELLS; c++) {
            if (c == AuxMachine.DRIVE) continue;
            out.put(AuxMachine.cellPos(origin, c, shaft), drive.partBlock().defaultBlockState()
                    .setValue(AuxPartBlock.FACING, shaft).setValue(AuxPartBlock.CELL, c));
        }
        BlockPos d = AuxMachine.cellPos(origin, AuxMachine.DRIVE, shaft);
        if (k.equals("fire")) {
            bigMotor(MachineType.TDI, d, shaft, out);
        } else {
            smallMotor(3, d.relative(shaft), shaft, out);
            for (int z = 1; z <= 3; z++) out.put(d.relative(shaft, z).below(), ModBlocks.offshore("steel_block").defaultBlockState());
        }
    }
}
