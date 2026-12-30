package com.xuanfei.kjsautoreload;

import dev.latvian.mods.kubejs.KubeJS;
import dev.latvian.mods.kubejs.core.ReloadableServerResourcesKJS;
import dev.latvian.mods.kubejs.net.KubeJSNet;
import dev.latvian.mods.kubejs.net.ReloadStartupScriptsPayload;
import dev.latvian.mods.kubejs.script.ScriptType;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Hops detected file changes onto the correct game thread and performs the actual KubeJS reload:
 * <ul>
 *   <li>STARTUP - {@code KubeJS.getStartupScriptManager().reload()} (same as /kubejs reload startup-scripts),
 *       followed by {@link RegistryReloader} which temporarily takes over NeoForge's registries so new ids really register</li>
 *   <li>SERVER  - {@code ServerScriptManager.reload()} called directly on the server's KubeJS script manager
 *       (same as /kubejs reload server-scripts, but without running any command and without the vanilla /reload)</li>
 *   <li>CLIENT  - {@code KubeJSClient.reloadClientScripts()} (same as /kubejs reload client-scripts)</li>
 * </ul>
 */
public final class ReloadDispatcher {
	private static final Logger LOG = KjsAutoReload.LOGGER;

	private ReloadDispatcher() {
	}

	public static void onFilesChanged(ScriptType type, Set<Path> changedFiles, boolean overflow) {
		try {
			switch (type) {
				case CLIENT -> {
					if (FMLLoader.getDist().isClient()) {
						ClientHooks.execute(() -> performReload(type, changedFiles, overflow));
					}
				}
				case STARTUP -> {
					if (FMLLoader.getDist().isClient()) {
						// Same thread KubeJS uses for its own startup/client file watcher.
						ClientHooks.execute(() -> performReload(type, changedFiles, overflow));
					} else {
						runOnServerThread(type, changedFiles, overflow);
					}
				}
				case SERVER -> runOnServerThread(type, changedFiles, overflow);
			}
		} catch (Throwable t) {
			LOG.error("[KJS Auto Reload] Failed to schedule {} script reload", type.name(), t);
		}
	}

	private static void runOnServerThread(ScriptType type, Set<Path> changedFiles, boolean overflow) {
		var server = ServerLifecycleHooks.getCurrentServer();

		if (server == null) {
			LOG.info("[KJS Auto Reload] No running server, skipping {} script reload ({})", type.name(), describe(changedFiles, overflow));
			return;
		}

		server.execute(() -> performReload(type, changedFiles, overflow));
	}

	private static void performReload(ScriptType type, Set<Path> changedFiles, boolean overflow) {
		long started = System.nanoTime();
		LOG.info("[KJS Auto Reload] Change detected in {} scripts ({}), reloading...", type.name(), describe(changedFiles, overflow));

		try {
			switch (type) {
				case STARTUP -> reloadStartup();
				case SERVER -> reloadServer();
				case CLIENT -> {
					if (!FMLLoader.getDist().isClient() || !ClientHooks.reloadClientScripts()) {
						return;
					}
				}
			}
		} catch (Throwable t) {
			LOG.error("[KJS Auto Reload] Reloading {} scripts failed", type.name(), t);
			return;
		}

		long ms = (System.nanoTime() - started) / 1_000_000L;
		LOG.info("[KJS Auto Reload] {} scripts reloaded in {} ms", type.name(), ms);
		announce(type, ms);
	}

	private static void reloadStartup() {
		var manager = KubeJS.getStartupScriptManager();

		if (manager == null) {
			return;
		}

		manager.reload();

		boolean takeover;

		try {
			takeover = AutoReloadConfig.REGISTRY_TAKEOVER.get();
		} catch (IllegalStateException ex) {
			takeover = true;
		}

		if (takeover) {
			try {
				RegistryReloader.apply();
			} catch (Throwable t) {
				LOG.error("[KJS Auto Reload] Registry takeover failed", t);
			}
		}

		// Mirror /kubejs reload startup-scripts: let connected clients refresh creative tabs etc.
		var server = ServerLifecycleHooks.getCurrentServer();

		if (server != null) {
			server.execute(() -> {
				try {
					KubeJSNet.sendToAllPlayers(new ReloadStartupScriptsPayload(server.isDedicatedServer()));
				} catch (Throwable ignored) {
				}
			});
		}
	}

	private static void reloadServer() {
		var server = ServerLifecycleHooks.getCurrentServer();

		if (server == null) {
			return;
		}

		var resources = server.getServerResources();

		if (resources == null || resources.managers() == null) {
			LOG.warn("[KJS Auto Reload] Server resources are not available yet, skipping SERVER script reload");
			return;
		}

		// Call KubeJS's own script manager reload directly (what /kubejs reload server-scripts does) instead of
		// running the vanilla /reload command. Recipes, tags and loot tables still need a manual /reload afterwards.
		((ReloadableServerResourcesKJS) resources.managers()).kjs$getServerScriptManager().reload();
	}

	private static void announce(ScriptType type, long ms) {
		boolean announce;

		try {
			announce = AutoReloadConfig.ANNOUNCE_IN_CHAT.get();
		} catch (IllegalStateException ex) {
			return;
		}

		if (!announce) {
			return;
		}

		var text = "[KubeJS Auto Reload] Reloaded " + type.name().toLowerCase(Locale.ROOT) + " scripts in " + ms + " ms";
		var server = ServerLifecycleHooks.getCurrentServer();

		if (server != null) {
			server.execute(() -> server.getPlayerList().broadcastSystemMessage(Component.literal(text), false));
		} else if (FMLLoader.getDist().isClient()) {
			ClientHooks.chat(text);
		}
	}

	private static String describe(Set<Path> changedFiles, boolean overflow) {
		if (changedFiles.isEmpty()) {
			return overflow ? "watch event overflow" : "no files";
		}

		var names = changedFiles.stream()
			.map(path -> path.getFileName().toString())
			.distinct()
			.limit(6)
			.collect(Collectors.joining(", "));

		if (changedFiles.size() > 6) {
			names += ", ...";
		}

		return overflow ? names + " (event overflow)" : names;
	}
}
