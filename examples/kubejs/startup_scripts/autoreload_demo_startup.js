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
// v1.3.0：已存在 id 的对象也会被热替换——把上面 event.create('autoreload_demo_item') 改成已存在的 id
// （比如再加个 .maxStackSize(16)）并保存，日志会出现 "Replaced existing minecraft:item ..."，
// 之后 Item.of('kubejs:autoreload_demo_item') 拿到的就是按新脚本构造的对象。
// 说明：删除已有 id 仍需重启游戏才会生效（对象留在注册表里）。
