package com.playtime;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * 客户端配置（config/playtime-client.toml）：只影响 HUD 的显示方式，不影响服务端计时。
 */
public final class PlayTimeConfig {
    /** HUD 贴哪个角。 */
    public enum Corner {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue HUD_ENABLED;
    public static final ModConfigSpec.BooleanValue SHOW_TOTAL;
    public static final ModConfigSpec.BooleanValue SHOW_SESSION;
    public static final ModConfigSpec.BooleanValue SHOW_BACKGROUND;
    public static final ModConfigSpec.EnumValue<Corner> CORNER;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment("游玩时长 HUD 显示设置").push("hud");
        HUD_ENABLED = builder
                .comment("进入游戏时是否默认显示 HUD（游戏内按 P 键可随时开关）")
                .define("enabled", true);
        SHOW_TOTAL = builder
                .comment("是否显示「累计」一行（该存档里的总游玩时长）")
                .define("showTotal", true);
        SHOW_SESSION = builder
                .comment("是否显示「本次」一行（本次进入游戏后的时长）")
                .define("showSession", true);
        SHOW_BACKGROUND = builder
                .comment("是否绘制半透明底板，避免文字与场景糊在一起")
                .define("background", true);
        CORNER = builder
                .comment("HUD 所在角落：TOP_LEFT / TOP_RIGHT / BOTTOM_LEFT / BOTTOM_RIGHT")
                .defineEnum("corner", Corner.TOP_LEFT);
        builder.pop();

        SPEC = builder.build();
    }

    private PlayTimeConfig() {
    }
}