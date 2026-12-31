package com.xuanfei.kjsautoreload.runtimemod;

import com.xuanfei.kjsautoreload.KjsAutoReload;
import com.xuanfei.kjsautoreload.RegistrySwapper;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.EventBus;
import net.neoforged.bus.api.BusBuilder;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.DeferredWorkQueue;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoadingContext;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.IModBusEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLConstructModEvent;
import net.neoforged.fml.loading.FMLLoader;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.ModifyDefaultComponentsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.GameData;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads / unloads NeoForge mod jars while the game is already running.
 *
 * <p>What it does for a jar dropped into {@code kjsautoreload_mods/} (or passed to
 * {@code /kjsautoreload mods load <jar>}):</p>
 * <ol>
 *   <li>Reads {@code META-INF/neoforge.mods.toml} and refuses jars it cannot handle
 *       (Mixin configs, access transformers, jar-in-jar, non-javafml language loaders).</li>
 *   <li>Creates a {@link RuntimeModClassLoader}, a per-mod {@link EventBus} and a {@link RuntimeModContainer}.</li>
 *   <li>Instantiates the {@code @Mod} class (constructor parameters: {@code IEventBus}, {@code ModContainer}, {@code Dist})
 *       and registers {@code @EventBusSubscriber} classes.</li>
 *   <li>Replays the parts of the mod lifecycle that still make sense at runtime:
 *       {@code FMLConstructModEvent} → {@code RegisterEvent} for every built-in registry (unfreeze / register / freeze
 *       through {@link GameData}) → {@code RegisterPayloadHandlersEvent} → {@code ModifyDefaultComponentsEvent}
 *       → {@code FMLCommonSetupEvent} (and {@code FMLClientSetupEvent} on the client).</li>
 *   <li>Adds the container to {@link ModList} via reflection.</li>
 * </ol>
 *
 * <p>Unloading only <em>disables</em> the mod: its listeners are unregistered and it is removed from
 * {@link ModList}; objects it registered stay in the registries until the game restarts (NeoForge has no way to
 * remove registry ids at runtime).</p>
 */
public final class RuntimeModLoader {
	public static final RuntimeModLoader INSTANCE = new RuntimeModLoader();

	private static final Logger LOG = KjsAutoReload.LOGGER;
	private static final String TAG = "[KJS Auto Reload] ";

	public record LoadOutcome(boolean ok, String modId, String message) {
	}

	public record UnloadOutcome(boolean ok, String modId, String message) {
	}

	public static final class LoadedRuntimeMod {
		public final RuntimeModInfo info;
		public final RuntimeModFileInfo fileInfo;
		public final RuntimeModFile file;
		public final RuntimeModContainer container;
		public final EventBus bus;
		public final RuntimeModClassLoader classLoader;
		public final Path jarPath;
		public final List<Class<?>> gameSubscribers = new ArrayList<>();
		public final List<Object> gameKeysAdded = new ArrayList<>();
		public final List<Object> modBusKeys = new ArrayList<>();
		public final List<String> problems = new ArrayList<>();
		public int registeredObjects;
		public long loadMillis;

		LoadedRuntimeMod(RuntimeModInfo info, RuntimeModFileInfo fileInfo, RuntimeModFile file,
						 RuntimeModContainer container, EventBus bus, RuntimeModClassLoader classLoader, Path jarPath) {
			this.info = info;
			this.fileInfo = fileInfo;
			this.file = file;
			this.container = container;
			this.bus = bus;
			this.classLoader = classLoader;
			this.jarPath = jarPath;
		}

		public String modId() {
			return info.getModId();
		}
	}

	private final Map<String, LoadedRuntimeMod> loaded = new LinkedHashMap<>();
	private final Map<Path, String> loadedByJar = new LinkedHashMap<>();

	private RuntimeModLoader() {
	}

	// ------------------------------------------------------------------ queries

	public synchronized List<LoadedRuntimeMod> list() {
		return List.copyOf(loaded.values());
	}

