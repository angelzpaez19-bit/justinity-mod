package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Difficulty;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import net.mcreator.justinity.network.JustinityModVariables;

import com.mojang.logging.LogUtils;
import com.google.gson.reflect.TypeToken;
import com.google.gson.GsonBuilder;
import com.google.gson.Gson;

import org.slf4j.Logger;

import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.Set;
import java.util.Map;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.io.IOException;

/**
 * Justinity enemigo (enemigo fijo, afinidad -7 o menos): sin piedad. Va armado con espada de hierro, te persigue sin parar
 * (si te alejas mucho aparece cerca de ti), te dispara flechas de lejos, te ataca cuerpo a cuerpo y, si no puede llegar a ti,
 * rompe lo que TU construiste para abrirse paso (hasta 15 bloques por minuto). Solo toca bloques que colocaste tu (se registran
 * al colocarlos); nunca la naturaleza, ni bloques con inventario (cofres, hornos), ni camas, ni bloques durisimos.
 */
@EventBusSubscriber
public class JustinityEnemigo {
	private static final Logger LOG = LogUtils.getLogger();
	private static final Gson GSON = new GsonBuilder().create();

	private static final double AGRESION = 64; // mas lejos que esto aparece cerca de ti
	private static final double CERCA = 6;
	private static final double ARCO = 24; // alcance de sus flechas
	private static final long ESPERA_GOLPE = 20; // ticks entre golpes
	private static final long ESPERA_FLECHA = 40;
	private static final long ESPERA_APARECER = 600; // ticks lejos de ti antes de reaparecer a tu lado
	private static final int MAX_POR_MINUTO = 15; // bloques que puede romper por minuto
	private static final long MINUTO = 1200;
	private static final int RADIO_BLOQUES = 14;
	private static final float DUREZA_MAX = 10.0F;
	private static final float VELOCIDAD = 1.3F;
	private static final double ALCANCE = 3.6;
	private static final int PROTEGIDO_AL_REAPARECER = 100; // 5 segundos de respiro tras reaparecer o entrar al mundo

	private static final Map<String, Set<Long>> COLOCADOS = new ConcurrentHashMap<>();
	private static final Set<UUID> ARMADOS = ConcurrentHashMap.newKeySet();
	private static Path archivo;
	private static boolean sucio;

	private static final class Estado {
		BlockPos objetivo;
		long inicio;
		long duracion;
		long inicioObjetivo;
		long ultimoGolpe = -100000;
		long ultimoSonido = -100000;
		long ultimaNav = -100000;
		long ultimaBusqueda = -100000;
		long ultimoAtaque = -100000;
		long ultimaFlecha = -100000;
		long ultimoCamino = -100000;
		long lejosDesde = -1;
		long avisoAtaque = -100000;
		long avisoRotura = -100000;
		boolean alcanzable = true;
		ArrayDeque<Long> roturas = new ArrayDeque<>();
		Set<Long> ignorados = new HashSet<>();
	}

