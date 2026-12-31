# Changelog

## 1.3.0 (2026-12-31)

### 新增

- **已存在 id 热替换**（`RegistrySwapper`）：startup 脚本重载后，如果重建出的 KubeJS 注册表对象（物品、方块、方块物品、流体等）的 id 已经存在，默认不再保留旧实例，而是把新构造的对象换进运行中的注册表。
  - 原理：外层仍用 `GameData.unfreezeData()` / `freezeData()`；新对象构造时创建的 intrusive holder 被取出、绑定 key 后替换进 `MappedRegistry` 的 `byKey / byLocation / byId`（id 不变）；`byValue` / `toId` 额外保留「旧对象 → 同一 id」的映射，旧 `ItemStack` / 旧方块状态仍可查 key / id；新对象没有 intrusive holder 时退化为复用旧 holder 并写 `value` 字段；
  - 手动触发注册表的 NeoForge `AddCallback`（方块状态缓存 / 战利品表 bake、`BlockItem` 的 `BLOCK_TO_ITEM_MAP`），并重绑注册表标签（`bindTags`），新 holder 继承标签；
  - 运行期 mod 加载器（v1.2.0）遇到重复 id 时也改为替换为新对象（`RuntimeModLoader.duplicateTolerantView` 调用 `RegistrySwapper.replace`）；
  - 新增配置项 `replace_existing_objects`（默认 `true`；设为 `false` 回到 1.2.0 行为：startup 重载保留旧实例、运行期 mod 重复 id 丢弃新对象）。
- README 新增「已存在 id 热替换」一节（原理、行为边界表、反射点说明）与 1.3.0 实机验证记录（新/旧实例探测、旧 `ItemStack` 序列化与解析、方块放置与重启读档、标签重绑、运行期 mod 重复 id 替换）。

### 变更

- `RegistryReloader.apply()`：返回值 `Result` 增加 `replaced` 计数（`registered, replaced, existing, failed, registriesTouched`）；存在需要替换的已存在 id 时也会执行 unfreeze / freeze；按 `BuiltInRegistries` 顺序处理，方块先于其方块物品替换；
- 日志新增 `Replaced existing <registry> '<id>' (id N)` 与 `Registry takeover: registered N new object(s), replaced N existing object(s), N kept, N failed`；
- 运行期 mod 重复 id 日志：`Registry '<registry>' already has id '<id>' - replaced the existing object with the newly built one`。

### 已知边界

- 删除已有 id 仍不支持（对象留在注册表直到重启）；
- 旧实例 / 旧 `ItemStack` / 旧方块状态作为遗留实例继续存在；已解析进配方 / 战利品表缓存的对象需执行一次 `/reload` 才完全换成新实例；
- 同一会话内反复替换方块会不断向 `Block.BLOCK_STATE_REGISTRY` 追加新方块状态 id（旧 id 保留）；
- 远端已在线客户端需重连才能拿到新注册表快照；客户端图形环境未实测。

## 1.2.0 (2026-12-31)

### 新增

- **运行期 mod 加载器**（`com.xuanfei.kjsautoreload.runtimemod`）：在游戏运行期间加载 / 禁用 NeoForge mod jar。
  - 投放目录 `kjsautoreload_mods/`（与 `mods/` 同级）：放入 jar 自动加载，删除 jar 自动禁用，替换 jar 先禁用旧版再加载新版；
  - 命令：`/kjsautoreload mods list | load <jar> | unload <modid> | status`；
  - 加载流程：解析 `neoforge.mods.toml`（含依赖检查）→ 独立 `URLClassLoader` + mod 事件总线 + `RuntimeModContainer` → 实例化 `@Mod` 类（`IEventBus` / `ModContainer` / `Dist` 注入）→ 注册 `@EventBusSubscriber` → 重放 `FMLConstructModEvent`、`RegisterEvent`（`GameData.unfreezeData()` / `freezeData()`，新 id 立即可用）、`RegisterPayloadHandlersEvent`、`ModifyDefaultComponentsEvent`、`FMLCommonSetupEvent`（客户端另重放 `FMLClientSetupEvent`）→ 反射写入 `ModList`；
  - 禁用：注销该 mod 在 GAME 总线 / mod 总线上新增的全部监听（含 lambda，通过对比 `EventBus.listeners` 前后差异）并从 `ModList` 移除；注册表对象与 id 保留到重启；
  - 重复 id 容错：已存在的 id 保留旧实例并丢弃新对象（顺带清掉它残留的 intrusive holder，避免 `freeze()` 失败），允许「禁用 → 再加载」；
  - 拒绝加载：Mixin 配置、AccessTransformer、jar-in-jar、自定义语言加载器、非 `javafml`、缺 `@Mod` 主类、缺少必需前置、不兼容前置、非法 modId。