	public synchronized boolean isLoaded(String modId) {
		return loaded.containsKey(modId);
	}

	public synchronized LoadedRuntimeMod get(String modId) {
		return loaded.get(modId);
	}

	public synchronized String modIdForJar(Path jar) {
		return loadedByJar.get(jar.toAbsolutePath().normalize());
	}

	// ------------------------------------------------------------------ load

	public synchronized LoadOutcome load(Path jarPath) {
		LoadOutcome outcome = loadInternal(jarPath);

		if (!outcome.ok()) {
			LOG.warn(TAG + "Runtime mod not loaded ({}): {}", jarPath.getFileName(), outcome.message());
		}

		return outcome;
	}

	@SuppressWarnings("removal")
	private LoadOutcome loadInternal(Path jarPath) {
		Path jar = jarPath.toAbsolutePath().normalize();

		if (!Files.isRegularFile(jar)) {
			return new LoadOutcome(false, "", "找不到 jar 文件: " + jar);
		}

		if (loadedByJar.containsKey(jar)) {
			return new LoadOutcome(false, loadedByJar.get(jar), "这个 jar 已经加载过了 (mod '" + loadedByJar.get(jar) + "')");
		}

		RuntimeModScanner.ScanResult scan;

		try {
			scan = RuntimeModScanner.scan(jar);
		} catch (Throwable t) {
			return new LoadOutcome(false, "", "无法读取 mod jar: " + t.getMessage());
		}

		var desc = scan.descriptor();
		String modId = desc.modId();

		if (!scan.blockers().isEmpty()) {
			return new LoadOutcome(false, modId, "不支持运行期加载: " + String.join("；", scan.blockers()));
		}

		if (!modId.matches("[a-z][a-z0-9_]*")) {
			return new LoadOutcome(false, modId, "非法 modId '" + modId + "'");
		}

		if (ModList.get() != null && ModList.get().isLoaded(modId)) {
			return new LoadOutcome(false, modId, "mod '" + modId + "' 已在游戏启动时加载，不能用运行期加载器再次加载");
		}

		if (loaded.containsKey(modId)) {
			return new LoadOutcome(false, modId, "mod '" + modId + "' 已经作为运行期 mod 加载");
		}

		for (var dep : desc.dependencies()) {
			String depId = dep.modId();
			if (depId.equals("neoforge") || depId.equals("minecraft") || depId.equals("fml")) {
				continue;
			}
			boolean present = (ModList.get() != null && ModList.get().isLoaded(depId)) || loaded.containsKey(depId);
			if (dep.incompatible() && present) {
				return new LoadOutcome(false, modId, "不兼容的 mod 已加载: " + depId);
			}
			if (dep.mandatory() && !present) {
				return new LoadOutcome(false, modId, "缺少必需的前置 mod: " + depId);
			}
		}

		for (var warning : scan.warnings()) {
			LOG.warn(TAG + "Runtime mod '{}': {}", modId, warning);
		}

		// ---- build the FML model objects
		RuntimeModFile file = new RuntimeModFile(jar);
		RuntimeModFileInfo fileInfo = new RuntimeModFileInfo(file, desc.version());
		file.setFileInfo(fileInfo);
		RuntimeModInfo info = new RuntimeModInfo(fileInfo, modId, desc.displayName(), desc.description(), desc.version());
		fileInfo.setMods(List.of(info));
		file.setModInfos(List.of(info));

		EventBus bus = (EventBus) BusBuilder.builder()
			.markerType(IModBusEvent.class)
			.allowPerPhasePost()
			.build();
		RuntimeModContainer container = new RuntimeModContainer(info, bus);

		RuntimeModClassLoader classLoader;

		try {
			classLoader = new RuntimeModClassLoader(modId, jar, RuntimeModLoader.class.getClassLoader());
		} catch (IOException ex) {
			return new LoadOutcome(false, modId, "无法创建类加载器: " + ex.getMessage());
		}

		var mod = new LoadedRuntimeMod(info, fileInfo, file, container, bus, classLoader, jar);
		var gameBus = (EventBus) NeoForge.EVENT_BUS;
		Set<Object> gameKeysBefore = snapshotKeys(gameBus);
		Set<Object> modBusKeysBefore = snapshotKeys(bus);

		long start = System.nanoTime();

		try {
			int before = totalRegistrySize();

			// find @Mod class and @EventBusSubscriber classes
			Class<?> modClass = null;
			List<Class<?>> subscribers = new ArrayList<>();

			for (String className : scan.classNames()) {
				Class<?> clazz;
				try {
					clazz = Class.forName(className, false, classLoader);
				} catch (Throwable ignored) {
					continue;
				}

				Mod modAnnotation = clazz.getAnnotation(Mod.class);
				if (modAnnotation != null && classAllowed(modAnnotation.dist())) {
					if (modAnnotation.value().equals(modId)) {
						if (modClass == null) {
							modClass = clazz;
						}
					} else if (modClass == null && modAnnotation.value().isEmpty()) {
						modClass = clazz;
					}
				}

				EventBusSubscriber sub = clazz.getAnnotation(EventBusSubscriber.class);
				if (sub != null && classAllowed(sub.value()) && (sub.modid().isEmpty() || sub.modid().equals(modId))) {
					subscribers.add(clazz);
				}
			}

			if (modClass == null) {
				failCleanup(mod, gameKeysBefore, modBusKeysBefore);
				return new LoadOutcome(false, modId, "jar 中没有找到 @Mod(\"" + modId + "\") 主类");
			}

			// construct the mod instance
			Object[] constructorArgs = null;
			Constructor<?> constructor = null;

			for (Constructor<?> ctor : modClass.getConstructors()) {
				Class<?>[] params = ctor.getParameterTypes();
				Object[] args = new Object[params.length];
				Set<Class<?>> seen = new HashSet<>();
				boolean ok = true;

				for (int i = 0; i < params.length; i++) {
					Class<?> p = params[i];
					if (!seen.add(p)) {
						ok = false;
						break;
					}
					if (p == IEventBus.class) {
						args[i] = bus;
					} else if (p == ModContainer.class) {
						args[i] = container;
					} else if (p == Dist.class) {
						args[i] = FMLLoader.getDist();
					} else {
						ok = false;
						break;
					}
				}

				if (ok && (constructor == null || params.length > constructor.getParameterCount())) {
					constructor = ctor;
					constructorArgs = args;
				}
			}

			if (constructor == null) {
				failCleanup(mod, gameKeysBefore, modBusKeysBefore);
				return new LoadOutcome(false, modId, "@Mod 类 " + modClass.getName()
					+ " 没有可用的构造函数（只支持无参或 IEventBus / ModContainer / Dist 参数）");
			}

			ModLoadingContext.get().setActiveContainer(container);

			try {
				constructor.newInstance(constructorArgs);
			} catch (InvocationTargetException ex) {
				Throwable cause = ex.getCause() == null ? ex : ex.getCause();
				LOG.error(TAG + "Runtime mod '{}' constructor failed", modId, cause);
				failCleanup(mod, gameKeysBefore, modBusKeysBefore);
				return new LoadOutcome(false, modId, "@Mod 构造函数抛出异常: " + cause);
			} catch (Throwable t) {
				LOG.error(TAG + "Runtime mod '{}' constructor failed", modId, t);
				failCleanup(mod, gameKeysBefore, modBusKeysBefore);
				return new LoadOutcome(false, modId, "无法创建 @Mod 实例: " + t);
			} finally {
				ModLoadingContext.get().setActiveContainer(null);
			}

			// @EventBusSubscriber classes
			for (Class<?> sub : subscribers) {
				EventBusSubscriber ann = sub.getAnnotation(EventBusSubscriber.class);
				try {
					if (ann.bus() == EventBusSubscriber.Bus.MOD) {
						bus.register(sub);
					} else {
						gameBus.register(sub);
						mod.gameSubscribers.add(sub);
					}
				} catch (Throwable t) {
					mod.problems.add("@EventBusSubscriber " + sub.getName() + " 注册失败: " + t);
					LOG.warn(TAG + "Runtime mod '{}': could not register subscriber {}", modId, sub.getName(), t);
				}
			}

			// ---- replay lifecycle events
			postQuietly(mod, new FMLConstructModEvent(container, new DeferredWorkQueue("kjsautoreload " + modId)), true);

			replayRegistryEvents(mod);

			postQuietly(mod, new RegisterPayloadHandlersEvent(), true);
			postQuietly(mod, new ModifyDefaultComponentsEvent(), true);

			DeferredWorkQueue commonQueue = new DeferredWorkQueue("kjsautoreload " + modId);
			postQuietly(mod, new FMLCommonSetupEvent(container, commonQueue), true);
			runTasks(mod, commonQueue);

			if (FMLLoader.getDist().isClient()) {
				DeferredWorkQueue clientQueue = new DeferredWorkQueue("kjsautoreload " + modId);
				postQuietly(mod, new FMLClientSetupEvent(container, clientQueue), true);
				runTasks(mod, clientQueue);
			}

			mod.registeredObjects = Math.max(0, totalRegistrySize() - before);
			mod.loadMillis = (System.nanoTime() - start) / 1_000_000L;

			collectNewKeys(gameKeysBefore, snapshotKeys(gameBus), mod.gameKeysAdded);
			collectNewKeys(modBusKeysBefore, snapshotKeys(bus), mod.modBusKeys);

			ModListInjector.add(container, fileInfo, info);

			loaded.put(modId, mod);
			loadedByJar.put(jar, modId);

			String message = "已加载运行期 mod '" + modId + "' (" + info.getDisplayName() + " " + info.getVersion()
				+ ")，注册 " + mod.registeredObjects + " 个新对象，耗时 " + mod.loadMillis + " ms"
				+ (mod.problems.isEmpty() ? "" : "，有 " + mod.problems.size() + " 个警告");

			LOG.info(TAG + "Runtime mod loaded: {} ({}) from {}, {} new registry object(s), {} ms{}",
				modId, info.getVersion(), jar, mod.registeredObjects, mod.loadMillis,
				mod.problems.isEmpty() ? "" : ", problems: " + String.join(" | ", mod.problems));
			return new LoadOutcome(true, modId, message);
		} catch (Throwable t) {
			LOG.error(TAG + "Runtime mod '{}' failed to load", modId, t);
			failCleanup(mod, gameKeysBefore, modBusKeysBefore);
			return new LoadOutcome(false, modId, "加载失败: " + t);
		}
	}

