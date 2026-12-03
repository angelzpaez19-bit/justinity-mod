package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.Commands;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

import net.mcreator.justinity.network.JustinityModVariables;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.text.Normalizer;

/**
 * Memoria de Justinity: recuerda lo que hace el jugador (golpes, regalos, cama rota,
 * mobs importantes que mata). Se guarda en el mundo (justinity_memoria.json) y se
 * resume en texto para el modelo de lenguaje.
 */
@EventBusSubscriber
public class JustinityMemoria {
	private static final Logger LOG = LogUtils.getLogger();
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int MAX_EVENTOS = 50; // lo que se guarda
	private static final int EVENTOS_EN_PROMPT = 10; // lo que se le cuenta al modelo

	// mobs que a Justinity le importan -> como los nombra
	private static final Map<String, String> MOBS = Map.of("villager", "aldeanos", "wolf", "lobos", "slime", "slimes", "bat", "murcielagos", "iron_golem", "golems de hierro");
	private static final Map<String, String> MOB_UNO = Map.of("villager", "un aldeano", "wolf", "un lobo", "slime", "un slime", "bat", "un murcielago", "iron_golem", "un golem de hierro");
	private static final Map<String, String> REGALOS = Map.of("golden_apple", "manzana dorada", "diamond", "diamante", "bread", "pan");
	private static final Map<String, String> REGALO_UNO = Map.of("golden_apple", "una manzana dorada", "diamond", "un diamante", "bread", "un pan");

	private static final String[] P_DISCULPA = {"perdon", "perdón", "disculp", "discúlp", "lo siento", "mi culpa"};
	private static final String[] P_INSULTO = {"idiota", "estupid", "estúpid", "imbecil", "imbécil", "pendejo", "maldito", "te odio", "basura", "asqueroso"};
	private static final String[] P_HOSTIL = {"callate", "cállate", "vete", "inutil", "inútil", "tonto", "feo", "largate", "lárgate", "aburres"};
	private static final String[] P_AMISTOSO = {"hola", "gracias", "amigo", "buenos dias", "buenos días", "buenas", "te quiero", "eres genial", "buen trabajo", "bien hecho", "me caes bien"};

	// cambios de animo base que ya aplican los procedimientos de MCreator
	private static final Map<String, Double> BASE_MOB = Map.of("villager", -4.0, "wolf", -3.0, "slime", -2.0, "bat", -2.0);
	private static final Map<String, Double> BASE_REGALO = Map.of("golden_apple", 3.0, "diamond", 2.0, "bread", 1.0);
	private static final long VENTANA_TICKS = 6000L; // 5 minutos de juego

	// ---- ordenes por chat: seguir / quedarse ----
	private static final Pattern P_QUEDAR = Pattern.compile("\\b(quedate|quieto|detente|espera|alto|no me sigas|deja de seguirme|ya no me sigas|aqui te quedas)\\b");
	private static final Pattern P_SEGUIR = Pattern.compile("\\b(sigueme|sigame|acompaname|me acompanas|ven conmigo|vente conmigo|ven|vamonos)\\b");
	private static final Set<UUID> SIGUIENDO = ConcurrentHashMap.newKeySet();
	// lo que Justinity decidio en el ultimo mensaje: {contexto para el modelo, frase fija si no hay modelo}
	private static final Map<UUID, String[]> ACCION = new ConcurrentHashMap<>();

	private static Map<String, Memoria> todos = new LinkedHashMap<>();
	private static Path archivo = null;

	static class Memoria {
		int golpes = 0;
		int camaRota = 0;
		int insultos = 0;
		int hostiles = 0;
		int disculpas = 0;
		int amables = 0;
		Map<String, Integer> hechos = new LinkedHashMap<>(); // cosas buenas o malas que hace el jugador (contadores)
		// perfil aprendido (medias moviles) y confianza
		double agresividad = 0.5;
		double amabilidad = 0.5;
		double credibilidad = 1.0; // cuanto vale su perdon
		long ultimaDisculpa = -1000000L;
		long ultimaOfensa = -1000000L;
		long ultimoGolpePerfil = -1000000L;
		Map<String, Integer> regalos = new LinkedHashMap<>();
		Map<String, Integer> mobs = new LinkedHashMap<>();
		List<String> eventos = new ArrayList<>();
	}

