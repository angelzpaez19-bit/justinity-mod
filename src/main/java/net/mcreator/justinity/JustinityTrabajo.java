package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;

import net.mcreator.justinity.network.JustinityModVariables;

import java.util.regex.Pattern;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import java.util.Set;
import java.util.Map;
import java.util.List;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.ArrayDeque;

/**
 * Trabajos de Justinity (solo aliado, por orden del chat), hechos como los haria un jugador:
 * camina hasta el bloque, lo mira, lo golpea el tiempo que tardaria con esa herramienta, los items caen al suelo,
 * los recoge caminando y los guarda en SU mochila (JustinityInventario). Con pico mina; con hacha tala tronco por tronco.
 */
@EventBusSubscriber
public class JustinityTrabajo {
	private static final Pattern P_MINAR = Pattern.compile("\\b(minemos|minar|mina conmigo|a minar|ponte a minar|empieza a minar|ayudame a minar|vamos a minar|picar|vamos a picar)\\b|^\\s*(mina|pica)\\s*$");
	private static final Pattern P_TALAR = Pattern.compile("\\b(talar|talemos|a talar|tala arboles|tala conmigo|ponte a talar|empieza a talar|corta arboles|cortar arboles|vamos a talar)\\b|^\\s*tala\\s*$");
	private static final Pattern P_PARAR = Pattern.compile("\\b(deja de minar|deja de talar|ya no mines|ya no tales|para de minar|para de talar|descansa|ya basta|ya es suficiente|suficiente)\\b");

	private static final int RADIO_MINERAL = 8; // minerales cerca del jugador
	private static final int RADIO_PIEDRA = 4; // piedra solo muy cerca del jugador
	private static final int RADIO_ARBOL = 12;
	private static final int ALTURA_TRONCO = 4; // hasta cuantos bloques sobre la base alcanza desde el suelo
	private static final double ALCANCE = 3.6; // como un jugador, un poco menos de 4.5
	private static final int MAX_TRONCOS = 60;

	private enum Tipo {
		MINAR, TALAR
	}

	private enum Fase {
		BUSCAR, ACERCAR, PICAR, RECOGER
	}

	private static final class Estado {
		Tipo tipo;
		Fase fase = Fase.BUSCAR;
		BlockPos objetivo;
		List<BlockPos> arbol = new ArrayList<>();
		BlockPos base; // tronco mas bajo del arbol que esta talando
		BlockPos ultimaRotura;
		long inicio; // cuando empezo a golpear el bloque actual
		long duracion; // cuanto tarda ese bloque con su herramienta
		long inicioFase;
		long pausa; // pequeno respiro entre bloques, como una persona
		long ultimoGolpe = -100000;
		long ultimoSonido = -100000;
		long ultimaNav = -100000;
		long ultimaBusqueda = -100000;
		long ultimoAviso = -100000;
		int fallos;
		Set<Long> ignorados = new HashSet<>();
	}

	private static final Map<UUID, Estado> ESTADOS = new ConcurrentHashMap<>();

	/** Lo usa JustinityMemoria para no mandarlo a seguirte mientras trabaja en algo concreto. */
	public static boolean ocupado(UUID id) {
		Estado e = ESTADOS.get(id);
		return e != null && e.fase != Fase.BUSCAR;
	}

