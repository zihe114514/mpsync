# 更新日志

本文件记录 mpsync 服务端每个版本的对外变化。游戏内玩法与配置项的完整说明见
[`docs/一起听v2-使用指导.md`](docs/一起听v2-使用指导.md)；架构与实现细节见
[`docs/一起听v2-实现报告.md`](docs/一起听v2-实现报告.md)。

版本号的第一个数字跟着一起听协议大版本走，`1.4.x` 之间**协议逐字节兼容** ——
不同小版本的 jar 可以混在同一个房间里通信，但建议全服统一，避免行为差异。

---

## [1.4.4] — 2026-12-10

**服务端装 mpsync，没装客户端 Mod 的玩家也能正常进服。**（#14）

### 修复

- **NeoForge（6 个版本）拒绝没装客户端 Mod 的玩家进服** —— 通道注册用的是
  `event.registrar("1")`，没调 `.optional()`。NeoForge 的 `NetworkComponentNegotiator`
  会把「服务器有、客户端没有」的非 optional 通道判为谈判失败，在配置阶段直接把连接断开，
  玩家看到的是一句 *"You are trying to connect to a server that is running NeoForge,
  but you are not"* —— 而那个玩家其实装了 NeoForge，只是没装 mpsync 客户端。
  现在两条通道都按 optional 注册，原版客户端照常进服。

  Fabric / Paper / 原版 Java Agent 三种构建本来就不拦人（Fabric 的原版客户端会丢弃未知
  载荷、Paper 插件消息在 `canSend` 为 false 时不发、Agent 用的是原版 `minecraft:register`），
  这次一并核对过。

- **Forge（8 个版本）对没装客户端的玩家仍在发帧** —— `canSend` 只判断了通道注册没注册，
  恒为 `true`，于是每个房间快照都往原版客户端写一遍，白白占带宽。现在改为查对端的通道表
  （1.21+ 用 `Channel.isRemotePresent`，1.20.1 用 `EventNetworkChannel.isRemotePresent`），
  取不到时仍退回 `true`，不会把能收的玩家静音。

  这一条不影响进服，只影响带宽，所以老版本 Forge 服务端升不升都行。

### 其他

- `check-repo.ps1` 新增一道闸：NeoForge 模块的 `PayloadRegistrar` 必须调 `.optional()`、
  Forge 1.21+ 的两条 `ChannelBuilder` 都必须 `.optional()`。漏了会在自检阶段当场报出来，
  而不是等玩家进不了服才发现。

---

## [1.4.3] — 2026-12-09

**首次提供原版服务端支持。构建矩阵从 28 个扩到 35 个。**

### 新增

- **原版（Vanilla）服务端 Java Agent** —— 7 个游戏版本（1.20.1 / 1.21.1 / 1.21.10 /
  1.21.11 / 26.1.2 / 26.2 / 26.3）各一份。不需要装 Fabric / Forge / NeoForge / Paper，
  用 `-javaagent:` 启动参数加载即可：

  ```sh
  java -javaagent:mpsync-1.21.1-javaagent-1.4.3.jar -jar server.jar nogui
  ```

  实现方式是运行时字节码注入（ASM）：在 `MinecraftServer` 的 tick / stop、玩家
  加入 / 退出、`Commands` 构造、上行自定义包处理这几处挂点，复用与其它平台完全相同的
  core 引擎和 `/mp` 指令。1.20.1~1.21.11 使用各版本的混淆类名（已逐版本对照官方服务端
  jar 核实），26.x 直接使用未混淆的官方类名。

  > Agent 只针对**对应版本的 Mojang 原版专用服务器**。Fabric / Forge / NeoForge / Paper
  > 请继续用各自的构建，Agent 与它们的兼容性未验证。不要把 Agent jar 放进 `mods/`
  > 或 `plugins/`。

- **队列前瞻窗内附带直链** —— 服务端 `S_QUEUE` / 房间快照里，队首之后
  `queueResolveLead` 首（默认 2）范围内的待播曲如果已有新鲜直链，会一并带上 `url`。
  客户端据此可以在当前曲播放时就把后面几首缓存好，切歌不再现场下载。窗外条目仍只发
  纯元数据，避免长歌单每帧广播整批签名直链。老客户端忽略 `url` 字段即可，行为不变。

