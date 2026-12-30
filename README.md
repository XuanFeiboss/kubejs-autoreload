# KubeJS Auto Reload（`kjsautoreload`）

适用于 **Minecraft 1.21.1 / NeoForge** 的 KubeJS 附属模组：监听 `kubejs/` 目录下的脚本文件变化，**自动重载对应的 KubeJS 脚本（startup / server / client 全部支持）**，不用再手动敲 `/reload`、`/kubejs reload ...` 或重启游戏。

- 模组 ID：`kjsautoreload`
- 版本：`1.1.0`
- 环境：Minecraft 1.21.1，NeoForge 21.1.199+，KubeJS 2101.7.2+（含 Rhino）
- 产物：`build/libs/kjsautoreload-1.21.1-1.1.0.jar`

---

## 功能

- 递归监听三个脚本目录（含任意层级子目录）：
  - `kubejs/startup_scripts`
  - `kubejs/server_scripts`
  - `kubejs/client_scripts`（仅客户端发行版）
  - 专用服务器还会监听 `local/kubejs/local_startup_scripts`、`local/kubejs/local_server_scripts`（KubeJS 专用服务器会加载这两个目录）
- 监视的变更：**新增、修改、删除** `.js` / `.ts` 文件（忽略 `.d.ts`，与 KubeJS 收集脚本的规则一致）。
  - 新建/移入一个子目录时会立即递归注册监听并扫描其中已有的脚本；
  - 支持编辑器“写临时文件再 rename 覆盖”的原子保存方式；
  - 修改目录内的 `.txt` 等非脚本文件不会触发重载。
- **防抖**：默认最后一次文件事件之后静默 400 ms 才重载，合并编辑器保存时产生的一串事件，也避免同时保存多个文件时连续重载多次。
- 每一种脚本**直接调用 KubeJS 自己的 reload 方法**，不执行任何游戏命令（不会跑 `/reload`，也不会跑 `/kubejs reload ...`）：

| 脚本类型 | 检测到变化后执行 | 说明 |
| --- | --- | --- |
| `startup_scripts` | `KubeJS.getStartupScriptManager().reload()`，随后 `RegistryReloader` 临时接管 NeoForge 注册表 | 脚本重载等价 `/kubejs reload startup-scripts`；接管注册表后**新增 id 的注册表对象立即生效**（见下文） |
| `server_scripts` | `((ReloadableServerResourcesKJS) server.getServerResources().managers()).kjs$getServerScriptManager().reload()` | 直接调用 KubeJS `ServerScriptManager.reload()`（`/kubejs reload server-scripts` 背后的方法），只重跑服务端脚本 |
| `client_scripts` | `KubeJSClient.reloadClientScripts()` | 等价 `/kubejs reload client-scripts`（F3+T 的脚本部分） |

- 重载任务会被投递到正确的线程执行：
  - 客户端脚本 / 客户端环境下的 startup 脚本 → 客户端主线程（`Minecraft#execute`）；
  - 服务端脚本 / 专用服务器的 startup 脚本 → 服务端线程（`MinecraftServer#execute`）。
- 每次重载都会在日志里输出被触发的文件、耗时；可选在聊天栏向在线玩家提示（`announce_in_chat`）。
- 若系统不提供 `WatchService`，会自动降级为每 500 ms 的快照轮询，保证所有平台可用。

---

## 安装

1. 安装 NeoForge 21.1.199+（Minecraft 1.21.1）。
2. 安装 KubeJS `2101.7.2+` 及其依赖 Rhino。
3. 把 `build/libs/kjsautoreload-1.21.1-1.1.0.jar` 放入 `mods/` 目录。

`examples/kubejs/` 下有三个脚本类型的演示脚本，把 `examples/kubejs` 里的内容复制到游戏目录的 `kubejs/` 即可体验：游戏运行时修改并保存任意一个演示脚本，观察日志（或聊天栏）即可看到自动重载。

---

## 配置

