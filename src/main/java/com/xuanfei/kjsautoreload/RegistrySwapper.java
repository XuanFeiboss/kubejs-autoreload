package com.xuanfei.kjsautoreload;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.BaseMappedRegistry;
import net.neoforged.neoforge.registries.callback.AddCallback;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Replaces the value stored under an <b>existing</b> registry id at runtime by rewriting the internals of
 * {@link MappedRegistry} (normally NeoForge only allows appending new ids, never replacing old ones).
 *
 * <p>What {@link #replace(Registry, ResourceKey, Object)} does for one id (registries must be unfrozen):</p>
 * <ol>
 *   <li>The new object was built while the registry is unfrozen, so its constructor created its own
 *       <em>intrusive holder</em> ({@code Holder.Reference}) in {@code unregisteredIntrusiveHolders}. That holder is
 *       re-used as the registry's holder for the id: its key is bound and it replaces the old holder in
 *       {@code byKey / byLocation / byId / byValue}. This keeps things that read the object's
 *       {@code builtInRegistryHolder()} (e.g. {@code ItemStack#getItemHolder()}, used by item stack serialization)
 *       working, because the new item/block points at a key-bound holder.</li>
 *   <li>If the new object has no intrusive holder (a plain registry object that did not call
 *       {@code createIntrusiveHolder}), the existing holder is kept and only its {@code value} field is pointed at the
 *       new object.</li>
 *   <li>{@code byValue} / {@code toId} additionally keep the <em>old</em> object mapped to the same id, so code still
 *       holding the old instance (old {@code ItemStack}s, world block states, datapack entries) can still look up its
 *       key/id; those references keep behaving like a legacy instance until they are re-created.</li>
 *   <li>NeoForge {@link AddCallback}s are invoked with the new value, so block state caches, block item map etc. are
 *       updated, and registry tags are re-bound to the new holders.</li>
 * </ol>
 *
 * <p>Known consequences that cannot be undone without a restart: world data/blocks saved with the old instance keep
 * the old object (old block states keep their old numeric block-state ids), recipes/loot tables already parsed keep
 * old item references until the datapack is reloaded ({@code /reload}), and {@code ItemStack}s created before the
 * swap still hold the old item instance until they are re-created or loaded from disk.</p>
 */
public final class RegistrySwapper {
	private static final String P = "[KJS Auto Reload] ";

	private static final Field BY_ID = field(MappedRegistry.class, "byId");
	private static final Field BY_LOCATION = field(MappedRegistry.class, "byLocation");
	private static final Field BY_KEY = field(MappedRegistry.class, "byKey");
	private static final Field BY_VALUE = field(MappedRegistry.class, "byValue");
	private static final Field TO_ID = field(MappedRegistry.class, "toId");
	private static final Field TAGS = field(MappedRegistry.class, "tags");
	private static final Field UNREGISTERED_INTRUSIVE = field(MappedRegistry.class, "unregisteredIntrusiveHolders");
	private static final Field ADD_CALLBACKS = field(BaseMappedRegistry.class, "addCallbacks");
	private static final Field REF_VALUE = field(Holder.Reference.class, "value");
	private static final Field REF_KEY = field(Holder.Reference.class, "key");

	private RegistrySwapper() {
	}

	private static Field field(Class<?> owner, String name) {
		try {
			Field f = owner.getDeclaredField(name);
			f.setAccessible(true);
			return f;
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.warn(P + "RegistrySwapper: could not access {}.{}", owner.getSimpleName(), name, t);
			return null;
		}
	}

	/**
	 * Replaces the object registered under {@code key} with {@code newValue}. The registry must be unfrozen.
	 *
	 * @return true when the new object is live under the id; false when nothing was changed
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static boolean replace(Registry<?> registry, ResourceKey<?> key, Object newValue) {
		if (!(registry instanceof MappedRegistry<?> mapped) || key == null || newValue == null) {
			return false;
		}

		if (BY_ID == null || BY_LOCATION == null || BY_KEY == null || BY_VALUE == null || TO_ID == null
			|| REF_VALUE == null || REF_KEY == null) {
			return false;
		}

		try {
			Map byLocation = (Map) BY_LOCATION.get(mapped);
			Map byKey = (Map) BY_KEY.get(mapped);
			Map byValue = (Map) BY_VALUE.get(mapped);
			Object oldRefRaw = byKey.get(key);

			if (oldRefRaw == null) {
				return false;
			}

			Holder.Reference oldRef = (Holder.Reference) oldRefRaw;
			Object oldValue = oldRef.value();

			if (oldValue == newValue) {
				dropIntrusiveHolder(mapped, newValue);
				return true;
			}

			int id = ((Registry<Object>) registry).getId(oldValue);

			if (id < 0) {
				// old value unknown to the id map: fall through is pointless
				return false;
			}

			Map unregistered = UNREGISTERED_INTRUSIVE == null ? null : (Map) UNREGISTERED_INTRUSIVE.get(mapped);
			Holder.Reference newRef = unregistered == null ? null : (Holder.Reference) unregistered.remove(newValue);
			boolean usedNewHolder = newRef != null;

			if (newRef != null) {
				// The new object created this intrusive holder in its constructor; turn it into the registry holder.
				REF_KEY.set(newRef, key);

				((List) BY_ID.get(mapped)).set(id, newRef);
				byKey.put(key, newRef);
				byLocation.put(((ResourceKey) key).location(), newRef);
				byValue.remove(oldValue);
				byValue.put(oldValue, newRef);
				byValue.put(newValue, newRef);
			} else {
				// No intrusive holder on the new object (plain registry value): keep the old holder, swap its value.
				REF_VALUE.set(oldRef, newValue);
				byValue.put(newValue, oldRef);
			}

			Object toId = TO_ID.get(mapped);
			toId.getClass().getMethod("put", Object.class, Integer.TYPE).invoke(toId, newValue, id);

			fireAddCallbacks(mapped, key, id, newValue);
			rebindTags(mapped);

			KjsAutoReload.LOGGER.debug(P + "Replaced {} '{}' (id {}): {} -> {} ({} holder)",
				registry.key().location(), ((ResourceKey) key).location(), id,
				oldValue.getClass().getSimpleName(), newValue.getClass().getSimpleName(),
				usedNewHolder ? "new intrusive" : "existing");
			return true;
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.error(P + "Failed to replace existing object '{}' in registry '{}'",
				String.valueOf(key.location()), registry.key().location(), t);
			return false;
		}
	}

	/** Removes the intrusive holder a dropped (not registered) object left in the registry's unregistered map. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void dropIntrusiveHolder(Registry<?> registry, Object value) {
		if (value == null || UNREGISTERED_INTRUSIVE == null) {
			return;
		}

		try {
			if (UNREGISTERED_INTRUSIVE.get(registry) instanceof Map map) {
				map.remove(value);
			}
		} catch (Throwable ignored) {
		}
	}

	public static boolean hasIntrusiveHolder(Registry<?> registry, Object value) {
		if (value == null || UNREGISTERED_INTRUSIVE == null) {
			return false;
		}

		try {
			return UNREGISTERED_INTRUSIVE.get(registry) instanceof Map<?, ?> map && map.containsKey(value);
		} catch (Throwable ignored) {
			return false;
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void fireAddCallbacks(MappedRegistry<?> mapped, ResourceKey<?> key, int id, Object value) {
		if (ADD_CALLBACKS == null) {
			return;
		}

		try {
			List callbacks = (List) ADD_CALLBACKS.get(mapped);

			if (callbacks == null) {
				return;
			}

			for (Object callback : new ArrayList<>(callbacks)) {
				if (callback instanceof AddCallback addCallback) {
					try {
						addCallback.onAdd(mapped, id, key, value);
					} catch (Throwable t) {
						KjsAutoReload.LOGGER.error(P + "Registry add callback {} failed for '{}'",
							callback.getClass().getName(), key.location(), t);
					}
				}
			}
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.error(P + "Could not run registry add callbacks for '{}'", key.location(), t);
		}
	}

	/**
	 * Re-points every registry tag's holder list at the registry's current holder for that id, so tags follow
	 * replaced objects. No-op when tags are empty or already in sync.
	 */
	@SuppressWarnings({"unchecked", "rawtypes"})
	public static void rebindTags(Registry<?> registry) {
		if (!(registry instanceof MappedRegistry<?> mapped) || TAGS == null || BY_KEY == null) {
			return;
		}

		try {
			Map tags = (Map) TAGS.get(mapped);

			if (tags == null || tags.isEmpty()) {
				return;
			}

			Map byKey = (Map) BY_KEY.get(mapped);
			Map newContents = new LinkedHashMap();
			boolean changed = false;

			for (Object entryObj : tags.entrySet()) {
				Map.Entry entry = (Map.Entry) entryObj;
				HolderSet.Named named = (HolderSet.Named) entry.getValue();
				List<Holder> fixed = new ArrayList<>();

				for (Object h : named) {
					Holder holder = (Holder) h;
					Holder replacement = holder;

					if (holder instanceof Holder.Reference ref) {
						try {
							ResourceKey refKey = ref.key();
							Object current = byKey.get(refKey);

							if (current instanceof Holder.Reference cur && cur != ref) {
								replacement = cur;
								changed = true;
							}
						} catch (Throwable ignored) {
						}
					}

					fixed.add(replacement);
				}

				newContents.put(entry.getKey(), fixed);
			}

			if (changed) {
				((Registry) registry).bindTags(newContents);
			}
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.error(P + "Failed to re-bind tags of registry '{}'", registry.key().location(), t);
		}
	}
}
