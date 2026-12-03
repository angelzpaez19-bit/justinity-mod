package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.util.Mth;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Holder;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.level.block.SaplingBlock;
import java.util.function.Supplier;
import java.util.function.Predicate;
import net.minecraft.tags.ItemTags;
import java.util.regex.Pattern;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionHand;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;

import net.mcreator.justinity.network.JustinityModVariables;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Comportamiento de Justinity cuando es aliado fijo: te sigue solo, pelea contra los enemigos que
 * te amenazan, te avisa cuando estas herido y de vez en cuando te regala algo.
 * "quedate" y "sigueme" por chat siguen funcionando (ver JustinityMemoria).
 */
@EventBusSubscriber
public class JustinityAliado {
	private static final float DANO_PUNOS = 2.0F; // sin arma: 1 corazon por golpe
	private static final long ESPERA_GOLPE = 20; // ticks entre golpes
	private static final double RADIO_AMENAZA = 12; // enemigos a esta distancia del jugador
	private static final double RADIO_ALCANCE = 16; // y a esta distancia de el
	private static final double RADIO_QUIETO = 6; // si le pediste que se quedara, solo defiende cerca de el
	private static final long REGALO_MIN = 6000; // 5 minutos
	private static final long REGALO_MAX = 12000; // 10 minutos

	private static final String[] FRASES_REGALO = {"Toma, lo encontre por ahi.", "Esto es para ti.", "Me sobraba. Tomalo.", "Pense que te serviria."};
	private static final String[] FRASES_HERIDO = {"Aguanta, yo me encargo.", "Atras, yo me ocupo.", "Estas herido. Dejame esto a mi."};

	private static final Set<UUID> EN_COMBATE = ConcurrentHashMap.newKeySet();
	private static final Map<UUID, Boolean> VISTO = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> PROXIMO_REGALO = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> ULTIMO_AVISO = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> ULTIMO_GOLPE = new ConcurrentHashMap<>(); // por jugador

	/** Lo usa JustinityMemoria para no mandarlo a seguirte mientras pelea. */
	public static boolean enCombate(UUID id) {
		return EN_COMBATE.contains(id);
	}

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	private static boolean esAmenaza(Mob e) {
		if (!(e instanceof Enemy) || esJustinity(e) || !e.isAlive())
			return false;
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		String id = k == null ? "" : k.getPath();
		// los slimes son amigos suyos; piglins zombificados y endermans solo atacan si se les provoca
		return !(id.equals("slime") || id.equals("zombified_piglin") || id.equals("enderman"));
	}

