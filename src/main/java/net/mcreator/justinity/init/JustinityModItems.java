/*
 *    MCreator note: This file will be REGENERATED on each build.
 */
package net.mcreator.justinity.init;

import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;

import net.mcreator.justinity.JustinityMod;

public class JustinityModItems {
	public static final DeferredRegister.Items REGISTRY = DeferredRegister.createItems(JustinityMod.MODID);
	public static final DeferredItem<Item> JUSTINITY_SPAWN_EGG;
	public static final DeferredItem<Item> CAMA_JUSTINITY;
	static {
		JUSTINITY_SPAWN_EGG = REGISTRY.register("justinity_spawn_egg", () -> new DeferredSpawnEggItem(JustinityModEntities.JUSTINITY, -1, -1, new Item.Properties()));
		CAMA_JUSTINITY = block(JustinityModBlocks.CAMA_JUSTINITY);
	}

	// Start of user code block custom items
	// End of user code block custom items
	private static DeferredItem<Item> block(DeferredHolder<Block, Block> block) {
		return block(block, new Item.Properties());
	}

	private static DeferredItem<Item> block(DeferredHolder<Block, Block> block, Item.Properties properties) {
		return REGISTRY.register(block.getId().getPath(), () -> new BlockItem(block.get(), properties));
	}
}