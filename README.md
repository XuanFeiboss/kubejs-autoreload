# KubeJS Auto Reload（`kjsautoreload`）

适用于 **Minecraft 1.21.1 / NeoForge** 的 KubeJS 附属模组：监听 `kubejs/` 目录下的脚本文件变化，**自动重载对应的 KubeJS 脚本（startup / server / client 全部支持）**，不用再手动敲 `/reload`、`/kubejs reload ...` 或重启游戏。v1.2.0 起支持**在游戏运行期间加载 / 禁用 NeoForge mod jar**（见「运行期 mod 加载 / 禁用」一节）；v1.3.0 起 startup 重载时**已存在 id 的注册表对象也会被新构造的对象热替换**（见「已存在 id 热替换」一节）。

- 模组 ID：`kjsautoreload`
- 版本：`1.3.0`
- 环境：Minecraft 1.21.1，NeoForge 21.1.199+，KubeJS 2101.7.2+（含 Rhino）
- 产物：`build/libs/kjsautoreload-1.21.1-1.3.0.jar`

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
- **v1.2.0**：运行期 mod 加载器——把简单 NeoForge mod jar 放进 `kjsautoreload_mods/`（或 `/kjsautoreload mods load <jar>`）即可在服务器运行时加载并使用；`/kjsautoreload mods unload <modid>` 或删除 jar 即禁用它（详见「运行期 mod 加载 / 禁用」一节）。
- **v1.3.0**：**已存在 id 热替换**——startup 脚本改动已存在物品/方块/方块物品的属性（如 `maxStackSize`、`displayName`、掉落表、组件等）后保存，新构造的对象会直接替换注册表里的旧对象（`replace_existing_objects=true` 默认开启）；运行期 mod 重复注册已存在 id 时同样改为替换为新对象，而不是丢弃新对象。

---

## 安装

1. 安装 NeoForge 21.1.199+（Minecraft 1.21.1）。
2. 安装 KubeJS `2101.7.2+` 及其依赖 Rhino。
3. 把 `build/libs/kjsautoreload-1.21.1-1.3.0.jar` 放入 `mods/` 目录。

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
| `replace_existing_objects` | `true` | 重建出的 KubeJS 注册表对象 id 已存在时，用新对象**热替换**注册表里的旧值（startup 重载与运行期 mod 重复 id 都适用）；设为 `false` 回到 v1.2.0 行为（保留旧实例、丢弃新对象） |
| `watch_local_scripts` | `true` | 专用服务器同时监听 `local/kubejs/local_startup_scripts` 与 `local/kubejs/local_server_scripts` |
| `announce_in_chat` | `false` | 每次自动重载后向在线玩家发送一条聊天提示 |
| `runtime_mods_enabled` | `true` | 运行期 mod 加载器总开关（关闭后 `/kjsautoreload mods ...` 命令与 `kjsautoreload_mods/` 目录监视都停用） |
| `runtime_mods_dir_watch` | `true` | 服务器运行时监视 `kjsautoreload_mods/`：放入 jar 自动加载、删除 jar 自动禁用 |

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

