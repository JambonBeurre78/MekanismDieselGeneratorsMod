package com.jambonbeurre78.mdg.network;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.item.BlueprintItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Choice made in the blueprint selection screen (client to server): the machine of the blueprint in hand. */
@EventBusSubscriber(modid = MDG.MODID)
public record SelectBlueprintPayload(String machine) implements CustomPacketPayload {
    public static final Type<SelectBlueprintPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "select_blueprint"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SelectBlueprintPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.stringUtf8(64), SelectBlueprintPayload::machine, SelectBlueprintPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TYPE, CODEC, SelectBlueprintPayload::handle);
    }

    private static void handle(SelectBlueprintPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> BlueprintItem.select(ctx.player(), payload.machine()));
    }
}
