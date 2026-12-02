package net.mcreator.justinity.procedures;

import net.neoforged.neoforge.event.ServerChatEvent;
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
public class JustinityChatProcedure {
	@SubscribeEvent
	public static void onChat(ServerChatEvent event) {
		execute(event, event.getPlayer().level(), event.getPlayer(), event.getRawText());
	}

	public static void execute(LevelAccessor world, Entity entity, String text) {
		execute(null, world, entity, text);
	}

	private static void execute(@Nullable Event event, LevelAccessor world, Entity entity, String text) {
		if (entity == null || text == null)
			return;
		if ((text).toLowerCase().contains("perdon") || (text).toLowerCase().contains("perd\u00F3n") || (text).toLowerCase().contains("disculp") || (text).toLowerCase().contains("disc\u00FAlp") || (text).toLowerCase().contains("lo siento")
				|| (text).toLowerCase().contains("mi culpa")) {
			{
				JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ultimo_gesto = world.dayTime();
				_vars.markSyncDirty();
			}
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo < 6) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 3, -10, 6);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (disculpa). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			} else {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.25, -10, 10);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (disculpa). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			}
		} else if ((text).toLowerCase().contains("idiota") || (text).toLowerCase().contains("estupid") || (text).toLowerCase().contains("est\u00FApid") || (text).toLowerCase().contains("imbecil") || (text).toLowerCase().contains("imb\u00E9cil")
				|| (text).toLowerCase().contains("pendejo") || (text).toLowerCase().contains("maldito") || (text).toLowerCase().contains("te odio") || (text).toLowerCase().contains("basura") || (text).toLowerCase().contains("asqueroso")) {
			{
				JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ultimo_agravio = world.dayTime();
				_vars.markSyncDirty();
			}
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo > -6) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 3, -6, 10);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (insulto fuerte). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			} else {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 0.25, -10, 10);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (insulto fuerte). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			}
		} else if ((text).toLowerCase().contains("callate") || (text).toLowerCase().contains("c\u00E1llate") || (text).toLowerCase().contains("vete") || (text).toLowerCase().contains("inutil") || (text).toLowerCase().contains("in\u00FAtil")
				|| (text).toLowerCase().contains("tonto") || (text).toLowerCase().contains("feo") || (text).toLowerCase().contains("largate") || (text).toLowerCase().contains("l\u00E1rgate") || (text).toLowerCase().contains("aburres")) {
			{
				JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ultimo_agravio = world.dayTime();
				_vars.markSyncDirty();
			}
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo > -6) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 2, -6, 10);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (hostil). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			} else {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo - 0.25, -10, 10);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (hostil). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			}
		} else if ((text).toLowerCase().contains("hola") || (text).toLowerCase().contains("gracias") || (text).toLowerCase().contains("amigo") || (text).toLowerCase().contains("buenos dias") || (text).toLowerCase().contains("buenos d\u00EDas")
				|| (text).toLowerCase().contains("buenas") || (text).toLowerCase().contains("te quiero") || (text).toLowerCase().contains("eres genial") || (text).toLowerCase().contains("buen trabajo") || (text).toLowerCase().contains("bien hecho")
				|| (text).toLowerCase().contains("me caes bien")) {
			{
				JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ultimo_gesto = world.dayTime();
				_vars.markSyncDirty();
			}
			if (entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo < 6) {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 1, -10, 6);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (amistoso). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			} else {
				{
					JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.25, -10, 10);
					_vars.markSyncDirty();
				}
				if (entity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Justinity entendio (amistoso). Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			}
		}
	}
}