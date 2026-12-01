package net.mcreator.justinity.procedures;

import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.Event;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;

import net.mcreator.justinity.network.JustinityModVariables;
import net.mcreator.justinity.entity.JustinityEntity;

import javax.annotation.Nullable;

@EventBusSubscriber
public class JustinityRecibeDanoProcedure {
	@SubscribeEvent
	public static void onEntityAttacked(LivingIncomingDamageEvent event) {
		if (event.getEntity() != null) {
			execute(event, event.getEntity().level(), event.getEntity(), event.getSource().getEntity());
		}
	}

	public static void execute(LevelAccessor world, Entity entity, Entity sourceentity) {
		execute(null, world, entity, sourceentity);
	}

	private static void execute(@Nullable Event event, LevelAccessor world, Entity entity, Entity sourceentity) {
		if (entity == null || sourceentity == null)
			return;
		if (entity instanceof JustinityEntity) {
			if (sourceentity instanceof Player) {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_ultimo_agravio = world.dayTime();
					_vars.markSyncDirty();
				}
				if (sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo > -6) {
					{
						JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 2, -6, 10);
						_vars.markSyncDirty();
					}
					if (sourceentity instanceof Player _player && !_player.level().isClientSide())
						_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
				} else {
					{
						JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 0.25, -10, 10);
						_vars.markSyncDirty();
					}
					if (sourceentity instanceof Player _player && !_player.level().isClientSide())
						_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
				}
			}
			if (event instanceof ICancellableEvent _cancellable) {
				_cancellable.setCanceled(true);
			}
		}
	}
}