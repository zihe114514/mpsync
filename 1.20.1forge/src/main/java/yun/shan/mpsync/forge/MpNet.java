package yun.shan.mpsync.forge;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.event.EventNetworkChannel;
import yun.shan.mpsync.MpParty;
import yun.shan.mpsync.net.Proto;

/**
 * Forge 1.20.1 networking via vanilla custom-payload channels {@code mpsync:c2s}/{@code mpsync:s2c}.
 * Bytes are the same {@link Proto} frames Fabric/Paper write — no SimpleChannel discriminator.
 */
public final class MpNet {

    private MpNet() {}

    public static final ResourceLocation C2S = new ResourceLocation(Proto.NAMESPACE, Proto.C2S_PATH);
    public static final ResourceLocation S2C = new ResourceLocation(Proto.NAMESPACE, Proto.S2C_PATH);

    private static EventNetworkChannel C2S_CH;
    private static EventNetworkChannel S2C_CH;

    public static void register() {
        C2S_CH = NetworkRegistry.newEventChannel(C2S, () -> "1", s -> true, s -> true);
        S2C_CH = NetworkRegistry.newEventChannel(S2C, () -> "1", s -> true, s -> true);
        C2S_CH.addListener(MpNet::onC2S);
    }

    // 1.20.1 原版服务端的客户端上行自定义数据包上限为 32767 字节
    // 按道理来说放得下，批量歌单或很长的字段可能超限并导致断线
    /**
     * C2S 包（PLAY_TO_SERVER）投递的事件类是 {@code ClientCustomPayloadEvent} ——
     * 事件名里的 Client 说的是「包从客户端来」，不是在哪处理。收
     * {@code ServerCustomPayloadEvent} 的话类型对不上，监听器永远不触发，
     * 整个服务端对 C2S 失聪（vanilla 侧只会在客户端看到 Unknown packet）。
     */
    private static void onC2S(NetworkEvent.ClientCustomPayloadEvent event) {
        FriendlyByteBuf buf = event.getPayload();
        if (buf == null) return;
        byte[] data = new byte[buf.readableBytes()];
        buf.readBytes(data);
        NetworkEvent.Context ctx = event.getSource().get();
        ServerPlayer player = ctx.getSender();
        if (player != null) MpParty.onPacket(player.getUUID(), data);
        ctx.setPacketHandled(true);
    }

    /**
     * 对端没装本 mod 时返回 false —— 原版客户端没有这条通道，发过去只会被当作未知载荷丢掉，
     * 白白占带宽。core 的 {@code Net} 另外还认「收到过帧」作为能力证明（ViaVersion 之类的
     * 协议桥可能不上报通道），所以这里只做否定判定，绝不断言对端一定收不到。
     *
     * <p>1.20.1 与 1.21+ 的 API 不同：这里是
     * {@code EventNetworkChannel.isRemotePresent(Connection)}；连接对象取
     * {@code ServerPlayer.connection.connection}（{@code ServerGamePacketListenerImpl#connection}，
     * 由 Forge 的 access transformer 从 private 放开成 public）。</p>
     */
    public static boolean canSend(ServerPlayer player) {
        if (player == null || S2C_CH == null) return false;
        try {
            return S2C_CH.isRemotePresent(player.connection.connection);
        } catch (Throwable ignored) {
            // 字段被别的加载器改回 private、或连接已经断开 —— 宁可多发一帧，也不要把能收的人静音。
            return true;
        }
    }

    public static void send(ServerPlayer player, byte[] payload) {
        if (player == null || payload == null) return;
        try {
            FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload));
            player.connection.send(new ClientboundCustomPayloadPacket(S2C, buf));
        } catch (Throwable t) {
            ForgePlatform.LOGGER.debug("[mpsync] send failed", t);
        }
    }
}
