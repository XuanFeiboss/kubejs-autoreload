package com.xuanfei.kjsautoreload.runtimemod;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads a mod jar without loading any of its classes: parses {@code META-INF/neoforge.mods.toml},
 * lists class names and looks for things the runtime loader cannot support
 * (Mixin configs, access transformers, jar-in-jar, custom language loaders).
 */
public final class RuntimeModScanner {
	private RuntimeModScanner() {
	}

	public record Dependency(String modId, String type) {
		public boolean mandatory() {
			return "required".equals(type) || "mandatory".equals(type);
		}

		public boolean incompatible() {
			return "incompatible".equals(type);
		}
	}

	public record Descriptor(String modId, String displayName, String version, String description, String license,
							 String modLoader, List<Dependency> dependencies) {
	}

	/**
	 * @param blockers things this loader cannot handle; non-empty means the mod is refused
	 * @param warnings non-fatal notes (unknown dependency version ranges etc.)
	 */
	public record ScanResult(Descriptor descriptor, List<String> classNames, List<String> blockers, List<String> warnings) {
	}

	public static ScanResult scan(Path jar) throws IOException {
		try (var zip = new ZipFile(jar.toFile())) {
			var blockers = new ArrayList<String>();
			var warnings = new ArrayList<String>();
			var classNames = new ArrayList<String>();

			String toml = null;

			for (var entries = zip.entries(); entries.hasMoreElements(); ) {
				ZipEntry entry = entries.nextElement();
				String name = entry.getName();

				if (entry.isDirectory()) {
					continue;
				}

				if (name.equals("META-INF/neoforge.mods.toml")) {
					try (InputStream in = zip.getInputStream(entry)) {
						toml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
					}
				} else if (name.endsWith(".class")) {
					if (name.startsWith("META-INF/versions/") || name.equals("module-info.class") || name.endsWith("/module-info.class") || name.endsWith("/package-info.class")) {
						continue;
					}
					classNames.add(name.substring(0, name.length() - ".class".length()).replace('/', '.'));
				} else if (name.endsWith(".mixins.json")) {
					blockers.add("Mixin 配置: " + name);
				} else if (name.equals("META-INF/accesstransformer.cfg")) {
					blockers.add("AccessTransformer: " + name);
				} else if (name.startsWith("META-INF/jarjar/")) {
					blockers.add("Jar-in-Jar 嵌套模组: " + name);
				} else if (name.equals("META-INF/services/net.neoforged.neoforgespi.language.IModLanguageLoader")) {
					blockers.add("自定义语言加载器 (META-INF/services/...IModLanguageLoader)");
				}
			}

			if (toml == null) {
				throw new IOException("不是 NeoForge 1.21+ 模组: 缺少 META-INF/neoforge.mods.toml");
			}

			Descriptor descriptor = parseToml(toml, blockers, warnings);

			if (descriptor.modId().isEmpty()) {
				throw new IOException("META-INF/neoforge.mods.toml 中没有 modId");
			}

			return new ScanResult(descriptor, classNames, blockers, warnings);
		}
	}

	// ------------------------------------------------------------------ tiny TOML subset parser