	public static void parar(UUID id) {
		ESTADOS.remove(id);
	}

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	private static Mob buscar(ServerPlayer p) {
		List<Mob> l = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(100), JustinityTrabajo::esJustinity);
		return l.isEmpty() ? null : l.get(0);
	}

	// ---------- ordenes por chat (texto ya en minusculas y sin acentos) ----------
	/** Devuelve true si el mensaje era una orden de trabajo (ya dejo lista su reaccion). */
	public static boolean orden(ServerPlayer p, String t) {
		UUID id = p.getUUID();
		boolean minar = P_MINAR.matcher(t).find();
		boolean talar = !minar && P_TALAR.matcher(t).find();
		if (!minar && !talar) {
			if (P_PARAR.matcher(t).find() && ESTADOS.containsKey(id)) {
				ESTADOS.remove(id);
				JustinityMemoria.ponerAccion(id, "El jugador te pidio que dejes de trabajar y lo dejas: ya no minas ni talas.", "Vale, paro.");
				JustinityMemoria.recordar(p, "me pidio que dejara de trabajar y pare");
				return true;
			}
			return false;
		}
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		String trabajo = minar ? "minar" : "talar";
		if (!v.justinity_aliado_fijo || v.justinity_enemigo_fijo) {
			JustinityMemoria.ponerAccion(id, "El jugador te mando a " + trabajo + ", pero no eres su aliado: te niegas, no eres su empleado.", "No soy tu empleado.");
			return true;
		}
		if (v.justinity_animo < -2) {
			JustinityMemoria.ponerAccion(id, "El jugador te mando a " + trabajo + " pero estas molesto con el y no tienes ganas de ayudarlo ahora.", "Ahora no. Estoy molesto.");
			return true;
		}
		ItemStack herramienta = JustinityInventario.herramienta(p);
		boolean tiene = minar ? herramienta.is(ItemTags.PICKAXES) : herramienta.is(ItemTags.AXES);
		if (!tiene) {
			String falta = minar ? "un pico" : "un hacha";
			JustinityMemoria.ponerAccion(id, "El jugador te mando a " + trabajo + " pero no tienes " + falta + " en tu equipo. Dile que necesitas " + falta + " y que te lo ponga en tu equipo (clic derecho con la mano vacia).",
					"No tengo " + falta + ".");
			return true;
		}
		Estado e = new Estado();
		e.tipo = minar ? Tipo.MINAR : Tipo.TALAR;
		ESTADOS.put(id, e);
		JustinityMemoria.empezarASeguir(id);
		JustinityMemoria.ponerAccion(id, minar ? "El jugador te pidio que lo ayudes a minar y ACEPTASTE: vas a picar minerales y piedra cerca de el y a guardar lo que saques en tu mochila; luego el puede pedirtelo."
				: "El jugador te pidio que talas arboles y ACEPTASTE: vas a talar los arboles cercanos tronco por tronco y a guardar la madera en tu mochila; luego el puede pedirtela.", minar ? "Vale, a minar." : "Vale, a talar.");
		JustinityMemoria.recordar(p, minar ? "me pidio que minara con el y acepte" : "me pidio que talara arboles y acepte");
		return true;
	}

	// ---------- ciclo de trabajo (cada 2 ticks) ----------
	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		if (ESTADOS.isEmpty() || event.getServer().getTickCount() % 2 != 0)
			return;
		for (Map.Entry<UUID, Estado> entrada : ESTADOS.entrySet()) {
			UUID id = entrada.getKey();
			Estado e = entrada.getValue();
			ServerPlayer p = event.getServer().getPlayerList().getPlayer(id);
			if (p == null) {
				ESTADOS.remove(id);
				continue;
			}
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			if (!v.justinity_aliado_fijo || v.justinity_enemigo_fijo || v.justinity_animo < -4) {
				ESTADOS.remove(id);
				continue;
			}
			Mob j = buscar(p);
			if (j == null)
				continue;
			ItemStack herramienta = JustinityInventario.herramienta(p);
			boolean correcta = e.tipo == Tipo.MINAR ? herramienta.is(ItemTags.PICKAXES) : herramienta.is(ItemTags.AXES);
			if (!correcta) { // se le rompio o se la quitaron
				ESTADOS.remove(id);
				quitarGrieta(j, e);
				JustinityIA.reaccionar(p, "Ibas ayudando al jugador a trabajar, pero ya no tienes la herramienta (se rompio o te la quitaron), asi que paras.", "Me quede sin herramienta.");
				continue;
			}
			long ahora = p.level().getGameTime();
			recogerCercanos(p, j);
			if (JustinityAliado.enCombate(id)) { // pelear es primero
				quitarGrieta(j, e);
				e.objetivo = null;
				e.fase = Fase.BUSCAR;
				continue;
			}
			if (ahora < e.pausa)
				continue;
			switch (e.fase) {
				case BUSCAR :
					fraseBuscar(p, j, e, herramienta, ahora);
					break;
				case ACERCAR :
					acercar(p, j, e, herramienta, ahora);
					break;
				case PICAR :
					picar(p, j, e, herramienta, ahora);
					break;
				case RECOGER :
					recoger(p, j, e, ahora);
					break;
			}
		}
	}

	private static void quitarGrieta(Mob j, Estado e) {
		if (e.objetivo != null && j.level() instanceof ServerLevel sl)
			sl.destroyBlockProgress(j.getId(), e.objetivo, -1);
	}

	// ---------- 1. elegir que trabajar ----------
	private static void fraseBuscar(ServerPlayer p, Mob j, Estado e, ItemStack herramienta, long ahora) {
		Level nivel = p.level();
		// si esta talando un arbol, sigue con el siguiente tronco
		if (e.tipo == Tipo.TALAR && !e.arbol.isEmpty()) {
			BlockPos siguiente = siguienteTronco(nivel, e, j);
			if (siguiente != null) {
				e.objetivo = siguiente;
				e.fase = Fase.ACERCAR;
				e.inicioFase = ahora;
				return;
			}
			terminarArbol(p, j, e);
		}
		if (ahora - e.ultimaBusqueda < 20)
			return; // busca una vez por segundo
		e.ultimaBusqueda = ahora;
		boolean hallado = e.tipo == Tipo.MINAR ? buscarMina(nivel, p, j, e, herramienta) : buscarArbol(nivel, p, j, e, herramienta);
		if (hallado) {
			e.fallos = 0;
			e.fase = Fase.ACERCAR;
			e.inicioFase = ahora;
			return;
		}
		e.fallos++;
		if (e.fallos >= 8 && ahora - e.ultimoAviso > 2400) {
			e.ultimoAviso = ahora;
			e.fallos = 0;
			JustinityIA.reaccionar(p, e.tipo == Tipo.MINAR ? "Llevas un rato buscando y ya no ves minerales ni piedra que sacar cerca del jugador." : "Llevas un rato buscando y ya no ves arboles que talar cerca del jugador.",
					e.tipo == Tipo.MINAR ? "Aqui ya no hay nada que sacar." : "Ya no veo arboles por aqui.");
		}
		if (e.ignorados.size() > 300)
			e.ignorados.clear();
	}

	private static boolean expuesto(Level nivel, BlockPos pos) {
		boolean aire = false;
		for (Direction d : Direction.values()) {
			BlockPos n = pos.relative(d);
			if (!nivel.getFluidState(n).isEmpty())
				return false; // agua o lava detras: no se abre
			if (nivel.getBlockState(n).getCollisionShape(nivel, n).isEmpty())
				aire = true;
		}
		return aire;
	}

	private static boolean buscarMina(Level nivel, ServerPlayer p, Mob j, Estado e, ItemStack herramienta) {
		BlockPos c = p.blockPosition();
		List<BlockPos> candidatos = new ArrayList<>();
		List<Double> puntajes = new ArrayList<>();
		int r = RADIO_MINERAL;
		for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -4, -r), c.offset(r, 5, r))) {
			if (e.ignorados.contains(pos.asLong()))
				continue;
			BlockState st = nivel.getBlockState(pos);
			if (st.isAir())
				continue;
			boolean mineral = st.is(Tags.Blocks.ORES);
			boolean piedra = !mineral && st.is(BlockTags.BASE_STONE_OVERWORLD) && nivel.getBrightness(LightLayer.SKY, pos) == 0 && Math.abs(pos.getX() - c.getX()) <= RADIO_PIEDRA
					&& Math.abs(pos.getZ() - c.getZ()) <= RADIO_PIEDRA && pos.getY() >= c.getY() - 1 && pos.getY() <= c.getY() + 2;
			if (!mineral && !piedra)
				continue;
			if (pos.equals(c) || pos.equals(c.below()) || pos.equals(c.above()))
				continue;
			if (!herramienta.isCorrectToolForDrops(st) || !expuesto(nivel, pos))
				continue;
			double d = j.distanceToSqr(Vec3.atCenterOf(pos)) + (piedra ? 200 : 0);
			int i = 0;
			while (i < puntajes.size() && puntajes.get(i) < d)
				i++;
			puntajes.add(i, d);
			candidatos.add(i, pos.immutable());
		}
		for (int i = 0; i < Math.min(5, candidatos.size()); i++) {
			BlockPos pos = candidatos.get(i);
			if (j.getNavigation().createPath(pos, 1) == null) {
				e.ignorados.add(pos.asLong());
				continue;
			}
			e.objetivo = pos;
			return true;
		}
		return false;
	}

	// ---------- arboles ----------
	private static List<BlockPos> racimo(Level nivel, BlockPos inicio) {
		List<BlockPos> lista = new ArrayList<>();
		Set<Long> visto = new HashSet<>();
		ArrayDeque<BlockPos> cola = new ArrayDeque<>();
		cola.add(inicio);
		visto.add(inicio.asLong());
		while (!cola.isEmpty() && lista.size() < MAX_TRONCOS) {
			BlockPos a = cola.poll();
			lista.add(a);
			for (int dx = -1; dx <= 1; dx++)
				for (int dy = 0; dy <= 1; dy++)
					for (int dz = -1; dz <= 1; dz++) {
						BlockPos b = a.offset(dx, dy, dz);
						if (visto.add(b.asLong()) && nivel.getBlockState(b).is(BlockTags.LOGS))
							cola.add(b);
					}
		}
		return lista;
	}

	private static boolean arbolNatural(Level nivel, List<BlockPos> troncos) {
		for (BlockPos t : troncos)
			for (Direction d : Direction.values()) {
				BlockState n = nivel.getBlockState(t.relative(d));
				if (n.getBlock() instanceof LeavesBlock && !n.getValue(LeavesBlock.PERSISTENT))
					return true;
			}
		return false;
	}

	private static boolean buscarArbol(Level nivel, ServerPlayer p, Mob j, Estado e, ItemStack herramienta) {
		BlockPos c = p.blockPosition();
		int r = RADIO_ARBOL;
		List<BlockPos> candidatos = new ArrayList<>();
		List<Double> puntajes = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(c.offset(-r, -3, -r), c.offset(r, 6, r))) {
			if (e.ignorados.contains(pos.asLong()) || !nivel.getBlockState(pos).is(BlockTags.LOGS))
				continue;
			double d = j.distanceToSqr(Vec3.atCenterOf(pos));
			int i = 0;
			while (i < puntajes.size() && puntajes.get(i) < d)
				i++;
			puntajes.add(i, d);
			candidatos.add(i, pos.immutable());
		}
		int probados = 0;
		for (BlockPos pos : candidatos) {
			if (probados >= 6)
				break;
			if (e.ignorados.contains(pos.asLong()))
				continue;
			probados++;
			List<BlockPos> tronco = racimo(nivel, pos);
			for (BlockPos t : tronco)
				e.ignorados.add(t.asLong()); // ya analizado
			if (!arbolNatural(nivel, tronco))
				continue; // parece una construccion del jugador: no se toca
			BlockPos base = tronco.get(0);
			for (BlockPos t : tronco)
				if (t.getY() < base.getY() || (t.getY() == base.getY() && j.distanceToSqr(Vec3.atCenterOf(t)) < j.distanceToSqr(Vec3.atCenterOf(base))))
					base = t;
			if (j.getNavigation().createPath(base, 1) == null)
				continue;
			for (BlockPos t : tronco)
				e.ignorados.remove(t.asLong());
			e.arbol = tronco;
			e.base = base;
			e.objetivo = base;
			return true;
		}
		return false;
	}

	/** El siguiente tronco que alcanza desde el suelo: de abajo hacia arriba, como lo haria un jugador. */
	private static BlockPos siguienteTronco(Level nivel, Estado e, Mob j) {
		e.arbol.removeIf(b -> !nivel.getBlockState(b).is(BlockTags.LOGS));
		BlockPos mejor = null;
		for (BlockPos b : e.arbol) {
			if (b.getY() - e.base.getY() > ALTURA_TRONCO)
				continue;
			if (mejor == null || b.getY() < mejor.getY() || (b.getY() == mejor.getY() && j.distanceToSqr(Vec3.atCenterOf(b)) < j.distanceToSqr(Vec3.atCenterOf(mejor))))
				mejor = b;
		}
		return mejor;
	}

	private static void terminarArbol(ServerPlayer p, Mob j, Estado e) {
		Level nivel = p.level();
		BlockPos base = e.base;
		// lo que quedo fuera de su alcance no se vuelve a intentar
		for (BlockPos b : e.arbol)
			e.ignorados.add(b.asLong());
		e.arbol = new ArrayList<>();
		e.base = null;
		if (base == null || !nivel.getBlockState(base).isAir() || !nivel.getBlockState(base.below()).is(BlockTags.DIRT))
			return;
		// si lleva un brote en la mochila, lo planta donde estaba el tronco
		ItemStack brote = JustinityInventario.tomarUno(p.getUUID(), s -> s.getItem() instanceof BlockItem bi && bi.getBlock() instanceof SaplingBlock);
		if (brote.isEmpty())
			return;
		BlockState estado = ((BlockItem) brote.getItem()).getBlock().defaultBlockState();
		if (estado.canSurvive(nivel, base)) {
			nivel.setBlock(base, estado, 3);
			nivel.playSound(null, base, estado.getSoundType().getPlaceSound(), SoundSource.NEUTRAL, 0.8F, 1.0F);
			j.swing(InteractionHand.MAIN_HAND);
		} else {
			JustinityInventario.almacenar(p.getUUID(), brote);
		}
	}

	// ---------- 2. caminar hasta el bloque ----------
	private static boolean alAlcance(Level nivel, Mob j, BlockPos pos) {
		Vec3 ojo = j.getEyePosition();
		Vec3 centro = Vec3.atCenterOf(pos);
		if (ojo.distanceTo(centro) > ALCANCE)
			return false;
		BlockHitResult golpe = nivel.clip(new ClipContext(ojo, centro, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, j));
		return golpe.getType() == HitResult.Type.BLOCK && golpe.getBlockPos().equals(pos);
	}

	private static boolean valido(Level nivel, Estado e) {
		if (e.objetivo == null)
			return false;
		BlockState st = nivel.getBlockState(e.objetivo);
		return !st.isAir() && (e.tipo == Tipo.MINAR || st.is(BlockTags.LOGS));
	}

	private static void acercar(ServerPlayer p, Mob j, Estado e, ItemStack herramienta, long ahora) {
		Level nivel = p.level();
		if (!valido(nivel, e)) {
			e.objetivo = null;
			e.fase = Fase.BUSCAR;
			return;
		}
		Vec3 centro = Vec3.atCenterOf(e.objetivo);
		if (alAlcance(nivel, j, e.objetivo)) {
			j.getNavigation().stop();
			BlockState st = nivel.getBlockState(e.objetivo);
			float velocidad = Math.max(1.0F, herramienta.getDestroySpeed(st));
			// igual que en el juego: 30 * dureza / velocidad de la herramienta (ticks)
			e.duracion = Math.max(6, (long) (30.0F * Math.max(0.1F, st.getDestroySpeed(nivel, e.objetivo)) / velocidad));
			e.inicio = ahora;
			e.fase = Fase.PICAR;
			return;
		}
		if (ahora - e.inicioFase > 240) { // no logra llegar: lo descarta
			e.ignorados.add(e.objetivo.asLong());
			if (e.tipo == Tipo.TALAR)
				e.arbol.remove(e.objetivo);
			e.objetivo = null;
			e.fase = Fase.BUSCAR;
			return;
		}
		j.getLookControl().setLookAt(centro.x, centro.y, centro.z);
		if (ahora - e.ultimaNav >= 10 || j.getNavigation().isDone()) {
			e.ultimaNav = ahora;
			j.getNavigation().moveTo(centro.x, centro.y, centro.z, 1.0);
		}
	}

	// ---------- 3. golpear el bloque ----------
	private static void picar(ServerPlayer p, Mob j, Estado e, ItemStack herramienta, long ahora) {
		Level nivel = p.level();
		if (!(nivel instanceof ServerLevel sl))
			return;
		if (!valido(nivel, e)) {
			quitarGrieta(j, e);
			e.objetivo = null;
			e.fase = Fase.BUSCAR;
			return;
		}
		if (!alAlcance(nivel, j, e.objetivo)) { // se movio o algo se interpuso
			quitarGrieta(j, e);
			e.fase = Fase.ACERCAR;
			e.inicioFase = ahora;
			return;
		}
		Vec3 centro = Vec3.atCenterOf(e.objetivo);
		j.getLookControl().setLookAt(centro.x, centro.y, centro.z);
		BlockState st = sl.getBlockState(e.objetivo);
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

		// se rompe: los items caen al suelo como siempre
		sl.destroyBlockProgress(j.getId(), e.objetivo, -1);
		BlockEntity be = sl.getBlockEntity(e.objetivo);
		Block.dropResources(st, sl, e.objetivo, be, j, herramienta);
		sl.destroyBlock(e.objetivo, false, j);
		herramienta.hurtAndBreak(1, j, EquipmentSlot.MAINHAND);
		if (herramienta.isEmpty())
			JustinityInventario.guardar();
		JustinityMemoria.contar(p, e.tipo == Tipo.MINAR ? "lo ayude a minar" : "lo ayude a talar");
		e.ultimaRotura = e.objetivo;
		if (e.tipo == Tipo.TALAR)
			e.arbol.remove(e.objetivo);
		e.objetivo = null;
		e.fase = Fase.RECOGER;
		e.inicioFase = ahora;
		e.pausa = ahora + 4 + ThreadLocalRandom.current().nextInt(8); // un respiro antes de seguir
	}

	// ---------- 4. recoger lo que cayo ----------
	private static ItemEntity botinCerca(Level nivel, Vec3 centro, double radio) {
		List<ItemEntity> l = nivel.getEntitiesOfClass(ItemEntity.class, new AABB(centro, centro).inflate(radio), i -> i.isAlive() && !i.hasPickUpDelay());
		ItemEntity mejor = null;
		double d = Double.MAX_VALUE;
		for (ItemEntity i : l) {
			double x = i.position().distanceToSqr(centro);
			if (x < d) {
				d = x;
				mejor = i;
			}
		}
		return mejor;
	}

	private static void recoger(ServerPlayer p, Mob j, Estado e, long ahora) {
		Level nivel = p.level();
		Vec3 centro = e.ultimaRotura != null ? Vec3.atCenterOf(e.ultimaRotura) : j.position();
		ItemEntity item = botinCerca(nivel, centro, 6);
		if (item == null || ahora - e.inicioFase > 120) {
			e.fase = Fase.BUSCAR;
			return;
		}
		if (!JustinityInventario.puedeAlmacenar(p.getUUID(), item.getItem())) {
			ESTADOS.remove(p.getUUID());
			JustinityIA.reaccionar(p, "Ibas ayudando al jugador a trabajar pero tu mochila esta llena y no te cabe nada mas, asi que paras. El puede vaciarla con clic derecho en ti.", "Mi mochila esta llena.");
			return;
		}
		j.getLookControl().setLookAt(item.getX(), item.getY(), item.getZ());
		if (j.distanceTo(item) > 1.2 && (ahora - e.ultimaNav >= 6 || j.getNavigation().isDone())) {
			e.ultimaNav = ahora;
			j.getNavigation().moveTo(item.getX(), item.getY(), item.getZ(), 1.0);
		}
	}

	/** Si pasa sobre un item del suelo lo toma (con su sonido y animacion), igual que un jugador. */
	private static void recogerCercanos(ServerPlayer p, Mob j) {
		Level nivel = p.level();
		List<ItemEntity> l = nivel.getEntitiesOfClass(ItemEntity.class, j.getBoundingBox().inflate(1.2, 0.5, 1.2), i -> i.isAlive() && !i.hasPickUpDelay());
		for (ItemEntity item : l) {
			ItemStack contenido = item.getItem();
			if (contenido.isEmpty() || !JustinityInventario.puedeAlmacenar(p.getUUID(), contenido))
				continue;
			ItemStack resto = JustinityInventario.almacenar(p.getUUID(), contenido);
			int tomados = contenido.getCount() - resto.getCount();
			if (tomados <= 0)
				continue;
			j.take(item, tomados);
			nivel.playSound(null, j.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.2F, 1.0F + ThreadLocalRandom.current().nextFloat() * 1.4F);
			if (resto.isEmpty())
				item.discard();
			else
				item.setItem(resto);
		}
	}
}
