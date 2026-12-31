package com.example.runtimetest;

import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Registered automatically through @EventBusSubscriber (GAME bus) by the runtime mod loader's class scan.
 */
@EventBusSubscriber(modid = RuntimeTestMod.MOD_ID)
public final class RuntimeTestSubscribers {
	private static final Logger LOG = LoggerFactory.getLogger("RuntimeTestMod");

	private RuntimeTestSubscribers() {
	}

	@SubscribeEvent
	public static void onCommand(CommandEvent event) {
		LOG.info("RUNTIME_MOD_SUBSCRIBER command='{}'", event.getParseResults().getReader().getString());
	}
}
