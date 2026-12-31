package com.xuanfei.kjsautoreload.runtimemod;

import net.neoforged.fml.ModContainer;
import net.neoforged.neoforgespi.language.IConfigurable;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.language.IModLanguageLoader;
import net.neoforged.neoforgespi.language.ModFileScanData;
import net.neoforged.neoforgespi.locating.ForgeFeature;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.fml.ModLoadingException;
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;

import java.net.URL;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link IModInfo} built from the {@code META-INF/neoforge.mods.toml} of a runtime-loaded mod jar.
 */
public final class RuntimeModInfo implements IModInfo {
	static final IConfigurable EMPTY_CONFIG = new IConfigurable() {
		@Override
		public <T> Optional<T> getConfigElement(String... key) {
			return Optional.empty();
		}

		@Override
		public List<? extends IConfigurable> getConfigList(String... key) {
			return List.of();
		}
	};

	private final RuntimeModFileInfo owningFile;
	private final String modId;
	private final String displayName;
	private final String description;
	private final ArtifactVersion version;
	private final String namespace;

	RuntimeModInfo(RuntimeModFileInfo owningFile, String modId, String displayName, String description, String version) {
		this.owningFile = owningFile;
		this.modId = modId;
		this.displayName = displayName == null || displayName.isEmpty() ? modId : displayName;
		this.description = description == null ? "" : description;
		this.version = parseVersion(version);
		this.namespace = modId;
	}

	private static ArtifactVersion parseVersion(String version) {
		try {
			return new DefaultArtifactVersion(version == null || version.isEmpty() ? "0.0.0" : version);
		} catch (Throwable t) {
			return new DefaultArtifactVersion("0.0.0");
		}
	}

	@Override
	public IModFileInfo getOwningFile() {
		return owningFile;
	}

	@Override
	public IModLanguageLoader getLoader() {
		return RuntimeModLanguageLoader.INSTANCE;
	}

	@Override
	public String getModId() {
		return modId;
	}

	@Override
	public String getDisplayName() {
		return displayName;
	}

	@Override
	public String getDescription() {
		return description;
	}

	@Override
	public ArtifactVersion getVersion() {
		return version;
	}

	@Override
	public List<? extends ModVersion> getDependencies() {
		return List.of();
	}

	@Override
	public List<? extends ForgeFeature.Bound> getForgeFeatures() {
		return List.of();
	}

	@Override
	public String getNamespace() {
		return namespace;
	}

	@Override
	public Map<String, Object> getModProperties() {
		return Map.of();
	}

	@Override
	public Optional<URL> getUpdateURL() {
		return Optional.empty();
	}

	@Override
	public Optional<URL> getModURL() {
		return Optional.empty();
	}

	@Override
	public Optional<String> getLogoFile() {
		return Optional.empty();
	}

	@Override
	public boolean getLogoBlur() {
		return false;
	}

	@Override
	public IConfigurable getConfig() {
		return EMPTY_CONFIG;
	}

	/**
	 * Placeholder loader descriptor. Runtime mods are constructed manually by {@link RuntimeModLoader},
	 * so {@link #loadMod} is never called through FML.
	 */
	static final class RuntimeModLanguageLoader implements IModLanguageLoader {
		static final RuntimeModLanguageLoader INSTANCE = new RuntimeModLanguageLoader();

		@Override
		public String name() {
			return "javafml";
		}

		@Override
		public String version() {
			return "runtimeloader";
		}

		@Override
		public ModContainer loadMod(IModInfo info, ModFileScanData data, ModuleLayer layer) throws ModLoadingException {
			throw new UnsupportedOperationException("Runtime mods are loaded by kjsautoreload, not by FML's language loader");
		}
	}
}