文件：`config/kjsautoreload-common.toml`（首次启动自动生成；**修改后需重启游戏生效**）。

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `enabled` | `true` | 总开关 |
| `watch_startup_scripts` | `true` | 监听 `kubejs/startup_scripts` |
| `watch_server_scripts` | `true` | 监听 `kubejs/server_scripts` |
| `watch_client_scripts` | `true` | 监听 `kubejs/client_scripts`（仅客户端） |
| `debounce_ms` | `400` | 防抖静默时间（毫秒），范围 50 ~ 30000 |
| `registry_takeover` | `true` | startup 脚本重载后临时解冻 NeoForge 内置注册表（`GameData.unfreezeData()`），把新 id 的 KubeJS 注册表对象注册进去，再重新冻结（`GameData.freezeData()`） |
| `watch_local_scripts` | `true` | 专用服务器同时监听 `local/kubejs/local_startup_scripts` 与 `local/kubejs/local_server_scripts` |
| `announce_in_chat` | `false` | 每次自动重载后向在线玩家发送一条聊天提示 |

---

## 日志示例

专用服务器（`logs/latest.log` / 控制台）：

```text
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Watching STARTUP scripts (debounce 400 ms): [.../kubejs/startup_scripts, .../local/kubejs/local_startup_scripts]
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Watching SERVER scripts (debounce 400 ms): [.../kubejs/server_scripts, .../local/kubejs/local_server_scripts]

# 修改 server_scripts/main.js 后（直接调用 KubeJS 的 ServerScriptManager.reload()，没有 /reload）
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Change detected in SERVER scripts (main.js), reloading...
[Server thread/INFO] [KubeJS Server/]: Loaded 1/1 KubeJS server scripts in 0.016 s with 0 errors and 0 warnings
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] SERVER scripts reloaded in 18 ms

# 修改 startup_scripts/main.js（新增了一个物品 autoreload_test_item_2 和一个方块 autoreload_test_block）后
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Change detected in STARTUP scripts (main.js), reloading...
[Server thread/INFO] [KubeJS Startup/]: Loaded 1/1 KubeJS startup scripts in 0.018 s with 0 errors and 0 warnings
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Registered new minecraft:item 'kubejs:autoreload_test_item_2' (id 1334)
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Registry takeover: registered 1 new object(s), 1 already existed (old instances kept), 0 failed
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] STARTUP scripts reloaded in 51 ms

# 修改 startup_scripts/main.js 但只改了已存在物品的属性（没有新 id）
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Registry takeover: re-ran registry events, 4 builder(s) re-evaluated, no new ids to register
```

---

## startup 脚本热重载与「临时接管注册表」（重要，请先读）

startup 脚本重载分两步：

1. **重载脚本**：`KubeJS.getStartupScriptManager().reload()` —— KubeJS 卸载旧的 startup 事件监听并重新执行 `startup_scripts` 目录下的全部脚本（与 `/kubejs reload startup-scripts` 完全一致）。
2. **临时接管 NeoForge 注册表**（`registry_takeover=true` 时，由 `RegistryReloader` 完成）：
   1. 把 KubeJS 的 `RegistryObjectStorage`（builder 仓库）清空备份——`RegistryKubeEvent` 不允许重复 id，只有清空后才能让新脚本的 `StartupEvents.registry(...)` 回调重新跑；
   2. 对所有存在 `StartupEvents.registry(...)` 监听的内置注册表重新 post 该事件，脚本按当前内容重建 builder（方块自带的物品、方块实体类型等附属 builder 走 KubeJS 的 `afterPosted` → `createAdditionalObjects`，一并重建）；
   3. 对照运行中的注册表：**已存在的 id** 保留旧实例，并把旧实例写回新 builder 的 `object` 字段（这样 `blockBuilder.get()` 之类的引用仍然可用）；脚本没重建出来的旧 builder 也会挂回去（脚本写错报错时仓库不会丢东西）；
   4. 只要存在**新 id**：调用 NeoForge 自己的 `GameData.unfreezeData()` **解冻全部内置注册表** → `builder.createTransformedObject()` 构造对象（`Item` / `Block` / `Fluid` / `EntityType` / `BlockEntityType` 构造器会自己向未冻结的注册表创建 intrusive holder，所以必须在解冻之后创建）→ `WritableRegistry.register(key, value, RegistrationInfo.BUILT_IN)` 写入注册表 → `GameData.freezeData()` **重新冻结**（执行 NeoForge bake 回调：新方块的状态缓存 / 战利品表初始化、方块状态 ID 表重建、属性校验等，并重新拍一份 frozen 注册表快照，退出世界/切存档时不会被 NeoForge 回滚掉）。

