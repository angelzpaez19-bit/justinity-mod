package net.mcreator.justinity.procedures;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.chat.Component;

import net.mcreator.justinity.network.JustinityModVariables;

public class JustinityCamaRotaProcedure {
	public static void execute(LevelAccessor world, Entity entity) {
		if (entity == null)
			return;
		{
			JustinityModVariables.PlayerVariables _vars = entity.getData(JustinityModVariables.PLAYER_VARIABLES);
			_vars.justinity_ultimo_agravio = world.dayTime();
			_vars.justinity_animo = -10;
			_vars.markSyncDirty();
		}
		if (entity instanceof Player _player && !_player.level().isClientSide())
			_player.displayClientMessage(Component.literal(("Justinity: Rompiste mi cama. Animo: " + entity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
	}
}