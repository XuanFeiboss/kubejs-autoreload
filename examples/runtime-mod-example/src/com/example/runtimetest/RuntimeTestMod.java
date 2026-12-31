package com.example.runtimetest;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Example mod that can be loaded by kjsautoreload's runtime mod loader while the server is running.
 * It only uses things the runtime loader can replay: a @Mod constructor, DeferredRegister for items/blocks,
 * FMLCommonSetupEvent, RegisterPayloadHandlersEvent and GAME bus listeners.
 */
@Mod(RuntimeTestMod.MOD_ID)
public class RuntimeTestMod {
	public static final String MOD_ID = "runtimetest";
	public static final Logger LOG = LoggerFactory.getLogger("RuntimeTestMod");

	public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
	public static final DeferredItem<Item> RUBY = ITEMS.registerSimpleItem("ruby");

	public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
	public static final DeferredBlock<Block> RUBY_BLOCK = BLOCKS.registerSimpleBlock("ruby_block");

	public RuntimeTestMod(IEventBus modBus, ModContainer container) {
		LOG.info("RUNTIME_MOD_CONSTRUCTOR modId={} modListIsLoaded={} dist={}",
			container.getModId(), ModList.get().isLoaded(MOD_ID), net.neoforged.fml.loading.FMLLoader.getDist());

		ITEMS.register(modBus);
		BLOCKS.register(modBus);
		modBus.addListener(this::onCommonSetup);
		modBus.addListener(this::onRegisterPayloads);
		NeoForge.EVENT_BUS.addListener(this::onCommand);
	}

	private void onCommonSetup(FMLCommonSetupEvent event) {
		LOG.info("RUNTIME_MOD_COMMON_SETUP rubyItem={} rubyBlock={}",
			BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(MOD_ID, "ruby")),
			BuiltInRegistries.BLOCK.containsKey(ResourceLocation.fromNamespaceAndPath(MOD_ID, "ruby_block")));
	}

	private void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
		// Registering an (empty) optional channel proves the payload event was replayed for this mod bus.
		event.registrar("runtimetest").optional().versioned("1");
		LOG.info("RUNTIME_MOD_PAYLOAD_EVENT fired, channel runtimestest/1 registered");
	}

	private void onCommand(CommandEvent event) {
		LOG.info("RUNTIME_MOD_CMD_LISTENER command='{}' rubyItem={} rubyBlock={} modListIsLoaded={} modContainer={} modFile={}",
			event.getParseResults().getReader().getString(),
			BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath(MOD_ID, "ruby")),
			BuiltInRegistries.BLOCK.containsKey(ResourceLocation.fromNamespaceAndPath(MOD_ID, "ruby_block")),
			ModList.get().isLoaded(MOD_ID),
			ModList.get().getModContainerById(MOD_ID).isPresent(),
			ModList.get().getModFileById(MOD_ID) != null);
	}
}
