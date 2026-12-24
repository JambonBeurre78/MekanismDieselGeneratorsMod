package com.jambonbeurre78.mdg.hv;

import com.jambonbeurre78.mdg.MDG;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** HV wires to the clients near them (server to client): mode 0 = replace what the client knows, 1 = add, 2 = remove; flat pairs of ends. */
@EventBusSubscriber(modid = MDG.MODID)
public record HvSyncPayload(int mode, List<BlockPos> pairs) implements CustomPacketPayload {
    public static final Type<HvSyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "hv_sync"));
    public static final StreamCodec<ByteBuf, HvSyncPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HvSyncPayload::mode,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), HvSyncPayload::pairs,
            HvSyncPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToClient(TYPE, CODEC, HvSyncPayload::handle);
    }

    private static void handle(HvSyncPayload p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> com.jambonbeurre78.mdg.client.render.HvWireRenderer.apply(p.mode(), p.pairs()));
    }
}
