package com.xuanfei.kjsautoreload;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * NeoForge COMMON config (config/kjsautoreload-common.toml).
 * Values are read once when the watchers start; edit the file and restart the game to change them.
 */
public final class AutoReloadConfig {
	private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

	public static final ModConfigSpec.BooleanValue ENABLED = BUILDER
		.comment("Master switch for automatic KubeJS script reloading.")
		.define("enabled", true);

	public static final ModConfigSpec.BooleanValue WATCH_STARTUP = BUILDER
		.comment("Reload startup scripts when files in kubejs/startup_scripts change.")
		.define("watch_startup_scripts", true);

	public static final ModConfigSpec.BooleanValue WATCH_SERVER = BUILDER
		.comment("Reload server scripts when files in kubejs/server_scripts change.")
		.define("watch_server_scripts", true);

	public static final ModConfigSpec.BooleanValue WATCH_CLIENT = BUILDER
		.comment("Reload client scripts when files in kubejs/client_scripts change (client side only).")
		.define("watch_client_scripts", true);

	public static final ModConfigSpec.IntValue DEBOUNCE_MS = BUILDER
		.comment("Quiet time in milliseconds after the last detected change before a reload starts.",
			"Coalesces the burst of events produced by editors when saving a file.")
		.defineInRange("debounce_ms", 400, 50, 30000);

	public static final ModConfigSpec.BooleanValue REGISTRY_TAKEOVER = BUILDER
		.comment("After a startup script reload, temporarily unfreeze NeoForge's built-in registries (GameData.unfreezeData),",
			"register the registry objects KubeJS built for new ids, then freeze them again (GameData.freezeData).",
			"New ids are registered normally; ids that already exist are replaced by the newly built object (see replace_existing_objects).")
		.define("registry_takeover", true);

	public static final ModConfigSpec.BooleanValue REPLACE_EXISTING = BUILDER
		.comment("When a rebuilt KubeJS registry object has the same id as a live registry entry, replace the live value",
			"with the new object instead of keeping the old instance (both in startup reload takeover and when a runtime mod",
			"registers a duplicate id). Works by rewriting MappedRegistry internals: the new object's intrusive holder becomes",
			"the registry holder, the old instance stays mapped to the same id so old ItemStacks / block states keep working.",
			"Set to false to restore the 1.2.0 behaviour (existing ids keep the old instance). Removing an id still needs a restart.")
		.define("replace_existing_objects", true);

	public static final ModConfigSpec.BooleanValue WATCH_LOCAL_SCRIPTS = BUILDER
		.comment("On a dedicated server also watch local/kubejs/local_startup_scripts and local/kubejs/local_server_scripts.")
		.define("watch_local_scripts", true);

	public static final ModConfigSpec.BooleanValue ANNOUNCE_IN_CHAT = BUILDER
		.comment("Send a short chat message to online players after every automatic reload.")
		.define("announce_in_chat", false);

	public static final ModConfigSpec.BooleanValue RUNTIME_MODS_ENABLED = BUILDER
		.comment("Master switch for the runtime mod loader (loading / disabling NeoForge mod jars while the game is running).",
			"Only simple mods are supported: no Mixin, no AccessTransformer, no jar-in-jar, javafml only.",
			"Commands: /kjsautoreload mods list|load <jar>|unload <modid>|status")
		.define("runtime_mods_enabled", true);

	public static final ModConfigSpec.BooleanValue RUNTIME_MODS_DIR_WATCH = BUILDER
		.comment("Watch the kjsautoreload_mods/ directory next to the mods/ folder while the server is running:",
			"a jar copied into it is loaded automatically, deleting the jar disables that mod.")
		.define("runtime_mods_dir_watch", true);

	public static final ModConfigSpec SPEC = BUILDER.build();

	private AutoReloadConfig() {
	}

	public record Settings(boolean watchStartup, boolean watchServer, boolean watchClient, int debounceMs,
						   boolean registryTakeover, boolean replaceExisting, boolean watchLocal, boolean announce,
						   boolean runtimeMods, boolean watchRuntimeModDir) {
	}

	public static Settings settings() {
		return new Settings(
			WATCH_STARTUP.get(),
			WATCH_SERVER.get(),
			WATCH_CLIENT.get(),
			DEBOUNCE_MS.get(),
			REGISTRY_TAKEOVER.get(),
			REPLACE_EXISTING.get(),
			WATCH_LOCAL_SCRIPTS.get(),
			ANNOUNCE_IN_CHAT.get(),
			RUNTIME_MODS_ENABLED.get(),
			RUNTIME_MODS_DIR_WATCH.get()
		);
	}
}
