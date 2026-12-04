package com.playtime.net;

import com.playtime.PlayTime;
import com.playtime.client.ClientPlayTimeState;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * 服务端 -> 客户端：该玩家「累计」与「本次」的实时游玩时长（毫秒）。
 *
 * <p>每分钟一个 16 字节的小包；客户端收到后按自己的 tick 数补时，
 * 所以屏幕上的分钟数会在正确的时刻跳格，而不会等到下一个包才变。
 */
public record PlayTimePayload(long totalMillis, long sessionMillis) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<PlayTimePayload> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(PlayTime.MODID, "sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, PlayTimePayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public PlayTimePayload decode(RegistryFriendlyByteBuf buf) {
                    return new PlayTimePayload(buf.readLong(), buf.readLong());
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, PlayTimePayload payload) {
                    buf.writeLong(payload.totalMillis());
                    buf.writeLong(payload.sessionMillis());
                }
            };

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(PlayTimePayload payload, IPayloadContext context) {
        // 注意：lambda 里引用客户端类，只有客户端真的收到包时才会加载，服务端安全
        context.enqueueWork(() -> ClientPlayTimeState.accept(payload.totalMillis(), payload.sessionMillis()));
    }
}