# 修改 startup_scripts/main.js（新增了一个物品，并改了已存在物品 swap_item 的 maxStackSize）后
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Change detected in STARTUP scripts (main.js), reloading...
[Server thread/INFO] [KubeJS Startup/]: Loaded 1/1 KubeJS startup scripts in 0.018 s with 0 errors and 0 warnings
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Registered new minecraft:item 'kubejs:autoreload_test_item_2' (id 1335)
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Replaced existing minecraft:item 'kubejs:swap_item' (id 1334)
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] Registry takeover: registered 1 new object(s), replaced 1 existing object(s), 0 kept, 0 failed
[Server thread/INFO] [KubeJS Auto Reload/]: [KJS Auto Reload] STARTUP scripts reloaded in 51 ms
```

---

## startup 脚本热重载与「临时接管注册表」（重要，请先读）

startup 脚本重载分两步：

1. **重载脚本**：`KubeJS.getStartupScriptManager().reload()` —— KubeJS 卸载旧的 startup 事件监听并重新执行 `startup_scripts` 目录下的全部脚本（与 `/kubejs reload startup-scripts` 完全一致）。
2. **临时接管 NeoForge 注册表**（`registry_takeover=true` 时，由 `RegistryReloader` 完成）：
   1. 把 KubeJS 的 `RegistryObjectStorage`（builder 仓库）清空备份——`RegistryKubeEvent` 不允许重复 id，只有清空后才能让新脚本的 `StartupEvents.registry(...)` 回调重新跑；
   2. 对所有存在 `StartupEvents.registry(...)` 监听的内置注册表重新 post 该事件，脚本按当前内容重建 builder（方块自带的物品、方块实体类型等附属 builder 走 KubeJS 的 `afterPosted` → `createAdditionalObjects`，一并重建）；
   3. 对照运行中的注册表：**已存在的 id** —— `replace_existing_objects=true`（默认）时重新调用 `builder.createTransformedObject()` 构造新对象，再用 `RegistrySwapper.replace(...)` 把新对象换进注册表（详见下面「已存在 id 热替换」一节）；`replace_existing_objects=false` 时保留旧实例，并把旧实例写回新 builder 的 `object` 字段；脚本没重建出来的旧 builder 也会挂回去（脚本写错报错时仓库不会丢东西）；
   4. 只要存在**新 id 或需要替换的已存在 id**：调用 NeoForge 自己的 `GameData.unfreezeData()` **解冻全部内置注册表** → 构造对象（`Item` / `Block` / `Fluid` / `EntityType` / `BlockEntityType` 构造器会自己向未冻结的注册表创建 intrusive holder，所以必须在解冻之后创建）→ 新 id 走 `WritableRegistry.register(key, value, RegistrationInfo.BUILT_IN)`，已存在 id 走 `RegistrySwapper.replace(...)` → `GameData.freezeData()` **重新冻结**（执行 NeoForge bake 回调：新方块的状态缓存 / 战利品表初始化、方块状态 ID 表重建、属性校验等，并重新拍一份 frozen 注册表快照，退出世界/切存档时不会被 NeoForge 回滚掉）。注册表按 `BuiltInRegistries.REGISTRY` 顺序处理（`BLOCK` 在 `ITEM` 之前），所以替换方块后，它的方块物品再构造时会绑定到新方块实例。

热重载后的实际生效情况（均为专用服务器实测结论）：

| 改动 | 是否立即生效 |
| --- | --- |
| 新增 id 的物品（`event.create('new_item')`） | **生效**，直接写入运行中的 `minecraft:item` 注册表（实测 id 1334），`Item.of('kubejs:new_item')` 立刻可解析 |
| 新增 id 的方块（带 `.item(...)`） | **生效**，方块（id 1060）与方块物品（id 1335）一起注册，`GameData.freezeData()` 的方块 bake 回调正常执行 |
| 先注册了无物品方块，之后给这个已存在方块补 `.item(...)` | **生效**，只为新 id 的方块物品注册 |
| 修改已存在 id 的属性（如 `maxStackSize` / `displayName` / 掉落表 / 组件） | **生效（热替换）**：v1.3.0 起默认用新构造的对象替换注册表里的旧实例，再次 `Item.of(id)` 拿到的就是新对象；旧实例 / 旧 `ItemStack` 仍可正常使用与序列化（见下节） |
| 修改已存在**方块**及其方块物品 | **生效（热替换）**：方块与它的 `BlockItem` 一起换成新对象，`BlockItem.getBlock()` 指向新方块，新方块状态缓存 / 战利品表由 freeze bake 回调初始化 |
| 删除脚本里的已有 id | 对象仍留在注册表里，重启后才消失 |
| startup 脚本里的普通代码（`console.info`、全局变量、事件监听） | **生效**（脚本被重新执行） |
| `StartupEvents.init` / `StartupEvents.postInit` | 不会再次触发（启动阶段只触发一次） |
| 依赖启动阶段后续事件的东西（如 `EntityAttributeModificationEvent` 给实体分配属性、刷怪放置等） | 不重跑，新增这类内容仍建议重启 |

补充说明：

- 已经连在线上的玩家不会被推送新的注册表快照（NeoForge 只在玩家加入的配置阶段同步）；**新加入的玩家**会通过 NeoForge 的 `SyncRegistries` 拿到包含新对象的最新快照。单人/集成服务器是同一个 JVM、共享 `BuiltInRegistries`，不存在这个问题。客户端分支未配备图形环境实测。
- 不论是热替换还是保留旧实例，新 builder 的 `object` 都指向注册表里的当前实例（新对象或旧实例），所以 KubeJS 侧的 `builder.get()`、方块物品构造等不会拿到 `null`。
- 如果新脚本有语法/运行错误导致一个 builder 都没重建，本模组会检测到并保留上一次的 builder 仓库（日志会有 `Kept N previous builder(s)` 警告），不会让注册表仓库变空。
- **删除**已有 id 仍不支持：对象继续留在注册表里，重启后才消失（可以改为把它的属性改成无害值再保存，走热替换）。

---

## 已存在 id 热替换（v1.3.0 新增）

NeoForge 注册表只允许追加新 id，重复 id 会抛 `Adding duplicate key`，且 `Holder.Reference.bindValue` 禁止侵入式 holder 换值；`freeze()` 还会检查未注册的 intrusive holder 是否清空。所以不能直接 `register` 同 id 的新对象，这里通过 `RegistrySwapper` 重写 `MappedRegistry` 内部字段来「绕过」这一限制（需要注册表处于 unfrozen 状态，外层仍是 `GameData.unfreezeData()` / `freezeData()`）：

1. 在解冻后调用 `builder.createTransformedObject()` 构造新对象。`Item` / `Block` 等构造器会在 `unregisteredIntrusiveHolders` 里为新对象创建一个侵入式 `Holder.Reference`（新对象自己的 `builtInRegistryHolder` 字段就指向它）。
2. 把这个新 holder 从 `unregisteredIntrusiveHolders` 里取出，反射给它绑定 `key`，然后把它替换进注册表的 `byKey` / `byLocation` / `byId[id]`（id 不变）；`byValue` / `toId` 同时保留「旧对象 → 同一个 id」的映射，所以还拿着旧实例的代码（旧 `ItemStack`、旧区块方块状态、已解析的配方/战利品表对象等）查询 `getKey(旧对象)` / `getId(旧对象)` 仍然得到同一个 id。
3. 如果新对象本身不创建侵入式 holder（普通注册表值），则退化为复用旧 holder、反射直接写 `Holder.Reference.value` 字段。
4. 手动触发该注册表的 NeoForge `AddCallback`（方块加入 `addedBlocks` 让 bake 时初始化状态缓存和战利品表，`BlockItem` 更新 `BLOCK_TO_ITEM_MAP`），再重绑注册表标签：把每个标签的内容列表里指向旧 holder 的条目换成 `byKey` 里的新 holder 并调用 `bindTags(...)`（旧 holder 自己保留原有标签集合）。`freezeData()` 时 `BlockCallbacks.onBake` 会把新方块状态追加进 `Block.BLOCK_STATE_REGISTRY`。
5. 运行期 mod 重复注册已存在 id 时，`RuntimeModLoader` 的「重复 id 容错注册表视图」也改为调用 `RegistrySwapper.replace(...)` 把旧值换成新构造的对象（`replace_existing_objects=false` 时仍按 v1.2.0 行为丢弃新对象、保留旧实例）。

热替换后的行为边界（专用服务器实测）：

| 场景 | 表现 |
| --- | --- |
| `BuiltInRegistries.ITEM.get(id)` / `Item.of(id)` | 拿到**新对象**，新属性立即生效（实测 `maxStackSize` 64 → 16 → ... 逐次重载按脚本变化） |
| 旧 `ItemStack`（替换前创建的） | 仍指向旧物品实例；`save()` 序列化出的 `id` 不变（`{count:2,id:"kubejs:swap_item"}`），不会 NPE；再 `ItemStack.parseOptional` 回来得到新对象 |
| 旧实例查注册表 | `getKey(旧对象)` / `getId(旧对象)` 仍返回原 id（`byValue` / `toId` 保留了旧对象的映射） |
| 注册表标签 | 新 holder 通过 `bindTags` 继承标签（实测在数据包里把该物品加进 `minecraft:planks`，替换后新 holder 标签仍在）；旧 holder 保留自己的旧标签集合 |
| 方块 / 方块物品 | `BlockItem.getBlock()` 指向新方块；新方块 `defaultBlockState()` 在 `Block.BLOCK_STATE_REGISTRY` 里有效并可 `/setblock` 放置；旧区块里的旧方块状态照常可读；替换后放置的新方块状态使用新追加的方块状态 id，实测 `/save-all` 保存后重启服务器该坐标仍是替换后的方块 |
| 新加入的玩家 / 重启后 | 重启后按正常注册流程加载脚本，注册表干净；已保存的世界数据正常读回 |
| 已在线玩家的客户端、已打开的容器/配方书缓存 | 不在处理范围：远端客户端需要重连才能拿到新注册表快照，KubeJS 创造模式标签页等由 KubeJS 自己的刷新机制处理 |
| 同步到运行期数据包缓存 | 已解析进 `RecipeManager` / 战利品表缓存的对象在下次 `/reload` 前可能仍是旧实例引用的结果；需要让配方等完全用新实例时执行一次 `/reload` |
| 区块里已放置的旧方块 | 旧 `BlockState` 实例保留原 id 继续存在（不会损坏），实体/掉落等依旧引用旧实例；新放置使用新方块 |
| 同一会话内多次热替换 | 每次替换都会把新方块的方块状态追加进 `BLOCK_STATE_REGISTRY`（旧状态 id 保留），方块状态 id 数量会随替换次数增长（只影响当前会话内存，重新进世界/重启后恢复）；替换次数多时注意内存 |

> 该机制改写了 MC / NeoForge 的注册表内部字段（`MappedRegistry` 的 `byId / byLocation / byKey / byValue / toId / tags / unregisteredIntrusiveHolders`、`BaseMappedRegistry.addCallbacks`、`Holder.Reference.value / key`），面向 1.21.1 / NeoForge 21.1 实现；如果以后升级 MC 版本字段改名，`RegistrySwapper` 会记录警告并回退为「保留旧实例」。不想要这个行为可设 `replace_existing_objects = false`。

---

## 运行期 mod 加载 / 禁用（v1.2.0 新增）

除了重载 KubeJS 脚本，本模组还可以**在游戏运行期间加载一个 NeoForge mod jar**，并可以**禁用**已加载的运行期 mod。

> **先说明边界**：NeoForge 的 mod 类由 ModLauncher 在启动时装进不可变的 `ModuleLayer`，Mixin / AccessTransformer 在类加载期织入，FML 也没有卸载 mod 的 API。所以这里做的是**有边界的运行期 mod 加载器**：只支持无 Mixin / 无 AT / 无 jar-in-jar 的 `javafml` 简单 mod；「卸载」的真实含义是**禁用**（注销它的全部监听并从 `ModList` 移除），它注册过的注册表对象 / id 会保留到重启。

### 两种使用方式

**1. 投放目录 `kjsautoreload_mods/`**（与 `mods/` 同级，服务器启动时自动创建并监视）

- 把 mod jar 复制进去 → 约 1 秒内自动加载（复制中的文件会等大小稳定后再加载）；
- 删除 jar → 自动禁用对应的运行期 mod；
- 覆盖替换 jar（文件大小 / 修改时间变化）→ 先禁用旧版本，再加载新版本。

**2. 命令**（需要 OP / 权限等级 2）

| 命令 | 作用 |
| --- | --- |
| `/kjsautoreload mods list` | 列出已加载的运行期 mod（版本、jar、注册的新对象数、耗时） |
| `/kjsautoreload mods load <jar>` | 加载指定 jar（相对游戏目录，或绝对路径） |
| `/kjsautoreload mods unload <modid>` | 禁用运行期 mod |
| `/kjsautoreload mods status` | 显示目录、目录监视状态、已加载数量 |

### 加载时做了什么（按顺序）

1. 读取 jar 里的 `META-INF/neoforge.mods.toml`（modId / 版本 / 显示名 / 依赖）；检查 jar 里是否有 Mixin 配置（`*.mixins.json` 或 `[[mixins]]`）、`META-INF/accesstransformer.cfg` / `[[accessTransformers]]`、`META-INF/jarjar/`、`META-INF/services/...IModLanguageLoader`，有任意一项就**拒绝加载**并说明原因；`modLoader` 不是 `javafml` 也拒绝。
2. 依赖检查：必需前置（`type = "required"`）必须已在 `ModList` 或已加载的运行期 mod 中；`incompatible` 的前置已存在则拒绝。**版本号范围不做严格校验。**
3. 为这个 jar 建一个独立的 `URLClassLoader`（父加载器是游戏类加载器）、一个独立的 mod 事件总线（`BusBuilder.builder().markerType(IModBusEvent.class).allowPerPhasePost().build()`）、一个 `RuntimeModContainer`（`extends ModContainer`），以及 `IModInfo` / `IModFileInfo` / `IModFile` 的最小实现（`IModFile.findResource` 走 jar 文件系统，所以 `getOwningFile().getFile().findResource("assets/...")` 可用）。
4. 扫描 jar 内的类（`Class.forName(name, false, loader)`，不触发静态初始化）：
   - `@Mod(modId)` 主类：按 FML 的规则注入构造参数（`IEventBus` → 该 mod 的总线、`ModContainer` → 它的容器、`Dist` → 当前发行版；无参也可以），构造期间持有 `ModLoadingContext.setActiveContainer(container)`；
   - `@EventBusSubscriber` 类：按注解的 `bus` 注册到 mod 总线或 `NeoForge.EVENT_BUS`（按 `modid` 与 `value` 的 Dist 过滤）。
5. 重放运行期还有意义的那部分生命周期（只投递到这个 mod 自己的总线，不影响其他 mod）：
   - `FMLConstructModEvent`
   - **`RegisterEvent`**：对 `BuiltInRegistries.REGISTRY` 里的每个注册表依次 post。外层包 `GameData.unfreezeData()` / `GameData.freezeData()`——和 startup 脚本的「临时接管注册表」同一套机制，所以 `DeferredRegister` 注册的物品 / 方块等会真正写入运行中的注册表并立即可用（同时执行 NeoForge bake 回调并重拍冻结快照）。
   - `RegisterPayloadHandlersEvent`（网络 payload 注册）
   - `ModifyDefaultComponentsEvent`
   - `FMLCommonSetupEvent`（之后执行 `DeferredWorkQueue.runTasks()`；客户端还会再 post `FMLClientSetupEvent`）
6. 通过反射把容器 / `IModInfo` / `IModFileInfo` 追加进 `ModList`：`ModList.get().isLoaded(id)`、`getModContainerById(id)`、`getMods()`、`size()` 都能看到它。

### 禁用（卸载）时做了什么

- 从 `NeoForge.EVENT_BUS` 注销该 mod 在加载过程中新增的全部监听键——包括构造器里 `NeoForge.EVENT_BUS.addListener(lambda)` 这种没有对象引用的 lambda（通过对比事件总线内部 `listeners` 表前后差异得到），以及它注册的 `@EventBusSubscriber` 类；它自己 mod 总线上的监听也逐个注销；
- 从 `ModList` 的 `mods / sortedContainers / sortedList / modFiles / indexedMods` 中移除；
- 关闭它的类加载器与 jar 文件系统，释放 jar 文件句柄；
- **注册表里的对象与 id 不会移除**（NeoForge 没有运行期移除 id 的机制），继续可用到重启；日志会写明残留数量。

再次加载同一个 jar（或另一个用同样 id 的 jar）时，`RegisterEvent` 会拿到一个「重复 id 容错」的注册表视图：id 已存在时，v1.3.0 起默认通过 `RegistrySwapper.replace(...)` 把旧值**替换成新构造的对象**（`replace_existing_objects=false` 或替换失败时退回 v1.2.0 行为：保留旧实例、丢掉新建对象并清掉它的 intrusive holder，避免 `freeze()` 报 `Some intrusive holders were not registered`），并在结果里提示替换 / 保留了多少个重复 id。因此「禁用 → 再加载」不会冒一堆重复注册异常，且 `runtimetest` 重新加载后 `RUBY_ITEM` 等静态注册对象也是新构造的对象。

### 支持 / 不支持

| 能力 | 运行期加载时 |
| --- | --- |
| `@Mod` 构造器（`IEventBus` / `ModContainer` / `Dist` 参数，或无参） | 支持 |
| `DeferredRegister` 注册物品、方块、方块物品等注册表对象（新 id） | **支持，立即可用**（解冻 → 注册 → 冻结） |
| `@EventBusSubscriber`、`@SubscribeEvent`、`NeoForge.EVENT_BUS.addListener(...)` | 支持 |
| `FMLConstructModEvent` / `FMLCommonSetupEvent` / `FMLClientSetupEvent` / `RegisterPayloadHandlersEvent` / `ModifyDefaultComponentsEvent` | 重放 |
| Mixin、AccessTransformer、jar-in-jar（JarJar）、Kotlin 等非 `javafml` 语言加载器 | **拒绝加载**（FML 在类加载期织入，运行期无法补） |
| 已存在的 id 换成新对象 | **支持（v1.3.0 起）**：重新加载时替换为新构造的对象（由 `replace_existing_objects` 控制，默认开；关闭则保留旧实例） |
| 数据包（recipes / loot table / tags）与资源包（assets：模型、贴图、语言文件） | **不会自动注入**；专用服务器逻辑功能不受影响，客户端模型 / 贴图需把 jar 作为资源包挂载或重启 |
| 注册表同步给已在线的玩家 | 不支持（NeoForge 只在加入配置阶段同步）；专用服务器上命令与逻辑可用 |
| `ModList.get().getModFileById(id)` | 返回 `null`（其 map 的值类型是具体类 `ModFileInfo`，放不进存根；`isLoaded` / `getModContainerById` 正常） |
| 多人游戏客户端（连远程服务器） | 不可用（没有本地服务端）；单人 / 集成服务器可用，客户端图形环境未实测 |
| 模组自身配置文件（`ModContainer.registerConfig`） | 可以调用，但 FML 的配置加载是启动期流程，运行期注册的配置不保证会加载 / 落盘 |

### 配置

| 配置项 | 默认值 | 说明 |
| --- | --- | --- |
| `runtime_mods_enabled` | `true` | 运行期 mod 加载器总开关（关闭后命令与目录监视都停用） |
| `runtime_mods_dir_watch` | `true` | 服务器运行时监视 `kjsautoreload_mods/` 目录（放入即加载、删除即禁用） |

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
├── RegistryReloader.java   # startup 重载后的注册表接管：重建 KubeJS builder 仓库、unfreeze → 注册新 id / 热替换已存在 id → freeze
├── RegistrySwapper.java    # v1.3.0 已存在 id 热替换：改写 MappedRegistry 内部表、接管新对象 intrusive holder、重跑 AddCallback、重绑标签
├── ClientHooks.java        # 仅客户端加载：Minecraft#execute、KubeJSClient.reloadClientScripts()、聊天提示
└── runtimemod/             # v1.2.0 运行期 mod 加载器
    ├── RuntimeModLoader.java      # 加载 / 禁用主流程：构造、重放生命周期事件、事件总线监听追踪、注册表重放
    ├── RuntimeModScanner.java     # 读取 neoforge.mods.toml、枚举类、检测 Mixin / AT / jar-in-jar / 语言加载器
    ├── RuntimeModContainer.java   # extends ModContainer，持有该 mod 的总线
    ├── RuntimeModInfo.java        # IModInfo 最小实现（版本用 DefaultArtifactVersion）
    ├── RuntimeModFileInfo.java    # IModFileInfo 最小实现
    ├── RuntimeModFile.java        # IModFile 最小实现（findResource 走 jar 文件系统）
    ├── RuntimeModClassLoader.java # 每个运行期 mod 一个 URLClassLoader
    ├── ModListInjector.java       # 反射增删 ModList 的私有字段
    ├── RuntimeModCommands.java    # /kjsautoreload mods list|load|unload|status
    ├── RuntimeModDirWatcher.java  # 轮询 kjsautoreload_mods/，把加载 / 禁用投递到服务端线程
    └── RuntimeModFeature.java     # 服务器启停时启动 / 停止目录监视
```

