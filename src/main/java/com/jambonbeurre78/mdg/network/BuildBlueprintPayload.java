package com.jambonbeurre78.mdg.network;

import com.jambonbeurre78.mdg.MDG;
import com.jambonbeurre78.mdg.item.BlueprintItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Build key pressed (client to server): builds the projection of the blueprint held in the main or off hand. */
@EventBusSubscriber(modid = MDG.MODID)
public record BuildBlueprintPayload() implements CustomPacketPayload {
    public static final BuildBlueprintPayload INSTANCE = new BuildBlueprintPayload();
    public static final Type<BuildBlueprintPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "build_blueprint"));
    public static final StreamCodec<ByteBuf, BuildBlueprintPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TYPE, CODEC, BuildBlueprintPayload::handle);
    }

    private static void handle(BuildBlueprintPayload payload, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            var player = ctx.player();
            InteractionHand hand = player.getMainHandItem().getItem() instanceof BlueprintItem ? InteractionHand.MAIN_HAND
                    : InteractionHand.OFF_HAND;
            if (player.getItemInHand(hand).getItem() instanceof BlueprintItem) BlueprintItem.startBuild(player, hand);
        });
    }
}
