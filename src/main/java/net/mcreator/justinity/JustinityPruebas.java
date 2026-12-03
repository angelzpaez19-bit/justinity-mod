package net.mcreator.justinity;

import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.Commands;

import net.mcreator.justinity.network.JustinityModVariables;

/** Comando de pruebas: /estadojustinity aliado | enemigo | neutral  (cambia su relacion contigo al instante). */
@EventBusSubscriber
public class JustinityPruebas {
	private static int poner(ServerPlayer p, double afinidad, double animo, boolean aliado, boolean enemigo, String nombre) {
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		v.justinity_afinidad = afinidad;
		v.justinity_animo = animo;
		v.justinity_aliado_fijo = aliado;
		v.justinity_enemigo_fijo = enemigo;
		v.markSyncDirty();
		p.sendSystemMessage(Component.literal("Justinity ahora es: " + nombre));
		return 1;
	}

	@SubscribeEvent
	public static void alRegistrarComandos(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("estadojustinity")
				.then(Commands.literal("aliado").executes(c -> poner(c.getSource().getPlayerOrException(), 8, 5, true, false, "aliado")))
				.then(Commands.literal("enemigo").executes(c -> poner(c.getSource().getPlayerOrException(), -8, -5, false, true, "enemigo")))
				.then(Commands.literal("neutral").executes(c -> poner(c.getSource().getPlayerOrException(), 0, 0, false, false, "neutral"))));
	}
}
