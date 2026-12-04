package net.mcreator.justinity;

import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.Commands;

import net.mcreator.justinity.network.JustinityModVariables;

/**
 * Comandos de pruebas:
 * /estadojustinity aliado | enemigo | neutral  (cambia su relacion contigo al instante)
 * /estadojustinity voz       (dice una frase en voz alta para probar la voz)
 * /estadojustinity charla    (habla por su cuenta ahora mismo, sin esperar el turno)
 * /estadojustinity quitar    (lo quita del mundo para comprobar que reaparece a los 5 segundos)
 */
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

	private static int voz(ServerPlayer p) {
		JustinityIA.decirDirecto(p, "Hola. Ya tengo voz, y esta es la que vas a escuchar de ahora en adelante.");
		return 1;
	}

	private static int charla(ServerPlayer p) {
		if (!JustinityCharla.forzar(p))
			p.sendSystemMessage(Component.literal("Justinity no esta cerca (a menos de 24 bloques)."));
		return 1;
	}

	private static int quitar(ServerPlayer p) {
		if (JustinityAparicion.quitarParaPrueba(p))
			p.sendSystemMessage(Component.literal("Justinity se fue. Debe reaparecer en unos 5 segundos."));
		else
			p.sendSystemMessage(Component.literal("No encontre a Justinity cerca."));
		return 1;
	}

	@SubscribeEvent
	public static void alRegistrarComandos(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("estadojustinity")
				.then(Commands.literal("aliado").executes(c -> poner(c.getSource().getPlayerOrException(), 8, 5, true, false, "aliado")))
				.then(Commands.literal("enemigo").executes(c -> poner(c.getSource().getPlayerOrException(), -8, -5, false, true, "enemigo")))
				.then(Commands.literal("neutral").executes(c -> poner(c.getSource().getPlayerOrException(), 0, 0, false, false, "neutral")))
				.then(Commands.literal("voz").executes(c -> voz(c.getSource().getPlayerOrException())))
				.then(Commands.literal("charla").executes(c -> charla(c.getSource().getPlayerOrException())))
				.then(Commands.literal("quitar").executes(c -> quitar(c.getSource().getPlayerOrException()))));
	}
}
