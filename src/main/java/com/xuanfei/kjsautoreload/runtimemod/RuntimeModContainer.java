package com.xuanfei.kjsautoreload.runtimemod;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforgespi.language.IModInfo;

/**
 * A {@link ModContainer} for a mod that was loaded while the game is already running.
 * It owns a private event bus (the "mod bus") like FML's own containers do; the mod is
 * constructed by {@link RuntimeModLoader} rather than by FML's {@code ModLoader}.
 */
public final class RuntimeModContainer extends ModContainer {
	private final IEventBus eventBus;

	RuntimeModContainer(IModInfo modInfo, IEventBus eventBus) {
		super(modInfo);
		this.eventBus = eventBus;
	}

	@Override
	public IEventBus getEventBus() {
		return eventBus;
	}
}
