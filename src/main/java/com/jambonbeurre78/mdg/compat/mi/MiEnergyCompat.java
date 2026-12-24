package com.jambonbeurre78.mdg.compat.mi;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.IBlockCapabilityProvider;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;

import javax.annotation.Nullable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * Modern Industrialization speaks EU through its own capability (EnergyApi.SIDED, MIEnergyStorage): its
 * cables do not connect to FE blocks without an extra mod. Every block of this mod that has an energy
 * handler (engine and machine energy ports, coupling, load bank...) also gets an MI energy storage
 * wrapping it, at MI's own EU / FE ratio (MIServerConfig.forgeEnergyPerEu, 10 by default). Done by
 * reflection (no compile dependency); only loaded when MI is.
 */
public final class MiEnergyCompat {
    private MiEnergyCompat() {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void register(RegisterCapabilitiesEvent event) {
        try {
            ClassLoader cl = MiEnergyCompat.class.getClassLoader();
            Class<?> api = Class.forName("aztech.modern_industrialization.api.energy.EnergyApi", true, cl);
            Class<?> storage = Class.forName("aztech.modern_industrialization.api.energy.MIEnergyStorage", true, cl);
            BlockCapability cap = (BlockCapability) api.getField("SIDED").get(null);
            List<Block> ours = new ArrayList<>();
            for (Block b : BuiltInRegistries.BLOCK) {
                if (MDG.MODID.equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace())) ours.add(b);
            }
            IBlockCapabilityProvider provider = (level, pos, state, be, side) -> wrap(storage, (Level) level, (BlockPos) pos, (Direction) side);
            event.registerBlock(cap, provider, ours.toArray(new Block[0]));
            MDG.LOGGER.info("Modern Industrialization EU on {} blocks", ours.size());
        } catch (ReflectiveOperationException | RuntimeException e) {
            MDG.LOGGER.warn("Modern Industrialization energy compat not loaded", e);
        }
    }

    /** MI ratio: FE per EU. */
    private static long ratio() {
        try {
            Class<?> c = Class.forName("aztech.modern_industrialization.config.MIServerConfig");
            Object inst = c.getField("INSTANCE").get(null);
            Object v = inst.getClass().getField("forgeEnergyPerEu").get(inst);
            Object r = v.getClass().getMethod("getAsInt").invoke(v);
            return Math.max(1, ((Number) r).longValue());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 10;
        }
    }

    @Nullable
    private static Object wrap(Class<?> storageType, Level level, BlockPos pos, @Nullable Direction side) {
        IEnergyStorage fe = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, side);
        if (fe == null) return null;
        InvocationHandler h = (proxy, m, args) -> call(fe, proxy, m, args);
        return Proxy.newProxyInstance(storageType.getClassLoader(), new Class<?>[]{storageType}, h);
    }

    private static Object call(IEnergyStorage fe, Object proxy, Method m, Object[] args) throws Throwable {
        long r = ratio();
        switch (m.getName()) {
            case "canConnect": return true;                           // any cable tier
            case "canReceive": return fe.canReceive();
            case "canExtract": return fe.canExtract();
            case "getAmount": return fe.getEnergyStored() / r;
            case "getCapacity": return fe.getMaxEnergyStored() / r;
            case "receive": {
                long eu = (Long) args[0];
                int want = (int) Math.min(Integer.MAX_VALUE, Math.min(eu, Long.MAX_VALUE / r) * r);
                // only whole EU: round the accepted FE down to a multiple of the ratio
                int can = fe.receiveEnergy(want, true);
                int take = (int) (can / r * r);
                if (take <= 0) return 0L;
                if (!(Boolean) args[1]) fe.receiveEnergy(take, false);
                return (long) (take / r);
            }
            case "extract": {
                long eu = (Long) args[0];
                int want = (int) Math.min(Integer.MAX_VALUE, Math.min(eu, Long.MAX_VALUE / r) * r);
                int can = fe.extractEnergy(want, true);
                int take = (int) (can / r * r);
                if (take <= 0) return 0L;
                if (!(Boolean) args[1]) fe.extractEnergy(take, false);
                return (long) (take / r);
            }
            case "hashCode": return System.identityHashCode(proxy);
            case "equals": return proxy == args[0];
            case "toString": return "MDG MI energy (" + fe + ")";
            default:
                if (m.isDefault()) return InvocationHandler.invokeDefault(proxy, m, args);
                throw new UnsupportedOperationException(m.getName());
        }
    }
}
