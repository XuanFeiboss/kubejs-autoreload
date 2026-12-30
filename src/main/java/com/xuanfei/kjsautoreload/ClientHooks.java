package com.xuanfei.kjsautoreload;

import dev.latvian.mods.kubejs.KubeJS;
import dev.latvian.mods.kubejs.client.KubeJSClient;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Client-only helpers. This class is only loaded when the game runs on the client distribution,
 * so references to client classes never get resolved on a dedicated server.
 */
final class ClientHooks {
	private ClientHooks() {
	}

	static void execute(Runnable task) {
		var mc = Minecraft.getInstance();

		if (mc != null) {
			mc.execute(task);
		} else {
			task.run();
		}
	}

	static boolean reloadClientScripts() {
		if (KubeJS.getClientScriptManager() == null) {
			return false;
		}

		KubeJSClient.reloadClientScripts();
		return true;
	}

	static void chat(String text) {
		var mc = Minecraft.getInstance();

		if (mc != null && mc.player != null) {
			mc.player.displayClientMessage(Component.literal(text), false);
		}
	}
}
