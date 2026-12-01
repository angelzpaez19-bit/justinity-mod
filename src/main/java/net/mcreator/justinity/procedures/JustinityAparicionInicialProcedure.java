package net.mcreator.justinity.procedures;

import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.Event;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

import net.mcreator.justinity.network.JustinityModVariables;
import net.mcreator.justinity.init.JustinityModEntities;
import net.mcreator.justinity.init.JustinityModBlocks;

import javax.annotation.Nullable;

@EventBusSubscriber
public class JustinityAparicionInicialProcedure {
	@SubscribeEvent
	public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		execute(event, event.getEntity().level(), event.getEntity().getX(), event.getEntity().getY(), event.getEntity().getZ(), event.getEntity());
	}

	public static void execute(LevelAccessor world, double x, double y, double z, Entity entity) {
		execute(null, world, x, y, z, entity);
	}

	private static void execute(@Nullable Event event, LevelAccessor world, double x, double y, double z, Entity entity) {
		if (entity == null)
			return;
		if (!entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_ya_aparecio) {
			if (world instanceof ServerLevel _level) {
				Entity entityToSpawn = JustinityModEntities.JUSTINITY.get().spawn(_level, BlockPos.containing(x + 2, y, z), MobSpawnType.MOB_SUMMONED);
				if (entityToSpawn != null) {
					entityToSpawn.setDeltaMovement(0, 0, 0);
				}
			}
			if (entity instanceof Player _player) {
				ItemStack _setstack = new ItemStack(JustinityModBlocks.CAMA_JUSTINITY.get()).copy();
				_setstack.setCount(1);
				ItemHandlerHelper.giveItemToPlayer(_player, _setstack);
			}
			{
				JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ya_aparecio = true;
				_vars.markSyncDirty();
			}
		}
	}
}