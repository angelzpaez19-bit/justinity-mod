/*
 *    MCreator note: This file will be REGENERATED on each build.
 */
package net.mcreator.justinity.init;

import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;

import net.minecraft.world.item.Item;

import net.mcreator.justinity.JustinityMod;

public class JustinityModItems {
	public static final DeferredRegister.Items REGISTRY = DeferredRegister.createItems(JustinityMod.MODID);
	public static final DeferredItem<Item> JUSTINITY_SPAWN_EGG;
	static {
		JUSTINITY_SPAWN_EGG = REGISTRY.register("justinity_spawn_egg", () -> new DeferredSpawnEggItem(JustinityModEntities.JUSTINITY, -1, -1, new Item.Properties()));
	}
	// Start of user code block custom items
	// End of user code block custom items
}