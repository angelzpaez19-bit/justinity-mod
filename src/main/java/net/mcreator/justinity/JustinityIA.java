package net.mcreator.justinity;

import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import net.mcreator.justinity.network.JustinityModVariables;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Justinity responde en el chat usando un modelo de lenguaje (Groq).
 * El estado (animo, afinidad, aliado/enemigo) y la memoria de la conversacion
 * se mandan como contexto en cada mensaje. Si no hay clave o falla la red,
 * responde con frases propias segun su animo.
 */
@EventBusSubscriber
public class JustinityIA {
	private static final String ARCHIVO_CONFIG = "justinity.properties";
	private static final String URL_API = "https://api.groq.com/openai/v1/chat/completions";
	private static final int MAX_HISTORIAL = 8; // mensajes (jugador + Justinity) que recuerda por jugador
	private static final long ESPERA_MS = 2000; // minimo entre respuestas por jugador

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private static final Map<UUID, Deque<String[]>> HISTORIAL = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> ULTIMA_RESPUESTA = new ConcurrentHashMap<>();
	private static final Set<UUID> PENDIENTES = ConcurrentHashMap.newKeySet();

	private static String claveApi = "";
	private static String modelo = "llama-3.3-70b-versatile";
	private static boolean configCargada = false;

	@SubscribeEvent
	public static void onChat(ServerChatEvent event) {
		ServerPlayer jugador = event.getPlayer();
		String texto = event.getRawText();
		if (jugador == null || texto == null || texto.isBlank())
			return;
		cargarConfig();

		UUID id = jugador.getUUID();
		long ahora = System.currentTimeMillis();
		if (PENDIENTES.contains(id) || ahora - ULTIMA_RESPUESTA.getOrDefault(id, 0L) < ESPERA_MS)
			return;
		PENDIENTES.add(id);
		ULTIMA_RESPUESTA.put(id, ahora);

		// Se lee el estado en el hilo del servidor antes de salir a internet.
		JustinityModVariables.PlayerVariables v = jugador.getData(JustinityModVariables.PLAYER_VARIABLES);
		double animo = v.justinity_animo;
		double afinidad = v.justinity_afinidad;
		boolean aliado = v.justinity_aliado_fijo;
		boolean enemigo = v.justinity_enemigo_fijo;
		String nombre = jugador.getGameProfile().getName();

		if (claveApi.isBlank()) {
			responder(jugador, frasePropia(animo, enemigo, aliado), texto);
			return;
		}

		String sistema = construirSistema(nombre, animo, afinidad, aliado, enemigo);
		JsonArray mensajes = new JsonArray();
		mensajes.add(mensaje("system", sistema));
		synchronized (historialDe(id)) {
			for (String[] m : historialDe(id))
				mensajes.add(mensaje(m[0], m[1]));
		}
		mensajes.add(mensaje("user", texto));

		JsonObject cuerpo = new JsonObject();
		cuerpo.addProperty("model", modelo);
		cuerpo.add("messages", mensajes);
		cuerpo.addProperty("max_tokens", 120);
		cuerpo.addProperty("temperature", 0.8);

		HttpRequest peticion = HttpRequest.newBuilder(URI.create(URL_API)).timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json")
				.header("Authorization", "Bearer " + claveApi).POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8)).build();

		HTTP.sendAsync(peticion, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).thenAccept(resp -> {
			String respuesta = null;
			if (resp.statusCode() == 200) {
				try {
					respuesta = JsonParser.parseString(resp.body()).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message")
							.get("content").getAsString().trim();
				} catch (Exception ignorado) {
				}
			}
			if (respuesta == null || respuesta.isBlank())
				respuesta = frasePropia(animo, enemigo, aliado);
			enviar(jugador, limpiar(respuesta), texto);
		}).exceptionally(error -> {
			enviar(jugador, frasePropia(animo, enemigo, aliado), texto);
			return null;
		});
	}

	// ---- contexto que recibe el modelo ----
	private static String construirSistema(String nombre, double animo, double afinidad, boolean aliado, boolean enemigo) {
		String relacion = aliado ? "es tu aliado para siempre" : enemigo ? "es tu enemigo y ya no hay vuelta atras" : "todavia no sabes si es amigo o enemigo";
		String tono;
		if (animo >= 6)
			tono = "Estas muy contento y agradecido con el jugador.";
		else if (animo >= 2)
			tono = "Estas de buen humor y amable.";
		else if (animo > -2)
			tono = "Estas neutral, un poco reservado.";
		else if (animo > -6)
			tono = "Estas molesto y seco con el jugador.";
		else
			tono = "Estas furioso y resentido con el jugador.";
		return "Eres Justinity, una criatura de Minecraft que aparecio junto al jugador al inicio del mundo y le dio su cama. Hablas en espanol, en primera persona, "
				+ "como un personaje del juego. Respondes en 1 o 2 frases cortas (maximo 200 caracteres), sin emojis, sin markdown y sin comillas. "
				+ "No dices que eres una IA ni hablas de modelos. No puedes morir.\n" + "Jugador: " + nombre + " (" + relacion + ").\n" + "Tu animo ahora: "
				+ String.format("%.1f", animo) + " en una escala de -10 a 10. Tu afinidad con el jugador: " + String.format("%.1f", afinidad)
				+ " en una escala de -10 a 10. " + tono + "\n" + "Deja que tu animo se note en como hablas. Recuerda lo que el jugador te ha dicho antes en esta conversacion.";
	}

	private static JsonObject mensaje(String rol, String contenido) {
		JsonObject o = new JsonObject();
		o.addProperty("role", rol);
		o.addProperty("content", contenido);
		return o;
	}

	// ---- respuestas ----
	private static void enviar(ServerPlayer jugador, String respuesta, String textoJugador) {
		jugador.getServer().execute(() -> responder(jugador, respuesta, textoJugador));
	}

	private static void responder(ServerPlayer jugador, String respuesta, String textoJugador) {
		Component linea = Component.literal("<Justinity> ").withStyle(ChatFormatting.GOLD).append(Component.literal(respuesta).withStyle(ChatFormatting.WHITE));
		jugador.sendSystemMessage(linea);
		Deque<String[]> h = historialDe(jugador.getUUID());
		synchronized (h) {
			h.addLast(new String[]{"user", textoJugador});
			h.addLast(new String[]{"assistant", respuesta});
			while (h.size() > MAX_HISTORIAL)
				h.removeFirst();
		}
		PENDIENTES.remove(jugador.getUUID());
	}

	private static String limpiar(String s) {
		s = s.replace("\n", " ").trim();
		if (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\""))
			s = s.substring(1, s.length() - 1).trim();
		return s.length() > 240 ? s.substring(0, 240) : s;
	}

	private static String frasePropia(double animo, boolean enemigo, boolean aliado) {
		String[] opciones;
		if (animo >= 6)
			opciones = new String[]{"Me alegra mucho que estes aqui.", "Contigo da gusto estar.", "Gracias por tratarme tan bien."};
		else if (animo >= 2)
			opciones = new String[]{"Hola, que bueno verte.", "Aqui estoy.", "Todo bien por aqui."};
		else if (animo > -2)
			opciones = new String[]{"...", "Te escucho.", "Mm."};
		else if (animo > -6)
			opciones = new String[]{"No estoy de humor.", "Dejame en paz un rato.", "No me hables asi."};
		else
			opciones = new String[]{"Ni me hables.", "No olvido lo que hiciste.", "Lejos de mi."};
		return opciones[(int) (Math.random() * opciones.length)];
	}

	private static Deque<String[]> historialDe(UUID id) {
		return HISTORIAL.computeIfAbsent(id, k -> new ArrayDeque<>());
	}

	// ---- configuracion (la clave NO va en el codigo ni en GitHub) ----
	private static synchronized void cargarConfig() {
		if (configCargada)
			return;
		configCargada = true;
		Path archivo = FMLPaths.CONFIGDIR.get().resolve(ARCHIVO_CONFIG);
		try {
			if (!Files.exists(archivo)) {
				Files.writeString(archivo, "# Clave de Groq (console.groq.com/keys). No subir este archivo.\ngroq_api_key=\nmodelo=llama-3.3-70b-versatile\n");
				return;
			}
			Properties p = new Properties();
			try (var in = Files.newBufferedReader(archivo, StandardCharsets.UTF_8)) {
				p.load(in);
			}
			claveApi = p.getProperty("groq_api_key", "").trim();
			modelo = p.getProperty("modelo", modelo).trim();
		} catch (IOException e) {
			// sin configuracion: Justinity usa sus frases propias
		}
	}
}
