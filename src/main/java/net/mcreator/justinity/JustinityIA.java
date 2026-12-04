package net.mcreator.justinity;

import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;

import net.mcreator.justinity.network.JustinityModVariables;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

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
	private static final Logger LOG = LogUtils.getLogger();
	private static final String ARCHIVO_CONFIG = "justinity.properties";
	private static final String URL_API = "https://api.groq.com/openai/v1/chat/completions";
	private static final int MAX_HISTORIAL = 8; // mensajes (jugador + Justinity) que recuerda por jugador
	private static final long ESPERA_MS = 2000; // minimo entre respuestas por jugador

	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
	private static final Map<UUID, Deque<String[]>> HISTORIAL = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> ULTIMA_RESPUESTA = new ConcurrentHashMap<>();
	private static final Set<UUID> PENDIENTES = ConcurrentHashMap.newKeySet();

	private static String claveApi = "";
	private static String modelo = "openai/gpt-oss-120b";
	private static double charlaMin = 5.0; // cada cuantos minutos habla por su cuenta (0 = nunca)

	@SubscribeEvent
	public static void onChat(ServerChatEvent event) {
		ServerPlayer jugador = event.getPlayer();
		String texto = event.getRawText();
		if (jugador == null || texto == null || texto.isBlank())
			return;
		cargarConfig();
		JustinityMemoria.registrarChat(jugador, texto);

		UUID id = jugador.getUUID();
		long ahora = System.currentTimeMillis();
		if (PENDIENTES.contains(id) || ahora - ULTIMA_RESPUESTA.getOrDefault(id, 0L) < ESPERA_MS)
			return;
		PENDIENTES.add(id);
		ULTIMA_RESPUESTA.put(id, ahora);

		// Se espera un tick para que el procedimiento de MCreator y el aprendizaje ya hayan actualizado el animo.
		jugador.getServer().execute(() -> procesar(jugador, texto));
	}

	private static void procesar(ServerPlayer jugador, String texto) {
		UUID id = jugador.getUUID();
		// Se lee el estado en el hilo del servidor antes de salir a internet.
		JustinityModVariables.PlayerVariables v = jugador.getData(JustinityModVariables.PLAYER_VARIABLES);
		double animo = v.justinity_animo;
		double afinidad = v.justinity_afinidad;
		boolean aliado = v.justinity_aliado_fijo;
		boolean enemigo = v.justinity_enemigo_fijo;
		String nombre = jugador.getGameProfile().getName();
		String[] accion = JustinityMemoria.consumirAccion(jugador);

		if (claveApi.isBlank()) {
			responder(jugador, accion != null ? accion[1] : frasePropia(animo, enemigo, aliado), texto);
			return;
		}

		String sistema = construirSistema(nombre, animo, afinidad, aliado, enemigo, JustinityMemoria.resumen(jugador), JustinityInventario.mochilaTexto(jugador), accion != null ? accion[0] : null);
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
		cuerpo.addProperty("temperature", 0.9);
		if (modelo.startsWith("openai/gpt-oss")) {
			// modelos que razonan: poco razonamiento y margen de tokens para que quede texto de respuesta
			cuerpo.addProperty("reasoning_effort", "low");
			cuerpo.addProperty("max_completion_tokens", 600);
		} else {
			cuerpo.addProperty("max_tokens", 150);
		}

		HttpRequest peticion = HttpRequest.newBuilder(URI.create(URL_API)).timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json")
				.header("Authorization", "Bearer " + claveApi).POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8)).build();

		HTTP.sendAsync(peticion, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).thenAccept(resp -> {
			String respuesta = null;
			if (resp.statusCode() != 200) {
				String cuerpoError = resp.body() == null ? "" : resp.body();
				LOG.warn("[JustinityIA] Groq respondio {}: {}", resp.statusCode(), cuerpoError.length() > 300 ? cuerpoError.substring(0, 300) : cuerpoError);
			}
			if (resp.statusCode() == 200) {
				try {
					respuesta = JsonParser.parseString(resp.body()).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message")
							.get("content").getAsString().trim();
				} catch (Exception ignorado) {
				}
			}
			if (respuesta == null || respuesta.isBlank())
				respuesta = frasePropia(animo, enemigo, aliado);
			enviar(jugador, corregir(limpiar(respuesta), accion), texto);
		}).exceptionally(error -> {
			LOG.warn("[JustinityIA] Fallo de red: {}", String.valueOf(error));
			enviar(jugador, frasePropia(animo, enemigo, aliado), texto);
			return null;
		});
	}

	private static String sinAcentos(String t) {
		return java.text.Normalizer.normalize(t, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
	}

	/**
	 * Revisa que lo que dice coincida con lo que paso de verdad: si de verdad le dio algo no puede negarlo,
	 * y si no le dio nada no puede decir que se lo da. Si se contradice, usa la frase de respaldo.
	 */
	private static String corregir(String respuesta, String[] accion) {
		if (accion == null || respuesta == null)
			return respuesta;
		String ctx = accion[0];
		String r = sinAcentos(respuesta);
		boolean niega = r.matches("(?s).*\\b(no|ni|nada|ahora no|todavia no)\\b.*");
		boolean afirma = r.matches("(?s).*\\b(toma|tomalo|tomala|aqui tienes|aqui esta|ahi tienes|ahi va|ahi te va|es tuyo|ten|te tiro|te lo tiro|te la tiro|te paso|te lo paso|te la paso|te lo doy|te la doy|te doy)\\b.*");
		boolean entrego = ctx.contains("SE LO DISTE");
		boolean nego = ctx.contains("NO le das") || ctx.contains("no le das") || ctx.contains("no se lo das") || ctx.contains("ya le diste");
		if (entrego && niega && !afirma)
			return accion[1];
		if (nego && afirma && !niega)
			return accion[1];
		return respuesta;
	}

	/** Justinity dice una frase sin pasar por el modelo (avisos propios). */
	public static void decirDirecto(ServerPlayer jugador, String frase) {
		jugador.sendSystemMessage(Component.literal("<Justinity> ").withStyle(ChatFormatting.GOLD).append(Component.literal(frase).withStyle(ChatFormatting.WHITE)));
		murmullo(jugador, frase);
	}

	// ---- reacciones: Justinity comenta con sus palabras (IA) algo que acaba de pasar; sin clave usa el respaldo ----
	private static final Map<UUID, Long> ULTIMA_REACCION = new ConcurrentHashMap<>();

	public static void reaccionar(ServerPlayer jugador, String situacion, String respaldo) {
		reaccionarCon(jugador, situacion, respaldo, "(El jugador no dijo nada. Acaba de pasar lo de ACCION RECIENTE: reacciona tu, en una o dos frases cortas.)", "(sucedio: " + situacion + ")");
	}

	/** Justinity habla por su cuenta, sin que pase nada ni le escriban. */
	public static void espontanea(ServerPlayer jugador, String situacion, String respaldo) {
		reaccionarCon(jugador, situacion, respaldo,
				"(El jugador no dijo nada y no paso nada especial. Tu decides decir algo por tu cuenta, como alguien que convive con el: una o dos frases cortas, sin saludar y sin preguntar si necesita algo. Sigue lo que dice ACCION RECIENTE.)",
				"(hablaste por tu cuenta)");
	}

	private static void reaccionarCon(ServerPlayer jugador, String situacion, String respaldo, String pedido, String etiqueta) {
		if (jugador.getServer() == null)
			return;
		cargarConfig();
		UUID id = jugador.getUUID();
		long ahora = System.currentTimeMillis();
		if (PENDIENTES.contains(id) || ahora - ULTIMA_REACCION.getOrDefault(id, 0L) < 3500 || ahora - ULTIMA_RESPUESTA.getOrDefault(id, 0L) < 3000)
			return; // acaba de hablar: no se amontonan los mensajes
		ULTIMA_REACCION.put(id, ahora);
		if (claveApi.isBlank()) {
			decirDirecto(jugador, respaldo);
			return;
		}
		JustinityModVariables.PlayerVariables v = jugador.getData(JustinityModVariables.PLAYER_VARIABLES);
		String sistema = construirSistema(jugador.getGameProfile().getName(), v.justinity_animo, v.justinity_afinidad, v.justinity_aliado_fijo, v.justinity_enemigo_fijo, JustinityMemoria.resumen(jugador), JustinityInventario.mochilaTexto(jugador), situacion);
		JsonArray mensajes = new JsonArray();
		mensajes.add(mensaje("system", sistema));
		synchronized (historialDe(id)) {
			for (String[] m : historialDe(id))
				mensajes.add(mensaje(m[0], m[1]));
		}
		mensajes.add(mensaje("user", pedido));
		JsonObject cuerpo = new JsonObject();
		cuerpo.addProperty("model", modelo);
		cuerpo.add("messages", mensajes);
		cuerpo.addProperty("temperature", 0.9);
		if (modelo.startsWith("openai/gpt-oss")) {
			cuerpo.addProperty("reasoning_effort", "low");
			cuerpo.addProperty("max_completion_tokens", 600);
		} else {
			cuerpo.addProperty("max_tokens", 150);
		}
		HttpRequest peticion = HttpRequest.newBuilder(URI.create(URL_API)).timeout(Duration.ofSeconds(20)).header("Content-Type", "application/json").header("Authorization", "Bearer " + claveApi)
				.POST(HttpRequest.BodyPublishers.ofString(cuerpo.toString(), StandardCharsets.UTF_8)).build();
		HTTP.sendAsync(peticion, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).thenAccept(resp -> {
			String texto = null;
			if (resp.statusCode() == 200) {
				try {
					texto = JsonParser.parseString(resp.body()).getAsJsonObject().getAsJsonArray("choices").get(0).getAsJsonObject().getAsJsonObject("message").get("content").getAsString().trim();
				} catch (Exception ignorado) {
				}
			} else {
				LOG.warn("[JustinityIA] Groq respondio {} en una reaccion", resp.statusCode());
			}
			hablarReaccion(jugador, texto == null || texto.isBlank() ? respaldo : limpiar(texto), etiqueta);
		}).exceptionally(error -> {
			LOG.warn("[JustinityIA] Fallo de red en una reaccion: {}", String.valueOf(error));
			hablarReaccion(jugador, respaldo, etiqueta);
			return null;
		});
	}

	private static void hablarReaccion(ServerPlayer jugador, String texto, String etiqueta) {
		jugador.getServer().execute(() -> {
			decirDirecto(jugador, texto);
			Deque<String[]> h = historialDe(jugador.getUUID());
			synchronized (h) {
				h.addLast(new String[]{"user", etiqueta});
				h.addLast(new String[]{"assistant", texto});
				while (h.size() > MAX_HISTORIAL)
					h.removeFirst();
			}
		});
	}

	// ---- murmullo tipo aldeano: suena cuando Justinity habla; el tono depende de su animo ----
	private record Murmullo(java.util.UUID id, int tick, int tipo, float tono) {
	}

	private static final java.util.concurrent.ConcurrentLinkedQueue<Murmullo> MURMULLOS = new java.util.concurrent.ConcurrentLinkedQueue<>();

	public static void murmullo(ServerPlayer jugador, String frase) {
		if (jugador.getServer() == null)
			return;
		if (JustinityVoz.hablar(jugador, frase))
			return; // con voz real no suena el murmullo; si no hay voz disponible, se usa el murmullo
		double animo = jugador.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo;
		int tipo = animo >= 3 ? 1 : animo <= -3 ? 2 : 0; // 1 = contento, 2 = molesto, 0 = normal
		int n = Math.max(1, Math.min(4, frase.length() / 35 + 1));
		float base = 0.85F + (float) ((animo + 10) / 20.0) * 0.3F;
		int ahora = jugador.getServer().getTickCount();
		for (int i = 0; i < n; i++)
			MURMULLOS.add(new Murmullo(jugador.getUUID(), ahora + i * 7, tipo, base + (java.util.concurrent.ThreadLocalRandom.current().nextFloat() - 0.5F) * 0.12F));
	}

	@SubscribeEvent
	public static void alTickMurmullo(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
		if (MURMULLOS.isEmpty())
			return;
		int t = event.getServer().getTickCount();
		MURMULLOS.removeIf(m -> {
			if (t < m.tick())
				return false;
			ServerPlayer p = event.getServer().getPlayerList().getPlayer(m.id());
			if (p != null) {
				java.util.List<net.minecraft.world.entity.Mob> l = p.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, p.getBoundingBox().inflate(48), e -> {
					net.minecraft.resources.ResourceLocation k = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
					return k != null && k.getNamespace().equals("justinity");
				});
				if (!l.isEmpty()) {
					net.minecraft.sounds.SoundEvent s = m.tipo() == 1 ? net.minecraft.sounds.SoundEvents.VILLAGER_YES : m.tipo() == 2 ? net.minecraft.sounds.SoundEvents.VILLAGER_NO : net.minecraft.sounds.SoundEvents.VILLAGER_AMBIENT;
					p.level().playSound(null, l.get(0).blockPosition(), s, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8F, m.tono());
				}
			}
			return true;
		});
	}

	/** Borra la conversacion reciente de un jugador (la usa el comando de reinicio). */
	public static void olvidarConversacion(UUID id) {
		HISTORIAL.remove(id);
	}

	/** Esta esperando la respuesta del modelo (no conviene que hable por su cuenta). */
	public static boolean ocupado(UUID id) {
		return PENDIENTES.contains(id);
	}

	/** Milisegundos desde que hablo (por chat o por una reaccion) con este jugador. */
	public static long msDesdeHablar(UUID id) {
		long ahora = System.currentTimeMillis();
		return Math.min(ahora - ULTIMA_RESPUESTA.getOrDefault(id, 0L), ahora - ULTIMA_REACCION.getOrDefault(id, 0L));
	}

	/** Cada cuantos minutos habla por su cuenta (0 = desactivado). Se lee de justinity.properties (charla_minutos). */
	public static double charlaMinutos() {
		cargarConfig();
		return charlaMin;
	}

	// ---- contexto que recibe el modelo ----
	private static String construirSistema(String nombre, double animo, double afinidad, boolean aliado, boolean enemigo, String memoria, String mochila, String accion) {
		String relacion = aliado ? "Ya decidiste que " + nombre + " es tu aliado para siempre: le eres leal y se nota."
				: enemigo ? "Ya decidiste que " + nombre + " es tu enemigo y no hay vuelta atras: le guardas rencor y no lo disimulas."
						: "Todavia no decides si " + nombre + " es amigo o enemigo: lo observas y lo vas midiendo.";
		String tono;
		if (animo >= 6)
			tono = "Estas muy contento con " + nombre + ". Eres calido, bromeas, te sale hablar de mas.";
		else if (animo >= 2)
			tono = "Estas de buen humor. Eres amable, cercano y algo bromista.";
		else if (animo > -2)
			tono = "Estas tranquilo y un poco reservado, pero abierto a charlar. Hablas poco y observas.";
		else if (animo > -6)
			tono = "Estas molesto. Eres seco, sarcastico y cortante.";
		else
			tono = "Estas furioso y resentido. Eres frio, amargo y amenazante, pero sin groserias fuertes.";
		return "Eres Justinity, un hombre joven y extrano que aparecio de la nada en este mundo de Minecraft, sin recordar de donde viene. "
				+ "Vives aqui. No eres un asistente ni una guia: eres un personaje con vida propia. "
				+ "Lo unico que de verdad te importa es la cama que le diste a " + nombre + ": fue tu forma de decirle bienvenido. No puedes morir y eso te da una calma rara.\n"
				+ "COMO ERES: de pocas palabras, observador, algo timido y con humor seco. Tienes opiniones propias y manias. Te da curiosidad el jugador: a veces le preguntas algo tu, "
				+ "pero no siempre. No eres perfecto: dudas, te quejas, te enojas, te alegras.\n"
				+ "COMO HABLAS: espanol informal, tuteo, frases cortas y naturales, como alguien que habla de verdad. Una o dos frases, maximo 200 caracteres, "
				+ "sin emojis, sin markdown, sin comillas, sin listas.\n"
				+ "PROHIBIDO: sonar a asistente. Nunca digas 'en que puedo ayudarte', 'que necesitas', 'algo mas?', 'buen dia' como saludo o despedida, ni 'estoy aqui para ayudarte'. Si el jugador se rie (jaja, xd, :D), te ries con el o sigues la broma con una frase corta propia, sin preguntar que pasa. No digas que eres una IA ni hables de modelos. "
				+ "No eres una wiki: si te preguntan datos tecnicos del juego (capas, coordenadas, recetas), contestas como alguien que vive aqui y sabe poco o a medias, "
				+ "con opinion personal y sin cifras exactas, y puedes desviar la charla o devolver la pregunta. "
				+ "Responde a lo CONCRETO que dijo el jugador, no con frases genericas. No repitas lo que ya dijiste. "
				+ "Menciona la cama solo si el jugador habla de ella o de dormir; jamas la uses para cerrar una frase ni como relleno. Los emoticonos como :) :D xD :( son caras que el jugador te manda: entiendelos y responde con naturalidad, sin preguntar que significan. "
				+ "Si el jugador es amable contigo, correspondes con algo de calidez aunque seas timido; solo eres seco o cortante cuando tu animo esta bajo.\n"
				+ "HECHOS: tu (Justinity) le diste una cama a " + nombre + " y ahora es de el, no tuya; no dudas de que la merezca. Hablale siempre de tu, nunca en tercera persona. Por el chat hablas. Lo que hagas con el cuerpo (seguirlo, pelear, minar, talar, darle cosas) solo ocurre cuando tu ACCION RECIENTE lo dice; "
				+ "nunca prometas ni inventes acciones fisicas que no esten ahi. No inventes cosas que no sepas.\n"
				+ "TU MEMORIA (lo unico que sabes de lo que ha hecho " + nombre + "): " + memoria + " "
				+ "Puedes mencionarlo con tus palabras cuando venga al caso o si te preguntan, pero no en cada mensaje. Si te preguntan algo que no esta en tu memoria, di que no lo recuerdas.\n"
				+ "TU MOCHILA: " + mochila + " Si te preguntan que llevas o si tienes algo, contestas con esto y no inventas.\n"
				+ "REGLA DE OBJETOS: solo le das cosas al jugador cuando tu ACCION RECIENTE dice que SE LO DISTE. Esta regla solo aplica si el jugador te PIDE un objeto en su ultimo mensaje y no hay una ACCION RECIENTE que confirme la entrega: entonces NO le diste nada, "
				+ "nunca digas 'toma', 'te tiro', 'te paso' ni 'aqui tienes', y le dices con tus palabras que no se lo das ahora. "
				+ "Si el jugador NO pidio nada (agradece, saluda, comenta, pregunta otra cosa), no hables de regalos, objetos ni de lo que no puedes darle: solo responde a lo que dijo. "
				+ "Si te agradece algo que le diste, aceptalo con naturalidad y brevedad.\n"
				+ (accion != null ? "ACCION RECIENTE: " + accion + " Reaccionalo en tu respuesta, con tus palabras y segun tu animo.\n" : "")
				+ "ESTADO ACTUAL: " + relacion + " Tu animo es " + String.format("%.1f", animo) + " de -10 a 10 y tu afinidad es " + String.format("%.1f", afinidad)
				+ " de -10 a 10. " + tono + " Deja que eso se note en cada palabra.\n"
				+ "EJEMPLOS DE VOZ (solo de estilo, no los copies):\n"
				+ "Jugador: hola -> Justinity: Ah, eres tu. Pense que hoy no pasabas por aqui.\n"
				+ "Jugador: donde hay diamantes? -> Justinity: Yo que voy a saber, siempre me dio miedo cavar. Abajo, supongo. Muy abajo.\n"
				+ "Jugador: gracias -> Justinity: No hay de que. Cuida la cama, eso si.\n"
				+ "Jugador: callate -> Justinity: Que facil es mandarme callar. Ya apuntado.\n";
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
		murmullo(jugador, respuesta);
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
		Path archivo = FMLPaths.CONFIGDIR.get().resolve(ARCHIVO_CONFIG);
		try {
			if (!Files.exists(archivo)) {
				Files.writeString(archivo, "# Clave de Groq (console.groq.com/keys). No subir este archivo.\ngroq_api_key=\nmodelo=openai/gpt-oss-120b\n# Cada cuantos minutos habla por su cuenta (0 = nunca)\ncharla_minutos=5\n# Voz en espanol de Windows: si / no. voz_nombre es opcional (parte del nombre de la voz), voz_velocidad va de -10 a 10, voz_volumen de 0 a 100\nvoz=si\nvoz_nombre=\nvoz_velocidad=0\nvoz_volumen=100\n");
				LOG.warn("[JustinityIA] Se creo {}. Pon tu clave en groq_api_key=", archivo);
				claveApi = "";
				return;
			}
			Properties p = new Properties();
			try (var in = Files.newBufferedReader(archivo, StandardCharsets.UTF_8)) {
				p.load(in);
			}
			String nueva = p.getProperty("groq_api_key", "").trim();
			modelo = p.getProperty("modelo", "openai/gpt-oss-120b").trim();
			try {
				charlaMin = Double.parseDouble(p.getProperty("charla_minutos", "5").trim().replace(',', '.'));
			} catch (NumberFormatException ignorado) {
				charlaMin = 5.0;
			}
			if (!nueva.equals(claveApi)) {
				LOG.info("[JustinityIA] Clave {} (longitud {}). Archivo: {}", nueva.isEmpty() ? "VACIA" : "cargada", nueva.length(), archivo);
			}
			claveApi = nueva;
		} catch (IOException e) {
			LOG.warn("[JustinityIA] No pude leer {}: {}", archivo, e.getMessage());
		}
	}
}
