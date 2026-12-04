package com.playtime.client;

/**
 * 客户端持有的时长快照 + 本地 tick 补时。
 *
 * <p>服务端每分钟推一次权威值，客户端在两次推送之间用**客户端 tick** 自己补上：
 * 20 tick = 1 秒，所以补时就是「本地 tick 数 × 50ms」。这里不碰 {@link System#nanoTime()}，
 * 每次客户端 tick 只做一个 `long` 自增。
 *
 * <ul>
 *   <li>`frozen`（单机暂停）时不自增，暂停时间不会被算进去；</li>
 *   <li>补时上限 {@link #MAX_LOCAL_TICKS} = 一个同步周期（60 秒），下一个包到达时校准归零；</li>
 *   <li>读接口是纯算术，渲染循环里可以直接调。</li>
 * </ul>
 */
public final class ClientPlayTimeState {
    private static final long MILLIS_PER_TICK = 50L;
    /** 允许的最大本地补时：1200 tick = 60 秒 = 一个同步周期。 */
    private static final long MAX_LOCAL_TICKS = 1_200L;

    private static long totalSnapshot;
    private static long sessionSnapshot;
    private static long localTicks;
    private static boolean synced;

    private ClientPlayTimeState() {
    }

    public static void accept(long totalMillis, long sessionMillis) {
        totalSnapshot = Math.max(0L, totalMillis);
        sessionSnapshot = Math.max(0L, sessionMillis);
        localTicks = 0L;
        synced = true;
    }

    /** 客户端 tick 里调用；暂停时传 true。 */
    public static void tick(boolean frozen) {
        if (!synced || frozen) {
            return;
        }
        if (localTicks < MAX_LOCAL_TICKS) {
            localTicks++;
        }
    }

    /** 累计时长（快照 + 本地补时），毫秒。 */
    public static long total() {
        return totalSnapshot + localTicks * MILLIS_PER_TICK;
    }

    /** 本次会话时长（快照 + 本地补时），毫秒。 */
    public static long session() {
        return sessionSnapshot + localTicks * MILLIS_PER_TICK;
    }

    public static boolean synced() {
        return synced;
    }

    /** 退出世界时清空，避免下次进服前闪一下上个世界的数字。 */
    public static void reset() {
        totalSnapshot = 0L;
        sessionSnapshot = 0L;
        localTicks = 0L;
        synced = false;
    }
}