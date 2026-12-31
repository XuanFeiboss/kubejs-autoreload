package com.xuanfei.kjsautoreload;

import com.xuanfei.kjsautoreload.runtimemod.RuntimeModCommands;
import com.xuanfei.kjsautoreload.runtimemod.RuntimeModFeature;
import dev.latvian.mods.kubejs.KubeJSPaths;
import dev.latvian.mods.kubejs.script.ScriptType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * KubeJS Auto Reload - watches kubejs/startup_scripts, kubejs/server_scripts and kubejs/client_scripts
 * and reloads the matching KubeJS script manager whenever a .js/.ts file is created, modified or deleted.
 */
@Mod(KjsAutoReload.MOD_ID)
public class KjsAutoReload {
	public static final String MOD_ID = "kjsautoreload";
	public static final String MOD_NAME = "KubeJS Auto Reload";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_NAME);

	private final List<ScriptWatcher> watchers = new ArrayList<>();

	public KjsAutoReload(IEventBus modBus, ModContainer container) {
		container.registerConfig(ModConfig.Type.COMMON, AutoReloadConfig.SPEC);

		// Runtime mod loader: commands + server directory watcher (kjsautoreload_mods/).
		NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, RuntimeModCommands::register);
		NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> RuntimeModFeature.onServerStarted(event.getServer()));
		NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> RuntimeModFeature.onServerStopping());

		if (FMLLoader.getDist().isClient()) {
			// At this point KubeJS has finished loading startup and client scripts for the client.
			modBus.addListener(FMLLoadCompleteEvent.class, event -> startWatchers());
		} else {
			// Dedicated server: wait until the server (and its ServerScriptManager) exists.
			NeoForge.EVENT_BUS.addListener(ServerStartedEvent.class, event -> startWatchers());
		}
	}

	private synchronized void startWatchers() {
		if (!watchers.isEmpty()) {
			return;
		}

		boolean enabled;

		try {
			enabled = AutoReloadConfig.ENABLED.get();
		} catch (IllegalStateException ex) {
			LOGGER.warn("[KJS Auto Reload] Config not loaded, watchers not started");
			return;
		}

		if (!enabled) {
			LOGGER.info("[KJS Auto Reload] Disabled by config");
			return;
		}

		var settings = AutoReloadConfig.settings();
		boolean client = FMLLoader.getDist().isClient();

		if (settings.watchStartup()) {
			var roots = new ArrayList<Path>();
			roots.add(KubeJSPaths.STARTUP_SCRIPTS);

			if (!client && settings.watchLocal()) {
				roots.add(KubeJSPaths.LOCAL_STARTUP_SCRIPTS);
			}

			start(ScriptType.STARTUP, roots, settings.debounceMs());
		}

		if (settings.watchServer()) {
			var roots = new ArrayList<Path>();
			roots.add(KubeJSPaths.SERVER_SCRIPTS);

			if (!client && settings.watchLocal()) {
				roots.add(KubeJSPaths.LOCAL_SERVER_SCRIPTS);
			}

			start(ScriptType.SERVER, roots, settings.debounceMs());
		}

		if (client && settings.watchClient()) {
			start(ScriptType.CLIENT, List.of(KubeJSPaths.CLIENT_SCRIPTS), settings.debounceMs());
		}
	}

	private void start(ScriptType type, List<Path> roots, int debounceMs) {
		var watcher = new ScriptWatcher(type.name(), roots, debounceMs,
			(files, overflow) -> ReloadDispatcher.onFilesChanged(type, files, overflow));
		watchers.add(watcher);
		watcher.start();

		LOGGER.info("[KJS Auto Reload] Watching {} scripts (debounce {} ms): {}", type.name(), debounceMs, roots);
	}
}
