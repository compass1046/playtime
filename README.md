# Play Time · 游玩时长统计

> 一个 NeoForge 1.21.1 模组：按**现实时间**统计每名玩家的游玩时长，累计值写进存档，HUD 常驻显示，`/playtime` 随时可查，还带一个跨玩家排行榜。

[English? 暂无](README.md) · [MIT License](LICENSE)

---

## 这是什么

Minecraft 自带的统计里只有「游戏内天数」和「游玩时间」这种粗粒度数字，而且换存档就重来。这个模组记录的是**你坐在电脑前真实花了多少时间**：

- 每名玩家一份记录，**按存档独立**（换存档重新算，同一个存档里所有人一起累计）；
- 累计时长写进存档的 `SavedData`，关游戏、重启服务器都不会丢；
- 屏幕上常驻一个小 HUD，显示「累计」和「本次」两行；
- `/playtime` 查自己，`/playtime top` 看排行榜，`/playtime <玩家名>` 查别人（**离线玩家也能查**）。

## 功能一览

| 项目 | 行为 |
| --- | --- |
| 计时对象 | 每名玩家的现实游玩时长（服务端按 tick 累计，20 tick = 1 秒） |
| 累计时长 | 该存档里这名玩家的总时长，永久保存 |
| 本次时长 | 从这次进服到现在 |
| HUD | 屏幕角落两行文字：「累计」+「本次」，可关、可换角、可去底板 |
| 开关 HUD | 游戏内按 `P`（按键可在「选项 → 控制」里改） |
| 显示精度 | 分钟（`3 天 4:06`、`76:06`、`76.1 小时` 三种写法按场景切换） |
| 排行榜 | `/playtime top [n]`，默认前 10，最多 100 |
| 查询他人 | `/playtime <玩家名>`，在线的取实时值，离线的取存档值 |
| 持久化 | 每 5 分钟落盘一次；登出、停服、存世界时强制落盘 |
| 单人暂停 | 打开暂停菜单时服务端不跑 tick，这段时间**不计入** |
| 联机 | 网络通道是「可选」的：朋友没装这个模组也能进服，只是看不到 HUD |

## 环境要求

| 依赖 | 版本 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.x（用 21.1.268 开发与构建） |
| 客户端/服务端 | 两边都可以装；HUD 需要客户端装，统计与命令在服务端 |

## 安装

1. 把 `playtime-1.21.1-1.0.0.jar` 放进 `.minecraft/mods/`（服务器则是服务器的 `mods/`）；
2. 启动游戏。第一次启动会在 `config/` 下生成 `playtime-client.toml`；
3. 进世界后左上角应该出现 `累计 … / 本次 …` 两行字，按 `P` 可以隐藏。

> 单人游戏和服务器用的是同一套逻辑；数据存在**存档**里，所以不同存档的时长互不影响。

## 使用

### HUD

默认在左上角，两行：

```
累计 3 天 4:06
本次 1:23
```

- `P` 键开关（提示会出现在聊天栏底部）；
- 位置、显示哪几行、要不要半透明底板，改 `config/playtime-client.toml`（见下）。

### 命令

| 命令 | 作用 |
| --- | --- |
| `/playtime` | 看自己的累计 / 本次 / 进入次数 |
| `/playtime top` | 排行榜前 10 |
| `/playtime top 25` | 排行榜前 25（1–100） |
| `/playtime <玩家名>` | 查指定玩家（支持 Tab 补全，含离线玩家） |

输出示例：

```
你的现实游玩时长
 · 累计：3 天 4:06（76.1 小时）
 · 本次：1:23
 · 共进入 42 次
```

> 命令没有额外权限限制：任何玩家都能查自己和看排行榜。如果不想让普通玩家看到别人的时长，可以在服务端用权限插件把 `/playtime` 限给 OP。

## 配置

`config/playtime-client.toml`（纯客户端，只影响 HUD 显示，不影响计时）：

```toml
[hud]
    # 进入游戏时是否默认显示 HUD（游戏内按 P 键可随时开关）
    enabled = true
    # 是否显示「累计」一行（该存档里的总游玩时长）
    showTotal = true
    # 是否显示「本次」一行（本次进入游戏后的时长）
    showSession = true
    # 是否绘制半透明底板，避免文字与场景糊在一起
    background = true
    # HUD 所在角落：TOP_LEFT / TOP_RIGHT / BOTTOM_LEFT / BOTTOM_RIGHT
    corner = "TOP_LEFT"
```

改完需要重新进入世界才生效（HUD 在进服时读取配置）。

## 数据存放

- 位置：`<存档>/data/playtime_players.dat`（`SavedData`，NBT 格式）；
- 内容：每名玩家一条记录 —— 累计毫秒、首次进入时间、进入次数、最后在线时间、最后使用的名字；
- 备份存档时把这个文件一起带走即可；删掉它等于清空这个存档的所有统计。

## 计时规则