	// ------------------------------------------------------------------ unload

	public synchronized UnloadOutcome unload(String modId) {
		LoadedRuntimeMod mod = loaded.remove(modId);

		if (mod == null) {
			return new UnloadOutcome(false, modId, "没有加载名为 '" + modId + "' 的运行期 mod");
		}

		loadedByJar.remove(mod.jarPath);

		var gameBus = (EventBus) NeoForge.EVENT_BUS;
		int removedListeners = 0;

		for (Object key : mod.gameKeysAdded) {
			try {
				gameBus.unregister(key);
				removedListeners++;
			} catch (Throwable ignored) {
			}
		}

		for (Class<?> sub : mod.gameSubscribers) {
			try {
				gameBus.unregister(sub);
			} catch (Throwable ignored) {
			}
		}

		for (Object key : mod.modBusKeys) {
			try {
				mod.bus.unregister(key);
			} catch (Throwable ignored) {
			}
		}

		ModListInjector.remove(mod.container, mod.fileInfo, mod.info);

		try {
			mod.file.close();
		} catch (Throwable ignored) {
		}

		try {
			mod.classLoader.close();
		} catch (Throwable ignored) {
		}

		String message = "已禁用运行期 mod '" + modId + "'（注销 " + removedListeners + " 个监听，已从 ModList 移除）；"
			+ "它注册的 " + mod.registeredObjects + " 个注册表对象仍保留到游戏重启";
		LOG.info(TAG + "Runtime mod unloaded (disabled): {}, {} listener key(s) unregistered, {} registry object(s) stay until restart",
			modId, removedListeners, mod.registeredObjects);
		return new UnloadOutcome(true, modId, message);
	}

