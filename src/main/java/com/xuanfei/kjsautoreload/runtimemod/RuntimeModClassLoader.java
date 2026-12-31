package com.xuanfei.kjsautoreload.runtimemod;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;

/**
 * One class loader per runtime-loaded mod jar. Parent is the game's class loader (the one that
 * loaded kjsautoreload itself), so Minecraft, NeoForge, KubeJS and other mods' classes are shared.
 * Closing it after unload releases the jar file handle (important on Windows so the file can be deleted).
 */
public final class RuntimeModClassLoader extends URLClassLoader {
	static {
		registerAsParallelCapable();
	}

	private final String modId;

	RuntimeModClassLoader(String modId, Path jar, ClassLoader parent) throws IOException {
		super("KJS-AutoReload-RuntimeMod-" + modId, new URL[]{jar.toUri().toURL()}, parent);
		this.modId = modId;
	}

	public String modId() {
		return modId;
	}
}