- **聊天栏可点击的切歌投票按钮**（Paper / Folia）—— 频道成员直接在原版聊天栏点
  **[赞成切歌]**，不需要装客户端 mod。按钮执行 `/mp agree <投票编号>`，只对消息对应的
  那一轮投票生效；旧消息、重复点击、同时进行的踢人投票都不会串票。

### 修复

- **全员关闭无缝切换时，曲末被凭空截断 4 秒** —— 房间内所有已上报档案的成员都关闭了
  无缝切换（Automix）时，服务端仍按 `automixLeadMs`（默认 4000ms）提前换歌，而客户端
  关闭无缝切换后不做交叠淡出，听起来就是当前曲目尾巴被砍掉 4 秒后硬切。现在这种情况
  退回正常的 250ms 曲末容差，走到曲末才换歌。只要房间里有一台在线成员开着无缝切换，
  仍照常提前交接；全房都是未上报档案的老客户端时，保留原有兜底行为。

### 改进

- **投票票数写清楚了** —— 原来「需 5/8 票」和结算时的「2/8」用的是同一种格式，
  前者指门槛、后者指实际赞成票，很容易看混。现在统一显示为
  「8 人可投，已赞成 2 票，需 5 票通过」，计票规则本身没有改动。
- 投票编号改为按时间戳生成，不再是每次重启从 1 开始 —— 聊天记录跨重连保留，
  重启后复用旧编号会让旧按钮打到新一轮投票上。
- 投票已过期时点按钮会明确回「这轮投票已结束」，而不是静默失败。

### 构建与 CI

- `build-all.ps1` 的 JDK 探测支持 `MPSYNC_JDK17` / `MPSYNC_JDK21` / `MPSYNC_JDK25`
  环境变量覆盖，并会从 `JAVA_HOME` 和常见安装目录里按版本号自动找。
- 修掉 `release.yml` 的一个必然失败：publish job 刻意不 checkout，而
  `gh release create --generate-notes` 需要 git 仓库来算变更列表，于是报
  `fatal: not a git repository`。补 `GH_REPO` 环境变量即可，不必为此多克隆一次。

### 升级注意

- 从 1.4.2 升到 1.4.3 只需要替换 jar，配置文件和房间数据不用动。
- 新增的 7 个 `*javaagent` 模块是**新增产物**，原有的 28 个模块一个没少、行为不变。
- 客户端不需要升级。队列直链和投票按钮都是服务端单方面增强，老客户端照常工作。

---

## [1.4.2] — 2026-11-06

**新增 1.21.10 / 26.1.2 两个游戏版本，构建矩阵从 20 个扩到 28 个。**

### 新增

- **1.21.10 / 26.1.2 服务端支持** —— 各 4 个平台（Fabric / Forge / NeoForge / Paper），
  共 8 个新模块。依赖版本按 Maven 实查钉死；1.21.10 与 1.21.11 的两处 API 差异
  （官方名还是 `ResourceLocation`、统一权限 API 尚未引入）在各自模块里分别处理，
  `*-common` 两代共用。
- **`/mp status [list]`** —— 仅管理员的几行汇总：在线人数与其中已装客户端并完成握手的
  人数（按客户端名分布）、客户端版本分布（最多 8 项，其余合并）、房间与服务器频道
  人数、解析能力（有会员 / 贡献会员 / 贡献 LX）、服主 Token 是否已配置。
  `/mp status list` 列出未检测到客户端的玩家。百人服上 `/mp who` 会刷满一屏，
  这个命令是用来一眼看全服状态的。

### 修复

- **26.x Fabric 上 `/mp` 指令不存在** —— Fabric 在服务器构建指令表时调用
  `CommandRegistrationCallback`，而专用服务器是先加载数据包、建好指令表，然后才进入
  `SERVER_STARTING`；在那里才登记回调就错过了这一次，要等一次 `/reload` 才有 `/mp`。
  26.x Fabric 的注册移回 `onInitialize`，补全也不再依赖服务器启动后才创建的平台对象。
- **所有加载器在握手时就认得服务器管理员** —— 客户端只在握手时读一次
  `hello.serverAdmin`，而 core 以前要等管理员敲过一次 `/mp` 才认得他，可握手发生在
  敲指令之前，于是频道里给管理员的界面按钮（直接切歌、直接踢人……）基本不出现。
  Fabric / Forge / NeoForge / Paper 现在都实现了 `MpPlatform.isOperator(uuid)`，
  平台层和指令用同一个判断，口径永远一致。

### 构建与 CI

- 1.21.10 / 26.1.2 八个模块的 `gradlew` 补上可执行位。

