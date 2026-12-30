# Changelog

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
