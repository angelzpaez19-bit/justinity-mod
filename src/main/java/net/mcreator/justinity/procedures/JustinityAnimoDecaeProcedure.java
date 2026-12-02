package net.mcreator.justinity.procedures;

import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.Event;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;

import net.mcreator.justinity.network.JustinityModVariables;

import javax.annotation.Nullable;

@EventBusSubscriber
public class JustinityAnimoDecaeProcedure {
	@SubscribeEvent
	public static void onPlayerTick(PlayerTickEvent.Post event) {
		execute(event, event.getEntity().level(), event.getEntity());
	}

	public static void execute(LevelAccessor world, Entity entity) {
		execute(null, world, entity);
	}

	private static void execute(@Nullable Event event, LevelAccessor world, Entity entity) {
		if (entity == null)
			return;
		if (world.dayTime() % 1200 == 0) {
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo < -6) {
				if (world.dayTime() - entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_ultimo_agravio < 3600) {
					{
						JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 0.5, -10, 10);
						_vars.markSyncDirty();
					}
				} else {
					{
						JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.5, -10, -6);
						_vars.markSyncDirty();
					}
				}
			} else if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo > 6) {
				if (world.dayTime() - entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_ultimo_gesto < 3600) {
					{
						JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.5, 6, 10);
						_vars.markSyncDirty();
					}
				} else {
					{
						JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 0.5, 6, 10);
						_vars.markSyncDirty();
					}
				}
			} else {
				if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo > 0) {
					{
						JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 0.5, 0, 10);
						_vars.markSyncDirty();
					}
				} else {
					{
						JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.5, -10, 0);
						_vars.markSyncDirty();
					}
				}
			}
		}
	}
}