	// ------------------------------------------------------------------ registry replay

	private void replayRegistryEvents(LoadedRuntimeMod mod) throws ReflectiveOperationException {
		Constructor<RegisterEvent> ctor = RegisterEvent.class.getDeclaredConstructor(ResourceKey.class, Registry.class);
		ctor.setAccessible(true);
		int[] duplicates = new int[1];
		int[] replaced = new int[1];

		GameData.unfreezeData();

		try {
			for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
				@SuppressWarnings("rawtypes")
				ResourceKey key = registry.key();
				// The event gets a thin view of the registry that turns "duplicate id" into "replace the existing value
				// with the newly built object" (or "keep the existing instance" when replace_existing_objects is off),
				// so a mod can be loaded again after being disabled without failing on ids that are still registered.
				Registry<?> view = registry instanceof WritableRegistry<?> ? duplicateTolerantView(registry, duplicates, replaced) : registry;
				RegisterEvent event = ctor.newInstance(key, view);
				postQuietly(mod, event, false);
			}
		} finally {
			try {
				GameData.freezeData();
			} catch (Throwable t) {
				LOG.error(TAG + "GameData.freezeData() failed after replaying RegisterEvent for '{}'", mod.modId(), t);
				for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
					try {
						registry.freeze();
					} catch (Throwable ignored) {
					}
				}
			}
		}

		if (replaced[0] > 0) {
			LOG.info(TAG + "Runtime mod '{}': {} duplicate id(s) now use the newly built object (old instance kept as legacy mapping)",
				mod.modId(), replaced[0]);
		}

		if (duplicates[0] > 0) {
			String note = duplicates[0] + " 个 id 已存在（旧实例保留，新对象丢弃）";
			mod.problems.add(note);
			LOG.warn(TAG + "Runtime mod '{}': {} duplicate id(s) kept the existing instance", mod.modId(), duplicates[0]);
		}
	}

	/**
	 * Dynamic proxy for a registry passed to {@code RegisterEvent}: when a mod tries to register an id that
	 * already exists (e.g. it was loaded before and only disabled, then loaded again) the newly built object
	 * replaces the live value through {@link RegistrySwapper#replace} (set {@code replace_existing_objects=false}
	 * to go back to dropping the new object and keeping the old instance).
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Registry<?> duplicateTolerantView(Registry<?> registry, int[] duplicates, int[] replaced) {
		InvocationHandler handler = (proxy, method, args) -> {
			if (method.getName().equals("register") && args != null && args.length == 3 && args[0] instanceof ResourceKey) {
				ResourceKey key = (ResourceKey) args[0];
				Object value = args[1];

				if (registry.containsKey(key)) {
					if (replaceExistingEnabled() && RegistrySwapper.replace(registry, key, value)) {
						replaced[0]++;
						LOG.info(TAG + "Registry '{}' already has id '{}' - replaced the existing object with the newly built one",
							registry.key().location(), key.location());
						return ((Registry<Object>) registry).getHolder(key).orElse(null);
					}

					RegistrySwapper.dropIntrusiveHolder(registry, value);
					duplicates[0]++;
					LOG.warn(TAG + "Registry '{}' already has id '{}' - keeping the existing instance, dropping the new object",
						registry.key().location(), key.location());
					return ((Registry<Object>) registry).getHolder(key).orElse(null);
				}

				return ((WritableRegistry) registry).register(key, value, (RegistrationInfo) args[2]);
			}

			try {
				return method.invoke(registry, args);
			} catch (InvocationTargetException ex) {
				throw ex.getCause() == null ? ex : ex.getCause();
			}
		};

		return (Registry<?>) Proxy.newProxyInstance(RuntimeModLoader.class.getClassLoader(),
			new Class<?>[]{WritableRegistry.class}, handler);
	}

	private static boolean replaceExistingEnabled() {
		try {
			return com.xuanfei.kjsautoreload.AutoReloadConfig.REPLACE_EXISTING.get();
		} catch (Throwable t) {
			return true;
		}
	}

	private static int totalRegistrySize() {
		int total = 0;
		for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
			total += registry.size();
		}
		return total;
	}

	// ------------------------------------------------------------------ helpers

	private static boolean classAllowed(Dist[] dists) {
		if (dists == null || dists.length == 0) {
			return true;
		}
		Dist current = FMLLoader.getDist();
		for (Dist d : dists) {
			if (d == current) {
				return true;
			}
		}
		return false;
	}

	private void postQuietly(LoadedRuntimeMod mod, Object event, boolean recordProblems) {
		try {
			postEvent(mod.bus, event);
		} catch (Throwable t) {
			Throwable cause = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
			if (recordProblems) {
				mod.problems.add(event.getClass().getSimpleName() + " 处理出错: " + cause);
			}
			LOG.error(TAG + "Runtime mod '{}' threw while handling {}", mod.modId(), event.getClass().getSimpleName(), cause);
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void postEvent(EventBus bus, Object event) {
		bus.post((net.neoforged.bus.api.Event) event);
	}

	private static void runTasks(LoadedRuntimeMod mod, DeferredWorkQueue queue) {
		try {
			queue.runTasks();
		} catch (Throwable t) {
			mod.problems.add("DeferredWorkQueue 任务出错: " + t);
			LOG.error(TAG + "Runtime mod '{}' deferred work failed", mod.modId(), t);
		}
	}

	private static void failCleanup(LoadedRuntimeMod mod, Set<Object> gameKeysBefore, Set<Object> modBusKeysBefore) {
		try {
			var gameBus = (EventBus) NeoForge.EVENT_BUS;
			for (Object key : snapshotKeys(gameBus)) {
				if (!gameKeysBefore.contains(key)) {
					try {
						gameBus.unregister(key);
					} catch (Throwable ignored) {
					}
				}
			}
		} catch (Throwable ignored) {
		}

		try {
			for (Object key : snapshotKeys(mod.bus)) {
				try {
					mod.bus.unregister(key);
				} catch (Throwable ignored) {
				}
			}
		} catch (Throwable ignored) {
		}

		try {
			mod.file.close();
		} catch (Throwable ignored) {
		}

		try {
			mod.classLoader.close();
		} catch (Throwable ignored) {
		}
	}

	private static final Field LISTENERS_FIELD = findListenersField();

	private static Field findListenersField() {
		try {
			Field f = EventBus.class.getDeclaredField("listeners");
			f.setAccessible(true);
			return f;
		} catch (Throwable t) {
			LOG.warn(TAG + "Could not access EventBus.listeners, listener tracking on unload is limited", t);
			return null;
		}
	}

	private static Set<Object> snapshotKeys(EventBus bus) {
		Set<Object> keys = Collections.newSetFromMap(new IdentityHashMap<>());

		if (LISTENERS_FIELD == null) {
			return keys;
		}

		try {
			@SuppressWarnings("unchecked")
			var map = (Map<Object, ?>) LISTENERS_FIELD.get(bus);
			keys.addAll(map.keySet());
		} catch (Throwable ignored) {
		}

		return keys;
	}

	private static void collectNewKeys(Set<Object> before, Set<Object> after, List<Object> out) {
		for (Object key : after) {
			if (!before.contains(key)) {
				out.add(key);
			}
		}
	}
}
