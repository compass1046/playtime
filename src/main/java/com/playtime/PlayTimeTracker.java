package com.playtime;

import com.playtime.net.PlayTimePayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 服务端计时核心：**纯 tick 计数**，不取系统时钟。
 *
 * <p>口径：服务端每 tick 记 1 个 tick，20 tick = 1 秒，所以「tick 数 × 50ms」就是现实时长。
 * 这样做的好处：
 * <ul>
 *   <li>不再每 tick 调 {@link System#nanoTime()}，热路径只剩一个 `long` 自增；</li>
 *   <li>暂停不用特判——单机暂停菜单时整合服务端根本不 tick，暂停自然不计入；</li>
 *   <li>休眠/最小化同理，进程不跑 tick 就不会被算进时长。</li>
 * </ul>
 *
 * <p>代价：真实 TPS &lt; 20（服务器卡）时按 tick 计会少记一点。对「玩家玩了多久」这个用途
 * 这是可接受的，也是用户明确要的「按分钟、按 tick 计」。
 *
 * <p>每个 tick 的实际工作量：`SESSIONS.isEmpty()` + 一次自增 + 一次取模。
 * 只有每 1 分钟（发送同步包）和每 5 分钟（写存档）才会有额外动作。
 */
public final class PlayTimeTracker {
    /** 1 tick = 50ms。 */
    private static final long MILLIS_PER_TICK = 50L;
    /** 同步频率：1200 tick = 60 秒。 */
    private static final int SYNC_INTERVAL_TICKS = 1_200;
    /** 写存档频率：6000 tick = 5 分钟（登出 / 停服时强制落盘）。 */
    private static final int PERSIST_INTERVAL_TICKS = 6_000;

    /** 在线玩家的会话：只需要两个数字，没有任何每 tick 变化的可变状态。 */
    private static final class Session {
        private final long baseTotalMillis;
        private final long ticksAtLogin;

        private Session(long baseTotalMillis, long ticksAtLogin) {
            this.baseTotalMillis = baseTotalMillis;
            this.ticksAtLogin = ticksAtLogin;
        }

        private long sessionMillis(long nowTicks) {
            long elapsed = nowTicks - ticksAtLogin;
            return elapsed <= 0L ? 0L : elapsed * MILLIS_PER_TICK;
        }

        private long totalMillis(long nowTicks) {
            return baseTotalMillis + sessionMillis(nowTicks);
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    /** 全局 tick 计数（只在有人在线时推进）。 */
    private static long ticks;
    /** 有人刚登录：下一 tick 补发一次快照，防止进服瞬间那个包早于客户端就绪而被丢掉。 */
    private static boolean resyncNextTick;

    private PlayTimeTracker() {
    }

    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayTimeStore store = PlayTimeStore.get(server);
        String name = player.getGameProfile().getName();
        store.beginSession(player.getUUID(), name);

        Session session = new Session(store.total(player.getUUID()), ticks);
        SESSIONS.put(player.getUUID(), session);

        // 进服立刻推一次，HUD 不用等一分钟；下一 tick 再补一次（见 resyncNextTick）
        send(player, session);
        resyncNextTick = true;
    }

    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        flush(player);
        SESSIONS.remove(player.getUUID());
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        MinecraftServer server = event.getServer();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            flush(player);
        }
        SESSIONS.clear();
        ticks = 0L;
        resyncNextTick = false;
    }

    /**
     * 世界保存时顺手落盘：跟着原版自动保存（默认 5 分钟一次）走，崩溃时最多丢一个自动保存周期，
     * 而不是等我们自己的 5 分钟计时器。
     */
    public static void onLevelSave(LevelEvent.Save event) {
        if (SESSIONS.isEmpty() || !(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        // 三个维度各存一份数据，只在主世界那一次统一刷，避免重复写
        if (!level.dimension().equals(Level.OVERWORLD)) {
            return;
        }
        MinecraftServer server = level.getServer();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            flush(player);
        }
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        // 没人在线时连计数都不推进：整条链路只剩一次 isEmpty()
        if (SESSIONS.isEmpty()) {
            return;
        }
        ticks++;
        if (resyncNextTick) {
            resyncNextTick = false;
            MinecraftServer server = event.getServer();
            if (server != null) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    Session session = SESSIONS.get(player.getUUID());
                    if (session != null) {
                        send(player, session);
                    }
                }
            }
        }
        // 99.95% 的 tick 到这里就返回了
        if (ticks % SYNC_INTERVAL_TICKS != 0L) {
            return;
        }

        MinecraftServer server = event.getServer();
        if (server == null) {
            return;
        }
        boolean persist = ticks % PERSIST_INTERVAL_TICKS == 0L;
        PlayTimeStore store = persist ? PlayTimeStore.get(server) : null;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Session session = SESSIONS.get(player.getUUID());
            if (session == null) {
                continue;
            }
            if (persist) {
                store.setTotal(player.getUUID(), player.getGameProfile().getName(), session.totalMillis(ticks));
            }
            send(player, session);
        }
    }

    /** 立刻落盘（登出 / 停服）。 */
    public static void flush(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        MinecraftServer server = player.getServer();
        if (session == null || server == null) {
            return;
        }
        long now = ticks;
        PlayTimeStore.get(server).setTotal(player.getUUID(), player.getGameProfile().getName(),
                session.totalMillis(now));
    }

    /** 本次进入游戏后的在线毫秒数；不在线返回 0。 */
    public static long sessionMillis(UUID id) {
        Session session = SESSIONS.get(id);
        return session == null ? 0L : session.sessionMillis(ticks);
    }

    /** 当前累计毫秒数（存档值 + 本次会话）；不在线返回存档值。 */
    public static long totalMillis(MinecraftServer server, UUID id) {
        Session session = SESSIONS.get(id);
        if (session != null) {
            return session.totalMillis(ticks);
        }
        return PlayTimeStore.get(server).total(id);
    }

    private static void send(ServerPlayer player, Session session) {
        // 只有该玩家真的协商到了 playtime:sync 通道时才发；
        // 没装本 mod 的客户端发过去会被 NeoForge 的 checkPacket 拦下并抛异常。
        if (!NetworkRegistry.hasChannel(player.connection, PlayTimePayload.TYPE.id())) {
            return;
        }
        long now = ticks;
        PacketDistributor.sendToPlayer(player,
                new PlayTimePayload(session.totalMillis(now), session.sessionMillis(now)));
    }
}