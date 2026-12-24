package com.jambonbeurre78.mdg.community;

import com.jambonbeurre78.mdg.Config;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.MachineData;
import com.jambonbeurre78.mdg.genset.MachineType;
import com.jambonbeurre78.mdg.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;

import javax.annotation.Nullable;

/**
 * Main cell (local 0, 0, 0) of a community engine: the engine controller of the built-in engines, fed with the values
 * of its data pack definition ({@link EngineDef}). Without its definition (data pack removed) it stays still.
 */
public class CommunityEngineBlockEntity extends GensetControllerBlockEntity {
    @Nullable private ResourceLocation engine;

    public CommunityEngineBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.COMMUNITY_ENGINE.get(), pos, state, MachineType.PETROL8);
    }

    @Nullable
    public ResourceLocation engine() { return engine; }

    @Nullable
    public EngineDef def() {
        EngineDef d = EngineDefs.get(level, engine);
        if (d != null && type != d.base()) {
            type = d.base();
            maintenance.setType(type);
        }
        return d;
    }

    public void setEngine(ResourceLocation id) {
        engine = id;
        def();
        setChanged();
    }

    // ------------------------------------------------------------------ values of the definition
    @Override
    public Component engineName() {
        EngineDef d = def();
        return d == null ? Component.translatable("block.mekanismdieselgenerators.community_engine.unknown", String.valueOf(engine))
                : Component.literal(d.name());
    }

    @Override
    public String engineId() { return String.valueOf(engine); }

    @Override
    public int[] notchRpm() {
        EngineDef d = def();
        return d == null ? super.notchRpm() : d.notchRpm();
    }

    @Override
    public int rpmScale() {
        EngineDef d = def();
        return d == null ? super.rpmScale() : d.rpmScale();
    }

    @Override
    public int ratedKw() {
        EngineDef d = def();
        return d == null ? super.ratedKw() : d.ratedKw();
    }

    @Override
    public float soundPitch() {
        EngineDef d = def();
        return d == null ? super.soundPitch() : d.soundPitch();
    }

    /** Its own sound when its data pack has one (sent to the client), else the sound of the engine it behaves like. */
    @Override
    public net.minecraft.sounds.SoundEvent soundEvent(String name) {
        if (engine != null && level != null && level.isClientSide && EngineDefs.clientSound(engine, name))
            return net.minecraft.sounds.SoundEvent.createVariableRangeEvent(com.jambonbeurre78.mdg.MDG.id(EngineDefs.soundKey(engine, name)));
        return super.soundEvent(name);
    }

    @Override
    protected double pitchScale() {
        EngineDef d = def();
        return d == null ? 1.0 : type.soundPitch / d.soundPitch();
    }

    @Override
    protected boolean fixedFuelRate() { return false; }

    @Override
    protected double efficiency() {
        EngineDef d = def();
        return d == null ? 0.3 : d.efficiency();
    }

    @Override
    protected int feMax() {
        EngineDef d = def();
        return d == null ? 0 : (int) Math.min(Integer.MAX_VALUE / 40, Math.round(d.fe() * Config.POWER_MULTIPLIER.get()));
    }

    @Override
    protected int fuelTankSize() {
        EngineDef d = def();
        int configured = Config.FUEL_TANK.get();
        if (d == null) return configured;
        return Math.max(configured, (int) (Math.ceil(d.fullLoadFuelRate() * 1200 / 1000.0) * 1000));
    }

    @Override
    protected boolean acceptsFuelHere(FluidStack s) {
        EngineDef d = def();
        if (d == null) return false;
        return d.fuels().isEmpty() ? acceptsFuel(type, s) : matches(d.fuels(), s);
    }

    @Override
    public MachineData machineData() {
        EngineDef d = def();
        return d == null ? MachineData.community(type, 1, 1, 1, null, java.util.List.of(), java.util.List.of()) : d.data();
    }

    @Override
    protected void completeParts() {}

    @Override
    protected boolean redstoneCell(MachineData.Cell c) { return true; }

    // ------------------------------------------------------------------ tick, save, sync
    @Override
    public void serverTick() {
        if (def() != null) super.serverTick();
    }

    @Override
    public void clientTick() {
        if (def() != null) super.clientTick();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        if (engine != null) tag.putString("engine", engine.toString());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider reg) {
        readEngine(tag);
        super.loadAdditional(tag, reg);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag tag = super.getUpdateTag(reg);
        if (engine != null) tag.putString("engine", engine.toString());
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider reg) {
        readEngine(tag);
        super.handleUpdateTag(tag, reg);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection net, net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket pkt,
                             HolderLookup.Provider reg) {
        readEngine(pkt.getTag());
        super.onDataPacket(net, pkt, reg);
    }

    private void readEngine(CompoundTag tag) {
        if (tag.contains("engine")) engine = ResourceLocation.tryParse(tag.getString("engine"));
    }
}
