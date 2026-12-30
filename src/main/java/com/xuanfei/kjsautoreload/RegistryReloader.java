package com.xuanfei.kjsautoreload;

import dev.latvian.mods.kubejs.plugin.builtin.event.StartupEvents;
import dev.latvian.mods.kubejs.registry.BuilderBase;
import dev.latvian.mods.kubejs.registry.RegistryKubeEvent;
import dev.latvian.mods.kubejs.registry.RegistryObjectStorage;
import dev.latvian.mods.kubejs.script.ScriptType;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.GameData;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Re-applies KubeJS {@code StartupEvents.registry(...)} listeners after a startup script reload and
 * temporarily takes over NeoForge's built-in registries so that objects with new ids are really registered:
 * <ol>
 *   <li>Clears KubeJS's {@link RegistryObjectStorage} (it rejects duplicate ids), then posts
 *       {@code StartupEvents.REGISTRY} again for every registry that has listeners, so the reloaded scripts rebuild their builders.</li>
 *   <li>Builders whose id already exists in the live registry keep the old instance (NeoForge registries cannot be replaced at runtime).</li>
 *   <li>For builders with a new id: {@link GameData#unfreezeData()} (unfreezes every built-in registry), registers the new objects
 *       ({@code Item}/{@code Block}/... constructors create their intrusive holders themselves, which only works while unfrozen),
 *       then {@link GameData#freezeData()} (re-freezes, runs NeoForge bake callbacks such as block state caches and takes a fresh
 *       frozen registry snapshot so the new entries survive a disconnect / world switch).</li>
 * </ol>
 */
public final class RegistryReloader {
	private static final Logger LOG = KjsAutoReload.LOGGER;
	private static final String P = "[KJS Auto Reload] ";

	private static final Field BUILDER_OBJECT_FIELD = findBuilderObjectField();

	private RegistryReloader() {
	}

	/**
	 * @param registered        objects with new ids that were registered into the live registries
	 * @param existing          builders whose id already exists in the live registry (old instance kept)
	 * @param failed            builders that could not be registered
	 * @param registriesTouched whether the registries were unfrozen/frozen (only happens when there is something new to register)
	 */
	public record Result(int registered, int existing, int failed, boolean registriesTouched) {
	}

	private record Pending(Registry<?> registry, BuilderBase<?> builder) {
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	public static Result apply() {
		// 1. Remember what KubeJS had before and clear its builder storage: RegistryKubeEvent rejects duplicate ids,
		//    so the registry events of the reloaded startup scripts can only run again on a clean storage.
		var oldBuilders = new ArrayList<BuilderBase<?>>(RegistryObjectStorage.ALL_BUILDERS);
		var backup = new IdentityHashMap<RegistryObjectStorage<?>, Map<ResourceLocation, BuilderBase<?>>>();

		for (var builder : oldBuilders) {
			var storage = RegistryObjectStorage.of((ResourceKey) builder.registryKey);

			if (!backup.containsKey(storage)) {
				backup.put(storage, new LinkedHashMap<>(storage.objects));
				storage.objects.clear();
			}
		}

		RegistryObjectStorage.ALL_BUILDERS.clear();

		// 2. Run the StartupEvents.registry listeners of the freshly reloaded startup scripts for every registry.
		try {
			for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
				ResourceKey key = registry.key();

				if (StartupEvents.REGISTRY.hasListeners(key)) {
					StartupEvents.REGISTRY.post(ScriptType.STARTUP, key, new RegistryKubeEvent(key));
				}
			}
		} catch (Throwable t) {
			LOG.error(P + "Re-running StartupEvents.registry failed, restoring the previous KubeJS registry object storage", t);
			restoreBackup(backup, oldBuilders);
			return new Result(0, 0, 0, false);
		}

		// 2b. Keep the storage in sync with the live registries: if a previous builder was not rebuilt (for example
		//     because its script failed to load), re-attach the old builder as long as its object still lives in the registry.
		int kept = 0;

		for (var entry : backup.entrySet()) {
			var storage = entry.getKey();
			var live = (Registry<?>) ((Registry) BuiltInRegistries.REGISTRY).get((ResourceKey) storage.key);

			if (live == null) {
				continue;
			}

			for (var old : entry.getValue().entrySet()) {
				if (!storage.objects.containsKey(old.getKey()) && live.containsKey(old.getKey())) {
					((RegistryObjectStorage) storage).objects.put(old.getKey(), old.getValue());
					RegistryObjectStorage.ALL_BUILDERS.add(old.getValue());
					kept++;
				}
			}
		}

		if (kept > 0) {
			LOG.warn(P + "Kept {} previous builder(s) in KubeJS storage whose scripts did not rebuild them (objects still live in the registry)", kept);
		}

		// 3. Compare the rebuilt builders against the live registries.
		var pending = new ArrayList<Pending>();
		int existing = 0;

		for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
			var key = (ResourceKey) registry.key();
			RegistryObjectStorage<?> storage = RegistryObjectStorage.of(key);

			if (storage.objects.isEmpty()) {
				continue;
			}

			for (BuilderBase<?> builder : storage.objects.values()) {
				if (builder.dummyBuilder) {
					continue;
				}

				if (registry.containsKey(builder.id)) {
					existing++;
					bindExisting(builder, registry.get(builder.id));
				} else {
					pending.add(new Pending(registry, builder));
				}
			}
		}

		if (pending.isEmpty()) {
			LOG.info(P + "Registry takeover: re-ran registry events, {} builder(s) re-evaluated, no new ids to register", existing);
			return new Result(0, existing, 0, false);
		}

		// 4. Temporarily take over NeoForge's built-in registries: unfreeze -> register new objects -> freeze again.
		int registered = 0;
		int failed = 0;

		try {
			GameData.unfreezeData();

			for (var p : pending) {
				if (registerOne(p.registry, p.builder)) {
					registered++;
				} else {
					failed++;
				}
			}
		} catch (Throwable t) {
			LOG.error(P + "Unexpected failure during registry takeover", t);
		} finally {
			try {
				// Re-freezes every registry, runs NeoForge bake callbacks (block state caches, attribute validation, ...)
				// and takes a fresh frozen registry snapshot so the new entries survive a disconnect / world switch.
				GameData.freezeData();
			} catch (Throwable t) {
				LOG.error(P + "GameData.freezeData() failed, trying to freeze registries individually", t);
				freezeBestEffort();
			}
		}

		LOG.info(P + "Registry takeover: registered {} new object(s), {} already existed (old instances kept), {} failed", registered, existing, failed);
		return new Result(registered, existing, failed, true);
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static boolean registerOne(Registry<?> registry, BuilderBase<?> builder) {
		try {
			// Must happen while the registry is unfrozen: Item/Block/Fluid/... constructors create their own intrusive holder.
			var value = builder.createTransformedObject();

			if (value == null) {
				LOG.error(P + "Builder '{}' of '{}' produced a null object", builder.id, registry.key().location());
				return false;
			}

			var writable = (WritableRegistry) registry;
			var key = ResourceKey.create(registry.key(), builder.id);

			try {
				writable.register(key, value, RegistrationInfo.BUILT_IN);
			} catch (AssertionError missingHolder) {
				// Registry uses intrusive holders and the object did not create one itself.
				if (registry instanceof MappedRegistry) {
					((MappedRegistry) registry).createIntrusiveHolder(value);
					writable.register(key, value, RegistrationInfo.BUILT_IN);
				} else {
					throw missingHolder;
				}
			}

			LOG.info(P + "Registered new {} '{}' (id {})", registry.key().location(), builder.id, ((Registry) registry).getId(value));
			return true;
		} catch (Throwable t) {
			LOG.error(P + "Failed to register new object '{}' in registry '{}'", builder.id, registry.key().location(), t);
			return false;
		}
	}

	private static void bindExisting(BuilderBase<?> builder, Object value) {
		if (value == null || BUILDER_OBJECT_FIELD == null) {
			return;
		}

		try {
			// Lets builder.get() return the live object (e.g. BlockItemBuilder reads blockBuilder.get()).
			BUILDER_OBJECT_FIELD.set(builder, value);
		} catch (Throwable ignored) {
		}
	}

	@SuppressWarnings({"rawtypes", "unchecked"})
	private static void restoreBackup(Map<RegistryObjectStorage<?>, Map<ResourceLocation, BuilderBase<?>>> backup, List<BuilderBase<?>> oldBuilders) {
		for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
			RegistryObjectStorage.of((ResourceKey) registry.key()).objects.clear();
		}

		for (var entry : backup.entrySet()) {
			((RegistryObjectStorage) entry.getKey()).objects.putAll(entry.getValue());
		}

		RegistryObjectStorage.ALL_BUILDERS.clear();
		RegistryObjectStorage.ALL_BUILDERS.addAll(oldBuilders);
	}

	private static void freezeBestEffort() {
		for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
			if (registry instanceof MappedRegistry<?> mapped) {
				try {
					mapped.freeze();
				} catch (Throwable t) {
					LOG.error(P + "Failed to freeze registry {}", registry.key().location(), t);
				}
			}
		}
	}

	private static Field findBuilderObjectField() {
		try {
			var field = BuilderBase.class.getDeclaredField("object");
			field.setAccessible(true);
			return field;
		} catch (Throwable t) {
			LOG.warn(P + "Could not access BuilderBase.object, existing builders will not be linked to live registry values", t);
			return null;
		}
	}
}
