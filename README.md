# KubeJS Auto Reload（`kjsautoreload`）

适用于 **Minecraft 1.21.1 / NeoForge** 的 KubeJS 附属模组：监听 `kubejs/` 目录下的脚本文件变化，**自动重载对应的 KubeJS 脚本（startup / server / client 全部支持）**，不用再手动敲 `/reload`、`/kubejs reload ...` 或重启游戏。

- 模组 ID：`kjsautoreload`
- 版本：`1.0.0`
- 环境：Minecraft 1.21.1，NeoForge 21.1.199+，KubeJS 2101.7.2+（含 Rhino）
- 产物：`build/libs/kjsautoreload-1.21.1-1.0.0.jar`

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
- 每一种脚本用 KubeJS 自己的重载入口，效果与游戏内命令等价：

| 脚本类型 | 检测到变化后执行 | 等价命令 |
| --- | --- | --- |
| `startup_scripts` | `KubeJS.getStartupScriptManager().reload()` | `/kubejs reload startup-scripts` |
| `server_scripts` | 默认执行原版 `reload` 命令（服务端脚本 + 配方/标签/战利品表/数据包一起刷新）；配置 `full_server_reload=false` 时只重跑服务端脚本 | `/reload` 或 `/kubejs reload server-scripts` |
| `client_scripts` | `KubeJSClient.reloadClientScripts()` | `/kubejs reload client-scripts`（等价 F3+T 的脚本部分） |

- 重载任务会被投递到正确的线程执行：
  - 客户端脚本 / 客户端环境下的 startup 脚本 → 客户端主线程（`Minecraft#execute`）；
  - 服务端脚本 / 专用服务器的 startup 脚本 → 服务端线程（`MinecraftServer#execute`）。
- 每次重载都会在日志里输出被触发的文件、耗时；可选在聊天栏向在线玩家提示（`announce_in_chat`）。
- 若系统不提供 `WatchService`，会自动降级为每 500 ms 的快照轮询，保证所有平台可用。

---

## 安装

1. 安装 NeoForge 21.1.199+（Minecraft 1.21.1）。
2. 安装 KubeJS `2101.7.2+` 及其依赖 Rhino。
3. 把 `build/libs/kjsautoreload-1.21.1-1.0.0.jar` 放入 `mods/` 目录。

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
| `full_server_reload` | `true` | `true`：服务端脚本变化时执行原版 `reload` 命令（脚本 + 配方/标签/战利品表等数据包内容）；`false`：只重跑服务端脚本（等价 `/kubejs reload server-scripts`，更快，不动配方等数据） |
| `watch_local_scripts` | `true` | 专用服务器同时监听 `local/kubejs/local_startup_scripts` 与 `local/kubejs/local_server_scripts` |
| `announce_in_chat` | `false` | 每次自动重载后向在线玩家发送一条聊天提示 |

---

## 日志示例

专用服务器（`logs/latest.log` / 控制台）：

```text
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Watching STARTUP scripts (debounce 400 ms): [.../kubejs/startup_scripts, .../local/kubejs/local_startup_scripts]
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Watching SERVER scripts (debounce 400 ms): [.../kubejs/server_scripts, .../local/kubejs/local_server_scripts]

# 修改 server_scripts/main.js 后
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Change detected in SERVER scripts (main.js), reloading...
[Server thread/INFO] [minecraft/MinecraftServer]: Reloading!
[Server thread/INFO] [KubeJS Server/]: Loaded 1/1 KubeJS server scripts in 0.028 s with 0 errors and 0 warnings
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] SERVER scripts reloaded in 1226 ms

# 修改 startup_scripts/main.js 后
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Change detected in STARTUP scripts (main.js), reloading...
[Server thread/INFO] [KubeJS Startup/]: Loaded 1/1 KubeJS startup scripts in 0.023 s with 0 errors and 0 warnings
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] STARTUP scripts reloaded in 23 ms
```

---

## 关于 startup 脚本热重载（重要，请先读）

startup 脚本的重载入口与游戏内 `/kubejs reload startup-scripts` **完全一致**：KubeJS 会卸载旧的 startup 事件监听并重新执行 `startup_scripts` 目录下的全部脚本。

需要知道的限制（这是 KubeJS / NeoForge 本身的机制，不是本模组引入的）：

