package com.xuanfei.kjsautoreload.runtimemod;

import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.language.IModInfo;
import net.neoforged.neoforgespi.language.ModFileScanData;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;
import cpw.mods.jarhandling.SecureJar;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Minimal {@link IModFile} for a jar that was loaded while the game is running.
 * Only {@link #findResource(String...)} and {@link #getFilePath()} are backed by the real jar;
 * the SecureJar / scan-result side of the FML model is not available for runtime jars.
 */
public final class RuntimeModFile implements IModFile {
	private final Path jarPath;
	private RuntimeModFileInfo fileInfo;
	private List<IModInfo> modInfos = List.of();
	private final ModFileScanData scanData = new ModFileScanData();
	private FileSystem zipFs;

	RuntimeModFile(Path jarPath) {
		this.jarPath = jarPath.toAbsolutePath();
	}

	void setFileInfo(RuntimeModFileInfo fileInfo) {
		this.fileInfo = fileInfo;
	}

	void setModInfos(List<IModInfo> modInfos) {
		this.modInfos = List.copyOf(modInfos);
	}

	/** Opens (once) a zip filesystem for the jar, used by {@link #findResource}. */
	synchronized Path resolve(String... path) {
		try {
			if (zipFs == null || !zipFs.isOpen()) {
				zipFs = FileSystems.newFileSystem(URI.create("jar:" + jarPath.toUri()), Map.of());
			}
			Path p = zipFs.getPath("/");
			for (var part : path) {
				p = p.resolve(part);
			}
			return Files.exists(p) ? p : null;
		} catch (IOException | RuntimeException ex) {
			return null;
		}
	}

	synchronized void close() {
		if (zipFs != null) {
			try {
				zipFs.close();
			} catch (IOException ignored) {
			}
			zipFs = null;
		}
	}

	@Override
	public Path findResource(String... path) {
		return resolve(path);
	}

	@Override
	public Supplier<Map<String, Object>> getSubstitutionMap() {
		return Map::of;
	}

	@Override
	public Type getType() {
		return Type.MOD;
	}

	@Override
	public Path getFilePath() {
		return jarPath;
	}

	@Override
	public SecureJar getSecureJar() {
		return null;
	}

	@Override
	public void setSecurityStatus(SecureJar.Status status) {
	}

	@Override
	public List<IModInfo> getModInfos() {
		return modInfos;
	}

	@Override
	public ModFileScanData getScanResult() {
		return scanData;
	}

	@Override
	public String getFileName() {
		return jarPath.getFileName().toString();
	}

	@Override
	public ModFileDiscoveryAttributes getDiscoveryAttributes() {
		return ModFileDiscoveryAttributes.DEFAULT;
	}

	@Override
	public IModFileInfo getModFileInfo() {
		return fileInfo;
	}
}
