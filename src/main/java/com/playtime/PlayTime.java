package com.playtime;

import com.playtime.client.ClientSetup;
import com.playtime.net.PlayTimePayload;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/**
 * 主入口：注册配置、同步包、指令与事件监听。
 *
 * <p>玩法：服务端按「现实时长」统计每名玩家的在线时长（纯 tick 计数，20 tick = 1 秒），
 * 每分钟同步一次给客户端（客户端用本地 tick 补时，所以 HUD 上的分钟数是平滑走到下一格的），
 * 每分钟/每 5 分钟/世界保存时落盘。
 */
@Mod(PlayTime.MODID)
public class PlayTime {
    public static final String MODID = "playtime";

    public PlayTime(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, PlayTimeConfig.SPEC);

        modBus.addListener(PlayTime::registerPayloads);

        NeoForge.EVENT_BUS.addListener(PlayTimeTracker::onServerTick);
        NeoForge.EVENT_BUS.addListener(PlayTimeTracker::onPlayerLogin);
        NeoForge.EVENT_BUS.addListener(PlayTimeTracker::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(PlayTimeTracker::onServerStopping);
        NeoForge.EVENT_BUS.addListener(PlayTimeTracker::onLevelSave);
        NeoForge.EVENT_BUS.addListener(PlayTimeCommands::register);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientSetup.init(modBus);
        }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // optional()：没装本 mod 的客户端（原版 / 只装 NeoForge 的朋友）也能进服，只是看不到 HUD。
        event.registrar("1").optional().playToClient(
                PlayTimePayload.TYPE,
                PlayTimePayload.STREAM_CODEC,
                PlayTimePayload::handle);
    }
}