- 配置项 `runtime_mods_enabled`、`runtime_mods_dir_watch`（默认均为 `true`）。
- `examples/runtime-mod-example/`：可运行期加载的示例 mod（`runtimetest`）及 `build.sh`；`build.gradle` 新增 `printCompileCp` 辅助任务供示例编译使用。
- README 新增「运行期 mod 加载 / 禁用」一节（用法、生命周期重放清单、支持 / 不支持对照表）与 1.2.0 实机验证记录。

## 1.1.0 (2026-12-30)

### 变更

- `server_scripts` 变化时不再执行原版 `reload` 命令，改为直接调用 KubeJS 的 `ServerScriptManager.reload()`（`/kubejs reload server-scripts` 背后的方法），只重跑服务端脚本。
- 移除配置项 `full_server_reload`；新增配置项 `registry_takeover`（默认 `true`）。

### 新增

- `RegistryReloader`：startup 脚本重载后「临时接管 NeoForge 注册表」——
  - 备份并清空 KubeJS `RegistryObjectStorage`，对存在 `StartupEvents.registry(...)` 监听的内置注册表重新 post 事件，按新脚本重建 builder（含方块物品、方块实体类型等附属 builder）；
  - 已存在 id 保留旧实例，并把旧实例写回新 builder 的 `object` 字段；脚本报错没重建出来的旧 builder 自动挂回；
  - 对新 id 的对象：`GameData.unfreezeData()` 解冻全部内置注册表 → 构造对象并 `WritableRegistry.register(...)` → `GameData.freezeData()` 重新冻结（执行 NeoForge bake 回调并重拍 frozen 注册表快照）。
- README 新增「startup 脚本热重载与临时接管注册表」说明、1.1.0 实机验证记录。

## 1.0.0 (2026-12-30)

首个版本。

### 新增

- 递归监听 `kubejs/startup_scripts`、`kubejs/server_scripts`、`kubejs/client_scripts`（以及专用服务器的 `local/kubejs/local_startup_scripts`、`local/kubejs/local_server_scripts`），脚本文件新增 / 修改 / 删除时自动重载对应 KubeJS 脚本。
- 三类脚本全部支持自动重载：
  - startup：`KubeJS.getStartupScriptManager().reload()`（等价 `/kubejs reload startup-scripts`）；
  - server：默认执行原版 `reload` 命令（脚本 + 配方/标签/战利品表等数据包内容），可配置为仅重载服务端脚本（等价 `/kubejs reload server-scripts`）；
  - client：`KubeJSClient.reloadClientScripts()`（等价 `/kubejs reload client-scripts`）。
- 文件事件防抖（默认 400 ms，可配置），合并编辑器保存时的一连串事件。
- 支持子目录、新目录自动纳入监听、原子保存（临时文件重命名覆盖）。
- `WatchService` 不可用时自动降级为快照轮询。
- NeoForge COMMON 配置 `config/kjsautoreload-common.toml`：总开关、各脚本类型开关、防抖时间、服务端重载模式、是否监听 local 脚本、聊天栏提示。
- 重载日志与可选的聊天栏提示。
- `examples/kubejs/` 演示脚本、README 使用与实现说明。