- 客户端在 `FMLLoadCompleteEvent` 时 KubeJS 的 startup / client 脚本已经加载完毕，专用服务器在 `ServerStartedEvent` 时服务端脚本管理器（`ServerScriptManager`）已经存在，因此从这两个时机开始监听，不会把启动过程中的文件事件当成“用户修改”。
- 客户端环境下 startup 脚本的重载在客户端主线程执行（与 KubeJS 自带的 `ScriptManager.fullReload` 走 `KubeJSClient.runInMainThread` 一致）；重载后会像 `/kubejs reload startup-scripts` 一样向所有玩家发送 `ReloadStartupScriptsPayload`，让客户端刷新创造模式标签页等。
- 服务端脚本重载直接调用 KubeJS 的方法：`((ReloadableServerResourcesKJS) server.getServerResources().managers()).kjs$getServerScriptManager().reload()`，不经过命令系统，不执行原版 `/reload`。
- startup 脚本重载后的注册表接管见上节；新 id 只用 NeoForge 公开的 `GameData.unfreezeData()/freezeData()` 与 `WritableRegistry.register(...)`；已存在 id 的热替换在 `RegistrySwapper` 里反射 `MappedRegistry` / `BaseMappedRegistry` / `Holder.Reference` 的字段（失败会记录警告并回退保留旧实例）；另外读取 `BuilderBase.object` 字段（把旧实例写回新 builder），失败会自动忽略。
- 运行期 mod 加载器用到的反射点：`EventBus.listeners` 字段（对比前后键，注销 lambda 监听）、`RegisterEvent` 的包私有构造器、`ModList` 的私有字段（`mods / sortedContainers / sortedList / modFiles / indexedMods`）、`MappedRegistry.unregisteredIntrusiveHolders`（经 `RegistrySwapper` 清理 / 接管 intrusive holder）；`ModList.fileById`（值类型是具体类 `ModFileInfo`）刻意不写入。
- 没有 Mixin，不修改 KubeJS / NeoForge 任何文件。

