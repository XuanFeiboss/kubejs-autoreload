package com.xuanfei.kjsautoreload.runtimemod;

import com.xuanfei.kjsautoreload.KjsAutoReload;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Adds / removes a runtime-loaded mod in FML's {@link ModList} through reflection so that
 * {@code ModList.get().isLoaded(id)}, {@code getModContainerById(id)}, {@code getMods()},
 * {@code size()} and {@code getModFiles()} keep working while the game is running.
 *
 * <p>{@code ModList.getModFileById(id)} is not touched: its map is typed to the concrete
 * {@code ModFileInfo} class and cannot hold our stub.</p>
 */
final class ModListInjector {
	private ModListInjector() {
	}

	private static Field field(String name) {
		try {
			Field f = ModList.class.getDeclaredField(name);
			f.setAccessible(true);
			return f;
		} catch (Throwable t) {
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	static boolean add(ModContainer container, RuntimeModFileInfo fileInfo, RuntimeModInfo info) {
		try {
			ModList modList = ModList.get();

			if (modList == null) {
				return false;
			}

			appendList(modList, "mods", container);
			appendList(modList, "sortedContainers", container);
			appendList(modList, "sortedList", info);
			appendList(modList, "modFiles", fileInfo);

			Field indexed = field("indexedMods");
			if (indexed != null) {
				Map<String, ModContainer> map = (Map<String, ModContainer>) indexed.get(modList);
				if (map != null) {
					map.put(info.getModId(), container);
				}
			}

			return true;
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.warn("[KJS Auto Reload] Could not register runtime mod in ModList: {}", t.toString());
			return false;
		}
	}

	@SuppressWarnings("unchecked")
	static boolean remove(ModContainer container, RuntimeModFileInfo fileInfo, RuntimeModInfo info) {
		try {
			ModList modList = ModList.get();

			if (modList == null) {
				return false;
			}

			removeFromList(modList, "mods", container);
			removeFromList(modList, "sortedContainers", container);
			removeFromList(modList, "sortedList", info);
			removeFromList(modList, "modFiles", fileInfo);

			Field indexed = field("indexedMods");
			if (indexed != null) {
				Map<String, ModContainer> map = (Map<String, ModContainer>) indexed.get(modList);
				if (map != null) {
					map.remove(info.getModId());
				}
			}

			return true;
		} catch (Throwable t) {
			KjsAutoReload.LOGGER.warn("[KJS Auto Reload] Could not unregister runtime mod from ModList: {}", t.toString());
			return false;
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void appendList(ModList modList, String fieldName, Object value) throws IllegalAccessException {
		Field f = field(fieldName);
		if (f == null) {
			return;
		}

		List old = (List) f.get(modList);
		List copy = old == null ? new ArrayList<>() : new ArrayList(old);
		copy.add(value);
		f.set(modList, copy);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void removeFromList(ModList modList, String fieldName, Object value) throws IllegalAccessException {
		Field f = field(fieldName);
		if (f == null) {
			return;
		}

		List old = (List) f.get(modList);
		if (old == null) {
			return;
		}

		List copy = new ArrayList(old);
		copy.removeIf(e -> e == value || e.equals(value));
		f.set(modList, copy);
	}
}
