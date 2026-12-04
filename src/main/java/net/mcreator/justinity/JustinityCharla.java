package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

import net.mcreator.justinity.network.JustinityModVariables;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Justinity habla de vez en cuando por su cuenta, usando el modelo de lenguaje (sin que le escriban ni pase nada).
 * Solo si esta cerca, no esta peleando, el jugador no acaba de hablar con el y no esta durmiendo.
 * La frecuencia se cambia en justinity.properties (charla_minutos; 0 = nunca).
 */
@EventBusSubscriber
public class JustinityCharla {
	private static final Map<UUID, Long> PROXIMA = new ConcurrentHashMap<>();
	private static final double RADIO = 24.0;
	private static final long SILENCIO_MIN_MS = 45_000L; // desde que hablo por ultima vez
	private static final long REINTENTO_MS = 30_000L; // si no era buen momento

	private static final String[] TEMAS_NEUTRO = {"comenta algo de lo que ves alrededor o del momento del dia", "hazle una pregunta corta y curiosa al jugador, sobre el o sobre este mundo",
			"di algo que te da curiosidad o te intriga de este lugar", "suelta una queja pequena o una mania tuya", "comenta algo del clima o de lo que el jugador lleva en la mano"};
	private static final String[] TEMAS_ALIADO = {"comenta algo calido o bromista sobre andar con el jugador", "hazle una pregunta corta sobre lo que piensa hacer ahora",
			"comenta algo de lo que ves alrededor o del momento del dia", "bromea con algo que lleva el jugador en la mano o con lo que han hecho juntos", "di algo sobre lo tranquilo (o no) que esta todo"};
	private static final String[] TEMAS_ENEMIGO = {"lanza una indirecta con rencor, sin groserias fuertes", "recuerdale con frialdad que no has olvidado lo que hizo",
			"amenaza con calma, como quien tiene paciencia", "comenta con amargura lo que ves alrededor"};

	private static final String[] RESPALDO_NEUTRO = {"Mm. Aqui estamos.", "Hace rato que no hablamos.", "Raro, este lugar.", "..."};
	private static final String[] RESPALDO_ALIADO = {"Se esta bien aqui contigo.", "Oye, hoy esta tranquilo.", "Me gusta andar contigo.", "Si ves algo raro, avisa."};
	private static final String[] RESPALDO_ENEMIGO = {"Sigo aqui. No lo olvides.", "Cuidate la espalda.", "No me caes bien, y lo sabes.", "Todo llega."};

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	private static Mob buscar(ServerPlayer p) {
		List<Mob> l = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(RADIO), e -> esJustinity(e) && e.isAlive());
		return l.isEmpty() ? null : l.get(0);
	}

	private static long intervalo(double minutos, boolean enemigo) {
		double factor = 0.7 + ThreadLocalRandom.current().nextDouble() * 0.7; // entre 0.7x y 1.4x
		if (enemigo)
			factor *= 1.6;
		return (long) (minutos * 60_000.0 * factor);
	}

	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		if (event.getServer().getTickCount() % 100 != 0)
			return;
		double minutos = JustinityIA.charlaMinutos();
		if (minutos <= 0)
			return;
		long ahora = System.currentTimeMillis();
		for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
			UUID id = p.getUUID();
			Long proxima = PROXIMA.get(id);
			boolean enemigo = p.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_enemigo_fijo;
			if (proxima == null) {
				PROXIMA.put(id, ahora + intervalo(minutos, enemigo));
				continue;
			}
			if (ahora < proxima)
				continue;
			if (!buenMomento(p)) {
				PROXIMA.put(id, ahora + REINTENTO_MS);
				continue;
			}
			hablar(p);
			PROXIMA.put(id, ahora + intervalo(minutos, enemigo));
		}
	}

	@SubscribeEvent
	public static void alParar(ServerStoppedEvent event) {
		PROXIMA.clear();
	}

	private static boolean buenMomento(ServerPlayer p) {
		if (!p.isAlive() || p.isSpectator() || p.isSleeping())
			return false;
		if (JustinityIA.ocupado(p.getUUID()) || JustinityIA.msDesdeHablar(p.getUUID()) < SILENCIO_MIN_MS)
			return false;
		Mob j = buscar(p);
		return j != null && j.getTarget() == null;
	}

	/** Lo usa el comando de pruebas: habla ya, sin esperar el turno. */
	public static boolean forzar(ServerPlayer p) {
		if (buscar(p) == null)
			return false;
		hablar(p);
		return true;
	}

	private static String momento(ServerLevel nivel) {
		long t = nivel.getDayTime() % 24000L;
		if (t < 6000)
			return "es por la manana";
		if (t < 12000)
			return "es de dia, ya avanzada la jornada";
		if (t < 13800)
			return "esta atardeciendo";
		if (t < 22200)
			return "es de noche";
		return "esta amaneciendo";
	}

	private static void hablar(ServerPlayer p) {
		ServerLevel nivel = p.serverLevel();
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		StringBuilder ctx = new StringBuilder("Ahora " + momento(nivel));
		if (nivel.isThundering())
			ctx.append(", hay tormenta");
		else if (nivel.isRaining())
			ctx.append(", esta lloviendo");
		String bioma = nivel.getBiome(p.blockPosition()).unwrapKey().map(k -> k.location().getPath().replace('_', ' ')).orElse("");
		if (!bioma.isEmpty())
			ctx.append(", estan en un bioma de tipo '").append(bioma).append("'");
		ctx.append(". ");
		if (p.getHealth() <= 8.0F)
			ctx.append("El jugador esta herido. ");
		ItemStack mano = p.getMainHandItem();
		if (!mano.isEmpty())
			ctx.append("El jugador lleva en la mano: ").append(mano.getHoverName().getString()).append(". ");

		String[] temas = v.justinity_enemigo_fijo ? TEMAS_ENEMIGO : v.justinity_aliado_fijo ? TEMAS_ALIADO : TEMAS_NEUTRO;
		String[] respaldo = v.justinity_enemigo_fijo ? RESPALDO_ENEMIGO : v.justinity_aliado_fijo ? RESPALDO_ALIADO : RESPALDO_NEUTRO;
		ThreadLocalRandom r = ThreadLocalRandom.current();
		String situacion = "Nadie te hablo ni paso nada especial: tu decides decir algo por tu cuenta. " + ctx + "Esta vez: " + temas[r.nextInt(temas.length)]
				+ ". Dilo corto y natural, sin saludar, y no inventes cosas que no sabes.";
		JustinityIA.espontanea(p, situacion, respaldo[r.nextInt(respaldo.length)]);
	}
}
