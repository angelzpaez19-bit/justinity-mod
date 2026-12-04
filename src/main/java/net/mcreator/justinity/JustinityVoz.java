package net.mcreator.justinity;

import net.neoforged.fml.loading.FMLPaths;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

import net.mcreator.justinity.network.JustinityModVariables;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Voz de Justinity: lo que dice en el chat tambien se dice en voz alta, con una voz en espanol de Windows (SAPI).
 * No necesita internet ni clave. Suena mas baja si Justinity esta lejos y el ritmo cambia un poco con su animo.
 * Se configura en justinity.properties: voz (si/no), voz_nombre (parte del nombre de la voz), voz_velocidad (-10 a 10), voz_volumen (0 a 100).
 * Si no hay voz en espanol instalada o falla varias veces, se desactiva sola y vuelve el murmullo de aldeano.
 */
public class JustinityVoz {
	private static final Logger LOG = LogUtils.getLogger();
	private static final boolean ES_WINDOWS = System.getProperty("os.name", "").toLowerCase().contains("win");
	private static final ExecutorService HILO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Justinity-Voz");
		t.setDaemon(true);
		return t;
	});
	private static final AtomicInteger EN_COLA = new AtomicInteger();
	private static volatile boolean disponible = true;
	private static int fallos = 0;

	// El texto, la voz, la velocidad y el volumen se pasan por variables de entorno (no dentro del comando) para que nada del texto se ejecute.
	private static final String GUION = """
			$ErrorActionPreference = 'Stop'
			Add-Type -AssemblyName System.Speech
			$s = New-Object System.Speech.Synthesis.SpeechSynthesizer
			$todas = @($s.GetInstalledVoices() | Where-Object { $_.Enabled } | ForEach-Object { $_.VoiceInfo })
			$v = $null
			if ($env:JUSTINITY_VOZ) { $v = $todas | Where-Object { $_.Name -like ('*' + $env:JUSTINITY_VOZ + '*') } | Select-Object -First 1 }
			if (-not $v) { $v = $todas | Where-Object { $_.Culture.Name -like 'es-*' -and $_.Gender -eq 'Male' } | Select-Object -First 1 }
			if (-not $v) { $v = $todas | Where-Object { $_.Culture.Name -like 'es-*' } | Select-Object -First 1 }
			if (-not $v) { exit 3 }
			$s.SelectVoice($v.Name)
			$s.Rate = [int]$env:JUSTINITY_VELOCIDAD
			$s.Volume = [int]$env:JUSTINITY_VOLUMEN
			$s.Speak($env:JUSTINITY_TEXTO)
			""";
	private static final String GUION_B64 = Base64.getEncoder().encodeToString(GUION.getBytes(StandardCharsets.UTF_16LE));

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	private static Properties config() {
		Properties p = new Properties();
		Path archivo = FMLPaths.CONFIGDIR.get().resolve("justinity.properties");
		try (var in = Files.newBufferedReader(archivo, StandardCharsets.UTF_8)) {
			p.load(in);
		} catch (Exception ignorado) {
		}
		return p;
	}

	private static int entero(Properties p, String clave, int defecto) {
		try {
			return Integer.parseInt(p.getProperty(clave, String.valueOf(defecto)).trim());
		} catch (NumberFormatException e) {
			return defecto;
		}
	}

	/** Quita lo que no se debe leer en voz alta (emoticonos, simbolos). */
	private static String limpiar(String s) {
		s = s.replaceAll("[:;=][\\-']?[)(DPpOo/\\\\|]", " ").replaceAll("[*_#<>~^`|\\\\]", " ").replaceAll("\\s+", " ").trim();
		return s.length() > 240 ? s.substring(0, 240) : s;
	}

	/** Dice la frase en voz alta. Devuelve false si no pudo (entonces se usa el murmullo). */
	public static boolean hablar(ServerPlayer jugador, String frase) {
		if (!disponible || !ES_WINDOWS || frase == null || jugador.getServer() == null)
			return false;
		Properties cfg = config();
		String activa = cfg.getProperty("voz", "si").trim().toLowerCase();
		if (activa.equals("no") || activa.equals("false") || activa.equals("0"))
			return false;
		List<Mob> cerca = jugador.level().getEntitiesOfClass(Mob.class, jugador.getBoundingBox().inflate(48), e -> esJustinity(e) && e.isAlive());
		if (cerca.isEmpty())
			return false;
		String texto = limpiar(frase);
		if (texto.isBlank())
			return false;
		if (EN_COLA.get() >= 3)
			return true; // demasiadas frases seguidas: se omite esta, sin murmullo

		double animo = jugador.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo;
		int velocidad = entero(cfg, "voz_velocidad", 0) + (animo >= 6 ? 1 : animo <= -6 ? -2 : animo <= -2 ? -1 : 0);
		velocidad = Math.max(-10, Math.min(10, velocidad));
		double distancia = cerca.get(0).distanceTo(jugador);
		int volumen = (int) Math.max(25, Math.min(100, entero(cfg, "voz_volumen", 100) * (1.0 - distancia / 70.0)));
		String nombre = cfg.getProperty("voz_nombre", "").trim();
		final int vel = velocidad;
		EN_COLA.incrementAndGet();
		HILO.execute(() -> {
			try {
				decir(texto, nombre, vel, volumen);
			} finally {
				EN_COLA.decrementAndGet();
			}
		});
		return true;
	}

	private static void decir(String texto, String nombre, int velocidad, int volumen) {
		try {
			ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-EncodedCommand", GUION_B64);
			pb.environment().put("JUSTINITY_TEXTO", texto);
			pb.environment().put("JUSTINITY_VOZ", nombre);
			pb.environment().put("JUSTINITY_VELOCIDAD", String.valueOf(velocidad));
			pb.environment().put("JUSTINITY_VOLUMEN", String.valueOf(volumen));
			pb.redirectErrorStream(true);
			pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
			Process proceso = pb.start();
			if (!proceso.waitFor(45, TimeUnit.SECONDS)) {
				proceso.destroyForcibly();
				return;
			}
			int codigo = proceso.exitValue();
			if (codigo == 3) {
				disponible = false;
				LOG.warn("[JustinityVoz] No hay ninguna voz en espanol instalada en Windows (Configuracion > Hora e idioma > Voz). Se usa el murmullo.");
			} else if (codigo != 0) {
				if (++fallos >= 3) {
					disponible = false;
					LOG.warn("[JustinityVoz] La voz fallo {} veces seguidas (codigo {}). Se usa el murmullo.", fallos, codigo);
				}
			} else {
				fallos = 0;
			}
		} catch (Exception e) {
			if (e instanceof InterruptedException)
				Thread.currentThread().interrupt();
			if (++fallos >= 3) {
				disponible = false;
				LOG.warn("[JustinityVoz] No pude usar la voz de Windows: {}. Se usa el murmullo.", e.getMessage());
			}
		}
	}
}