	private static final Map<UUID, Estado> ESTADOS = new ConcurrentHashMap<>();

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	private static Mob buscar(ServerPlayer p) {
		List<Mob> l = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(100), JustinityEnemigo::esJustinity);
		return l.isEmpty() ? null : l.get(0);
	}

	private static String clave(Level nivel) {
		return nivel.dimension().location().toString();
	}

	// ---------- registro de lo que construye el jugador (se guarda por mundo) ----------
	@SubscribeEvent
	public static void alIniciar(ServerStartedEvent event) {
		COLOCADOS.clear();
		archivo = event.getServer().getWorldPath(LevelResource.ROOT).resolve("justinity_bloques.json");
		try {
			if (Files.exists(archivo)) {
				Map<String, List<Long>> leido = GSON.fromJson(Files.readString(archivo, StandardCharsets.UTF_8), new TypeToken<LinkedHashMap<String, List<Long>>>() {
				}.getType());
				if (leido != null)
					for (Map.Entry<String, List<Long>> e : leido.entrySet()) {
						Set<Long> s = ConcurrentHashMap.newKeySet();
						s.addAll(e.getValue());
						COLOCADOS.put(e.getKey(), s);
					}
			}
		} catch (Exception e) {
			LOG.warn("[JustinityEnemigo] No se pudo leer el registro de bloques: {}", String.valueOf(e));
		}
	}

	@SubscribeEvent
	public static void alCerrar(ServerStoppedEvent event) {
		guardar();
		COLOCADOS.clear();
		ESTADOS.clear();
		ARMADOS.clear();
		archivo = null;
	}

	private static void guardar() {
		if (archivo == null)
			return;
		try {
			Map<String, List<Long>> salida = new LinkedHashMap<>();
			for (Map.Entry<String, Set<Long>> e : COLOCADOS.entrySet())
				salida.put(e.getKey(), new ArrayList<>(e.getValue()));
			Files.writeString(archivo, GSON.toJson(salida), StandardCharsets.UTF_8);
			sucio = false;
		} catch (IOException e) {
			LOG.warn("[JustinityEnemigo] No se pudo guardar el registro de bloques: {}", String.valueOf(e));
		}
	}

	@SubscribeEvent
	public static void alColocar(BlockEvent.EntityPlaceEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer) || !(event.getLevel() instanceof Level nivel))
			return;
		Block b = event.getPlacedBlock().getBlock();
		if (b instanceof CropBlock || b instanceof SaplingBlock)
			return; // la granja no cuenta como construccion
		COLOCADOS.computeIfAbsent(clave(nivel), k -> ConcurrentHashMap.newKeySet()).add(event.getPos().asLong());
		sucio = true;
	}

	@SubscribeEvent
	public static void alRomper(BlockEvent.BreakEvent event) {
		if (!(event.getLevel() instanceof Level nivel))
			return;
		Set<Long> s = COLOCADOS.get(clave(nivel));
		if (s != null && s.remove(event.getPos().asLong()))
			sucio = true;
	}

	// ---------- que bloques puede romper ----------
	private static boolean destruible(Level nivel, BlockPos pos) {
		Set<Long> s = COLOCADOS.get(clave(nivel));
		if (s == null || !s.contains(pos.asLong()))
			return false;
		BlockState st = nivel.getBlockState(pos);
		if (st.isAir()) { // ya no esta: se quita del registro
			s.remove(pos.asLong());
			sucio = true;
			return false;
		}
		if (st.getBlock() instanceof BedBlock || nivel.getBlockEntity(pos) != null)
			return false;
		float dureza = st.getDestroySpeed(nivel, pos);
		return dureza >= 0.0F && dureza <= DUREZA_MAX;
	}

	private static boolean expuesto(Level nivel, BlockPos pos) {
		for (Direction d : Direction.values()) {
			BlockPos n = pos.relative(d);
			if (nivel.getBlockState(n).getCollisionShape(nivel, n).isEmpty())
				return true;
		}
		return false;
	}

	/** El bloque tuyo que mas lo acerca a ti: cerca de el y, sobre todo, cerca de ti. */
	private static BlockPos elegir(Level nivel, Mob j, ServerPlayer p, Estado e) {
		BlockPos c = j.blockPosition();
		Set<Long> s = COLOCADOS.get(clave(nivel));
		if (s == null || s.isEmpty())
			return null;
		List<BlockPos> candidatos = new ArrayList<>();
		List<Double> puntajes = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(c.offset(-RADIO_BLOQUES, -6, -RADIO_BLOQUES), c.offset(RADIO_BLOQUES, 6, RADIO_BLOQUES))) {
			if (!s.contains(pos.asLong()) || e.ignorados.contains(pos.asLong()))
				continue;
			if (!destruible(nivel, pos) || !expuesto(nivel, pos))
				continue;
			Vec3 centro = Vec3.atCenterOf(pos);
			double d = j.distanceToSqr(centro) + 2.0 * p.distanceToSqr(centro);
			int i = 0;
			while (i < puntajes.size() && puntajes.get(i) < d)
				i++;
			puntajes.add(i, d);
			candidatos.add(i, pos.immutable());
		}
		for (int i = 0; i < Math.min(3, candidatos.size()); i++) {
			BlockPos pos = candidatos.get(i);
			if (j.getNavigation().createPath(pos, 1) != null)
				return pos;
			e.ignorados.add(pos.asLong());
		}
		return null;
	}

	private static boolean alAlcance(Level nivel, Mob j, BlockPos pos) {
		Vec3 ojo = j.getEyePosition();
		Vec3 centro = Vec3.atCenterOf(pos);
		if (ojo.distanceTo(centro) > ALCANCE)
			return false;
		BlockHitResult golpe = nivel.clip(new ClipContext(ojo, centro, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, j));
		return golpe.getType() == HitResult.Type.BLOCK && golpe.getBlockPos().equals(pos);
	}

	// ---------- ciclo (cada 2 ticks) ----------
	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		MinecraftServer servidor = event.getServer();
		int t = servidor.getTickCount();
		if (sucio && t % 6000 == 0)
			guardar();
		if (t % 2 != 0)
			return;
		for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
			UUID id = p.getUUID();
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			Estado e = ESTADOS.get(id);
			if (!v.justinity_enemigo_fijo || v.justinity_aliado_fijo) {
				if (e != null)
					limpiar(p, e);
				ESTADOS.remove(id);
				if (!ARMADOS.isEmpty()) { // ya no es enemigo: guarda la espada
					Mob j = buscar(p);
					if (j != null && ARMADOS.remove(j.getUUID()) && j.getMainHandItem().is(Items.IRON_SWORD))
						j.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}
				continue;
			}
			Mob j = buscar(p);
			if (j == null)
				continue;
			if (e == null) {
				e = new Estado();
				ESTADOS.put(id, e);
			}
			equipar(j);
			if (p.isCreative() || p.isSpectator() || p.level().getDifficulty() == Difficulty.PEACEFUL || p.tickCount < PROTEGIDO_AL_REAPARECER) {
				limpiar(p, e);
				continue;
			}
			long ahora = p.level().getGameTime();
			double d = j.distanceTo(p);
			if (d > AGRESION) { // te dejo atras: aparece cerca para seguir cazandote
				limpiar(p, e);
				if (e.lejosDesde < 0)
					e.lejosDesde = ahora;
				if (ahora - e.lejosDesde > ESPERA_APARECER) {
					e.lejosDesde = -1;
					aparecerCerca(p, j);
				}
				continue;
			}
			e.lejosDesde = -1;
			actualizarCamino(p, j, e, ahora);
			if (d <= 2.2) {
				limpiar(p, e);
				golpear(p, j, e, ahora);
			} else if (d <= CERCA && e.alcanzable) {
				limpiar(p, e);
				perseguir(p, j, e, ahora);
			} else {
				if (d <= ARCO)
					disparar(p, j, e, d, ahora);
				if (e.alcanzable)
					perseguir(p, j, e, ahora);
				else
					romper(p, j, e, ahora);
			}
		}
	}

	private static void equipar(Mob j) {
		if (j.getMainHandItem().isEmpty()) {
			j.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			ARMADOS.add(j.getUUID());
		}
	}

	private static void limpiar(ServerPlayer p, Estado e) {
		if (e.objetivo != null && p.level() instanceof ServerLevel sl) {
			List<Mob> l = sl.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(100), JustinityEnemigo::esJustinity);
			if (!l.isEmpty())
				sl.destroyBlockProgress(l.get(0).getId(), e.objetivo, -1);
		}
		e.objetivo = null;
	}

	private static void actualizarCamino(ServerPlayer p, Mob j, Estado e, long ahora) {
		if (ahora - e.ultimoCamino < 10)
			return;
		e.ultimoCamino = ahora;
		net.minecraft.world.level.pathfinder.Path ruta = j.getNavigation().createPath(p, 1);
		e.alcanzable = ruta != null && ruta.canReach();
	}

	private static void aparecerCerca(ServerPlayer p, Mob j) {
		Level n = p.level();
		for (int intento = 0; intento < 24; intento++) {
			double ang = ThreadLocalRandom.current().nextDouble() * Math.PI * 2.0;
			double radio = 18.0 + ThreadLocalRandom.current().nextDouble() * 10.0;
			int x = (int) Math.floor(p.getX() + Math.cos(ang) * radio);
			int z = (int) Math.floor(p.getZ() + Math.sin(ang) * radio);
			if (!n.isLoaded(new BlockPos(x, p.getBlockY(), z)))
				continue;
			for (int y = p.getBlockY() + 6; y >= p.getBlockY() - 8; y--) {
				BlockPos pos = new BlockPos(x, y, z);
				BlockPos suelo = pos.below();
				if (!n.getBlockState(suelo).getCollisionShape(n, suelo).isEmpty() && n.getBlockState(pos).getCollisionShape(n, pos).isEmpty()
						&& n.getBlockState(pos.above()).getCollisionShape(n, pos.above()).isEmpty() && n.getFluidState(pos).isEmpty()) {
					j.getNavigation().stop();
					j.teleportTo(x + 0.5, y, z + 0.5);
					return;
				}
			}
		}
	}

	// ---------- perseguirte, golpearte, dispararte ----------
	private static void perseguir(ServerPlayer p, Mob j, Estado e, long ahora) {
		j.getLookControl().setLookAt(p, 30.0F, 30.0F);
		if (ahora - e.ultimaNav >= 10 || j.getNavigation().isDone()) {
			e.ultimaNav = ahora;
			j.getNavigation().moveTo(p, VELOCIDAD);
		}
	}

	private static void golpear(ServerPlayer p, Mob j, Estado e, long ahora) {
		j.getLookControl().setLookAt(p, 30.0F, 30.0F);
		if (ahora - e.ultimoAtaque < ESPERA_GOLPE)
			return;
		e.ultimoAtaque = ahora;
		Difficulty dif = p.level().getDifficulty();
		float dano = dif == Difficulty.EASY ? 3.5F : dif == Difficulty.HARD ? 7.0F : 5.0F;
		j.swing(InteractionHand.MAIN_HAND);
		p.hurt(j.damageSources().mobAttack(j), dano);
		if (ahora - e.avisoAtaque > 3600) {
			e.avisoAtaque = ahora;
			JustinityIA.reaccionar(p, "Acabas de atacar al jugador: ya lo consideras tu enemigo para siempre y no lo disimulas.", "Ya te lo habia dicho.");
		}
	}

	private static void disparar(ServerPlayer p, Mob j, Estado e, double d, long ahora) {
		if (d <= CERCA || ahora - e.ultimaFlecha < ESPERA_FLECHA || !j.hasLineOfSight(p))
			return;
		e.ultimaFlecha = ahora;
		Level nivel = p.level();
		Arrow flecha = new Arrow(nivel, j, new ItemStack(Items.ARROW), null);
		double dx = p.getX() - j.getX();
		double dz = p.getZ() - j.getZ();
		double dy = p.getY(0.33) - flecha.getY();
		double h = Math.sqrt(dx * dx + dz * dz);
		flecha.shoot(dx, dy + h * 0.2, dz, 1.6F, 6.0F);
		flecha.pickup = AbstractArrow.Pickup.DISALLOWED;
		nivel.addFreshEntity(flecha);
		j.swing(InteractionHand.MAIN_HAND);
		nivel.playSound(null, j.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.HOSTILE, 1.0F, 1.0F / (ThreadLocalRandom.current().nextFloat() * 0.4F + 0.8F));
	}

	// ---------- abrirse paso rompiendo lo que construiste (con limite por minuto) ----------
	private static void romper(ServerPlayer p, Mob j, Estado e, long ahora) {
		Level nivel = p.level();
		if (!(nivel instanceof ServerLevel sl) || !sl.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING)) {
			perseguir(p, j, e, ahora);
			return;
		}
		if (e.objetivo == null) {
			while (!e.roturas.isEmpty() && ahora - e.roturas.peekFirst() > MINUTO)
				e.roturas.pollFirst();
			if (e.roturas.size() >= MAX_POR_MINUTO || ahora - e.ultimaBusqueda < 20) {
				perseguir(p, j, e, ahora);
				return;
			}
			e.ultimaBusqueda = ahora;
			e.objetivo = elegir(sl, j, p, e);
			if (e.objetivo == null) {
				if (e.ignorados.size() > 200)
					e.ignorados.clear();
				perseguir(p, j, e, ahora);
				return;
			}
			e.inicioObjetivo = ahora;
			e.inicio = -1;
		}
		if (!destruible(sl, e.objetivo)) {
			sl.destroyBlockProgress(j.getId(), e.objetivo, -1);
			e.objetivo = null;
			return;
		}
		Vec3 centro = Vec3.atCenterOf(e.objetivo);
		if (!alAlcance(sl, j, e.objetivo)) {
			e.inicio = -1;
			if (ahora - e.inicioObjetivo > 240) { // no llega: lo descarta
				e.ignorados.add(e.objetivo.asLong());
				sl.destroyBlockProgress(j.getId(), e.objetivo, -1);
				e.objetivo = null;
				return;
			}
			j.getLookControl().setLookAt(centro.x, centro.y, centro.z);
			if (ahora - e.ultimaNav >= 10 || j.getNavigation().isDone()) {
				e.ultimaNav = ahora;
				j.getNavigation().moveTo(centro.x, centro.y, centro.z, VELOCIDAD);
			}
			return;
		}
		j.getNavigation().stop();
		j.getLookControl().setLookAt(centro.x, centro.y, centro.z);
		BlockState st = sl.getBlockState(e.objetivo);
		if (e.inicio < 0) {
			e.inicio = ahora;
			// pica con fuerza: como una herramienta de hierro (velocidad 6)
			e.duracion = Math.max(6, Math.min(100, (long) (30.0F * st.getDestroySpeed(sl, e.objetivo) / 6.0F)));
		}
		if (ahora - e.ultimoGolpe >= 6) {
			e.ultimoGolpe = ahora;
			j.swing(InteractionHand.MAIN_HAND);
		}
		if (ahora - e.ultimoSonido >= 4) {
			e.ultimoSonido = ahora;
			sl.playSound(null, e.objetivo, st.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.5F, 0.75F);
		}
		int etapa = (int) Math.min(9, (ahora - e.inicio) * 10 / Math.max(1, e.duracion));
		sl.destroyBlockProgress(j.getId(), e.objetivo, etapa);
		if (ahora - e.inicio < e.duracion)
			return;

		sl.destroyBlockProgress(j.getId(), e.objetivo, -1);
		Block.dropResources(st, sl, e.objetivo, null, j, ItemStack.EMPTY); // lo que suelta queda en el suelo
		sl.destroyBlock(e.objetivo, false, j);
		Set<Long> s = COLOCADOS.get(clave(sl));
		if (s != null)
			s.remove(e.objetivo.asLong());
		sucio = true;
		e.roturas.addLast(ahora);
		e.objetivo = null;
		JustinityMemoria.contar(p, "rompi cosas que el construyo, por rencor");
		if (ahora - e.avisoRotura > 3600) {
			e.avisoRotura = ahora;
			JustinityIA.reaccionar(p, "Estas rompiendo lo que construyo el jugador para llegar a el, porque lo consideras tu enemigo. Dilo con rencor, sin groserias fuertes.", "Esto pasa por tratarme asi.");
		}
	}
}
