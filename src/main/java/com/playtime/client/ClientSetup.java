package com.playtime.client;

import com.playtime.PlayTime;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/**
 * 客户端初始化：注册按键（P 开关 HUD）、注册 HUD 图层、每 tick 推进本地计时。
 */
public final class ClientSetup {
    private static KeyMapping toggleHud;

    private ClientSetup() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(ClientSetup::registerKeys);
        modBus.addListener(ClientSetup::registerGuiLayers);
        NeoForge.EVENT_BUS.addListener(ClientSetup::onClientTick);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        toggleHud = new KeyMapping(
                "key.playtime.toggle_hud",
                GLFW.GLFW_KEY_P,
                "key.categories.playtime");
        event.register(toggleHud);
    }

    private static void registerGuiLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(
                VanillaGuiLayers.HOTBAR,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(PlayTime.MODID, "hud"),
                PlayTimeHud::render);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (toggleHud != null && toggleHud.consumeClick()) {
            PlayTimeHud.toggle();
        }

        if (mc.player == null) {
            // 退出世界后清掉上个世界的数字与 HUD 缓存，避免下次进服前闪一下旧值
            if (ClientPlayTimeState.synced()) {
                ClientPlayTimeState.reset();
                PlayTimeHud.resetVisibility();
            }
            return;
        }

        // 本地补时在这里推进（20 次/秒，纯 tick 计数），渲染路径只读结果；单机暂停时不累加
        ClientPlayTimeState.tick(mc.isPaused());
    }
}