---

## [1.4.1] — 2026-11-03

### 修复

- **没人能放的歌不再每 30 秒刷屏** —— 队首连续几首都解析不出来时，聊天栏会每 30 秒
  交替刷「问过了 N 台机器，都没能替《X》找到……」。根因是前瞻窗每 30 秒重新要一次链接，
  每次把分层代解析和换源整套重走、每走一遍就向全房广播一次，而这些提前要链接的请求
  本该是静默的。现在分层问完、换源也没人接时会记下当时的房间成员版本号；只有有人进来
  或有人改了客户端档案才重新去问。提示也收敛成「每首最多说一次」，空闲歌全程静默。

---

## [1.4.0] — 2026-11-03

### 新增

- **Paper 全版本兼容 Folia** —— Folia 没有主线程，原适配层有三处直接失效：
  `BukkitScheduler` 一调就抛 `UnsupportedOperationException`（启用即崩）、
  `isPrimaryThread()` 对任何区域线程都返回 `true`（多个区域同时改房间状态）、
  进出服事件和指令在区域线程上直接调用引擎。现在节拍和 `execute` 统一走
  `GlobalRegionScheduler`（在 Paper 上就是主线程，行为不变），进出服与 `/mp` 指令
  先回到引擎线程再执行。Paper 那一列的 jar 同时支持 Folia，不用换包。
- **服务器频道自动加入**（`channelAutoJoin`，默认关）—— 管理员用
  `/mp autojoin server on|off` 切换全服开关，会写回 `mpsync.json`。打开时已经在线且装了
  客户端 mod 的玩家会立刻被放进频道。触发点是客户端握手（`hello`）而不是进服事件，
  所以只有装了 mod 的玩家会被拉进来，原版玩家不受影响。静默加入，不向全频道广播，
  避免百人服上线高峰刷屏；玩家自己的开关是 `/mp autojoin on|off`。
  打开后还会回收离线超过 `emptyRoomGraceMs` 的频道座位，否则成员表会累积成「所有来过的人」，
  每帧快照都要带着他们；短暂掉线、切子服仍能原位接上。
- **空闲歌单** —— 频道里没人点歌时自动放一张管理员预先存好的歌单。管理员在自己房间里用
  客户端的「播放歌单」灌好，再 `/mp idle save` 保存；之后用 `/mp idle on|off|shuffle|list|clear`
  管理（仅管理员）。空闲歌以最低优先级入队：玩家点的歌天然排在前面，正在放的空闲歌放完
  才轮到；玩家点了队列里的某首空闲歌会把它提上来，不会报「已在队列里」。灌整张歌单时
  会撤掉还没播的空闲歌。数据存在 `mpsync-idle.json`。

### 修复

- **Paper 上频道里的管理按钮进服即出现** —— 见 1.4.2 里那条同一问题的完整修复；
  1.4.0 先在 Paper 上实现了 `isOperator`，其余加载器在 1.4.2 补齐。

---

## [1.3.0] — 2026-10-02

分层代解析随版。此版本是本更新日志的基线，更早的历史见仓库 git 记录与
[`archive/mpsync-pre-rewrite`](https://github.com/zihe114514/mpsync/tree/archive/mpsync-pre-rewrite)
tag。

---

## 构建矩阵对照

| 版本 | 游戏版本 | 平台 | 模块数 |
| --- | --- | --- | :-: |
| 1.4.3 | 1.20.1 · 1.21.1 · 1.21.10 · 1.21.11 · 26.1.2 · 26.2 · 26.3 | Fabric · Forge · NeoForge · Paper · **Java Agent** | 35 |
| 1.4.2 | 同上 7 个 | Fabric · Forge · NeoForge · Paper | 28 |
| 1.4.0 – 1.4.1 | 1.20.1 · 1.21.1 · 1.21.11 · 26.2 · 26.3 | Fabric · Forge · NeoForge · Paper | 20 |

产物命名：`mpsync-<游戏版本>-<平台>-<版本>.jar`。GitHub Release 上会多一个
`<模块>__` 前缀（如 `1.21.1fabric__mpsync-1.21.1-fabric-1.4.3.jar`），
因为 35 个 jar 平铺在一页里，1.21.1 与 1.21.11、forge 与 neoforge 很容易看混。

安装位置：Fabric / Forge / NeoForge 放 `mods/`，Paper / Folia 放 `plugins/`，
原版服务端用 `-javaagent:` 启动参数。
