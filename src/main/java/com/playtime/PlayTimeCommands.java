package com.playtime;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 指令：/playtime、/playtime top [n]、/playtime <玩家名>。
 *
 * <p>不限制权限等级：这是纯统计信息，单人包里也不需要 op 才能看。
 */
public final class PlayTimeCommands {
    private static final int DEFAULT_TOP = 10;

    private PlayTimeCommands() {
    }

    public static void register(RegisterCommandsEvent event) {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("playtime")
                .executes(ctx -> self(ctx.getSource()))
                .then(Commands.literal("top")
                        .executes(ctx -> top(ctx.getSource(), DEFAULT_TOP))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 100))
                                .executes(ctx -> top(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "count")))))
                .then(Commands.argument("player", StringArgumentType.word())
                        // 补全：在线玩家 + 存档里所有出现过的名字（离线也能查）
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                knownNames(ctx.getSource().getServer()), builder))
                        .executes(ctx -> other(ctx.getSource(), StringArgumentType.getString(ctx, "player"))));

        event.getDispatcher().register(root);
    }

    /** 指令补全用的名字表：在线优先，再接存档里的历史玩家（大小写不敏感去重）。 */
    private static List<String> knownNames(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            String name = p.getGameProfile().getName();
            if (name != null && seen.add(name.toLowerCase(Locale.ROOT))) {
                out.add(name);
            }
        }
        for (String name : PlayTimeStore.get(server).names()) {
            if (seen.add(name.toLowerCase(Locale.ROOT))) {
                out.add(name);
            }
        }
        return out;
    }

    private static int self(CommandSourceStack source) {
        ServerPlayer player = source.getPlayer();
        MinecraftServer server = source.getServer();
        if (player == null) {
            source.sendSuccess(() -> Component.literal("请在游戏内使用，或指定玩家名：/playtime <玩家名>")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        long total = PlayTimeTracker.totalMillis(server, player.getUUID());
        long session = PlayTimeTracker.sessionMillis(player.getUUID());
        PlayTimeStore.Entry entry = PlayTimeStore.get(server).entry(player.getUUID());
        int sessions = entry == null ? 1 : entry.sessions();

        source.sendSuccess(() -> Component.literal("你的现实游玩时长").withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal(" · 累计：").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(PlayTimeFormat.full(total)).withStyle(ChatFormatting.WHITE)), false);
        source.sendSuccess(() -> Component.literal(" · 本次：").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(PlayTimeFormat.pretty(session)).withStyle(ChatFormatting.WHITE)), false);
        source.sendSuccess(() -> Component.literal(" · 共进入 " + sessions + " 次")
                .withStyle(ChatFormatting.DARK_GRAY), false);
        return 1;
    }

    private static int other(CommandSourceStack source, String name) {
        MinecraftServer server = source.getServer();
        ServerPlayer online = server.getPlayerList().getPlayerByName(name);
        if (online != null) {
            long total = PlayTimeTracker.totalMillis(server, online.getUUID());
            long session = PlayTimeTracker.sessionMillis(online.getUUID());
            source.sendSuccess(() -> Component.literal(name + " 的现实游玩时长").withStyle(ChatFormatting.GOLD), false);
            source.sendSuccess(() -> Component.literal(" · 累计：").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(PlayTimeFormat.full(total)).withStyle(ChatFormatting.WHITE)), false);
            source.sendSuccess(() -> Component.literal(" · 本次：").withStyle(ChatFormatting.GRAY)
                    .append(Component.literal(PlayTimeFormat.pretty(session)).withStyle(ChatFormatting.WHITE)), false);
            return 1;
        }
        PlayTimeStore.PlayerTotal record = PlayTimeStore.get(server).byName(name);
        if (record == null) {
            source.sendSuccess(() -> Component.literal("没有找到玩家「" + name + "」的游玩记录。")
                    .withStyle(ChatFormatting.RED), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal(record.name() + "（离线）的现实游玩时长")
                .withStyle(ChatFormatting.GOLD), false);
        source.sendSuccess(() -> Component.literal(" · 累计：").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(PlayTimeFormat.full(record.totalMillis())).withStyle(ChatFormatting.WHITE)), false);
        source.sendSuccess(() -> Component.literal(" · 共进入 " + record.sessions() + " 次")
                .withStyle(ChatFormatting.DARK_GRAY), false);
        return 1;
    }

    private static int top(CommandSourceStack source, int count) {
        MinecraftServer server = source.getServer();
        // 先取全量再替换在线玩家的实时值，最后才截断——否则「在线但存档排名在 N 名之外」
        // 的玩家永远进不了榜（按存档值截断会把他剪掉，替换实时值也救不回来）。
        List<PlayTimeStore.PlayerTotal> list = new ArrayList<>(PlayTimeStore.get(server).top(0));
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            // 在线玩家的存档值可能落后最多 1 分钟，直接读内存里的实时值
            long live = PlayTimeTracker.totalMillis(server, online.getUUID());
            for (int i = 0; i < list.size(); i++) {
                if (list.get(i).id().equals(online.getUUID())) {
                    PlayTimeStore.PlayerTotal old = list.get(i);
                    list.set(i, new PlayTimeStore.PlayerTotal(
                            old.id(), old.name(), live, old.firstJoinMillis(), old.sessions()));
                }
            }
        }
        if (list.isEmpty()) {
            source.sendSuccess(() -> Component.literal("还没有任何游玩记录。").withStyle(ChatFormatting.RED), false);
            return 0;
        }
        list.sort((a, b) -> Long.compare(b.totalMillis(), a.totalMillis()));
        if (count > 0 && list.size() > count) {
            list = new ArrayList<>(list.subList(0, count));
        }
        final List<PlayTimeStore.PlayerTotal> ranked = list;
        final int shown = ranked.size();

        source.sendSuccess(() -> Component.literal("游玩时长排行榜（前 " + shown + " 名）")
                .withStyle(ChatFormatting.GOLD), false);
        for (int i = 0; i < shown; i++) {
            PlayTimeStore.PlayerTotal p = ranked.get(i);
            boolean online = server.getPlayerList().getPlayer(p.id()) != null;
            String prefix = (i + 1) + ". ";
            ChatFormatting color = i == 0 ? ChatFormatting.YELLOW : ChatFormatting.WHITE;
            source.sendSuccess(() -> Component.literal(prefix).withStyle(ChatFormatting.DARK_GRAY)
                    .append(Component.literal(p.name() == null || p.name().isEmpty() ? "(未知)" : p.name())
                            .withStyle(color))
                    .append(Component.literal(online ? " ●" : "").withStyle(ChatFormatting.GREEN))
                    .append(Component.literal("  " + PlayTimeFormat.full(p.totalMillis()))
                            .withStyle(ChatFormatting.GRAY)), false);
        }
        return shown;
    }
}