package com.xuanfei.kjsautoreload.runtimemod;

import com.xuanfei.kjsautoreload.AutoReloadConfig;
import com.xuanfei.kjsautoreload.KjsAutoReload;
import net.minecraft.server.MinecraftServer;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Ties the runtime mod loader to the server lifecycle: remembers the running {@link MinecraftServer},
 * starts / stops the directory watcher ({@code kjsautoreload_mods/}) and schedules loads on the server thread.
 */
public final class RuntimeModFeature {
	public static final String DIR_NAME = "kjsautoreload_mods";

	private static volatile MinecraftServer server;
	private static volatile RuntimeModDirWatcher watcher;

	private RuntimeModFeature() {
	}

	public static Path modsDir(MinecraftServer mcServer) {
		return mcServer.getServerDirectory().toAbsolutePath().normalize().resolve(DIR_NAME);
	}

	public static void onServerStarted(MinecraftServer mcServer) {
		server = mcServer;

		boolean enabled;

		try {
			enabled = AutoReloadConfig.RUNTIME_MODS_ENABLED.get() && AutoReloadConfig.settings().watchRuntimeModDir();
		} catch (Throwable t) {
			enabled = false;
		}

		if (!enabled) {
			return;
		}

		Path dir = modsDir(mcServer);

		try {
			Files.createDirectories(dir);
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.warn("[KJS Auto Reload] Could not create runtime mod dir {}", dir, t);
			return;
		}

		RuntimeModDirWatcher w = new RuntimeModDirWatcher(dir, mcServer);
		watcher = w;
		w.start();
		KjsAutoReload.LOGGER.info("[KJS Auto Reload] Runtime mod directory watched (drop a mod jar to load, delete it to disable): {}", dir);
	}

	public static void onServerStopping() {
		RuntimeModDirWatcher w = watcher;
		watcher = null;

		if (w != null) {
			w.shutdown();
		}

		server = null;
	}

	public static boolean watcherRunning() {
		RuntimeModDirWatcher w = watcher;
		return w != null && w.isAlive();
	}

	public static MinecraftServer server() {
		return server;
	}
}