	// ---- carga y guardado (por mundo) ----
	@SubscribeEvent
	public static void alIniciar(ServerStartedEvent event) {
		todos = new LinkedHashMap<>();
		archivo = event.getServer().getWorldPath(LevelResource.ROOT).resolve("justinity_memoria.json");
		try {
			if (Files.exists(archivo)) {
				Map<String, Memoria> leido = GSON.fromJson(Files.readString(archivo, StandardCharsets.UTF_8), new TypeToken<LinkedHashMap<String, Memoria>>() {
				}.getType());
				if (leido != null)
					todos = leido;
			}
		} catch (Exception e) {
			LOG.warn("[JustinityMemoria] No se pudo leer la memoria: {}", String.valueOf(e));
		}
		LOG.info("[JustinityMemoria] Memoria cargada ({} jugadores). Archivo: {}", todos.size(), archivo);
	}

	@SubscribeEvent
	public static void alCerrar(ServerStoppedEvent event) {
		guardar();
		todos = new LinkedHashMap<>();
		archivo = null;
	}

	private static void guardar() {
		if (archivo == null)
			return;
		try {
			Files.writeString(archivo, GSON.toJson(todos), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOG.warn("[JustinityMemoria] No se pudo guardar la memoria: {}", String.valueOf(e));
		}
	}

	private static Memoria de(UUID id) {
		return todos.computeIfAbsent(id.toString(), k -> new Memoria());
	}

	private static void anotar(ServerPlayer p, Memoria m, String texto) {
		long dia = p.level().getGameTime() / 24000L;
		m.eventos.add("dia " + dia + ": " + texto);
		while (m.eventos.size() > MAX_EVENTOS)
			m.eventos.remove(0);
		guardar();
	}

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	// ---- lo que Justinity percibe ----
	@SubscribeEvent
	public static void alMatar(LivingDeathEvent event) {
		if (!(event.getSource().getEntity() instanceof ServerPlayer p) || event.getEntity() == p)
			return;
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType());
		if (k == null)
			return;
		Memoria m = de(p.getUUID());
		m.mobs.merge(k.getPath(), 1, Integer::sum);
		if (MOB_UNO.containsKey(k.getPath())) {
			anotar(p, m, "mato a " + MOB_UNO.get(k.getPath()));
			ofensa(p, m, BASE_MOB.getOrDefault(k.getPath(), 0.0));
		} else
			guardar();
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void alGolpear(LivingIncomingDamageEvent event) {
		if (!esJustinity(event.getEntity()) || !(event.getSource().getEntity() instanceof ServerPlayer p))
			return;
		Memoria m = de(p.getUUID());
		m.golpes++;
		long ahora = p.level().getGameTime();
		if (ahora - m.ultimoGolpePerfil > 100) { // un golpe cada 5 s cuenta para el perfil
			m.ultimoGolpePerfil = ahora;
			ofensa(p, m, 0.0);
		}
		if (m.golpes == 1 || m.golpes % 5 == 0)
			anotar(p, m, "me golpeo (" + m.golpes + " golpes en total)");
		else
			guardar();
	}

	@SubscribeEvent
	public static void alRomperBloque(BlockEvent.BreakEvent event) {
		if (!(event.getPlayer() instanceof ServerPlayer p))
			return;
		ResourceLocation k = BuiltInRegistries.BLOCK.getKey(event.getState().getBlock());
		if (k == null || !k.getNamespace().equals("justinity") || !k.getPath().contains("cama"))
			return;
		Memoria m = de(p.getUUID());
		m.camaRota++;
		anotar(p, m, "rompio mi cama");
		ofensa(p, m, 0.0);
	}

	private static boolean contiene(String texto, String[] palabras) {
		for (String p : palabras)
			if (texto.contains(p))
				return true;
		return false;
	}

	/** Se llama desde JustinityIA con cada mensaje del jugador (hilo del servidor). */
	public static void registrarChat(ServerPlayer p, String texto) {
		String t = texto.toLowerCase();
		String cita = texto.length() > 40 ? texto.substring(0, 40) + "..." : texto;
		Memoria m = de(p.getUUID());
		long ahora = p.level().getGameTime();
		procesarOrden(p, m, Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}", ""));
		if (contiene(t, P_DISCULPA)) {
			m.disculpas++;
			anotar(p, m, "me pidio perdon: " + cita);
			double f = Mth.clamp(factorGesto(m) * m.credibilidad, 0.25, 1.5);
			m.ultimaDisculpa = ahora;
			ajustar(p, "perdon", 3.0, f);
		} else if (contiene(t, P_INSULTO)) {
			m.insultos++;
			anotar(p, m, "me insulto: " + cita);
			ofensa(p, m, -3.0);
		} else if (contiene(t, P_HOSTIL)) {
			m.hostiles++;
			anotar(p, m, "me hablo con hostilidad: " + cita);
			ofensa(p, m, -2.0);
		} else if (contiene(t, P_AMISTOSO)) {
			m.amables++;
			double f = factorGesto(m);
			actualizarPerfil(m, false);
			m.credibilidad = Math.min(1.0, m.credibilidad + 0.05);
			ajustar(p, "amable", 1.0, f);
			guardar();
		}
	}

	// ---- seguir al jugador ----
	public static void ponerAccion(UUID id, String contexto, String respaldo) {
		ACCION.put(id, new String[]{contexto, respaldo});
	}

	public static void recordar(ServerPlayer p, String texto) {
		anotar(p, de(p.getUUID()), texto);
	}

	public static boolean estaSiguiendo(UUID id) {
		return SIGUIENDO.contains(id);
	}

	public static void empezarASeguir(UUID id) {
		SIGUIENDO.add(id);
	}

	private static String razonRechazo(Memoria m, JustinityModVariables.PlayerVariables v) {
		if (v.justinity_enemigo_fijo)
			return "ya lo consideras tu enemigo";
		if (v.justinity_animo <= -3)
			return "estas molesto con el";
		if (!v.justinity_aliado_fijo && m.agresividad - m.amabilidad > 0.4 && v.justinity_animo < 3)
			return "no confias en alguien que suele tratarte mal";
		return null;
	}

	private static void procesarOrden(ServerPlayer p, Memoria m, String t) {
		UUID id = p.getUUID();
		if (JustinityTrabajo.orden(p, t))
			return;
		if (JustinityAliado.pedirRegalo(p, t))
			return;
		if (P_QUEDAR.matcher(t).find()) {
			JustinityTrabajo.parar(id);
			if (SIGUIENDO.remove(id)) {
				ACCION.put(id, new String[]{"El jugador te pidio que dejes de seguirlo; te quedas donde estas.", "Aqui me quedo."});
				Mob j = buscar(p);
				if (j != null)
					j.getNavigation().stop();
				anotar(p, m, "me pidio que dejara de seguirlo y me quede quieto");
			} else
				ACCION.put(id, new String[]{"El jugador te pidio que te quedes quieto, pero no lo estabas siguiendo.", "Ya estaba quieto."});
		} else if (P_SEGUIR.matcher(t).find()) {
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			String razon = razonRechazo(m, v);
			if (razon != null) {
				SIGUIENDO.remove(id);
				ACCION.put(id, new String[]{"El jugador te pidio que lo sigas y te NEGASTE porque " + razon + ".", "No quiero seguirte."});
				anotar(p, m, "me pidio que lo siguiera y me negue");
			} else {
				SIGUIENDO.add(id);
				JustinityTrabajo.parar(id);
				ACCION.put(id, new String[]{"El jugador te pidio que lo sigas y ACEPTASTE: a partir de ahora lo sigues a donde vaya.", "Esta bien, te sigo."});
				anotar(p, m, "me pidio que lo siguiera y acepte");
			}
		}
	}

	/** Lo que Justinity decidio con el ultimo mensaje (null si no hubo orden). Se consume una sola vez. */
	public static String[] consumirAccion(ServerPlayer p) {
		return ACCION.remove(p.getUUID());
	}

	private static Mob buscar(ServerPlayer p) {
		List<Mob> l = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(100), e -> esJustinity(e));
		return l.isEmpty() ? null : l.get(0);
	}

	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		if (SIGUIENDO.isEmpty() || event.getServer().getTickCount() % 10 != 0)
			return;
		for (UUID id : SIGUIENDO) {
			ServerPlayer p = event.getServer().getPlayerList().getPlayer(id);
			if (p == null)
				continue;
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			if (v.justinity_enemigo_fijo || v.justinity_animo < -4) { // se harta de seguirte
				SIGUIENDO.remove(id);
				JustinityIA.decirDirecto(p, "Hasta aqui te sigo.");
				anotar(p, de(id), "deje de seguirlo porque ya no queria");
				continue;
			}
			Mob j = buscar(p);
			if (j == null || JustinityAliado.enCombate(id) || JustinityTrabajo.ocupado(id)) // si esta peleando, no lo mandamos hacia ti
				continue;
			double d = j.distanceTo(p);
			if (d > 32) {
				j.moveTo(p.getX() + 1.5, p.getY(), p.getZ() + 1.5, j.getYRot(), j.getXRot());
				j.getNavigation().stop();
			} else if (d > 3.5)
				j.getNavigation().moveTo(p, 1.1);
			else
				j.getNavigation().stop();
			j.getLookControl().setLookAt(p, 30.0F, 30.0F);
		}
	}

	// ---- aprendizaje: perfil del jugador y confianza ----
	// Medias moviles: cada gesto o agravio mueve un poco el perfil (alfa 0.15).
	private static void actualizarPerfil(Memoria m, boolean hostil) {
		final double alfa = 0.15;
		if (hostil) {
			m.agresividad += alfa * (1.0 - m.agresividad);
			m.amabilidad -= alfa * m.amabilidad;
		} else {
			m.amabilidad += alfa * (1.0 - m.amabilidad);
			m.agresividad -= alfa * m.agresividad;
		}
	}

	// A quien suele agredir, un agravio le duele mas (rencor); a quien suele ser amable, menos.
	private static double factorOfensa(Memoria m) {
		return Mth.clamp(1.0 + (m.agresividad - m.amabilidad) * 0.5, 0.5, 1.5);
	}

	// Al reves: los gestos de quien suele ser amable se sienten sinceros; los de quien agrede, sospechosos.
	private static double factorGesto(Memoria m) {
		return Mth.clamp(1.0 - (m.agresividad - m.amabilidad) * 0.5, 0.5, 1.5);
	}

	// Actualiza perfil y confianza por un agravio y devuelve el factor de ofensa que corresponde.
	private static double perfilOfensa(ServerPlayer p, Memoria m) {
		double f = factorOfensa(m);
		actualizarPerfil(m, true);
		long ahora = p.level().getGameTime();
		if (ahora - m.ultimaDisculpa < VENTANA_TICKS) { // rompio la promesa de su disculpa
			m.credibilidad = Math.max(0.3, m.credibilidad * 0.6);
			m.ultimaDisculpa = -1000000L;
			anotar(p, m, "volvio a ofenderme poco despues de pedir perdon");
		}
		m.ultimaOfensa = ahora;
		return f;
	}

	// Para cambios de animo que ya aplica un procedimiento de MCreator: solo se suma la diferencia aprendida.
	private static void ofensa(ServerPlayer p, Memoria m, double base) {
		double f = perfilOfensa(p, m);
		if (base != 0.0)
			ajustar(p, "ofensa", base, f);
		guardar();
	}

	// ---- API para JustinityAfecto: aqui Java aplica el cambio completo (con el aprendizaje) ----
	private static void aplicarGesto(ServerPlayer p, double x) {
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		v.justinity_ultimo_gesto = p.level().getDayTime();
		if (v.justinity_animo < 6)
			v.justinity_animo = Mth.clamp(v.justinity_animo + x, -10, 6);
		else
			v.justinity_animo = Mth.clamp(v.justinity_animo + 0.25, -10, 10);
		v.markSyncDirty();
	}

	private static void aplicarAgravio(ServerPlayer p, double a) {
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		v.justinity_ultimo_agravio = p.level().getDayTime();
		if (v.justinity_animo > -6)
			v.justinity_animo = Mth.clamp(v.justinity_animo - a, -6, 10);
		else
			v.justinity_animo = Mth.clamp(v.justinity_animo - 0.25, -10, 10);
		v.markSyncDirty();
	}

	/** Un gesto amable. base > 0. Si es regalo y llega justo despues de una ofensa, vale la mitad. recuerdo puede ser null. */
	public static void gestoAmable(ServerPlayer p, double base, String recuerdo, boolean esRegalo) {
		Memoria m = de(p.getUUID());
		boolean interesado = esRegalo && p.level().getGameTime() - m.ultimaOfensa < VENTANA_TICKS;
		double f = Mth.clamp(factorGesto(m) * (interesado ? 0.5 : 1.0), 0.25, 1.5);
		if (!interesado) {
			actualizarPerfil(m, false);
			m.credibilidad = Math.min(1.0, m.credibilidad + 0.05);
		}
		aplicarGesto(p, base * f);
		if (recuerdo != null)
			anotar(p, m, interesado ? recuerdo + " justo despues de ofenderme (parece interesado)" : recuerdo);
		else
			guardar();
	}

	/** Un agravio. base > 0 (cuanto baja el animo). recuerdo puede ser null. */
	public static void agravio(ServerPlayer p, double base, String recuerdo) {
		Memoria m = de(p.getUUID());
		double f = perfilOfensa(p, m);
		aplicarAgravio(p, base * f);
		if (recuerdo != null)
			anotar(p, m, recuerdo);
		else
			guardar();
	}

	/** Cuenta una cosa que hizo el jugador (ej. "cosecho cultivos") para que Justinity la recuerde en total. */
	public static void contar(ServerPlayer p, String clave) {
		Memoria m = de(p.getUUID());
		m.hechos.merge(clave, 1, Integer::sum);
		guardar();
	}

	public static void registrarRegalo(ServerPlayer p, String nombre) {
		de(p.getUUID()).regalos.merge(nombre, 1, Integer::sum);
	}

	// El procedimiento de MCreator ya aplico el cambio base; aqui solo se agrega la diferencia aprendida.
	// Se hace un instante despues (tick siguiente) para que el cambio base ya este aplicado.
	private static void ajustar(ServerPlayer p, String que, double base, double factor) {
		if (p.getServer() == null)
			return;
		p.getServer().execute(() -> {
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			double antes = v.justinity_animo;
			// Si el animo ya esta mas alla de +-6 en la misma direccion, MCreator solo mueve +-0.25: se escala ese paso.
			boolean zonaLenta = (base < 0 && antes < -6) || (base > 0 && antes > 6);
			double b = zonaLenta ? Math.signum(base) * 0.25 : base;
			double extra = b * (factor - 1.0);
			if (Math.abs(extra) < 0.005)
				return;
			double minimo = (base < 0 && !zonaLenta) ? -6 : -10;
			double maximo = (base > 0 && !zonaLenta) ? 6 : 10;
			v.justinity_animo = Mth.clamp(antes + extra, minimo, maximo);
			v.markSyncDirty();
			LOG.info("[JustinityAprendizaje] {}: base {} x factor {} -> ajuste {} (animo {} -> {})", que, b, String.format("%.2f", factor), String.format("%.2f", extra), antes, v.justinity_animo);
		});
	}

	@SubscribeEvent
	public static void alRegistrarComandos(RegisterCommandsEvent event) {
		event.getDispatcher().register(Commands.literal("perfiljustinity").executes(ctx -> {
			ServerPlayer p = ctx.getSource().getPlayerOrException();
			Memoria m = de(p.getUUID());
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			String t = String.format("Justinity -> animo %.2f, afinidad %.2f | amabilidad %.2f, agresividad %.2f, credibilidad del perdon %.2f | factor ofensa %.2f, factor gesto %.2f", v.justinity_animo,
					v.justinity_afinidad, m.amabilidad, m.agresividad, m.credibilidad, factorOfensa(m), factorGesto(m));
			ctx.getSource().sendSuccess(() -> Component.literal(t), false);
			return 1;
		}).then(Commands.literal("reiniciar").executes(ctx -> {
			// para pruebas: borra la memoria y deja a Justinity como al principio
			ServerPlayer p = ctx.getSource().getPlayerOrException();
			todos.put(p.getUUID().toString(), new Memoria());
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			v.justinity_animo = 0;
			v.justinity_afinidad = 0;
			v.justinity_aliado_fijo = false;
			v.justinity_enemigo_fijo = false;
			v.justinity_ultimo_agravio = 0;
			v.justinity_ultimo_gesto = 0;
			v.markSyncDirty();
			JustinityIA.olvidarConversacion(p.getUUID());
			guardar();
			ctx.getSource().sendSuccess(() -> Component.literal("Justinity reiniciado: memoria, perfil, animo y afinidad en cero."), false);
			return 1;
		})));
	}

	// ---- texto para el modelo ----
	public static String resumen(ServerPlayer p) {
		Memoria m = todos.get(p.getUUID().toString());
		if (m == null || m.eventos.isEmpty() && m.golpes == 0 && m.camaRota == 0 && m.regalos.isEmpty() && m.hechos.isEmpty() && m.insultos + m.hostiles + m.disculpas + m.amables == 0)
			return "Todavia no ha pasado nada importante entre ustedes.";
		StringBuilder sb = new StringBuilder();
		long hoy = p.level().getGameTime() / 24000L;
		sb.append("Hoy es el dia ").append(hoy).append(" del mundo. Desde tu punto de vista, el jugador hizo esto: ");
		List<String> t = new ArrayList<>();
		if (m.golpes > 0)
			t.add("me golpeo " + m.golpes + " veces");
		if (m.camaRota > 0)
			t.add("rompio mi cama " + m.camaRota + " veces");
		if (m.insultos > 0)
			t.add("me insulto " + m.insultos + " veces");
		if (m.hostiles > 0)
			t.add("me hablo con hostilidad " + m.hostiles + " veces");
		if (m.disculpas > 0)
			t.add("me pidio perdon " + m.disculpas + " veces");
		if (m.amables > 0)
			t.add("me hablo con amabilidad " + m.amables + " veces");
		for (Map.Entry<String, Integer> r : m.regalos.entrySet())
			t.add("me regalo " + r.getValue() + " x " + REGALOS.getOrDefault(r.getKey(), r.getKey()));
		for (Map.Entry<String, Integer> h : m.hechos.entrySet())
			t.add(h.getKey() + " " + h.getValue() + " veces");
		for (Map.Entry<String, String> mob : MOBS.entrySet())
			if (m.mobs.getOrDefault(mob.getKey(), 0) > 0)
				t.add("mato " + m.mobs.get(mob.getKey()) + " " + mob.getValue());
		sb.append(t.isEmpty() ? "nada relevante" : String.join(", ", t)).append(". ");
		int desde = Math.max(0, m.eventos.size() - EVENTOS_EN_PROMPT);
		if (!m.eventos.isEmpty())
			sb.append("Lo ultimo que paso (del mas viejo al mas nuevo): ").append(String.join("; ", m.eventos.subList(desde, m.eventos.size()))).append(".");
		double dif = m.amabilidad - m.agresividad;
		sb.append(" Lo que has aprendido de ").append(p.getGameProfile().getName()).append(": ");
		sb.append(dif > 0.25 ? "suele tratarte bien" : dif < -0.25 ? "suele tratarte mal" : "su trato contigo es mixto").append("; ");
		sb.append(m.credibilidad < 0.5 ? "sus disculpas ya valen poco porque vuelve a ofenderte" : m.credibilidad < 0.85 ? "sus disculpas valen algo menos que antes" : "sus disculpas todavia te parecen sinceras").append(".");
		return sb.toString();
	}
}