热重载后的实际生效情况（均为专用服务器实测结论）：

| 改动 | 是否立即生效 |
| --- | --- |
| 新增 id 的物品（`event.create('new_item')`） | **生效**，直接写入运行中的 `minecraft:item` 注册表（实测 id 1334），`Item.of('kubejs:new_item')` 立刻可解析 |
| 新增 id 的方块（带 `.item(...)`） | **生效**，方块（id 1060）与方块物品（id 1335）一起注册，`GameData.freezeData()` 的方块 bake 回调正常执行 |
| 先注册了无物品方块，之后给这个已存在方块补 `.item(...)` | **生效**，只为新 id 的方块物品注册 |
| 修改已存在 id 的属性（如 `maxStackSize` / `displayName`） | **不热替换**，保留旧实例，重启后生效 |
| 删除脚本里的已有 id | 对象仍留在注册表里，重启后才消失 |
| startup 脚本里的普通代码（`console.info`、全局变量、事件监听） | **生效**（脚本被重新执行） |
| `StartupEvents.init` / `StartupEvents.postInit` | 不会再次触发（启动阶段只触发一次） |
| 依赖启动阶段后续事件的东西（如 `EntityAttributeModificationEvent` 给实体分配属性、刷怪放置等） | 不重跑，新增这类内容仍建议重启 |

补充说明：

- 已经连在线上的玩家不会被推送新的注册表快照（NeoForge 只在玩家加入的配置阶段同步）；**新加入的玩家**会通过 NeoForge 的 `SyncRegistries` 拿到包含新对象的最新快照。单人/集成服务器是同一个 JVM、共享 `BuiltInRegistries`，不存在这个问题。客户端分支未配备图形环境实测。
- 旧实例被保留期间，新 builder 的 `object` 已指向旧实例，所以 KubeJS 侧的 `builder.get()`、方块物品构造等不会拿到 `null`。
- 如果新脚本有语法/运行错误导致一个 builder 都没重建，本模组会检测到并保留上一次的 builder 仓库（日志会有 `Kept N previous builder(s)` 警告），不会让注册表仓库变空。

---

## 与 KubeJS 自带文件监听的关系

KubeJS 自己也有一个开发用文件监听（`local/kubejs/dev.json` 或 `config/dev.json` 中的 `reload_on_file_save: true`，**默认关闭**），它只对“上次加载时记录过的脚本文件”做修改时间轮询，不感知新建/删除文件或新子目录。

本模组的监听是目录级的（新增、删除、子目录、原子保存都能触发），两者互不冲突：如果同时开启 KubeJS 自带的 `reload_on_file_save`，同一次保存会各自触发一次重载（结果一致、只是多跑一遍），建议保持它为默认的 `false`。

---

## 实现说明

```
src/main/java/com/xuanfei/kjsautoreload/
├── KjsAutoReload.java      # @Mod 入口：注册配置；客户端 FMLLoadCompleteEvent / 专用服务器 ServerStartedEvent 后启动监听
├── AutoReloadConfig.java   # NeoForge COMMON 配置 (ModConfigSpec)
├── ScriptWatcher.java      # 守护线程：递归 WatchService 监听 + ENTRY_CREATE/MODIFY/DELETE/OVERFLOW + 防抖；不可用时降级快照轮询
├── ReloadDispatcher.java   # 线程投递 + 三类脚本的重载动作（startup/server/client）+ 日志/聊天提示
├── RegistryReloader.java   # startup 重载后的注册表接管：重建 KubeJS builder 仓库、unfreeze → 注册新 id → freeze
└── ClientHooks.java        # 仅客户端加载：Minecraft#execute、KubeJSClient.reloadClientScripts()、聊天提示
```

