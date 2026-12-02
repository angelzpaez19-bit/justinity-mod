package net.mcreator.justinity.procedures;

import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.Event;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;

import net.mcreator.justinity.network.JustinityModVariables;

import javax.annotation.Nullable;

@EventBusSubscriber
public class JustinityMataMobsProcedure {
	@SubscribeEvent
	public static void onEntityDeath(LivingDeathEvent event) {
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
		if (sourceentity instanceof Player) {
			if (entity instanceof Villager) {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_ultimo_agravio = world.dayTime();
					_vars.markSyncDirty();
				}
				if (sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo > -6) {
					{
						JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 4, -6, 10);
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
			} else if (entity instanceof Wolf) {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_ultimo_agravio = world.dayTime();
					_vars.markSyncDirty();
				}
				if (sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo > -6) {
					{
						JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
						_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 3, -6, 10);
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
			} else if (entity instanceof Slime) {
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
			} else if (entity instanceof Bat) {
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
		}
	}
}