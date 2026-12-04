package com.playtime;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 存档数据（world/data/playtime_players.dat）：所有玩家（含已离线）的累计现实游玩时长。
 *
 * <p>为什么不用玩家自己的 persistentData：排行榜需要离线玩家的数据，而且存档数据
 * 只有一个写入点，能避免「玩家文件」和「排行榜」两份数据对不上。
 */
public class PlayTimeStore extends SavedData {
    private static final String NAME = "playtime_players";

    /** 单个玩家的累计记录。 */
    public static final class Entry {
        private String name = "";
        private long totalMillis;
        private long firstJoinMillis;
        private long lastSeenMillis;
        private int sessions;

        public String name() {
            return name;
        }

        public long totalMillis() {
            return totalMillis;
        }

        public long firstJoinMillis() {
            return firstJoinMillis;
        }

        public long lastSeenMillis() {
            return lastSeenMillis;
        }

        public int sessions() {
            return sessions;
        }
    }

    /** 给排行榜/指令用的只读快照。 */
    public record PlayerTotal(UUID id, String name, long totalMillis, long firstJoinMillis, int sessions) {
    }

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    public long total(UUID id) {
        Entry entry = entries.get(id);
        return entry == null ? 0L : entry.totalMillis;
    }

    public Entry entry(UUID id) {
        return entries.get(id);
    }

    /**
     * 写入累计时长（幂等：值没变就不标脏，避免每秒都触发存档写入）。
     */
    public void setTotal(UUID id, String name, long totalMillis) {
        Entry entry = entries.get(id);
        if (entry == null) {
            entry = new Entry();
            entries.put(id, entry);
        }
        boolean dirty = false;
        long clamped = Math.max(0L, totalMillis);
        if (entry.totalMillis != clamped) {
            entry.totalMillis = clamped;
            dirty = true;
        }
        if (name != null && !name.isEmpty() && !name.equals(entry.name)) {
            entry.name = name;
            dirty = true;
        }
        if (dirty) {
            entry.lastSeenMillis = System.currentTimeMillis();
            setDirty();
        }
    }

    /** 玩家登录时调用：补首次进入时间、会话数 +1。 */
    public void beginSession(UUID id, String name) {
        Entry entry = entries.get(id);
        if (entry == null) {
            entry = new Entry();
            entries.put(id, entry);
        }
        long now = System.currentTimeMillis();
        if (entry.firstJoinMillis <= 0L) {
            entry.firstJoinMillis = now;
        }
        entry.lastSeenMillis = now;
        if (name != null && !name.isEmpty()) {
            entry.name = name;
        }
        entry.sessions++;
        setDirty();
    }

    /** 按累计时长从多到少排序。 */
    public List<PlayerTotal> top(int limit) {
        List<PlayerTotal> all = new ArrayList<>(entries.size());
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            Entry v = e.getValue();
            all.add(new PlayerTotal(e.getKey(), v.name, v.totalMillis, v.firstJoinMillis, v.sessions));
        }
        all.sort(Comparator.comparingLong(PlayerTotal::totalMillis).reversed());
        if (limit > 0 && all.size() > limit) {
            return new ArrayList<>(all.subList(0, limit));
        }
        return all;
    }

    /** 存档里出现过的所有玩家名（指令补全用；可能有重名不同大小写）。 */
    public List<String> names() {
        List<String> out = new ArrayList<>(entries.size());
        for (Entry entry : entries.values()) {
            if (entry.name != null && !entry.name.isEmpty()) {
                out.add(entry.name);
            }
        }
        return out;
    }

    /** 按玩家名查找（不区分大小写），用于查离线玩家。 */
    public PlayerTotal byName(String name) {
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            Entry v = e.getValue();
            if (v.name != null && v.name.equalsIgnoreCase(name)) {
                return new PlayerTotal(e.getKey(), v.name, v.totalMillis, v.firstJoinMillis, v.sessions);
            }
        }
        return null;
    }

    public static PlayTimeStore get(MinecraftServer server) {
        // 第三个参数（DataFixTypes）不能为 null：DimensionDataStorage 读盘时会无条件调用
        // DataFixTypes.update(...)，为 null 会抛 NPE 并被吞掉，表现为「每次重进世界时长清零」。
        SavedData.Factory<PlayTimeStore> factory =
                new SavedData.Factory<>(PlayTimeStore::new, PlayTimeStore::load, DataFixTypes.LEVEL);
        return server.overworld().getDataStorage().computeIfAbsent(factory, NAME);
    }

    public static PlayTimeStore load(CompoundTag tag, HolderLookup.Provider registries) {
        PlayTimeStore data = new PlayTimeStore();
        ListTag list = tag.getList("Players", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag item = list.getCompound(i);
            try {
                UUID id = UUID.fromString(item.getString("Id"));
                Entry entry = new Entry();
                entry.name = item.getString("Name");
                entry.totalMillis = Math.max(0L, item.getLong("Total"));
                entry.firstJoinMillis = item.getLong("First");
                entry.lastSeenMillis = item.getLong("Last");
                entry.sessions = Math.max(0, item.getInt("Sessions"));
                data.entries.put(id, entry);
            } catch (IllegalArgumentException ignored) {
                // 损坏的条目直接跳过，不让它把整份存档读崩
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            CompoundTag item = new CompoundTag();
            Entry v = e.getValue();
            item.putString("Id", e.getKey().toString());
            item.putString("Name", v.name == null ? "" : v.name);
            item.putLong("Total", v.totalMillis);
            item.putLong("First", v.firstJoinMillis);
            item.putLong("Last", v.lastSeenMillis);
            item.putInt("Sessions", v.sessions);
            list.add(item);
        }
        tag.put("Players", list);
        return tag;
    }
}