package com.playtime.client;

import com.playtime.PlayTimeConfig;
import com.playtime.PlayTimeFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * HUD：在屏幕某个角落实时显示现实游玩时长，**分钟粒度**。
 *
 * <p>渲染循环里每一帧都会被调用，所以这里的原则是「每帧只做画图」：
 * <ul>
 *   <li>显示的文本按「分钟」缓存：只有屏幕上要显示的那一分钟变了才重新拼字符串、量宽度，
 *       也就是一分钟最多重建一次；</li>
 *   <li>时间推进在客户端 tick 里做（见 {@link ClientPlayTimeState#tick}），渲染路径只读字段；</li>
 *   <li>配置项（显示哪几行、背景、角落）跟着缓存一起刷新，热路径不碰配置对象。</li>
 * </ul>
 */
public final class PlayTimeHud {
    private static final int PADDING = 3;
    private static final int LINE_HEIGHT = 10;
    private static final int MAX_LINES = 2;
    private static final Component[] NO_LINES = new Component[0];
    private static final long MILLIS_PER_MINUTE = 60_000L;

    /** 运行时开关（P 键），初值取配置。 */
    private static Boolean visible;

    // ---- 每帧复用的缓存（分钟级刷新）----
    private static Component[] lines = NO_LINES;
    private static int lineCount;
    private static int boxWidth;
    private static int boxHeight;
    private static boolean right;
    private static boolean bottom;
    private static boolean background;
    private static long cachedTotalMinute = Long.MIN_VALUE;
    private static long cachedSessionMinute = Long.MIN_VALUE;
    private static boolean cacheValid;

    private PlayTimeHud() {
    }

    public static void toggle() {
        visible = !isVisible();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(
                    Component.literal(isVisible() ? "游玩时长 HUD：开" : "游玩时长 HUD：关")
                            .withStyle(isVisible() ? ChatFormatting.GREEN : ChatFormatting.GRAY),
                    true);
        }
    }

    private static boolean isVisible() {
        if (visible == null) {
            visible = PlayTimeConfig.HUD_ENABLED.get();
        }
        return visible;
    }

    /** 退出世界时重置，让下次进服的开关状态重新读配置。 */
    public static void resetVisibility() {
        visible = null;
        invalidate();
    }

    /** 让缓存失效（配置改动、退出世界时调用）。 */
    public static void invalidate() {
        cacheValid = false;
        cachedTotalMinute = Long.MIN_VALUE;
        cachedSessionMinute = Long.MIN_VALUE;
    }

    public static void render(GuiGraphics graphics, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || !isVisible()) {
            return;
        }
        if (!ClientPlayTimeState.synced()) {
            return;
        }

        long total = ClientPlayTimeState.total();
        long session = ClientPlayTimeState.session();
        long totalMinute = total / MILLIS_PER_MINUTE;
        long sessionMinute = session / MILLIS_PER_MINUTE;

        if (!cacheValid || totalMinute != cachedTotalMinute || sessionMinute != cachedSessionMinute) {
            rebuild(mc, total, session, totalMinute, sessionMinute);
        }
        if (lineCount == 0) {
            return;
        }

        int screenWidth = graphics.guiWidth();
        int screenHeight = graphics.guiHeight();
        int x = right ? screenWidth - boxWidth - 4 : 4;
        int y = bottom ? screenHeight - boxHeight - 4 : 4;

        if (background) {
            graphics.fill(x, y, x + boxWidth, y + boxHeight, 0x66000000);
        }

        int textY = y + PADDING - 1;
        for (int i = 0; i < lineCount; i++) {
            graphics.drawString(mc.font, lines[i], x + PADDING, textY, 0xFFFFFFFF, true);
            textY += LINE_HEIGHT;
        }
    }

    /** 显示内容跨过整分钟时重建一次文本缓存。 */
    private static void rebuild(Minecraft mc, long total, long session, long totalMinute, long sessionMinute) {
        PlayTimeConfig.Corner corner = PlayTimeConfig.CORNER.get();
        background = PlayTimeConfig.SHOW_BACKGROUND.get();
        right = corner == PlayTimeConfig.Corner.TOP_RIGHT || corner == PlayTimeConfig.Corner.BOTTOM_RIGHT;
        bottom = corner == PlayTimeConfig.Corner.BOTTOM_LEFT || corner == PlayTimeConfig.Corner.BOTTOM_RIGHT;

        Component[] out = new Component[MAX_LINES];
        int count = 0;
        int textWidth = 0;

        if (PlayTimeConfig.SHOW_TOTAL.get()) {
            Component line = label("累计 ").append(value(PlayTimeFormat.pretty(total)));
            out[count++] = line;
            textWidth = mc.font.width(line);
        }
        if (PlayTimeConfig.SHOW_SESSION.get()) {
            Component line = label("本次 ").append(value(PlayTimeFormat.clock(session)));
            out[count++] = line;
            textWidth = Math.max(textWidth, mc.font.width(line));
        }

        lines = count == 0 ? NO_LINES : out;
        lineCount = count;
        boxWidth = textWidth + PADDING * 2;
        boxHeight = count * LINE_HEIGHT + PADDING * 2 - 1;
        cachedTotalMinute = totalMinute;
        cachedSessionMinute = sessionMinute;
        cacheValid = true;
    }

    private static MutableComponent label(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    private static MutableComponent value(String text) {
        return Component.literal(text).withStyle(ChatFormatting.WHITE);
    }
}