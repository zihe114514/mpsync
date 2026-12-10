package yun.shan.mpsync.neoforge;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import yun.shan.mpsync.MpParty;

public final class MpNet {

    private MpNet() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        // optional()：客户端没装本 mod（原版客户端）时也要能进服。不带它，NeoForge 的
        // NetworkComponentNegotiator 会把「服务器有、客户端没有」的非 optional 通道判为谈判失败，
        // 直接断开（neoforge.network.negotiation.failure.vanilla.client.not_supported）。
        PayloadRegistrar registrar = event.registrar("1").optional();
        registrar.playToServer(MpPayloads.C2S.TYPE, MpPayloads.C2S.CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer sp) {
                MpParty.onPacket(sp.getUUID(), payload.data());
            }
        });
        // Client handler is a no-op: real clients are Melodify / MuoniumPlayer (Fabric).
        registrar.playToClient(MpPayloads.S2C.TYPE, MpPayloads.S2C.CODEC, (payload, ctx) -> {});
    }

    public static boolean canSend(ServerPlayer player) {
        try {
            return player.connection.hasChannel(MpPayloads.S2C.TYPE);
        } catch (Throwable ignored) {
            return true;
        }
    }

    public static void send(ServerPlayer player, byte[] payload) {
        try {
            PacketDistributor.sendToPlayer(player, new MpPayloads.S2C(payload));
        } catch (Throwable t) {
            NeoForgePlatform.LOGGER.debug("[mpsync] send failed", t);
        }
    }
}
