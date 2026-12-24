package com.jambonbeurre78.mdg.registry;

import com.jambonbeurre78.mdg.MDG;
import net.minecraft.core.component.DataComponentType;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    private ModDataComponents() {}

    public static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(MDG.MODID);

    /** Fuel kept in a picked up portable genset. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<SimpleFluidContent>> FUEL =
            COMPONENTS.registerComponentType("fuel", b -> b.persistent(SimpleFluidContent.CODEC)
                    .networkSynchronized(SimpleFluidContent.STREAM_CODEC));

    /** Machine shown by a machine blueprint (MachineType id). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> BLUEPRINT_MACHINE =
            COMPONENTS.registerComponentType("blueprint_machine", b -> b.persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.STRING_UTF8));

    /** Where a machine blueprint projects its machine. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<com.jambonbeurre78.mdg.item.BlueprintItem.Anchor>> BLUEPRINT_ANCHOR =
            COMPONENTS.registerComponentType("blueprint_anchor", b -> b.persistent(com.jambonbeurre78.mdg.item.BlueprintItem.Anchor.CODEC)
                    .networkSynchronized(com.jambonbeurre78.mdg.item.BlueprintItem.Anchor.STREAM_CODEC));

    /** Community engine of a community engine item (id of its data pack definition). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.resources.ResourceLocation>> ENGINE =
            COMPONENTS.registerComponentType("engine", b -> b.persistent(net.minecraft.resources.ResourceLocation.CODEC)
                    .networkSynchronized(net.minecraft.resources.ResourceLocation.STREAM_CODEC));

    /** First connector clicked with an HV wire (the wire goes to the next one). */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<net.minecraft.core.GlobalPos>> HV_WIRE_FROM =
            COMPONENTS.registerComponentType("hv_wire_from", b -> b.persistent(net.minecraft.core.GlobalPos.CODEC)
                    .networkSynchronized(net.minecraft.core.GlobalPos.STREAM_CODEC));
}
