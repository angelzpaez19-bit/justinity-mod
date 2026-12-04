package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.BlockPos;

import net.mcreator.justinity.network.JustinityModVariables;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Justinity es unico: no debe aparecer de forma natural (de noche, al generar chunks, etc.)
 * y si por cualquier motivo hay varios en una dimension, se queda el mas antiguo.
 *
 * Tambien cuida que no se pierda: si desaparece del mundo (muere, se despawnea o se descarta) vuelve a aparecer
 * junto al jugador a los pocos segundos; si cae al vacio lo rescata; y no se despawnea por estar lejos.
 */
@EventBusSubscriber
public class JustinityAparicion {
	private static final Logger LOG = LogUtils.getLogger();
	private static final int ESPERA_REAPARECER = 100; // ticks (5 s) desde que desaparece hasta que vuelve
	private static final int MAX_REAPARICIONES = 3; // por jugador cada 10 minutos (evita ciclos raros)
	private static final long VENTANA_MS = 600_000L;

	private record Pendiente(UUID jugador, int tick, int intentos) {
	}

	private static final ConcurrentLinkedQueue<Pendiente> PENDIENTES = new ConcurrentLinkedQueue<>();
	private static final Map<UUID, Deque<Long>> HISTORIAL = new ConcurrentHashMap<>();
	private static EntityType<?> tipoCache = null;

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	@SubscribeEvent
	public static void alAparecer(FinalizeSpawnEvent event) {
		if (!esJustinity(event.getEntity()))
			return;
		MobSpawnType t = event.getSpawnType();
		if (t == MobSpawnType.NATURAL || t == MobSpawnType.CHUNK_GENERATION || t == MobSpawnType.PATROL || t == MobSpawnType.REINFORCEMENT || t == MobSpawnType.STRUCTURE)
			event.setSpawnCancelled(true);
	}

	// ---------- si desaparece del mundo de verdad (no por descargar chunks), se programa su regreso ----------
	@SubscribeEvent
	public static void alSalir(EntityLeaveLevelEvent event) {
		Entity e = event.getEntity();
		if (!(event.getLevel() instanceof ServerLevel nivel) || !esJustinity(e))
			return;
		Entity.RemovalReason razon = e.getRemovalReason();
		if (razon == null || !razon.shouldDestroy())
			return;
		MinecraftServer servidor = nivel.getServer();
		if (servidor == null)
			return;
		Player cerca = nivel.getNearestPlayer(e.getX(), e.getY(), e.getZ(), 256, false);
		ServerPlayer jugador = cerca instanceof ServerPlayer sp ? sp : null;
		if (jugador == null && !servidor.getPlayerList().getPlayers().isEmpty())
			jugador = servidor.getPlayerList().getPlayers().get(0);
		if (jugador == null)
			return;
		PENDIENTES.add(new Pendiente(jugador.getUUID(), servidor.getTickCount() + ESPERA_REAPARECER, 0));
	}