---

## 从源码构建

### Gradle（推荐，本机已验证通过）

```bash
./gradlew build
# 产物: build/libs/kjsautoreload-1.21.1-1.3.0.jar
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

### 1.3.0（已存在 id 热替换）

测试脚本：`startup_scripts/main.js` 注册 `kubejs:swap_item`（物品，`displayName` + `maxStackSize`）与 `kubejs:swap_block`（方块，自带方块物品），反复修改属性保存触发热重载；`server_scripts/main.js` 探测注册表内容、旧实例、旧 `ItemStack` 序列化与标签；另用数据包把 `kubejs:swap_item` 加进 `minecraft:planks` 标签。

| 测试 | 结果 |
| --- | --- |
| 把 `swap_item` 的 `maxStackSize` 从 64 改为 16 / 改为 32 / 48 / 24，逐次保存 | 每次日志：`Replaced existing minecraft:block 'kubejs:swap_block' (id 1060)`、`Replaced existing minecraft:item 'kubejs:swap_block' (id 1333)`、`Replaced existing minecraft:item 'kubejs:swap_item' (id 1334)`、`Registry takeover: registered 0 new object(s), replaced 3 existing object(s), 0 kept, 0 failed`；`GameData.freezeData()` 无报错，无 ERROR |
| 探测新对象 | `probe: item=kubejs:swap_item maxStack=48`（与脚本一致），`sameAsLive=true`；再改到 24 后 `maxStack=24`，`liveHolder !== prevHolder` |
| 探测旧实例 | 替换前捕获的旧物品：`sameAsLive=false`、`oldMaxStack=32`、`oldKey=kubejs:swap_item`、`oldId=1334`、`liveId=1334`；旧方块 `getKey` 仍为 `kubejs:swap_block` |
| 旧 `ItemStack` 序列化 | `oldStack.save(registryAccess)` → `{count:2,id:"kubejs:swap_item"}`（不 NPE）；`ItemStack.parseOptional` → `sameAsLive=true maxStack=48`（解析成新对象） |
| 方块 / 方块物品 | `blockItem pointsToBlock=true`；新方块 `defaultBlockState()` 的 `BLOCK_STATE_REGISTRY` id 有效（26684 → 替换后 106739 追加）；RCON `setblock 0 100 0 kubejs:swap_block` 成功，`execute if block` 通过；`save-all` 后重启服务器，该坐标仍是 `kubejs:swap_block` |
| 标签重绑 | 数据包里 `minecraft:planks` 包含 `kubejs:swap_item`，`/reload` 后 v4 holder 标签含 `minecraft:planks` 与 `kubejs:swap_tag`；startup v5 替换后新 holder 标签仍为 `[minecraft:planks, kubejs:swap_tag]`，旧 holder 也保留 `[minecraft:planks, kubejs:swap_tag]`，`liveHolder===prevHolder=false`；替换过程无 `Failed to re-bind tags` 报错 |
| 运行期 mod 重复 id | `runtimetest.jar` 放入自动加载（2 new）→ 删除自动禁用 → 再次放入：`Registry 'minecraft:block' already has id 'runtimetest:ruby_block' - replaced the existing object with the newly built one`、`Registry 'minecraft:item' already has id 'runtimetest:ruby' - replaced ...`、`Runtime mod 'runtimetest': 2 duplicate id(s) now use the newly built object`，`RUNTIME_MOD_COMMON_SETUP rubyItem=true rubyBlock=true`，freeze 无报错 |
| 全程日志 | 运行期 0 条与注册表 / 冻结相关的 ERROR（唯一 ERROR 来自测试脚本自身故意调用不存在的方法） |

### 1.2.0（运行期 mod 加载器）

测试模组：`examples/runtime-mod-example/`（`runtimetest`：`@Mod("runtimetest")` 构造器 + `DeferredRegister` 物品 `runtimetest:ruby` / 方块 `runtimetest:ruby_block` + `@EventBusSubscriber` 静态监听 + `FMLCommonSetupEvent` + `RegisterPayloadHandlersEvent` 注册可选通道）。

| 测试 | 结果 |
| --- | --- |
| 把 `runtimetest.jar` 放进 `run/kjsautoreload_mods/` | 约 1 秒内自动加载：`Runtime mod loaded: runtimetest (1.0.0) ..., 2 new registry object(s), 35 ms`；`RUNTIME_MOD_CONSTRUCTOR ... dist=DEDICATED_SERVER`、`RUNTIME_MOD_PAYLOAD_EVENT fired, channel runtimestest/1 registered`、`RUNTIME_MOD_COMMON_SETUP rubyItem=true rubyBlock=true` |
| RCON 执行原版 `list` 命令 | 构造器 lambda 监听与 `@EventBusSubscriber` 静态监听都收到 `CommandEvent`：`RUNTIME_MOD_CMD_LISTENER command='list' rubyItem=true rubyBlock=true modListIsLoaded=true modContainer=true modFile=false`、`RUNTIME_MOD_SUBSCRIBER command='list'` |
| `/kjsautoreload mods list`、`mods status` | 正确列出 `runtimetest 1.0.0 (runtimetest.jar, 2 个注册对象, 35 ms)`；status 显示目录 / 监视 / 数量 |
| `/kjsautoreload mods unload runtimetest` | `Runtime mod unloaded (disabled): runtimetest, 2 listener key(s) unregistered, 2 registry object(s) stay until restart`；之后再执行 `list` 命令，日志不再出现该 mod 的监听输出；`mods list` 为空 |
| 禁用后再次 `/kjsautoreload mods load kjsautoreload_mods/runtimetest.jar` | 成功：`2 duplicate id(s) kept the existing instance`，`0 new registry object(s)`，`GameData.freezeData()` 不再报错（首轮测试时重复对象残留 intrusive holder 会让 freeze 报 `Some intrusive holders were not registered`，已用「重复 id 容错注册表视图 + 清 holder」修掉），监听重新生效 |
| 删除 `run/kjsautoreload_mods/runtimetest.jar` | 约 2 秒内自动禁用：`Runtime mod unloaded (disabled): runtimetest ...` |
| 放入含 `mixintest.mixins.json` 的 jar | 拒绝：`Runtime mod not loaded (mixintest.jar): 不支持运行期加载: Mixin 配置: mixintest.mixins.json` |
| 放入缺 `META-INF/neoforge.mods.toml` 的 jar | 拒绝：`无法读取 mod jar: 不是 NeoForge 1.21+ 模组: 缺少 META-INF/neoforge.mods.toml` |
| 放入没有 `@Mod` 主类的 jar | 拒绝：`jar 中没有找到 @Mod("nomodclass") 主类` |
| 放入声明必需前置 `absentmod` 的 jar | 拒绝：`缺少必需的前置 mod: absentmod` |
| 全程日志 | 运行期 0 条 ERROR（仅保留启动阶段本来就会出现的 yggdrasil 公钥拉取失败等无关日志）；所有加载 / 禁用都在 Server thread 执行 |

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
│   ├── RegistrySwapper.java        # v1.3.0 已存在 id 热替换
│   ├── ClientHooks.java
│   └── runtimemod/                 # v1.2.0 运行期 mod 加载器
│       ├── RuntimeModLoader.java
│       ├── RuntimeModScanner.java
│       ├── RuntimeModContainer.java
│       ├── RuntimeModInfo.java
│       ├── RuntimeModFileInfo.java
│       ├── RuntimeModFile.java
│       ├── RuntimeModClassLoader.java
│       ├── ModListInjector.java
│       ├── RuntimeModCommands.java
│       ├── RuntimeModDirWatcher.java
│       └── RuntimeModFeature.java
├── src/main/resources/
│   ├── META-INF/neoforge.mods.toml
│   └── pack.mcmeta
├── examples/kubejs/
│   ├── startup_scripts/autoreload_demo_startup.js
│   ├── server_scripts/autoreload_demo_server.js
│   └── client_scripts/autoreload_demo_client.js
├── examples/runtime-mod-example/   # v1.2.0 可运行期加载的示例 mod（runtimetest）
│   ├── META-INF/neoforge.mods.toml
│   ├── src/com/example/runtimetest/*.java
│   ├── build.sh                    # 编译成 build/testmods/runtimetest.jar
│   └── README.md
├── README.md
├── CHANGELOG.md
└── LICENSE (MIT)
```

