package com.xuanfei.kjsautoreload.runtimemod;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * {@code /kjsautoreload mods list|load <jar>|unload <modid>} - manual control for the runtime mod loader.
 */
public final class RuntimeModCommands {
	private RuntimeModCommands() {
	}

	public static void register(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("kjsautoreload")
			.requires(source -> source.hasPermission(2))
			.then(Commands.literal("mods")
				.then(Commands.literal("list").executes(RuntimeModCommands::list))
				.then(Commands.literal("load")
					.then(Commands.argument("jar", StringArgumentType.greedyString())
						.executes(RuntimeModCommands::load)))
				.then(Commands.literal("unload")
					.then(Commands.argument("modid", StringArgumentType.word())
						.executes(RuntimeModCommands::unload)))
				.then(Commands.literal("status").executes(RuntimeModCommands::status))));
	}

	private static int list(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx) {
		var mods = RuntimeModLoader.INSTANCE.list();

		if (mods.isEmpty()) {
			ctx.getSource().sendSuccess(() -> Component.literal("[KJS Auto Reload] 当前没有运行期加载的 mod"), false);
			return 1;
		}

		ctx.getSource().sendSuccess(() -> Component.literal("[KJS Auto Reload] 运行期 mod (" + mods.size() + "):"), false);

		for (var mod : mods) {
			String line = " - " + mod.modId() + " " + mod.info.getVersion()
				+ " (" + mod.jarPath.getFileName() + ", " + mod.registeredObjects + " 个注册对象, "
				+ mod.loadMillis + " ms)";
			ctx.getSource().sendSuccess(() -> Component.literal(line), false);
		}

		return mods.size();
	}

	private static int load(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx) {
		String raw = StringArgumentType.getString(ctx, "jar");
		MinecraftServer server = ctx.getSource().getServer();
		Path path = Path.of(raw);

		if (!path.isAbsolute()) {
			path = server.getServerDirectory().resolve(raw);
		}

		if (!Files.isRegularFile(path)) {
			ctx.getSource().sendFailure(Component.literal("[KJS Auto Reload] 找不到 jar: " + path));
			return 0;
		}

		var outcome = RuntimeModLoader.INSTANCE.load(path);

		if (outcome.ok()) {
			ctx.getSource().sendSuccess(() -> Component.literal("[KJS Auto Reload] " + outcome.message()), true);
			return 1;
		}

		ctx.getSource().sendFailure(Component.literal("[KJS Auto Reload] 加载失败: " + outcome.message()));
		return 0;
	}

	private static int unload(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx) {
		String modId = StringArgumentType.getString(ctx, "modid");
		var outcome = RuntimeModLoader.INSTANCE.unload(modId);

		if (outcome.ok()) {
			ctx.getSource().sendSuccess(() -> Component.literal("[KJS Auto Reload] " + outcome.message()), true);
			return 1;
		}

		ctx.getSource().sendFailure(Component.literal("[KJS Auto Reload] 卸载失败: " + outcome.message()));
		return 0;
	}

	private static int status(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> ctx) {
		Path dir = RuntimeModFeature.modsDir(ctx.getSource().getServer());
		String line = "[KJS Auto Reload] 运行期 mod 目录: " + dir + " (存在: " + Files.isDirectory(dir)
			+ "), 目录监视: " + RuntimeModFeature.watcherRunning() + ", 已加载: " + RuntimeModLoader.INSTANCE.list().size();
		ctx.getSource().sendSuccess(() -> Component.literal(line), false);
		return 1;
	}
}