- 客户端在 `FMLLoadCompleteEvent` 时 KubeJS 的 startup / client 脚本已经加载完毕，专用服务器在 `ServerStartedEvent` 时服务端脚本管理器（`ServerScriptManager`）已经存在，因此从这两个时机开始监听，不会把启动过程中的文件事件当成“用户修改”。
- 客户端环境下 startup 脚本的重载在客户端主线程执行（与 KubeJS 自带的 `ScriptManager.fullReload` 走 `KubeJSClient.runInMainThread` 一致）；重载后会像 `/kubejs reload startup-scripts` 一样向所有玩家发送 `ReloadStartupScriptsPayload`，让客户端刷新创造模式标签页等。
- 服务端脚本重载直接调用 KubeJS 的方法：`((ReloadableServerResourcesKJS) server.getServerResources().managers()).kjs$getServerScriptManager().reload()`，不经过命令系统，不执行原版 `/reload`。
- startup 脚本重载后的注册表接管见上节；只用 NeoForge 公开的 `GameData.unfreezeData()/freezeData()` 与 `WritableRegistry.register(...)`，唯一一处反射是读取 `BuilderBase.object` 字段（把旧实例写回新 builder），失败会自动忽略。
- 没有 Mixin，不修改 KubeJS / NeoForge 任何文件。

---

## 从源码构建

### Gradle（推荐，本机已验证通过）

```bash
./gradlew build
# 产物: build/libs/kjsautoreload-1.21.1-1.1.0.jar
```

- Java 21，Gradle 8.14.6（wrapper 已附带）。
- 依赖：`dev.latvian.mods:kubejs-neoforge:2101.7.2-build.365`、`dev.latvian.mods:rhino:2101.2.7-build.81`，均为 `compileOnly`（运行时由用户的 KubeJS 提供，不打包进 jar）。
- Maven 源：NeoForged Maven（ModDevGradle 默认）与 `https://maven.latvian.dev/releases`。

### 在开发环境里运行测试服务器（可选）

```bash
mkdir -p run/mods
echo "eula=true" > run/eula.txt
cp <你的 kubejs 2101.7.2+ jar> <rhino jar> run/mods/
./gradlew runServer
```

启动完成后修改 `run/kubejs/*_scripts/*.js`，观察 `logs/latest.log`。

---

## 实机验证记录

环境：Minecraft 1.21.1 + NeoForge 21.1.265 + KubeJS 2101.7.2-build.381 + Rhino 2101.2.7-build.81，专用服务器（`gradlew runServer`）。

### 1.1.0

