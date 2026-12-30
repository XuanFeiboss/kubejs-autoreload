// KubeJS Auto Reload 演示 - startup 脚本
// 将 examples/kubejs 下的三个目录复制到游戏的 kubejs/ 目录即可体验。
// 游戏运行时修改并保存本文件，控制台会打印新的时间戳：startup 脚本被重新执行了。
console.info('[autoreload demo] startup 脚本已加载: ' + new Date().toISOString())

// 说明：startup 热重载与 /kubejs reload startup-scripts 完全等价。
// 通过 StartupEvents.registry 新增的物品/方块等注册表对象在游戏启动后已冻结，
// 需要重启游戏才会真正出现在游戏里；会被立即重新执行的是脚本逻辑和事件监听。
