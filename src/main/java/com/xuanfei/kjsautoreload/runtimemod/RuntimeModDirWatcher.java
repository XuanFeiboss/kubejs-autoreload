package com.xuanfei.kjsautoreload.runtimemod;

import com.xuanfei.kjsautoreload.KjsAutoReload;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Polls {@code kjsautoreload_mods/} once per second:
 * a new (or changed) {@code .jar} is loaded on the server thread, a removed jar disables its mod.
 * Actions are executed through {@link MinecraftServer#execute(Runnable)} so registry / event work never
 * runs on this watcher thread.
 */
public final class RuntimeModDirWatcher extends Thread {
	private static final long POLL_MS = 1000L;
	private static final long SETTLE_MS = 400L;

	private record Stamp(long size, long modified) {
	}

	private final Path dir;
	private final MinecraftServer server;
	private volatile boolean running = true;

	RuntimeModDirWatcher(Path dir, MinecraftServer server) {
		super("KJS-AutoReload-RuntimeModDir");
		setDaemon(true);
		setPriority(Thread.MIN_PRIORITY + 1);
		this.dir = dir;
		this.server = server;
	}

	public void shutdown() {
		running = false;
		interrupt();
	}

	@Override
	public void run() {
		Map<String, Stamp> last = new HashMap<>();

		while (running) {
			try {
				Thread.sleep(POLL_MS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				break;
			}

			if (!running) {
				break;
			}

			Map<String, Stamp> now = scan();

			for (var entry : now.entrySet()) {
				String name = entry.getKey();
				Stamp stamp = entry.getValue();
				Stamp old = last.get(name);

				if (Objects.equals(old, stamp)) {
					continue;
				}

				Path path = dir.resolve(name);
				boolean sameSize = old != null && old.size() == stamp.size();
				long age = System.currentTimeMillis() - stamp.modified();

				// wait until the file stops growing and has been quiet for a moment (copy in progress)
				if (age < SETTLE_MS && old != null && !sameSize) {
					continue;
				}

				last.put(name, stamp);

				if (old != null && RuntimeModLoader.INSTANCE.isLoaded(RuntimeModLoader.INSTANCE.modIdForJar(path))) {
					// jar was replaced: disable the old version first, then try to load the new one
					submit(() -> {
						String modId = RuntimeModLoader.INSTANCE.modIdForJar(path);
						if (modId != null) {
							RuntimeModLoader.INSTANCE.unload(modId);
						}
						RuntimeModLoader.INSTANCE.load(path);
					});
				} else {
					submit(() -> RuntimeModLoader.INSTANCE.load(path));
				}
			}

			Set<String> removed = new HashSet<>(last.keySet());
			removed.removeAll(now.keySet());

			for (String name : removed) {
				last.remove(name);
				Path path = dir.resolve(name);
				submit(() -> {
					String modId = RuntimeModLoader.INSTANCE.modIdForJar(path);
					if (modId != null) {
						RuntimeModLoader.INSTANCE.unload(modId);
					}
				});
			}
		}
	}

	private void submit(Runnable task) {
		if (!running) {
			return;
		}

		try {
			server.execute(() -> {
				if (!running) {
					return;
				}
				try {
					task.run();
				} catch (Throwable t) {
					KjsAutoReload.LOGGER.error("[KJS Auto Reload] Runtime mod directory task failed", t);
				}
			});
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.warn("[KJS Auto Reload] Could not schedule runtime mod task on the server thread: {}", t.toString());
		}
	}

	private Map<String, Stamp> scan() {
		Map<String, Stamp> result = new HashMap<>();

		if (!Files.isDirectory(dir)) {
			return result;
		}

		try (var stream = Files.list(dir)) {
			stream.filter(Files::isRegularFile)
				.filter(p -> p.getFileName().toString().endsWith(".jar"))
				.forEach(p -> {
					try {
						result.put(p.getFileName().toString(),
							new Stamp(Files.size(p), Files.getLastModifiedTime(p).toMillis()));
					} catch (IOException ignored) {
					}
				});
		} catch (IOException ignored) {
		}

		return result;
	}
}