---

## 已知限制

- `server_scripts` 变化时只重跑服务端脚本（不再执行 `/reload`）：**配方、标签、战利品表等数据包内容的改动需要手动执行一次 `/reload` 才会刷新**（与 KubeJS 自己的 `/kubejs reload server-scripts` 行为一致）。
- 已存在 id 的注册表对象自 v1.3.0 起支持热替换（`replace_existing_objects=true`），但删除已有 id 仍不支持（对象留在注册表里直到重启）；旧实例 / 旧 `ItemStack` / 旧方块状态作为「遗留实例」继续存在，已经解析进配方 / 战利品表缓存的对象需执行一次 `/reload` 才完全换成新实例；同一会话反复替换同一个方块会不断追加新的方块状态 id；远端已在线客户端需要重连才能同步新注册表快照；客户端图形环境未实测。
- 已经在线上的远端玩家客户端不会立即收到新注册表快照，需要重连；新加入的玩家会拿到最新快照。
- 专用服务器不监听 `client_scripts`；客户端在多人联机连接远程服务器时没有运行的本地服务端，修改 `server_scripts` 不会触发任何动作（文件在下次进存档时自然加载）。
- 配置文件修改后需重启游戏生效（监听启动时读取一次）。
- 如果保存的脚本有语法/运行错误，KubeJS 会照常在日志里报错，服务器不会崩溃，本模组会把旧的 builder 仓库挂回去；修好再次保存即可重新触发重载。
- 极少数“先删后延迟重建”的保存方式如果两次事件间隔超过 `debounce_ms`，会触发两次重载（结果一致）。
- 运行期 mod 加载器的边界见上文「运行期 mod 加载 / 禁用」一节：仅 `javafml` 简单 mod；Mixin / AT / jar-in-jar / 非 javafml 拒绝；「卸载」只是禁用，注册表对象与 id 保留到重启；数据包 / 资源包不会自动注入；`ModList.getModFileById` 对运行期 mod 返回 `null`。
- Windows 上已加载的 jar 被类加载器占用，删除文件前请先 `/kjsautoreload mods unload <modid>`（Linux 可直接删除 jar 文件触发自动禁用）。
