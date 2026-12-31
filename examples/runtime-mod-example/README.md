# 运行期 mod 示例（runtimetest）

一个可以被 `kjsautoreload` 的**运行期 mod 加载器**在服务器运行时加载的示例 NeoForge 1.21.1 mod：

- `@Mod("runtimetest")` 主类，构造器参数 `(IEventBus modBus, ModContainer container)`；
- `DeferredRegister` 注册物品 `runtimetest:ruby` 与方块 `runtimetest:ruby_block`；
- 监听 `FMLCommonSetupEvent`、`RegisterPayloadHandlersEvent`（注册可选通道 `runtimetest/1`）、GAME 总线的 `CommandEvent`；
- `@EventBusSubscriber` 静态监听类 `RuntimeTestSubscribers`。

## 编译

在仓库根目录已经 `./gradlew build`（生成了 moddev 的 NeoForge 工件）之后：

```bash
./examples/runtime-mod-example/build.sh
# 产物: build/testmods/runtimetest.jar
```

## 使用

把 `build/testmods/runtimetest.jar` 放进服务器目录的 `kjsautoreload_mods/`（与 `mods/` 同级），约 1 秒后日志出现：

```text
[KJS Auto Reload] Runtime mod loaded: runtimetest (1.0.0) from .../kjsautoreload_mods/runtimetest.jar, 2 new registry object(s), 35 ms
[RuntimeTestMod]: RUNTIME_MOD_CONSTRUCTOR modId=runtimetest modListIsLoaded=false dist=DEDICATED_SERVER
[RuntimeTestMod]: RUNTIME_MOD_PAYLOAD_EVENT fired, channel runtimestest/1 registered
[RuntimeTestMod]: RUNTIME_MOD_COMMON_SETUP rubyItem=true rubyBlock=true
```

之后执行任意原版命令（例如控制台 `list`），日志会打印示例 mod 的两个监听收到的 `CommandEvent`：

```text
[RuntimeTestMod]: RUNTIME_MOD_CMD_LISTENER command='list' rubyItem=true rubyBlock=true modListIsLoaded=true modContainer=true modFile=false
[RuntimeTestMod]: RUNTIME_MOD_SUBSCRIBER command='list'
```

禁用：`/kjsautoreload mods unload runtimetest` 或直接删除 `kjsautoreload_mods/runtimetest.jar`。禁用后再执行 `list`，上述两行不再出现。