| 情况 | 是否计时 |
| --- | --- |
| 正常游戏中 | 计 |
| 单人打开暂停菜单 | 不计（服务端 tick 停了） |
| 玩家退出 | 停止，并立即落盘 |
| 服务器卡顿（TPS < 20） | 会**少记**：tick 变慢，秒数也跟着变慢 |
| 挂机 | 计（人还在服务器里） |

**为什么按 tick 而不是读系统时钟？** 每 tick 读一次 `System.nanoTime()` 看起来更准，但那是每秒 20 次的系统调用，而且一旦系统休眠、进程被挂起、或者玩家把游戏最小化放一晚上，墙钟差值会瞬间变得巨大。按 tick 计数把开销压到「每 tick 一次整数加法」，代价是 TPS 低时会少记 —— 对「玩了多久」这个用途，少记比虚高更可接受。

## 工作原理（给好奇的人）

1. `PlayTimeTracker` 监听 `ServerTickEvent.Post`，每 tick 给在线玩家的会话计数器 +1；
2. 每 1200 tick（60 秒）向客户端发一次 `PlayTimePayload`（累计毫秒 + 本次毫秒，两个 `long`）；
3. 客户端 `ClientPlayTimeState` 收到后存快照，之后**自己按 tick 累加**（最多补 60 秒，等下一个包校准归零），所以 HUD 的数字是每秒都在动的，而网络包每分钟才一个；
4. 每 6000 tick（5 分钟）把累计值写进 `PlayTimeStore`（`SavedData`）并 `setDirty()`；登出 / 停服 / 存世界时也会强制写一次；
5. HUD 只在**显示出来的分钟数变化**时才重新拼字符串，其余每帧只是两次 `drawString`。

## 已知限制

- **TPS 低时会少记**（见上表），这是纯 tick 计数的固有代价；
- 显示精度是分钟，秒级变化看不到；
- 客户端本地补时的上限是 60 秒：如果服务端卡了超过一分钟没发包，HUD 会停在原地，等包到了再跳一下；
- 改 `playtime-client.toml` 要重进世界才生效；
- 只有客户端配置（`CLIENT` 类型），在专用服务器上会有一条「不影响服务端」的提示；
- HUD 文本和命令输出目前是中文硬编码，`en_us.json` 只覆盖了按键名两项。

## 常见问题

**Q：多人服务器上，别人的时长准吗？**
准。计时完全在服务端跑，客户端只负责显示。

**Q：朋友没装这个模组能进我的房间吗？**
能。自定义网络通道注册成了 `optional()`，对方没有这个通道时会被跳过（只影响他看不到 HUD），服务端逻辑照常。

**Q：删掉模组后数据会丢吗？**
`playtime_players.dat` 还在，重新装回来继续累计；不装就只是一份没人读的 NBT。

**Q：为什么暂停的时候不计时？**
单人暂停时整合服务端不跑 tick，计时自然停住 —— 这也符合「暂停了就不算在玩」的直觉。

## 从源码构建

不需要 Gradle，也不需要联网。`build.ps1` 会用**你已经装好的** Minecraft + NeoForge 里的 jar 当 classpath，直接调 `javac` 编译，然后打包。

```powershell
# 在仓库根目录
.\build.ps1
# 指定游戏目录 / JDK
.\build.ps1 -McRoot 'D:\Games\.minecraft' -JavaHome 'C:\Program Files\Java\jdk-21'
```

要求：

- JDK 21+（有 `bin\javac.exe`；用启动器自带的运行时也行，脚本会自己找）；
- 这份 Minecraft 已经装过 **NeoForge 21.1.x**（脚本要读启动器档案里记录的库版本，并从中拿 `neoforge-*-client.jar`、`client-*-srg.jar` 等）。

产物：`build\libs\playtime-1.21.1-1.0.0.jar`。

脚本自己处理了几个坑：库版本从启动器档案里读（不写死）、zip 条目名强制用 `/`（NeoForge 的 zipfs 不认 `\`，否则 `META-INF/neoforge.mods.toml` 找不到、模组静默不加载）、每次编译到全新的临时目录（旧 class 不会混进 jar）。

## 目录结构

```
build.ps1                         离线构建脚本
src/main/java/com/playtime/
    PlayTime.java                 模组入口、事件注册
    PlayTimeTracker.java          服务端计时、同步、落盘
    PlayTimeStore.java            存档数据（SavedData）
    PlayTimeCommands.java         /playtime 指令
    PlayTimeConfig.java           客户端 HUD 配置
    PlayTimeFormat.java           时长格式化（分钟粒度）
    net/PlayTimePayload.java      服务端 → 客户端的同步包
    client/ClientPlayTimeState.java  客户端计时快照 + 本地外推
    client/ClientSetup.java       按键、HUD 注册
    client/PlayTimeHud.java       HUD 绘制
src/main/resources/
    META-INF/neoforge.mods.toml   模组元数据
    pack.mcmeta
    assets/playtime/lang/*.json   中英文按键名
```

## 许可证

[MIT](LICENSE)。随便用、随便改，出问题别找我。