- **会生效**：脚本里的代码逻辑、`console.info`、全局变量、`StartupEvents` 的监听回调会重新登记（例如 `StartupEvents.registry` 的回调会被重新执行、`StartupEvents.init` / `StartupEvents.postInit` 这类事件不会再次触发——它们只在启动阶段触发一次）；不新增注册表对象、仅提供逻辑/监听/数据的 startup 脚本可以直接热更新。
- **不会立即生效**：通过 `StartupEvents.registry('item' / 'block' / ...)` **新增或改动的注册表对象**。NeoForge 的注册表在游戏启动完成后已经冻结，新注册的物品/方块等只有**重启游戏**后才会真正出现；已注册对象的定义修改也不会热替换。
  - 已实测：带 `StartupEvents.registry('item', ...)` 的 startup 脚本热重载是安全无害的（0 errors / 0 warnings，不会崩溃），KubeJS 会把新 builder 记下来，但物品要重启后才会被注册。
- KubeJS 官方对 `/kubejs reload startup-scripts` 的说明也是“may not work”，本模组在此之上不做“重启游戏”之类的额外动作，保持了与官方命令一致的行为。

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
└── ClientHooks.java        # 仅客户端加载：Minecraft#execute、KubeJSClient.reloadClientScripts()、聊天提示
```

- 客户端在 `FMLLoadCompleteEvent` 时 KubeJS 的 startup / client 脚本已经加载完毕，专用服务器在 `ServerStartedEvent` 时服务端脚本管理器（`ServerScriptManager`）已经存在，因此从这两个时机开始监听，不会把启动过程中的文件事件当成“用户修改”。
- 客户端环境下 startup 脚本的重载在客户端主线程执行（与 KubeJS 自带的 `ScriptManager.fullReload` 走 `KubeJSClient.runInMainThread` 一致）；重载后会像 `/kubejs reload startup-scripts` 一样向所有玩家发送 `ReloadStartupScriptsPayload`，让客户端刷新创造模式标签页等。
- 服务端脚本重载直接通过原版命令入口执行：`server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "reload")`（或 `"kubejs reload server-scripts"`），与 KubeJS 自带 `ServerScriptManager.fullReload()` 的 `server.kjs$runCommand("reload")` 等价。
- 仅依赖 KubeJS 的公开静态入口（`KubeJS.getStartupScriptManager()`、`KubeJS.getClientScriptManager()`、`KubeJSClient.reloadClientScripts()`、`KubeJSNet.sendToAllPlayers`），没有 Mixin，不修改 KubeJS 任何文件。

---

## 从源码构建

### Gradle（推荐，本机已验证通过）

```bash
./gradlew build
# 产物: build/libs/kjsautoreload-1.21.1-1.0.0.jar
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

| 测试 | 结果 |
| --- | --- |
| 修改 `server_scripts/main.js`（默认 `full_server_reload=true`） | 检测到 `Change detected in SERVER scripts (main.js)` → 执行 `/reload` → 重新加载脚本（新代码打印）→ `SERVER scripts reloaded in 1226 ms` |
| 修改 `startup_scripts/main.js` | `Change detected in STARTUP scripts (main.js)` → 重新执行 startup 脚本 → `STARTUP scripts reloaded in 23 ms` |
| 新建 `server_scripts/sub/` 并写入 `test.js` | 自动监听新目录并触发重载，`Loaded 2/2 KubeJS server scripts`（包含 `server_scripts:sub/test.js`） |
| 修改子目录里的 `sub/test.js` | 触发重载并加载到新代码 |
| 删除 `sub/test.js` | 触发重载，恢复 `Loaded 1/1` |
| 写入 `server_scripts/notes.txt` | 不触发重载（非 `.js`/`.ts` 被过滤） |
| 原子保存（写临时文件后 `mv` 覆盖 `main.js`） | 触发重载并加载到新内容 |
| `full_server_reload=false`，修改 `server_scripts/main.js` | 只重载服务端脚本，`SERVER scripts reloaded in 50 ms`（不走数据包 reload） |
| 带 `StartupEvents.registry('item', ...)` 的 startup 脚本热重载 | 0 errors / 0 warnings，不崩溃（新增物品仍需重启，见上文说明） |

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

- 只监听 KubeJS 真正会执行的脚本目录里的 `.js` / `.ts` 文件；`kubejs/data`、`kubejs/assets` 等资源/数据文件不在此模组范围内（服务端脚本重载时默认执行的 `/reload` 会顺带重读它们）。
- 专用服务器不监听 `client_scripts`；客户端在多人联机连接远程服务器时没有运行的本地服务端，修改 `server_scripts` 不会触发任何动作（文件在下次进存档时自然加载）。
- 配置文件修改后需重启游戏生效（监听启动时读取一次）。
- 如果保存的脚本有语法/运行错误，KubeJS 会照常在日志里报错，服务器不会崩溃；修好再次保存即可重新触发重载。
- 极少数“先删后延迟重建”的保存方式如果两次事件间隔超过 `debounce_ms`，会触发两次重载（结果一致）。
- startup 脚本里注册表对象的限制见上文“关于 startup 脚本热重载”。
