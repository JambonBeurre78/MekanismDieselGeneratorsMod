package com.jambonbeurre78.mdg.compat.create;

import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.genset.Multiblock;
import com.jambonbeurre78.mdg.process.ProcessControllerBlockEntity;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Create side of a shaft driven refinery machine: tells the machine's controller how fast its shaft turns (every tick)
 * and loads the shaft with the machine's torque while it works (a tenth when idle, checked once a second).
 */
public class ShaftInputBlockEntity extends KineticBlockEntity {
    private static final float IDLE = 0.1f;
    /** Share of the working torque asked (ProcessControllerBlockEntity.shaftLoad). */
    private float load = IDLE;
    private boolean working;
    private int timer;

    public ShaftInputBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public MachineType machine() {
        return getBlockState().getBlock() instanceof ShaftInputBlock b ? b.partType() : MachineType.SEPARATOR;
    }

    @Nullable
    private ProcessControllerBlockEntity controller() {
        if (level == null) return null;
        MachineData data = MachineData.get(machine());
        var facing = getBlockState().getValue(ShaftInputBlock.FACING);
        // a machine may have several drive ends (coker, drawworks): the one this block is gives the right origin
        for (MachineData.Cell c : data.cells) {
            if (c.symbol() != Multiblock.DRIVE_END) continue;
            BlockPos ctrl = Multiblock.toWorld(Multiblock.origin(worldPosition, facing, c.local()), facing, data.controller);
            if (!level.hasChunkAt(ctrl)) continue;
            if (level.getBlockEntity(ctrl) instanceof ProcessControllerBlockEntity p && p.type == machine()) return p;
        }
        return null;
    }

    /** SU per rpm while the machine works. */
    public float impact() { return ProcessControllerBlockEntity.shaftImpact(machine()); }

    @Override
    public float calculateStressApplied() {
        float s = impact() * load;
        lastStressApplied = s;
        return s;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null || level.isClientSide) return;
        ProcessControllerBlockEntity c = controller();
        if (c != null) c.shaftReport(getSpeed(), isOverStressed());
        if (++timer >= 20) {
            timer = 0;
            boolean want = c != null && c.shaftWorking();
            // the share of its torque it asks (the recycle compressor unloads with its throughput), in steps of 1 %
            float l = c == null ? IDLE : Math.max(0.01f, Math.round(c.shaftLoad() * 100) / 100f);
            if (want != working || Math.abs(l - load) > 1e-3) {
                working = want;
                load = l;
                if (hasNetwork() && getOrCreateNetwork().members.containsKey(this)) getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
                sendData();
            }
        }
    }

    public boolean working() { return working; }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        tooltip.add(Component.literal("    ").append(Component.translatable("message.mekanismdieselgenerators.shaft_input",
                Math.round(Math.abs(getSpeed())), Math.round(calculateStressApplied() * Math.abs(getSpeed())))));
        super.addToGoggleTooltip(tooltip, sneaking);
        return true;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putBoolean("Working", working);
        tag.putFloat("Load", load);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        working = tag.getBoolean("Working");
        load = tag.contains("Load") ? tag.getFloat("Load") : working ? 1 : IDLE;
    }
}