| 测试 | 结果 |
| --- | --- |
| 修改 `server_scripts/main.js` | 直接调用 `ServerScriptManager.reload()`，`Loaded 1/1 KubeJS server scripts ...` → `SERVER scripts reloaded in 18 ms`，日志中没有任何 `Reloading!` / 数据包重载记录（未执行 `/reload`） |
| startup 脚本新增物品 `autoreload_test_item_2` | `Registered new minecraft:item 'kubejs:autoreload_test_item_2' (id 1334)`，`Registry takeover: registered 1 new object(s), 1 already existed ...` |
| 用 server 脚本探测 `Item.of(...)` | `item2=kubejs:autoreload_test_item_2 empty=false \| blockItem=kubejs:autoreload_test_block empty=false`（新物品/方块物品均可解析） |
| startup 脚本新增方块 `.item(...)` | `Registered new minecraft:block 'kubejs:autoreload_test_block' (id 1060)` + `Registered new minecraft:item 'kubejs:autoreload_test_block' (id 1335)`，`freezeData()` 无报错 |
| 修改已存在物品属性（`displayName`、`maxStackSize(16)`） | `4 builder(s) re-evaluated, no new ids to register`，无报错，旧实例保留 |
| 已存在方块（`.noItem()`）之后补 `.item(...)` | `Registered new minecraft:item 'kubejs:autoreload_test_block2' (id 1336)`（通过 `BuilderBase.object` 绑定到已存在的方块实例） |
| startup 脚本运行时报错（`throw new Error`） | 服务器不崩溃；`Kept 3 previous builder(s) ...`，`0 builder(s) re-evaluated, no new ids to register`，builder 仓库未丢 |
| 报错脚本修好并再加新物品 | `Registered new minecraft:item 'kubejs:autoreload_after_fix_item' (id 1335)`，`1 new, 3 already existed` |
| 全程日志 | 运行期 0 条 ERROR / WARN（除测试脚本故意抛出的错误） |

### 1.0.0（文件监听部分，1.1.0 未改动）

| 测试 | 结果 |
| --- | --- |
| 新建 `server_scripts/sub/` 并写入 `test.js` | 自动监听新目录并触发重载，`Loaded 2/2 KubeJS server scripts`（包含 `server_scripts:sub/test.js`） |
| 修改子目录里的 `sub/test.js` | 触发重载并加载到新代码 |
| 删除 `sub/test.js` | 触发重载，恢复 `Loaded 1/1` |
| 写入 `server_scripts/notes.txt` | 不触发重载（非 `.js`/`.ts` 被过滤） |
| 原子保存（写临时文件后 `mv` 覆盖 `main.js`） | 触发重载并加载到新内容 |

---

## 项目结构

```
kubejs-autoreload/
├── build.gradle                  # ModDevGradle 2.0.151 + NeoForge 1.21.1
├── gradle.properties
├── settings.gradle
├── gradlew / gradlew.bat / gradle/wrapper/
├── src/main/java/com/xuanfei/kjsautoreload/
│   ├── KjsAutoReload.java
│   ├── AutoReloadConfig.java
│   ├── ScriptWatcher.java
│   ├── ReloadDispatcher.java
│   ├── RegistryReloader.java
│   └── ClientHooks.java
├── src/main/resources/
│   ├── META-INF/neoforge.mods.toml
│   └── pack.mcmeta
├── examples/kubejs/
│   ├── startup_scripts/autoreload_demo_startup.js
│   ├── server_scripts/autoreload_demo_server.js
│   └── client_scripts/autoreload_demo_client.js
├── README.md
├── CHANGELOG.md
└── LICENSE (MIT)
```

---

## 已知限制

- `server_scripts` 变化时只重跑服务端脚本（不再执行 `/reload`）：**配方、标签、战利品表等数据包内容的改动需要手动执行一次 `/reload` 才会刷新**（与 KubeJS 自己的 `/kubejs reload server-scripts` 行为一致）。
- 注册表已存在的 id 不能热替换（NeoForge 注册表对象不可替换）：修改已有物品/方块的属性、或删除已有对象，仍需重启游戏才会生效；只有**新增 id** 的对象可以立即注册。
- 已经在线上的远端玩家客户端不会立即收到新注册表快照，需要重连；新加入的玩家会拿到最新快照。
- 专用服务器不监听 `client_scripts`；客户端在多人联机连接远程服务器时没有运行的本地服务端，修改 `server_scripts` 不会触发任何动作（文件在下次进存档时自然加载）。
- 配置文件修改后需重启游戏生效（监听启动时读取一次）。
- 如果保存的脚本有语法/运行错误，KubeJS 会照常在日志里报错，服务器不会崩溃，本模组会把旧的 builder 仓库挂回去；修好再次保存即可重新触发重载。
- 极少数“先删后延迟重建”的保存方式如果两次事件间隔超过 `debounce_ms`，会触发两次重载（结果一致）。
