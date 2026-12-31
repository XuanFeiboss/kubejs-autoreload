package com.xuanfei.kjsautoreload.runtimemod;

import net.neoforged.neoforgespi.language.IConfigurable;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import org.apache.maven.artifact.versioning.VersionRange;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Minimal {@link IModFileInfo} stub for a runtime-loaded mod jar.
 */
public final class RuntimeModFileInfo implements IModFileInfo {
	private final RuntimeModFile file;
	private List<IModInfo> mods = List.of();
	private final String versionString;

	RuntimeModFileInfo(RuntimeModFile file, String versionString) {
		this.file = file;
		this.versionString = versionString;
	}

	void setMods(List<IModInfo> mods) {
		this.mods = List.copyOf(mods);
	}

	@Override
	public List<IModInfo> getMods() {
		return mods;
	}

	@Override
	public List<LanguageSpec> requiredLanguageLoaders() {
		VersionRange range = null;
		try {
			range = VersionRange.createFromVersionSpec("[4,)");
		} catch (Throwable ignored) {
		}
		if (range == null) {
			range = VersionRange.createFromVersion("4");
		}
		return List.of(new LanguageSpec("javafml", range));
	}

	@Override
	public boolean showAsResourcePack() {
		return false;
	}

	@Override
	public boolean showAsDataPack() {
		return false;
	}

	@Override
	public Map<String, Object> getFileProperties() {
		return Map.of();
	}

	@Override
	public String getLicense() {
		return "";
	}

	@Override
	public String moduleName() {
		return "runtimemod." + versionString.replaceAll("[^A-Za-z0-9_.]", "_");
	}

	@Override
	public String versionString() {
		return versionString;
	}

	@Override
	public List<String> usesServices() {
		return List.of();
	}

	@Override
	public IModFile getFile() {
		return file;
	}

	@Override
	public IConfigurable getConfig() {
		return RuntimeModInfo.EMPTY_CONFIG;
	}
}
