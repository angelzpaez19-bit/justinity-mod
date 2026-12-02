package net.mcreator.justinity.procedures;

import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.Event;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;

import net.mcreator.justinity.network.JustinityModVariables;

import javax.annotation.Nullable;

@EventBusSubscriber
public class JustinityAfinidadProcedure {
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
		if (world.dayTime() % 200 == 0) {
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad <= -7) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_enemigo_fijo = true;
					_vars.markSyncDirty();
				}
			}
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad >= 7) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_aliado_fijo = true;
					_vars.markSyncDirty();
				}
			}
			if (entity instanceof Player _player && !_player.level().isClientSide())
				_player.displayClientMessage(Component.literal(("Afinidad:" + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad)), false);
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo >= 6) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_afinidad = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad + 2, -10, 10);
					_vars.markSyncDirty();
				}
			} else if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo >= 2) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_afinidad = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad + 1, -10, 10);
					_vars.markSyncDirty();
				}
			} else if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo <= -6) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_afinidad = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad - 2, -10, 10);
					_vars.markSyncDirty();
				}
			} else if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo <= -2) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_afinidad = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad - 1, -10, 10);
					_vars.markSyncDirty();
				}
			}
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_enemigo_fijo) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_afinidad = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad + 0, -10, -7);
					_vars.markSyncDirty();
				}
			}
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_aliado_fijo) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_afinidad = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_afinidad + 0, 7, 10);
					_vars.markSyncDirty();
				}
			}
		}
	}
}