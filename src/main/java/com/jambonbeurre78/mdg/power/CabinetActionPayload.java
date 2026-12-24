package com.jambonbeurre78.mdg.power;

import com.jambonbeurre78.mdg.MDG;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Cabinet panel button or field (client to server): action (PowerCabinetBlockEntity.ACT_*) on feeder `slot` (incomer /
 * tie: 0), with a value (rating, FE/t) or a text (feeder name). The server applies it only for a player who has that
 * cabinet's panel open.
 */
@EventBusSubscriber(modid = MDG.MODID)
public record CabinetActionPayload(BlockPos pos, int action, int slot, int value, String text) implements CustomPacketPayload {
    public static final Type<CabinetActionPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(MDG.MODID, "cabinet_action"));
    public static final StreamCodec<ByteBuf, CabinetActionPayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, CabinetActionPayload::pos,
            ByteBufCodecs.VAR_INT, CabinetActionPayload::action,
            ByteBufCodecs.VAR_INT, CabinetActionPayload::slot,
            ByteBufCodecs.VAR_INT, CabinetActionPayload::value,
            ByteBufCodecs.stringUtf8(64), CabinetActionPayload::text,
            CabinetActionPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    @SubscribeEvent
    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(TYPE, CODEC, CabinetActionPayload::handle);
    }

    private static void handle(CabinetActionPayload p, IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            Player player = ctx.player();
            if (!(player.containerMenu instanceof CabinetMenu m) || !m.pos.equals(p.pos())) return;
            apply(player.level(), p);
        });
    }

    /** Applies the action to the cabinet at pos (server side; game tests call this directly). */
    public static boolean apply(Level level, CabinetActionPayload p) {
        if (level.isClientSide || !level.hasChunkAt(p.pos())) return false;
        if (!(level.getBlockEntity(p.pos()) instanceof PowerCabinetBlockEntity c) || c.main() != c) return false;
        if (p.slot() < 0 || p.slot() > 3 || p.value() < 0) return false;
        c.action(p.action(), p.slot(), p.value(), p.text());
        return true;
    }
}
