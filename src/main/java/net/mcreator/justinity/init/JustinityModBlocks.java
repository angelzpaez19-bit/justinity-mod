/*
 *    MCreator note: This file will be REGENERATED on each build.
 */
package net.mcreator.justinity.init;

import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredBlock;

import net.minecraft.world.level.block.Block;

import net.mcreator.justinity.block.CamaJustinityBlock;
import net.mcreator.justinity.JustinityMod;

public class JustinityModBlocks {
	public static final DeferredRegister.Blocks REGISTRY = DeferredRegister.createBlocks(JustinityMod.MODID);
	public static final DeferredBlock<Block> CAMA_JUSTINITY;
	static {
		CAMA_JUSTINITY = REGISTRY.register("cama_justinity", CamaJustinityBlock::new);
	}
	// Start of user code block custom blocks
	// End of user code block custom blocks
}