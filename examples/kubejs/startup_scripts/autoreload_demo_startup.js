// KubeJS Auto Reload 演示 - startup 脚本
// 将 examples/kubejs 下的三个目录复制到游戏的 kubejs/ 目录即可体验。
// 游戏运行时修改并保存本文件，控制台会打印新的时间戳：startup 脚本被重新执行了。
console.info('[autoreload demo] startup 脚本已加载: ' + new Date().toISOString())

// startup 脚本重载后，模组还会临时解冻 NeoForge 注册表（GameData.unfreezeData / freezeData），
// 把脚本里新增 id 的 StartupEvents.registry 对象（物品、方块等）直接注册进运行中的注册表。
// 可以取消下面两行的注释再保存，日志会打印 "Registered new minecraft:item 'kubejs:autoreload_demo_item' (id ...)"：
//
// StartupEvents.registry('item', event => {
//   event.create('autoreload_demo_item').displayName('AutoReload Demo Item')
// })
//
// 说明：已存在 id 的属性修改 / 删除仍需重启游戏才会生效（NeoForge 注册表对象不可热替换）。
