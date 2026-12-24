package com.jambonbeurre78.mdg.compat.jade;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.genset.FormedPartBlock;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity;
import com.jambonbeurre78.mdg.genset.GensetControllerBlockEntity.EngineState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

import java.util.Locale;

/**
 * Jade (optional, found by its annotation only when Jade is installed): looking at any block of a formed machine shows
 * the engine's state, fuel, water, output and, first of all, what keeps it from running ({@link
 * GensetControllerBlockEntity#issue()}). Reads the client copy of the controller, synced every two seconds.
 * A power cable shows its tier, its rating in EU/t and FE/t and what its network moves (sent by the server).
 */
@WailaPlugin
public final class MdgJadePlugin implements IWailaPlugin {
    static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "machine");

    static final ResourceLocation CABLE_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "power_cable");

    @Override
    public void register(IWailaCommonRegistration registration) {
        registration.registerBlockDataProvider(CableData.INSTANCE, com.jambonbeurre78.mdg.cable.PowerCableBlockEntity.class);
        registration.registerBlockDataProvider(TubeData.INSTANCE, com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity.class);
        registration.registerBlockDataProvider(TubeData.INSTANCE, com.jambonbeurre78.mdg.compat.create.ItemBlowerBlockEntity.class);
        registration.registerBlockDataProvider(TankData.INSTANCE, com.jambonbeurre78.mdg.tank.TankControllerBlockEntity.class);
        registration.registerBlockDataProvider(TankData.INSTANCE, com.jambonbeurre78.mdg.tank.TankValveBlockEntity.class);
        registration.registerBlockDataProvider(CabinetData.INSTANCE, com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity.class);
        registration.registerBlockDataProvider(HvData.INSTANCE, com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(Machine.INSTANCE, FormedPartBlock.class);
        registration.registerBlockComponent(Cable.INSTANCE, com.jambonbeurre78.mdg.cable.PowerCableBlock.class);
        registration.registerBlockComponent(Tube.INSTANCE, com.jambonbeurre78.mdg.itemtube.ItemTubeBlock.class);
        registration.registerBlockComponent(Tube.INSTANCE, com.jambonbeurre78.mdg.compat.create.ItemBlowerBlock.class);
        registration.registerBlockComponent(Tank.INSTANCE, com.jambonbeurre78.mdg.tank.TankControllerBlock.class);
        registration.registerBlockComponent(Tank.INSTANCE, com.jambonbeurre78.mdg.tank.TankValveBlock.class);
        registration.registerBlockComponent(Cabinet.INSTANCE, com.jambonbeurre78.mdg.power.CabinetBlock.class);
        registration.registerBlockComponent(Hv.INSTANCE, com.jambonbeurre78.mdg.hv.HvTransformerBlock.class);
        registration.registerBlockComponent(HvConnector.INSTANCE, com.jambonbeurre78.mdg.hv.HvConnectorBlock.class);
        registration.registerBlockComponent(SmallMotor.INSTANCE, com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.class);
        registration.registerBlockComponent(SmallMotor.INSTANCE, com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock.class);
        for (Class<? extends net.minecraft.world.level.block.Block> c : java.util.List.of(com.jambonbeurre78.mdg.skin.IndustrialCasingBlock.class,
                com.jambonbeurre78.mdg.power.CabinetBlock.class, FormedPartBlock.class, com.jambonbeurre78.mdg.compat.create.SmallMotorBlock.class,
                com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock.class, com.jambonbeurre78.mdg.compat.create.MotorDriveEndBlock.class))
            registration.registerBlockComponent(Skin.INSTANCE, c);
    }

    static final ResourceLocation HV_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "hv_transformer");

    /** Server side: load and throughput of an HV transformer. */
    enum HvData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return HV_UID; }

        @Override
        public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof com.jambonbeurre78.mdg.hv.HvTransformerBlockEntity be) {
                java.util.Map<String, Double> m = new java.util.LinkedHashMap<>();
                be.signals(m);
                data.putBoolean("Up", m.get("STEP_UP") > 0);
                data.putBoolean("On", m.get("ENABLED") > 0);
                data.putInt("Rating", m.get("RATING").intValue());
                data.putDouble("Flow", m.get("FLOW"));
                data.putDouble("Load", m.get("LOAD"));
                data.putInt("FeIn", m.get("FE_IN").intValue());
                data.putInt("FeOut", m.get("FE_OUT").intValue());
                data.putDouble("Energy", m.get("ENERGY"));
                data.putInt("Wired", m.get("WIRED").intValue());
                data.putInt("Bushings", m.get("BUSHINGS").intValue());
                data.putInt("Peers", m.get("PEERS").intValue());
            }
        }
    }

    /** An HV transformer: mode, load, FE side and HtFE side throughput, wires. */
    enum Hv implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return HV_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var d = accessor.getServerData();
            if (!d.contains("Rating")) return;
            String k = "jade.mekanismdieselgenerators.hv.";
            boolean up = d.getBoolean("Up");
            tooltip.add(Component.translatable(k + (up ? "up" : "down"), Component.translatable(k + (d.getBoolean("On") ? "on" : "off"))
                    .withStyle(d.getBoolean("On") ? ChatFormatting.GREEN : ChatFormatting.RED)));
            tooltip.add(Component.translatable(k + "load", String.format(Locale.ROOT, "%.0f", d.getDouble("Load")), fmt(d.getDouble("Flow")), fmt(d.getInt("Rating"))));
            tooltip.add(Component.translatable(k + "fe", fmt(d.getInt("FeIn")), fmt(d.getInt("FeOut")), String.format(Locale.ROOT, "%.0f", d.getDouble("Energy"))));
            tooltip.add(Component.translatable(k + "wires", d.getInt("Wired"), d.getInt("Bushings"), d.getInt("Peers")));
        }
    }

    static final ResourceLocation HV_CONNECTOR_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "hv_connector");

    /** An HV connector: the wires the client knows at it. */
    enum HvConnector implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return HV_CONNECTOR_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var kind = accessor.getBlockState().getValue(com.jambonbeurre78.mdg.hv.HvConnectorBlock.KIND);
            if (!kind.linkable()) return;
            tooltip.add(Component.translatable("jade.mekanismdieselgenerators.hv.connector",
                    com.jambonbeurre78.mdg.client.render.HvWireRenderer.count(accessor.getPosition())));
        }
    }

    static final ResourceLocation SMALL_MOTOR_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "small_motor");

    /** A small motor: its redstone mode and the signal it sees (the mode is synced with the block entity). */
    enum SmallMotor implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return SMALL_MOTOR_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var be = accessor.getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlock
                    ? accessor.getBlockEntity()
                    : com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock.mainBe(accessor.getLevel(), accessor.getPosition(), accessor.getBlockState());
            if (!(be instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBlockEntity m)) return;
            tooltip.add(m.modeText());
            if (m.redstoneMode() == com.jambonbeurre78.mdg.Config.MotorRedstone.ANALOG)
                tooltip.add(Component.translatable("gui.mekanismdieselgenerators.redstone_analog", m.redstoneStrength()));
        }
    }

    static final ResourceLocation SKIN_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "skin");

    /** The finish given with the wrench (industrial casing, motors, switchgear). */
    enum Skin implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return SKIN_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var state = accessor.getBlockState();
            if (com.jambonbeurre78.mdg.skin.Skins.prop(state) == null) return;
            if (accessor.getBlock() instanceof com.jambonbeurre78.mdg.compat.create.SmallMotorBodyBlock b && b.generator) return;
            tooltip.add(Component.translatable("gui.mekanismdieselgenerators.skin", com.jambonbeurre78.mdg.skin.Skins.name(state)).withStyle(ChatFormatting.GRAY));
        }
    }

    static final ResourceLocation CABINET_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "power_cabinet");

    /** Server side: breaker states and flows of a switchgear cabinet (either half). */
    enum CabinetData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return CABINET_UID; }

        @Override
        public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor accessor) {
            if (accessor.getBlockEntity() instanceof com.jambonbeurre78.mdg.power.PowerCabinetBlockEntity be) {
                var m = be.main();
                if (m != null) m.writeJade(data);
            }
        }
    }

    /** A switchgear cabinet: its feeders with state and FE/t, or the state of its main switch. */
    enum Cabinet implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return CABINET_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var d = accessor.getServerData();
            if (!d.contains("Kind")) return;
            String k = "jade.mekanismdieselgenerators.cabinet.";
            String[] states = {"open", "idle", "on", "overload", "tripped"};
            ChatFormatting[] cols = {ChatFormatting.GRAY, ChatFormatting.DARK_GRAY, ChatFormatting.GREEN, ChatFormatting.GOLD, ChatFormatting.RED};
            if (d.getString("Kind").equals("FEEDER")) {
                for (int n = 0; n < 4; n++) {
                    int s = d.getInt("State" + n);
                    tooltip.add(Component.translatable(k + "feeder", n + 1,
                            Component.translatable("status.mekanismdieselgenerators.feeder." + states[s]).withStyle(cols[s]),
                            fmt(d.getInt("Flow" + n)), fmt(d.getInt("Rated" + n))));
                }
            } else {
                boolean closed = d.getBoolean("Closed");
                tooltip.add(Component.translatable(k + "switch", Component.translatable("status.mekanismdieselgenerators.switch."
                        + (closed ? "closed" : "open")).withStyle(closed ? ChatFormatting.GREEN : ChatFormatting.RED), fmt(d.getInt("Flow0"))));
            }
        }
    }

    /** Server side: what the cable's network moved last tick and can carry, and the limit of the cable's section. */
    enum CableData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return CABLE_UID; }

        @Override
        public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor accessor) {
            var net = com.jambonbeurre78.mdg.cable.PowerCableNetwork.of(accessor.getLevel(), accessor.getPosition());
            data.putInt("Moved", net.moved());
            data.putInt("Max", net.capacity());
            data.putInt("Cables", net.size());
            data.putInt("Section", net.sectionLimit(accessor.getLevel(), accessor.getPosition()));
        }
    }

    static final ResourceLocation TUBE_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "item_tube");

    /** Server side: items on their way in a tube, the side settings, the speed of the line; a blower's power. */
    enum TubeData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return TUBE_UID; }

        @Override
        public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor accessor) {
            var level = accessor.getLevel();
            var line = com.jambonbeurre78.mdg.itemtube.ItemTubeNetwork.of(level, accessor.getPosition());
            data.putInt("Tubes", line.tubes());
            data.putInt("Ticks", line.ticksPerBlock(level));
            if (accessor.getBlockEntity() instanceof com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity t) {
                data.putInt("Stacks", t.packetCount());
                data.putInt("Items", t.itemCount());
                byte[] m = new byte[6];
                for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) m[d.get3DDataValue()] = (byte) t.mode(d).ordinal();
                data.putByteArray("Modes", m);
            } else if (accessor.getBlockEntity() instanceof com.jambonbeurre78.mdg.compat.create.ItemBlowerBlockEntity b) {
                data.putBoolean("Blowing", b.blowing());
                data.putInt("Rpm", Math.round(Math.abs(b.getSpeed())));
                data.putInt("Fe", b.stored());
            }
        }
    }

    /** An item tube (items in it, side settings, line speed) or a blower (power, line speed). */
    enum Tube implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return TUBE_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var d = accessor.getServerData();
            if (!d.contains("Ticks")) return;
            String k = "jade.mekanismdieselgenerators.";
            if (d.contains("Modes")) {
                tooltip.add(Component.translatable(k + "item_tube.transit", d.getInt("Stacks"), d.getInt("Items")));
                byte[] m = d.getByteArray("Modes");
                for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
                    if (m.length == 6 && m[dir.get3DDataValue()] != 0)
                        tooltip.add(Component.translatable(k + "item_tube.side", Component.translatable("direction.mekanismdieselgenerators." + dir.getName()),
                                Component.translatable(k + "item_tube.mode." + com.jambonbeurre78.mdg.itemtube.ItemTubeBlockEntity.Mode.values()[m[dir.get3DDataValue()]].name().toLowerCase())));
                }
            } else if (d.getBoolean("Blowing")) {
                tooltip.add(Component.translatable(k + "item_blower.powered", d.getInt("Rpm"), d.getInt("Fe")));
            } else {
                tooltip.add(Component.translatable(k + "item_blower.unpowered", d.getInt("Fe")));
            }
            tooltip.add(Component.translatable(k + "item_blower.speed", d.getInt("Ticks")));
        }
    }

    static final ResourceLocation TANK_UID = ResourceLocation.fromNamespaceAndPath(MDG.MODID, "tank");

    /** Server side: the fluid and capacity of the tank behind a controller or a valve. */
    enum TankData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return TANK_UID; }

        @Override
        public void appendServerData(net.minecraft.nbt.CompoundTag data, BlockAccessor accessor) {
            var be = accessor.getBlockEntity();
            var c = be instanceof com.jambonbeurre78.mdg.tank.TankControllerBlockEntity t ? t
                    : be instanceof com.jambonbeurre78.mdg.tank.TankValveBlockEntity v ? v.controller() : null;
            if (c == null) return;
            data.putInt("TankAmount", c.tank().getFluidAmount());
            data.putInt("TankCapacity", c.capacity());
            data.putString("TankFluid", c.tank().getFluid().isEmpty() ? "" : c.tank().getFluid().getHoverName().getString());
        }
    }

    /** A tank controller or valve: fluid, amount, capacity. */
    enum Tank implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return TANK_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            var d = accessor.getServerData();
            if (!d.contains("TankCapacity")) return;
            String k = "jade.mekanismdieselgenerators.";
            String f = d.getString("TankFluid");
            tooltip.add(Component.translatable(k + "tank", f.isEmpty() ? Component.translatable(k + "empty") : Component.literal(f),
                    fmt(d.getInt("TankAmount")), fmt(d.getInt("TankCapacity"))));
        }
    }

    /** A power cable: its rating, then its network's flow. */
    enum Cable implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return CABLE_UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockState().getBlock() instanceof com.jambonbeurre78.mdg.cable.PowerCableBlock c)) return;
            String k = "jade.mekanismdieselgenerators.cable.";
            tooltip.add(Component.translatable(k + "rating", c.tier(), c.voltage, c.amps, fmt(c.euPerTick()), fmt(c.fePerTick())));
            var d = accessor.getServerData();
            if (d.contains("Max")) {
                tooltip.add(Component.translatable(k + "network", fmt(d.getInt("Moved")), fmt(d.getInt("Max")), d.getInt("Cables")));
                if (d.contains("Section") && d.getInt("Section") < d.getInt("Max"))
                    tooltip.add(Component.translatable(k + "section", fmt(d.getInt("Section"))));
            }
        }
    }

    enum Machine implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public ResourceLocation getUid() { return UID; }

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
            if (!(accessor.getBlockState().getBlock() instanceof FormedPartBlock part)) return;
            if (part.type.isProcess()) {
                var pbe = part.processController(accessor.getLevel(), accessor.getBlockState(), accessor.getPosition());
                if (pbe != null) for (Component line : pbe.statusLines()) tooltip.add(line);
                return;
            }
            GensetControllerBlockEntity be = part.controller(accessor.getLevel(), accessor.getBlockState(), accessor.getPosition());
            if (be == null) return;
            String k = "jade.mekanismdieselgenerators.";
            EngineState st = be.engineState();
            Component state = Component.translatable("status.mekanismdieselgenerators.state." + st.name().toLowerCase(Locale.ROOT));
            boolean running = st == EngineState.IDLE || st == EngineState.RUNNING;
            tooltip.add(running ? Component.translatable(k + "state_power", state, fmt(be.kw()))
                    : Component.translatable(k + "state", state));
            // what keeps it from running, first and in colour
            String issue = be.issue();
            if (issue != null) {
                tooltip.add(Component.translatable("issue.mekanismdieselgenerators." + issue)
                        .withStyle(issue.equals("low_oil") || issue.startsWith("no_load") || issue.equals("no_shaft_load")
                                ? ChatFormatting.GOLD : ChatFormatting.RED));
            }
            FluidStack fuel = be.fuelTank().getFluid();
            tooltip.add(Component.translatable(k + "fuel", fuel.isEmpty() ? Component.translatable(k + "empty") : fuel.getHoverName(),
                    fmt(be.fuelTank().getFluidAmount()), fmt(be.fuelTank().getCapacity())));
            for (Component line : com.jambonbeurre78.mdg.genset.FuelInfo.linesFor(fuel, be.type.kind)) tooltip.add(line);
            if (!be.heavyTank().isEmpty()) {
                tooltip.add(Component.translatable(k + "heavy", be.heavyTank().getFluid().getHoverName(), fmt(be.heavyTank().getFluidAmount())));
            }
            double t = Double.isNaN(be.temperature()) ? 20 : be.temperature();
            if (be.type.isTurbine()) {
                tooltip.add(Component.translatable(k + "egt", fmt(t)));
            } else {
                tooltip.add(Component.translatable(k + "water", fmt(t), fmt(be.coldTank().getFluidAmount()), fmt(be.hotTank().getFluidAmount())));
            }
        }
    }

    private static String fmt(double v) { return String.format(Locale.ROOT, "%,.0f", v).replace(',', ' '); }
}