	private static Descriptor parseToml(String toml, List<String> blockers, List<String> warnings) {
		String modLoader = "";
		String license = "";
		String modId = "";
		String version = "";
		String displayName = "";
		String description = "";
		var dependencies = new ArrayList<Dependency>();

		String section = "";
		var modEntries = new ArrayList<Map<String, String>>();
		Map<String, String> modEntry = null;
		Map<String, String> depEntry = null;
		boolean inMultiline = false;
		String multilineKey = "";
		StringBuilder multilineValue = null;
		char multilineQuote = 0;

		for (var rawLine : toml.split("\\R")) {
			String line = rawLine.trim();

			if (inMultiline) {
				String closing = multilineQuote == '\'' ? "'''" : "\"\"\"";
				int idx = line.indexOf(closing);
				if (idx >= 0) {
					multilineValue.append(line, 0, idx);
					finishMultiline(multilineKey, multilineValue.toString(), section, modEntry, depEntry, null);
					inMultiline = false;
				} else {
					multilineValue.append(line).append('\n');
				}
				continue;
			}

			if (line.isEmpty() || line.startsWith("#")) {
				continue;
			}

			if (line.startsWith("[[") && line.endsWith("]]")) {
				flushDep(depEntry, dependencies);
				depEntry = null;
				section = line.substring(2, line.length() - 2).trim();

				if (section.equals("mods")) {
					modEntry = new LinkedHashMap<>();
					modEntries.add(modEntry);
				} else if (section.startsWith("dependencies.")) {
					depEntry = new LinkedHashMap<>();
				} else if (section.equals("mixins")) {
					blockers.add("neoforge.mods.toml 声明了 [[mixins]]");
				} else if (section.equals("accessTransformers") || section.equals("at")) {
					blockers.add("neoforge.mods.toml 声明了 [[" + section + "]]");
				}
				continue;
			}

			if (line.startsWith("[")) {
				// single-bracket table: just remember the section name so its keys are ignored
				flushDep(depEntry, dependencies);
				depEntry = null;
				section = line.substring(1, line.endsWith("]") ? line.length() - 1 : line.length()).trim();
				continue;
			}

			int eq = line.indexOf('=');
			if (eq < 0) {
				continue;
			}

			String key = line.substring(0, eq).trim();
			String value = line.substring(eq + 1).trim();

			// multi-line string
			if (value.startsWith("'''") || value.startsWith("\"\"\"")) {
				char quote = value.charAt(0);
				String delim = quote == '\'' ? "'''" : "\"\"\"";
				String rest = value.substring(3);
				int close = rest.indexOf(delim);
				if (close >= 0) {
					value = rest.substring(0, close);
				} else {
					inMultiline = true;
					multilineKey = key;
					multilineValue = new StringBuilder();
					if (!rest.isEmpty()) {
						multilineValue.append(rest).append('\n');
					}
					multilineQuote = quote;
					continue;
				}
			} else {
				value = unquote(value);
			}

			if (section.isEmpty()) {
				switch (key) {
					case "modLoader" -> modLoader = value;
					case "license" -> license = value;
				}
			} else if (section.equals("mods") && modEntry != null) {
				modEntry.put(key, value);
			} else if (section.equals("dependencies") && depEntry != null) {
				// [[dependencies]] without a suffix
				depEntry.put(key, value);
			} else if (depEntry != null) {
				depEntry.put(key, value);
			}
		}

		flushDep(depEntry, dependencies);

		if (!modEntries.isEmpty()) {
			Map<String, String> chosen = modEntries.get(0);
			for (var entry : modEntries) {
				if (!entry.getOrDefault("modId", "").isEmpty()) {
					chosen = entry;
					break;
				}
			}
			modId = chosen.getOrDefault("modId", "");
			version = chosen.getOrDefault("version", "");
			displayName = chosen.getOrDefault("displayName", modId);
			description = chosen.getOrDefault("description", "");
		}

		if (modLoader.isEmpty()) {
			modLoader = "javafml";
		}

		if (!modLoader.equals("javafml")) {
			blockers.add("modLoader = \"" + modLoader + "\"（运行期加载器只支持 javafml）");
		}

		return new Descriptor(modId, displayName.isEmpty() ? modId : displayName, version, description, license,
			modLoader, List.copyOf(dependencies));
	}

	private static void finishMultiline(String key, String value, String section, Map<String, String> modEntry,
										Map<String, String> depEntry, Object unused) {
		if (section.equals("mods") && modEntry != null) {
			modEntry.put(key, value.trim());
		} else if (depEntry != null) {
			depEntry.put(key, value.trim());
		}
	}

	private static void flushDep(Map<String, String> depEntry, List<Dependency> out) {
		if (depEntry == null) {
			return;
		}

		String modId = depEntry.getOrDefault("modId", "");
		if (modId.isEmpty()) {
			return;
		}

		String type = depEntry.getOrDefault("type", "");
		if (type.isEmpty()) {
			type = Boolean.parseBoolean(depEntry.getOrDefault("mandatory", "true")) ? "required" : "optional";
		}

		out.add(new Dependency(modId, type));
	}

	private static String unquote(String value) {
		// strip trailing comment when it is outside quotes
		boolean inSingle = false;
		boolean inDouble = false;

		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);

			if (c == '\'' && !inDouble) {
				inSingle = !inSingle;
			} else if (c == '"' && !inSingle) {
				inDouble = !inDouble;
			} else if (c == '#' && !inSingle && !inDouble) {
				value = value.substring(0, i).trim();
				break;
			}
		}

		if (value.length() >= 2) {
			char first = value.charAt(0);
			char last = value.charAt(value.length() - 1);
			if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
				return value.substring(1, value.length() - 1);
			}
		}

		return value.trim();
	}
}