	@SubscribeEvent
	public static void alParar(ServerStoppedEvent event) {
		PENDIENTES.clear();
		HISTORIAL.clear();
	}

	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		MinecraftServer servidor = event.getServer();
		int t = servidor.getTickCount();
		if (!PENDIENTES.isEmpty())
			procesarPendientes(servidor, t);
		if (t % 20 == 0)
			rescatarDelVacio(servidor);
		if (t % 200 != 0)
			return;
		for (ServerLevel nivel : servidor.getAllLevels()) {
			List<Mob> varios = new ArrayList<>();
			for (Entity e : nivel.getAllEntities())
				if (e instanceof Mob m && esJustinity(m) && m.isAlive())
					varios.add(m);
			for (Mob m : varios) {
				m.setPersistenceRequired(); // no se despawnea por estar lejos
				if (m.getHealth() < m.getMaxHealth())
					m.heal(1.0F);
			}
			if (varios.size() < 2)
				continue;
			Mob oficial = varios.get(0);
			for (Mob m : varios)
				if (m.tickCount > oficial.tickCount)
					oficial = m;
			for (Mob m : varios)
				if (m != oficial)
					m.discard();
		}
	}

	// ---------- reaparicion ----------
	private static boolean existe(MinecraftServer servidor) {
		for (ServerLevel nivel : servidor.getAllLevels())
			for (Entity e : nivel.getAllEntities())
				if (e instanceof Mob m && esJustinity(m) && m.isAlive() && !m.isRemoved())
					return true;
		return false;
	}

	private static void procesarPendientes(MinecraftServer servidor, int t) {
		for (Iterator<Pendiente> it = PENDIENTES.iterator(); it.hasNext();) {
			Pendiente pd = it.next();
			if (t < pd.tick())
				continue;
			it.remove();
			if (existe(servidor))
				continue; // quedo otro (por ejemplo, un duplicado que se descarto)
			ServerPlayer jugador = servidor.getPlayerList().getPlayer(pd.jugador());
			if (jugador == null || !jugador.isAlive()) {
				if (pd.intentos() < 6)
					PENDIENTES.add(new Pendiente(pd.jugador(), t + 60, pd.intentos() + 1));
				continue;
			}
			if (!permitido(jugador.getUUID())) {
				LOG.warn("[JustinityAparicion] Justinity desaparecio demasiadas veces seguidas; no vuelvo a crearlo por ahora. Revisa que la dificultad no sea Pacifico.");
				continue;
			}
			reaparecer(jugador);
		}
	}

	private static boolean permitido(UUID id) {
		long ahora = System.currentTimeMillis();
		Deque<Long> h = HISTORIAL.computeIfAbsent(id, k -> new ArrayDeque<>());
		synchronized (h) {
			while (!h.isEmpty() && ahora - h.peekFirst() > VENTANA_MS)
				h.removeFirst();
			if (h.size() >= MAX_REAPARICIONES)
				return false;
			h.addLast(ahora);
			return true;
		}
	}

	private static EntityType<?> tipoJustinity() {
		if (tipoCache != null)
			return tipoCache;
		for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
			ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(t);
			if (k != null && k.getNamespace().equals("justinity") && t.getCategory() != MobCategory.MISC) {
				tipoCache = t;
				return t;
			}
		}
		return null;
	}

	/** Un lugar libre (suelo firme, dos bloques de aire, sin liquido) a unos bloques del jugador. */
	private static BlockPos lugarLibre(ServerLevel nivel, Entity cerca, double radio) {
		RandomSource azar = nivel.getRandom();
		BlockPos base = cerca.blockPosition();
		for (int i = 0; i < 24; i++) {
			double a = azar.nextDouble() * Math.PI * 2;
			double d = radio * (0.6 + 0.4 * azar.nextDouble());
			int x = base.getX() + (int) Math.round(Math.cos(a) * d);
			int z = base.getZ() + (int) Math.round(Math.sin(a) * d);
			for (int dy = 3; dy >= -3; dy--) {
				BlockPos q = new BlockPos(x, base.getY() + dy, z);
				if (!nivel.getBlockState(q).blocksMotion() && !nivel.getBlockState(q.above()).blocksMotion() && nivel.getBlockState(q.below()).blocksMotion() && nivel.getFluidState(q).isEmpty())
					return q;
			}
		}
		return base;
	}

	private static void reaparecer(ServerPlayer jugador) {
		EntityType<?> tipo = tipoJustinity();
		if (tipo == null)
			return;
		ServerLevel nivel = jugador.serverLevel();
		JustinityModVariables.PlayerVariables v = jugador.getData(JustinityModVariables.PLAYER_VARIABLES);
		BlockPos pos = lugarLibre(nivel, jugador, v.justinity_enemigo_fijo ? 9 : 3);
		Entity e = tipo.create(nivel);
		if (!(e instanceof Mob m))
			return;
		m.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, jugador.getYRot() + 180.0F, 0.0F);
		m.finalizeSpawn(nivel, nivel.getCurrentDifficultyAt(pos), MobSpawnType.MOB_SUMMONED, null);
		m.setPersistenceRequired();
		nivel.addFreshEntity(m);
		nivel.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 1.0, m.getZ(), 20, 0.3, 0.6, 0.3, 0.02);
		nivel.playSound(null, pos, SoundEvents.ENDERMAN_TELEPORT, SoundSource.NEUTRAL, 0.8F, 1.2F);
		JustinityIA.reaccionar(jugador, "Acabas de volver a aparecer junto al jugador despues de haber desaparecido un momento. Comentalo con tus palabras, sin dramatizar.", "Ya volvi. Que desorden.");
	}

	/** Si cae por debajo del mundo (no puede morir, pero se perderia para siempre), lo trae de vuelta. */
	private static void rescatarDelVacio(MinecraftServer servidor) {
		for (ServerLevel nivel : servidor.getAllLevels()) {
			List<Mob> perdidos = null;
			for (Entity e : nivel.getAllEntities())
				if (e instanceof Mob m && esJustinity(m) && m.isAlive() && m.getY() < nivel.getMinBuildHeight() - 10) {
					if (perdidos == null)
						perdidos = new ArrayList<>();
					perdidos.add(m);
				}
			if (perdidos == null)
				continue;
			for (Mob m : perdidos) {
				Player p = nivel.getNearestPlayer(m, 1024);
				if (p == null)
					continue;
				BlockPos pos = lugarLibre(nivel, p, 3);
				m.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, m.getYRot(), 0.0F);
				m.setDeltaMovement(Vec3.ZERO);
				m.fallDistance = 0.0F;
				m.setHealth(m.getMaxHealth());
				nivel.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 1.0, m.getZ(), 15, 0.3, 0.6, 0.3, 0.02);
			}
		}
	}

	/** Para el comando de pruebas: quita a Justinity del mundo para comprobar que vuelve. */
	public static boolean quitarParaPrueba(ServerPlayer jugador) {
		List<Mob> l = jugador.level().getEntitiesOfClass(Mob.class, jugador.getBoundingBox().inflate(96), e -> esJustinity(e) && e.isAlive());
		if (l.isEmpty())
			return false;
		l.get(0).discard();
		return true;
	}
}