	private static Mob buscarJustinity(ServerPlayer p) {
		List<Mob> l = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(100), e -> esJustinity(e));
		return l.isEmpty() ? null : l.get(0);
	}

	private static void corazones(Mob j, int n) {
		if (j.level() instanceof ServerLevel nivel)
			nivel.sendParticles(ParticleTypes.HEART, j.getX(), j.getY() + j.getBbHeight() + 0.2, j.getZ(), n, 0.4, 0.3, 0.4, 0.02);
	}

	private static String azar(String[] frases) {
		return frases[ThreadLocalRandom.current().nextInt(frases.length)];
	}

	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		int t = event.getServer().getTickCount();
		if (t % 10 != 0)
			return;
		for (ServerPlayer p : event.getServer().getPlayerList().getPlayers()) {
			UUID id = p.getUUID();
			JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
			boolean aliado = v.justinity_aliado_fijo && !v.justinity_enemigo_fijo;
			Boolean antes = VISTO.put(id, aliado);
			if (!aliado) {
				EN_COMBATE.remove(id);
				continue;
			}
			Mob j = buscarJustinity(p);
			if (j == null)
				continue;
			long ahora = p.level().getGameTime();

			// recien se volvio aliado (o recien entraste al mundo): empieza a seguirte
			if (antes == null || !antes) {
				JustinityMemoria.empezarASeguir(id);
				PROXIMO_REGALO.put(id, ahora + REGALO_MIN);
				if (antes != null) { // el cambio ocurrio en vivo
					JustinityIA.reaccionar(p, "Acabas de decidir que el jugador es tu aliado para siempre: a partir de ahora lo seguiras y lo cubriras en las peleas.", "Cuenta conmigo. Te sigo y te cubro.");
					JustinityMemoria.recordar(p, "decidi ser su aliado y empece a seguirlo");
					corazones(j, 10);
				}
			}

			JustinityInventario.aplicar(p, j);
			combate(p, j, ahora);
			regalo(p, j, v, ahora);
		}
	}

	private static void combate(ServerPlayer p, Mob j, long ahora) {
		UUID id = p.getUUID();
		boolean sigue = JustinityMemoria.estaSiguiendo(id);
		AABB caja = p.getBoundingBox().inflate(RADIO_AMENAZA);
		List<Mob> enemigos = p.level().getEntitiesOfClass(Mob.class, caja, JustinityAliado::esAmenaza);
		Mob objetivo = null;
		double mejor = Double.MAX_VALUE;
		for (Mob e : enemigos) {
			double d = e.distanceTo(j);
			double limite = sigue ? RADIO_ALCANCE : RADIO_QUIETO;
			if (d <= limite && d < mejor) {
				mejor = d;
				objetivo = e;
			}
		}
		if (objetivo == null) {
			EN_COMBATE.remove(id);
			return;
		}
		EN_COMBATE.add(id);
		j.heal(0.5F); // aguanta mas peleando de tu lado
		j.getLookControl().setLookAt(objetivo, 30.0F, 30.0F);

		// aviso si estas herido
		if (p.getHealth() <= 6.0F) {
			Long ult = ULTIMO_AVISO.get(id);
			if (ult == null || ahora - ult > 600) {
				ULTIMO_AVISO.put(id, ahora);
				JustinityIA.reaccionar(p, "El jugador esta herido (le quedan pocos corazones) y hay enemigos cerca. Vas a pelear tu: dile que aguante.", azar(FRASES_HERIDO));
			}
		}

		if (mejor > 2.2) {
			j.getNavigation().moveTo(objetivo, 1.25);
			return;
		}
		j.getNavigation().stop();
		Long ult = ULTIMO_GOLPE.get(id);
		if (ult != null && ahora - ult < ESPERA_GOLPE)
			return;
		ULTIMO_GOLPE.put(id, ahora);
		j.swing(InteractionHand.MAIN_HAND);
		ItemStack arma = JustinityInventario.herramienta(p);
		objetivo.hurt(j.damageSources().mobAttack(j), danoDe(arma));
		if (!arma.isEmpty() && arma.isDamageableItem()) {
			arma.hurtAndBreak(1, j, EquipmentSlot.MAINHAND);
			if (arma.isEmpty())
				JustinityInventario.guardar();
		}
	}

	// Sin arma pega flojito; con espada, hacha o pico pega segun el item.
	private static float danoDe(ItemStack s) {
		if (s.isEmpty())
			return DANO_PUNOS;
		double[] total = {1.0};
		s.forEachModifier(EquipmentSlot.MAINHAND, (atributo, mod) -> {
			if (atributo.is(Attributes.ATTACK_DAMAGE) && mod.operation() == AttributeModifier.Operation.ADD_VALUE)
				total[0] += mod.amount();
		});
		return (float) Math.max(DANO_PUNOS, total[0]);
	}

	private static void regalo(ServerPlayer p, Mob j, JustinityModVariables.PlayerVariables v, long ahora) {
		UUID id = p.getUUID();
		Long proximo = PROXIMO_REGALO.get(id);
		if (proximo == null) {
			PROXIMO_REGALO.put(id, ahora + REGALO_MIN);
			return;
		}
		if (ahora < proximo || EN_COMBATE.contains(id) || v.justinity_animo < 0 || j.distanceTo(p) > 10)
			return;
		PROXIMO_REGALO.put(id, ahora + REGALO_MIN + ThreadLocalRandom.current().nextLong(REGALO_MAX - REGALO_MIN));
		ItemStack pila = generarRegalo("algo");
		entregar(p, j, pila);
		JustinityIA.reaccionar(p, "Le acabas de lanzar al jugador " + pila.getCount() + " x " + pila.getHoverName().getString() + " como regalo, porque eres su aliado y quisiste tener un detalle.", azar(FRASES_REGALO));
		JustinityMemoria.contar(p, "le di regalos como aliado");
	}

	/** Lanza el item hacia el jugador, con su animacion y sonido. */
	private static void entregar(ServerPlayer p, Mob j, ItemStack pila) {
		ItemEntity item = new ItemEntity(j.level(), j.getX(), j.getY() + 0.6, j.getZ(), pila);
		item.setPickUpDelay(20);
		item.setDeltaMovement((p.getX() - j.getX()) * 0.08, 0.2, (p.getZ() - j.getZ()) * 0.08);
		j.level().addFreshEntity(item);
		j.swing(InteractionHand.MAIN_HAND);
		j.level().playSound(null, j.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.8F, 1.0F);
		corazones(j, 5);
	}

	/** Algo que "encontro por ahi": comida, flechas, bloques, pociones o algun extra. */
	private static ItemStack generarRegalo(String categoria) {
		ThreadLocalRandom r = ThreadLocalRandom.current();
		if (categoria.equals("algo")) {
			int x = r.nextInt(100);
			categoria = x < 35 ? "comida" : x < 55 ? "flechas" : x < 75 ? "bloques" : x < 90 ? "pocion" : "extra";
		}
		switch (categoria) {
			case "comida" : {
				Item[] l = {Items.BREAD, Items.COOKED_BEEF, Items.COOKED_PORKCHOP, Items.BAKED_POTATO, Items.APPLE, Items.COOKED_CHICKEN, Items.GOLDEN_CARROT};
				int[] n = {3, 2, 2, 3, 2, 2, 1};
				int i = r.nextInt(l.length);
				return new ItemStack(l[i], n[i]);
			}
			case "flechas" :
				return new ItemStack(Items.ARROW, 6 + r.nextInt(11));
			case "bloques" : {
				Item[] l = {Items.COBBLESTONE, Items.OAK_PLANKS, Items.STONE_BRICKS, Items.GLASS, Items.TORCH, Items.OAK_LOG};
				int[] n = {16, 16, 8, 6, 8, 8};
				int i = r.nextInt(l.length);
				return new ItemStack(l[i], n[i]);
			}
			case "pocion" : {
				int i = r.nextInt(7);
				Holder<Potion> pt = i == 0 ? Potions.HEALING : i == 1 ? Potions.SWIFTNESS : i == 2 ? Potions.FIRE_RESISTANCE : i == 3 ? Potions.NIGHT_VISION : i == 4 ? Potions.WATER_BREATHING
						: i == 5 ? Potions.REGENERATION : Potions.STRENGTH;
				return PotionContents.createItemStack(Items.POTION, pt);
			}
			default : {
				int x = r.nextInt(100);
				return x < 40 ? new ItemStack(Items.COAL, 4) : x < 75 ? new ItemStack(Items.IRON_INGOT, 3) : x < 92 ? new ItemStack(Items.GOLD_INGOT, 2) : new ItemStack(Items.EMERALD, 1);
			}
		}
	}

	// ---------- regalo pedido por chat ("dame algo", "dame madera", "dame una pocion", ...) ----------
	private static final Pattern P_PEDIR = Pattern.compile("\\b(dame|regalame|pasame|tirame|me das|me pasas|me regalas)\\b(.*)");
	private static final Map<UUID, Long> LIBRE_DESDE = new ConcurrentHashMap<>();

	private record Peticion(String[] palabras, Predicate<ItemStack> condicion, Supplier<ItemStack> generar) {
	}

	private static boolean idContiene(ItemStack s, String... trozos) {
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		for (String t : trozos)
			if (id.contains(t))
				return true;
		return false;
	}

	private static List<Peticion> peticiones() {
		List<Peticion> l = new ArrayList<>();
		l.add(new Peticion(new String[]{"madera", "tronco", "troncos", "lena"}, s -> s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS), () -> new ItemStack(Items.OAK_LOG, 8)));
		l.add(new Peticion(new String[]{"tablones", "tablon"}, s -> s.is(ItemTags.PLANKS), () -> new ItemStack(Items.OAK_PLANKS, 16)));
		l.add(new Peticion(new String[]{"palos", "palo"}, s -> s.is(Items.STICK), () -> new ItemStack(Items.STICK, 8)));
		l.add(new Peticion(new String[]{"piedra", "piedras", "adoquin", "adoquines"}, s -> s.is(Items.COBBLESTONE) || s.is(Items.STONE), () -> new ItemStack(Items.COBBLESTONE, 16)));
		l.add(new Peticion(new String[]{"carbon"}, s -> s.is(Items.COAL) || s.is(Items.CHARCOAL), () -> new ItemStack(Items.COAL, 4)));
		l.add(new Peticion(new String[]{"hierro"}, s -> idContiene(s, "iron_ingot", "raw_iron", "iron_nugget"), () -> new ItemStack(Items.IRON_INGOT, 3)));
		l.add(new Peticion(new String[]{"oro"}, s -> idContiene(s, "gold_ingot", "raw_gold"), () -> new ItemStack(Items.GOLD_INGOT, 2)));
		l.add(new Peticion(new String[]{"diamante", "diamantes"}, s -> s.is(Items.DIAMOND), null));
		l.add(new Peticion(new String[]{"esmeralda", "esmeraldas"}, s -> s.is(Items.EMERALD), null));
		l.add(new Peticion(new String[]{"redstone", "polvo"}, s -> s.is(Items.REDSTONE), null));
		l.add(new Peticion(new String[]{"pan"}, s -> s.is(Items.BREAD), () -> new ItemStack(Items.BREAD, 3)));
		l.add(new Peticion(new String[]{"carne", "filete", "pollo", "cerdo"}, s -> idContiene(s, "beef", "porkchop", "mutton", "chicken"), () -> new ItemStack(Items.COOKED_BEEF, 2)));
		l.add(new Peticion(new String[]{"manzana", "manzanas"}, s -> s.is(Items.APPLE), () -> new ItemStack(Items.APPLE, 2)));
		l.add(new Peticion(new String[]{"zanahoria", "zanahorias"}, s -> s.is(Items.CARROT), null));
		l.add(new Peticion(new String[]{"papa", "papas", "patata", "patatas"}, s -> idContiene(s, "potato"), null));
		l.add(new Peticion(new String[]{"trigo"}, s -> s.is(Items.WHEAT), null));
		l.add(new Peticion(new String[]{"semillas", "semilla"}, s -> idContiene(s, "seeds"), null));
		l.add(new Peticion(new String[]{"flecha", "flechas"}, s -> s.is(Items.ARROW), () -> generarRegalo("flechas")));
		l.add(new Peticion(new String[]{"pocion", "pociones"}, s -> s.is(Items.POTION), () -> generarRegalo("pocion")));
		l.add(new Peticion(new String[]{"antorcha", "antorchas"}, s -> s.is(Items.TORCH), () -> new ItemStack(Items.TORCH, 8)));
		l.add(new Peticion(new String[]{"vidrio", "cristal"}, s -> s.is(Items.GLASS), () -> new ItemStack(Items.GLASS, 6)));
		l.add(new Peticion(new String[]{"arena"}, s -> s.is(Items.SAND), null));
		l.add(new Peticion(new String[]{"tierra"}, s -> s.is(Items.DIRT), null));
		l.add(new Peticion(new String[]{"pico"}, s -> s.is(ItemTags.PICKAXES), null));
		l.add(new Peticion(new String[]{"hacha"}, s -> s.is(ItemTags.AXES), null));
		l.add(new Peticion(new String[]{"espada"}, s -> s.is(ItemTags.SWORDS), null));
		l.add(new Peticion(new String[]{"comida", "comer", "alimento"}, s -> s.has(DataComponents.FOOD), () -> generarRegalo("comida")));
		l.add(new Peticion(new String[]{"bloque", "bloques"}, s -> s.getItem() instanceof BlockItem bi && !(bi.getBlock() instanceof SaplingBlock), () -> generarRegalo("bloques")));
		return l;
	}

	private static Peticion buscarPeticion(String resto) {
		for (Peticion pe : peticiones())
			for (String palabra : pe.palabras())
				if (Pattern.compile("\\b" + palabra + "\\b").matcher(resto).find())
					return pe;
		return null;
	}

	/** Devuelve true si el mensaje era "dame ..." (ya dejo lista su reaccion, haya dado algo o no). */
	public static boolean pedirRegalo(ServerPlayer p, String t) {
		java.util.regex.Matcher m = P_PEDIR.matcher(t);
		if (!m.find())
			return false;
		String resto = m.group(2) == null ? "" : m.group(2).trim();
		UUID id = p.getUUID();
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		if (v.justinity_enemigo_fijo) {
			JustinityMemoria.ponerAccion(id, "El jugador te pidio algo (\"" + resto + "\") pero lo consideras tu enemigo: te burlas de el y no le das nada.", "Ni lo suenes.");
			return true;
		}
		if (!v.justinity_aliado_fijo) {
			JustinityMemoria.ponerAccion(id, "El jugador te pidio algo (\"" + resto + "\") pero todavia no decides si es tu amigo: no le das nada por ahora.", "Todavia no te conozco tanto.");
			return true;
		}
		Peticion pe = buscarPeticion(resto);
		boolean generico = pe == null && (resto.isEmpty() || resto.matches(".*\\b(algo|regalo|detalle|cosita|sorpresa)\\b.*"));
		if (!generico && pe == null) { // pidio algo que no sabe dar (ej. "dame un respiro")
			JustinityMemoria.ponerAccion(id, "El jugador dijo \"dame " + resto + "\". No es algo que puedas darle como objeto, asi que NO le das nada: respondele con palabras, sin decir que le das ni le tiras nada.",
					"Eso no te lo puedo dar.");
			return true;
		}
		Mob j = null;
		List<Mob> cerca = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(16), JustinityAliado::esJustinity);
		if (!cerca.isEmpty())
			j = cerca.get(0);
		if (j == null) {
			JustinityMemoria.ponerAccion(id, "El jugador te pidio algo pero esta lejos de ti y no puedes darle nada.", "Estas muy lejos.");
			return true;
		}
		long ahora = p.level().getGameTime();
		Long libre = LIBRE_DESDE.get(id);
		if (libre != null && ahora < libre) {
			JustinityMemoria.ponerAccion(id, "El jugador te pidio otra cosa pero ya le diste algo hace poco: NO le das nada ahora, dile que espere un rato.", "Ya te di algo hace poco. Dame tiempo.");
			return true;
		}
		double prob = Mth.clamp(0.6 + v.justinity_animo * 0.04, 0.25, 0.95);
		if (ThreadLocalRandom.current().nextDouble() >= prob) { // a veces no tiene ganas o no tiene nada
			LIBRE_DESDE.put(id, ahora + 1200);
			JustinityMemoria.ponerAccion(id, "El jugador te pidio algo pero ahora no se lo das: hoy no tienes nada que darle.", "Hoy no tengo nada.");
			return true;
		}
		ItemStack pila;
		boolean deMochila;
		if (generico) {
			pila = ThreadLocalRandom.current().nextDouble() < 0.4 ? JustinityInventario.tomar(id, s -> !(s.getItem() instanceof TieredItem) && !(s.getItem() instanceof ArmorItem), 16) : ItemStack.EMPTY;
			deMochila = !pila.isEmpty();
			if (pila.isEmpty())
				pila = generarRegalo("algo");
		} else {
			pila = JustinityInventario.tomar(id, pe.condicion(), 16);
			deMochila = !pila.isEmpty();
			if (pila.isEmpty() && pe.generar() != null)
				pila = pe.generar().get();
			if (pila.isEmpty()) { // no lo tiene y no es algo que pueda "encontrar"
				JustinityMemoria.ponerAccion(id, "El jugador te pidio \"" + resto + "\" pero no tienes nada de eso en tu mochila: NO le das nada, y se lo dices.", "No tengo de eso.");
				return true;
			}
		}
		LIBRE_DESDE.put(id, ahora + 3600);
		entregar(p, j, pila);
		JustinityMemoria.ponerAccion(id, "El jugador te pidio \"" + (resto.isEmpty() ? "algo" : resto) + "\" y SE LO DISTE: acabas de lanzarle " + pila.getCount() + " x " + pila.getHoverName().getString()
				+ (deMochila ? ", que sacaste de tu mochila." : ", que tenias guardado por ahi."), "Toma.");
		JustinityMemoria.contar(p, "le di regalos como aliado");
		return true;
	}
}
