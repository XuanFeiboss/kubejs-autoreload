package com.xuanfei.kjsautoreload;

import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Watches one or more script directories recursively and calls {@link Callback#onChanged(Set, boolean)}
 * once the changes have been quiet for {@code debounceMs} milliseconds.
 *
 * <p>Uses {@link WatchService} (inotify on Linux, ReadDirectoryChangesW on Windows) and falls back
 * to snapshot polling if the platform does not provide a watch service.</p>
 */
public final class ScriptWatcher extends Thread {
	public interface Callback {
		/**
		 * @param changedFiles script files that were created, modified or deleted (may be empty on overflow)
		 * @param overflow     true when the OS event queue overflowed and the change list is incomplete
		 */
		void onChanged(Set<Path> changedFiles, boolean overflow);
	}

	private static final Logger LOG = KjsAutoReload.LOGGER;
	private static final long WATCH_POLL_MS = 100L;
	private static final long FALLBACK_SCAN_INTERVAL_MS = 500L;

	private final String label;
	private final List<Path> roots;
	private final long debounceMs;
	private final Callback callback;
	private volatile boolean running = true;

	private WatchService watchService;
	private final Map<WatchKey, Path> keyToDir = new HashMap<>();
	private final Set<Path> pending = new LinkedHashSet<>();
	private boolean overflow;
	private long lastChangeNanos;

	public ScriptWatcher(String label, List<Path> roots, long debounceMs, Callback callback) {
		super("KJS-AutoReload-Watcher-" + label);
		setDaemon(true);
		setPriority(Thread.MIN_PRIORITY + 1);
		this.label = label;
		this.roots = List.copyOf(roots);
		this.debounceMs = debounceMs;
		this.callback = callback;
	}

	public void shutdown() {
		running = false;
		interrupt();
	}

	@Override
	public void run() {
		try {
			if (initWatchService()) {
				watchLoop();
			} else {
				fallbackScanLoop();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (Throwable t) {
			LOG.error("[KJS Auto Reload] Watcher '{}' crashed", label, t);
		} finally {
			closeWatchService();
		}
	}

	// ------------------------------------------------------------------ WatchService mode

	private boolean initWatchService() {
		try {
			watchService = FileSystems.getDefault().newWatchService();
			for (var root : roots) {
				registerTree(root);
			}
			return true;
		} catch (Throwable t) {
			LOG.warn("[KJS Auto Reload] WatchService unavailable for '{}' ({}), falling back to polling", label, t.toString());
			closeWatchService();
			watchService = null;
			return false;
		}
	}

	private void registerTree(Path root) throws IOException {
		if (root == null || !Files.isDirectory(root)) {
			return;
		}

		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
				var key = dir.register(watchService,
					StandardWatchEventKinds.ENTRY_CREATE,
					StandardWatchEventKinds.ENTRY_MODIFY,
					StandardWatchEventKinds.ENTRY_DELETE);
				keyToDir.put(key, dir);
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException exc) {
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private void watchLoop() throws InterruptedException {
		while (running) {
			var key = watchService.poll(WATCH_POLL_MS, TimeUnit.MILLISECONDS);

			if (key != null) {
				handleKey(key);
				WatchKey next;
				while ((next = watchService.poll()) != null) {
					handleKey(next);
				}
			}

			if ((overflow || !pending.isEmpty()) && System.nanoTime() - lastChangeNanos >= debounceMs * 1_000_000L) {
				fire();
			}
		}
	}

	private void handleKey(WatchKey key) {
		var dir = keyToDir.get(key);
		if (dir == null) {
			key.reset();
			return;
		}

		for (var event : key.pollEvents()) {
			if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
				overflow = true;
				lastChangeNanos = System.nanoTime();
				continue;
			}

			var relative = (Path) event.context();
			var full = dir.resolve(relative);

			if (event.kind() == StandardWatchEventKinds.ENTRY_CREATE) {
				if (Files.isDirectory(full)) {
					try {
						registerTree(full);
					} catch (IOException ex) {
						LOG.warn("[KJS Auto Reload] Failed to watch new directory {}", full, ex);
					}
					if (containsScripts(full)) {
						markChanged(full);
					}
				} else if (isScriptFile(full)) {
					markChanged(full);
				}
			} else if (event.kind() == StandardWatchEventKinds.ENTRY_MODIFY) {
				if (isScriptFile(full)) {
					markChanged(full);
				}
			} else if (event.kind() == StandardWatchEventKinds.ENTRY_DELETE) {
				if (isScriptFile(full)) {
					markChanged(full);
				} else if (forgetWatchedDirsUnder(full)) {
					markChanged(full);
				}
			}
		}

		if (!key.reset()) {
			keyToDir.remove(key);
		}
	}

	private boolean forgetWatchedDirsUnder(Path path) {
		boolean removed = false;
		var it = keyToDir.entrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			if (entry.getValue().startsWith(path)) {
				it.remove();
				entry.getKey().cancel();
				removed = true;
			}
		}
		return removed;
	}

	private void markChanged(Path path) {
		pending.add(path);
		lastChangeNanos = System.nanoTime();
	}

	private void fire() {
		var files = new LinkedHashSet<>(pending);
		pending.clear();
		boolean wasOverflow = overflow;
		overflow = false;

		try {
			callback.onChanged(files, wasOverflow);
		} catch (Throwable t) {
			LOG.error("[KJS Auto Reload] Callback failed for '{}'", label, t);
		}
	}

	private void closeWatchService() {
		if (watchService != null) {
			try {
				watchService.close();
			} catch (IOException ignored) {
			}
			watchService = null;
		}
		keyToDir.clear();
	}

	// ------------------------------------------------------------------ polling fallback

	private record Stamp(long modified, long size) {
	}

	private void fallbackScanLoop() throws InterruptedException {
		Map<Path, Stamp> last = scan();

		while (running) {
			Thread.sleep(FALLBACK_SCAN_INTERVAL_MS);
			if (!running) {
				break;
			}

			var now = scan();
			var changed = new LinkedHashSet<Path>();

			for (var entry : now.entrySet()) {
				var old = last.get(entry.getKey());
				if (old == null || !old.equals(entry.getValue())) {
					changed.add(entry.getKey());
				}
			}
			for (var path : last.keySet()) {
				if (!now.containsKey(path)) {
					changed.add(path);
				}
			}

			last = now;

			if (!changed.isEmpty()) {
				try {
					callback.onChanged(changed, false);
				} catch (Throwable t) {
					LOG.error("[KJS Auto Reload] Callback failed for '{}'", label, t);
				}
			}
		}
	}

	private Map<Path, Stamp> scan() {
		Map<Path, Stamp> result = new HashMap<>();

		for (var root : roots) {
			if (!Files.isDirectory(root)) {
				continue;
			}

			try (var stream = Files.walk(root, 16)) {
				stream.filter(Files::isRegularFile).filter(ScriptWatcher::isScriptFile).forEach(path -> {
					try {
						result.put(path, new Stamp(Files.getLastModifiedTime(path).toMillis(), Files.size(path)));
					} catch (IOException ignored) {
					}
				});
			} catch (IOException ignored) {
			}
		}

		return result;
	}

	// ------------------------------------------------------------------ helpers

	/** Same file filter as KubeJS ScriptManager#collectScripts: .js, or .ts but not .d.ts. */
	static boolean isScriptFile(Path path) {
		var name = path.getFileName().toString();
		return name.endsWith(".js") || (name.endsWith(".ts") && !name.endsWith(".d.ts"));
	}

	private static boolean containsScripts(Path root) {
		if (!Files.isDirectory(root)) {
			return false;
		}

		try (var stream = Files.walk(root, 16)) {
			return stream.anyMatch(path -> Files.isRegularFile(path) && isScriptFile(path));
		} catch (IOException ex) {
			return false;
		}
	}
}
