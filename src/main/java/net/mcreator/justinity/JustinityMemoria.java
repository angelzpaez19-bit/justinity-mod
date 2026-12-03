package net.mcreator.justinity;

import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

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
import java.util.UUID;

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

	private static Map<String, Memoria> todos = new LinkedHashMap<>();
	private static Path archivo = null;

	static class Memoria {
		int golpes = 0;
		int camaRota = 0;
		int insultos = 0;
		int hostiles = 0;
		int disculpas = 0;
		int amables = 0;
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
		if (MOB_UNO.containsKey(k.getPath()))
			anotar(p, m, "mato a " + MOB_UNO.get(k.getPath()));
		else
			guardar();
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void alGolpear(LivingIncomingDamageEvent event) {
		if (!esJustinity(event.getEntity()) || !(event.getSource().getEntity() instanceof ServerPlayer p))
			return;
		Memoria m = de(p.getUUID());
		m.golpes++;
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
	}

	@SubscribeEvent
	public static void alInteractuar(PlayerInteractEvent.EntityInteract event) {
		if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND)
			return;
		if (!(event.getEntity() instanceof ServerPlayer p) || !esJustinity(event.getTarget()))
			return;
		ResourceLocation k = BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem());
		if (k == null || !REGALOS.containsKey(k.getPath()))
			return;
		Memoria m = de(p.getUUID());
		m.regalos.merge(k.getPath(), 1, Integer::sum);
		anotar(p, m, "me regalo " + REGALO_UNO.get(k.getPath()));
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
		if (contiene(t, P_DISCULPA)) {
			m.disculpas++;
			anotar(p, m, "me pidio perdon: " + cita);
		} else if (contiene(t, P_INSULTO)) {
			m.insultos++;
			anotar(p, m, "me insulto: " + cita);
		} else if (contiene(t, P_HOSTIL)) {
			m.hostiles++;
			anotar(p, m, "me hablo con hostilidad: " + cita);
		} else if (contiene(t, P_AMISTOSO)) {
			m.amables++;
			guardar();
		}
	}

	// ---- texto para el modelo ----
	public static String resumen(ServerPlayer p) {
		Memoria m = todos.get(p.getUUID().toString());
		if (m == null || m.eventos.isEmpty() && m.golpes == 0 && m.camaRota == 0 && m.regalos.isEmpty() && m.insultos + m.hostiles + m.disculpas + m.amables == 0)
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
			t.add("me regalo " + r.getValue() + " x " + REGALOS.get(r.getKey()));
		for (Map.Entry<String, String> mob : MOBS.entrySet())
			if (m.mobs.getOrDefault(mob.getKey(), 0) > 0)
				t.add("mato " + m.mobs.get(mob.getKey()) + " " + mob.getValue());
		sb.append(t.isEmpty() ? "nada relevante" : String.join(", ", t)).append(". ");
		int desde = Math.max(0, m.eventos.size() - EVENTOS_EN_PROMPT);
		if (!m.eventos.isEmpty())
			sb.append("Lo ultimo que paso (del mas viejo al mas nuevo): ").append(String.join("; ", m.eventos.subList(desde, m.eventos.size()))).append(".");
		return sb.toString();
	}
}
