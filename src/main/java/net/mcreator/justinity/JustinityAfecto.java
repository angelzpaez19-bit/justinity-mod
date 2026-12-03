package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.Mth;
import net.minecraft.tags.ItemTags;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;

import net.mcreator.justinity.network.JustinityModVariables;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lo que le gusta y lo que no le gusta a Justinity, mas sus reacciones visibles
 * (corazones, enojo, animacion de dolor) y su proteccion contra enemigos.
 * Los cambios de animo pasan por JustinityMemoria para que cuente el aprendizaje.
 */
@EventBusSubscriber
public class JustinityAfecto {
	// ---------- tiempos (ticks de juego, 20 = 1 segundo) ----------
	private static final long ESPERA_FLOR = 1200;
	private static final long ESPERA_COMIDA = 1200;
	private static final long ESPERA_MINERAL = 2400;
	private static final long ESPERA_CULTIVO = 600;
	private static final long ESPERA_ARBOL = 1200;
	private static final long ESPERA_ANIMALES = 600;
	private static final long ESPERA_DEFENSA = 200;
	private static final long ESPERA_CULTIVO_MAL = 100;
	private static final long TIEMPO_COMPANIA = 3600; // 3 minutos cerca para agradecerlo

	// ---------- catalogos ----------
	private static final Set<String> MALOS = Set.of("spider_eye", "fermented_spider_eye", "poisonous_potato", "pufferfish", "rotten_flesh", "tnt", "lava_bucket", "flint_and_steel", "fire_charge",
			"wither_rose", "wither_skeleton_skull", "tnt_minecart");
	private static final Map<String, Double> MINERALES = Map.of("diamond", 2.0, "emerald", 2.0, "netherite_ingot", 3.0, "gold_ingot", 1.0, "amethyst_shard", 1.0, "lapis_lazuli", 1.0);
	private static final Map<String, String> NOMBRES = Map.ofEntries(Map.entry("golden_apple", "una manzana dorada"), Map.entry("enchanted_golden_apple", "una manzana dorada encantada"),
			Map.entry("diamond", "un diamante"), Map.entry("emerald", "una esmeralda"), Map.entry("netherite_ingot", "un lingote de netherita"), Map.entry("gold_ingot", "un lingote de oro"),
			Map.entry("bread", "un pan"), Map.entry("apple", "una manzana"), Map.entry("carrot", "una zanahoria"), Map.entry("wheat", "trigo"), Map.entry("spider_eye", "un ojo de arana"),
			Map.entry("rotten_flesh", "carne podrida"), Map.entry("pufferfish", "un pez globo"), Map.entry("poisonous_potato", "una papa venenosa"));
	// mobs amables (ademas de aldeano, lobo, slime y murcielago, que ya castigan los procedimientos de MCreator): cuanto baja el animo
	private static final Map<String, Double> MOBS_AMABLES = Map.ofEntries(Map.entry("parrot", 3.0), Map.entry("iron_golem", 4.0), Map.entry("cat", 3.0), Map.entry("ocelot", 2.0),
			Map.entry("axolotl", 2.0), Map.entry("allay", 3.0), Map.entry("snow_golem", 2.0), Map.entry("fox", 2.0), Map.entry("panda", 2.0), Map.entry("dolphin", 2.0), Map.entry("turtle", 1.5),
			Map.entry("horse", 2.0), Map.entry("donkey", 2.0), Map.entry("mule", 2.0), Map.entry("llama", 2.0), Map.entry("wandering_trader", 3.0), Map.entry("bee", 1.0), Map.entry("sniffer", 3.0),
			Map.entry("camel", 2.0));
	private static final Map<String, String> NOMBRE_MOB = Map.ofEntries(Map.entry("parrot", "un loro"), Map.entry("iron_golem", "un golem de hierro"), Map.entry("cat", "un gato"),
			Map.entry("ocelot", "un ocelote"), Map.entry("axolotl", "un ajolote"), Map.entry("allay", "un allay"), Map.entry("snow_golem", "un golem de nieve"), Map.entry("fox", "un zorro"),
			Map.entry("panda", "un panda"), Map.entry("dolphin", "un delfin"), Map.entry("turtle", "una tortuga"), Map.entry("horse", "un caballo"), Map.entry("donkey", "un burro"),
			Map.entry("mule", "una mula"), Map.entry("llama", "una llama"), Map.entry("wandering_trader", "un comerciante errante"), Map.entry("bee", "una abeja"),
			Map.entry("sniffer", "un sniffer"), Map.entry("camel", "un camello"));

	private static final String[] GRACIAS_FLOR = {"Flores... no me lo esperaba. Gracias.", "Huelen bien. Gracias.", "Que detalle. Gracias."};
	private static final String[] GRACIAS_COMIDA = {"Gracias, justo tenia hambre.", "Mm, esta buena. Gracias.", "Lo acepto, gracias."};
	private static final String[] GRACIAS_MINERAL = {"Esto brilla. Gracias, de verdad.", "No tenias que... pero gracias.", "Eso vale mucho. Gracias."};
	private static final String[] GRACIAS_FRIO = {"Hmph. Lo acepto, pero no creas que me compras.", "Esta bien. Gracias, supongo.", "Mm. Lo guardo."};
	private static final String[] ESPERA = {"Ya me diste algo hace poco. Dame un respiro.", "No tan seguido, si?", "Guardalo para despues, ahorita estoy bien."};
	private static final String[] ASCO = {"Eso quieres que me coma? Que te pasa.", "Eso me hace dano. No te hagas el gracioso.", "Guarda eso, no tiene gracia."};
	private static final String[] DEFENSA = {"Gracias por cubrirme.", "Eso estuvo cerca. Gracias.", "Me salvaste de esa. Gracias."};
	private static final String[] COMPANIA = {"Se esta bien contigo cerca.", "Me gusta que te quedes un rato.", "No es tan malo tener compania."};

	// ---------- estado en memoria ----------
	private static final Map<UUID, Map<String, Long>> ENFRIAMIENTO = new ConcurrentHashMap<>();
	private static final Map<UUID, Double> ULTIMO_ANIMO = new ConcurrentHashMap<>();
	private static final Map<UUID, Integer> CERCA = new ConcurrentHashMap<>();

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	private static boolean enfriando(ServerPlayer p, String clave, long ticks) {
		Map<String, Long> m = ENFRIAMIENTO.computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>());
		long ahora = p.level().getGameTime();
		Long ultimo = m.get(clave);
		if (ultimo != null && ahora - ultimo < ticks)
			return true;
		m.put(clave, ahora);
		return false;
	}

	private static String azar(String[] frases) {
		return frases[ThreadLocalRandom.current().nextInt(frases.length)];
	}

	private static Mob buscar(Level nivel, BlockPos centro, double radio) {
		AABB caja = new AABB(centro).inflate(radio);
		List<Mob> l = nivel.getEntitiesOfClass(Mob.class, caja, e -> esJustinity(e));
		return l.isEmpty() ? null : l.get(0);
	}

	private static Mob buscar(ServerPlayer p, double radio) {
		return buscar(p.level(), p.blockPosition(), radio);
	}

	private static double animoDe(ServerPlayer p) {
		return p.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo;
	}

	// ---------- efectos visibles ----------
	private static void particulas(Mob j, boolean amor, int cantidad, boolean sonido) {
		if (!(j.level() instanceof ServerLevel nivel))
			return;
		nivel.sendParticles(amor ? ParticleTypes.HEART : ParticleTypes.ANGRY_VILLAGER, j.getX(), j.getY() + j.getBbHeight() + 0.2, j.getZ(), cantidad, 0.4, 0.3, 0.4, 0.02);
		if (sonido)
			nivel.playSound(null, j.blockPosition(), amor ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 1.0F);
	}

	private static void reaccionar(ServerPlayer p, boolean amor, int cantidad, boolean sonido) {
		Mob j = buscar(p, 48);
		if (j != null)
			particulas(j, amor, cantidad, sonido);
		ULTIMO_ANIMO.put(p.getUUID(), animoDe(p)); // para que el vigilante de animo no repita el efecto
	}

	// ---------- regalos a Justinity ----------
	private record Regalo(String tipo, double base, String nombre, long espera) {
	}

	private static boolean comidaMala(ItemStack s) {
		if (s.has(DataComponents.SUSPICIOUS_STEW_EFFECTS))
			return true;
		FoodProperties f = s.get(DataComponents.FOOD);
		if (f == null)
			return false;
		for (FoodProperties.PossibleEffect pe : f.effects())
			if (pe.effect().getEffect().value().getCategory() == MobEffectCategory.HARMFUL)
				return true;
		return false;
	}

	private static Regalo clasificar(ItemStack s) {
		String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
		String nombre = NOMBRES.getOrDefault(id, id.replace('_', ' '));
		if (MALOS.contains(id) || comidaMala(s))
			return new Regalo("malo", 2.0, nombre, 0);
		if (MINERALES.containsKey(id))
			return new Regalo("mineral", MINERALES.get(id), nombre, ESPERA_MINERAL);
		if (s.is(ItemTags.FLOWERS))
			return new Regalo("flor", 1.0, "una flor", ESPERA_FLOR);
		if (id.equals("golden_apple"))
			return new Regalo("comida", 3.0, nombre, ESPERA_COMIDA);
		if (id.equals("enchanted_golden_apple"))
			return new Regalo("comida", 4.0, nombre, ESPERA_COMIDA);
		FoodProperties f = s.get(DataComponents.FOOD);
		if (f != null)
			return new Regalo("comida", f.nutrition() >= 8 ? 1.5 : 1.0, nombre, ESPERA_COMIDA);
		if (id.equals("wheat"))
			return new Regalo("comida", 0.5, nombre, ESPERA_COMIDA);
		return null;
	}

	@SubscribeEvent
	public static void alInteractuar(PlayerInteractEvent.EntityInteract event) {
		if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer p))
			return;
		ItemStack s = event.getItemStack();
		if (s.isEmpty())
			return;
		Entity objetivo = event.getTarget();

		// --- darle de comer a un animal ---
		if (!esJustinity(objetivo)) {
			if (objetivo instanceof Animal a && a.isFood(s) && a.getAge() == 0 && a.canFallInLove() && !enfriando(p, "animales", ESPERA_ANIMALES)) {
				JustinityMemoria.gestoAmable(p, 0.5, null, false);
				JustinityMemoria.contar(p, "alimento animales");
				reaccionar(p, true, 3, false);
			}
			return;
		}

		// --- regalos para Justinity (aqui se atiende todo; no sigue la interaccion normal) ---
		Regalo r = clasificar(s);
		if (r == null)
			return;
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		double animo = animoDe(p);
		Mob j = buscar(p, 16);

		if (r.tipo().equals("malo")) {
			JustinityMemoria.agravio(p, r.base(), "me dio " + r.nombre() + ", que me hace dano");
			JustinityMemoria.contar(p, "me dio cosas que me hacen dano");
			JustinityIA.reaccionar(p, "El jugador te acaba de dar " + r.nombre() + ", algo que te hace dano. Te molesta y no lo disimulas.", azar(ASCO));
			if (j != null)
				particulas(j, false, 6, false);
			ULTIMO_ANIMO.put(p.getUUID(), animoDe(p));
			return;
		}
		if (enfriando(p, "regalo_" + r.tipo(), r.espera())) {
			JustinityIA.reaccionar(p, "El jugador quiere darte " + r.nombre() + " pero ya te dio algo hace muy poco. Pidele un respiro con tus palabras.", azar(ESPERA));
			return;
		}
		if (!p.getAbilities().instabuild)
			s.shrink(1);
		JustinityMemoria.registrarRegalo(p, r.nombre());
		JustinityMemoria.gestoAmable(p, r.base(), "me regalo " + r.nombre(), true);
		String[] frases = animo < -2 ? GRACIAS_FRIO : r.tipo().equals("flor") ? GRACIAS_FLOR : r.tipo().equals("mineral") ? GRACIAS_MINERAL : GRACIAS_COMIDA;
		JustinityIA.reaccionar(p, "El jugador te acaba de regalar " + r.nombre() + ". Agradeceselo segun tu animo y tu confianza en el.", azar(frases));
		reaccionar(p, true, 8, false);
	}

	// ---------- cultivos, arboles y bloques peligrosos ----------
	@SubscribeEvent
	public static void alRomper(BlockEvent.BreakEvent event) {
		if (!(event.getPlayer() instanceof ServerPlayer p))
			return;
		if (event.getState().getBlock() instanceof CropBlock c) {
			if (c.isMaxAge(event.getState())) {
				if (!enfriando(p, "cultivo", ESPERA_CULTIVO)) {
					JustinityMemoria.gestoAmable(p, 0.5, null, false);
					JustinityMemoria.contar(p, "cosecho cultivos");
					reaccionar(p, true, 3, false);
				}
			} else if (!enfriando(p, "cultivo_mal", ESPERA_CULTIVO_MAL)) {
				JustinityMemoria.agravio(p, 0.5, null);
				JustinityMemoria.contar(p, "arranco cultivos sin madurar");
				reaccionar(p, false, 3, false);
			}
		}
	}

	@SubscribeEvent
	public static void alColocar(BlockEvent.EntityPlaceEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer p))
			return;
		Block b = event.getPlacedBlock().getBlock();
		if (b instanceof CropBlock) {
			if (!enfriando(p, "cultivo", ESPERA_CULTIVO)) {
				JustinityMemoria.gestoAmable(p, 0.3, null, false);
				JustinityMemoria.contar(p, "planto cultivos");
				reaccionar(p, true, 2, false);
			}
		} else if (b instanceof SaplingBlock) {
			if (!enfriando(p, "arbol", ESPERA_ARBOL)) {
				JustinityMemoria.gestoAmable(p, 0.3, null, false);
				JustinityMemoria.contar(p, "planto arboles");
				reaccionar(p, true, 2, false);
			}
		} else if (b instanceof TntBlock) {
			Mob j = buscar(p.level(), event.getPos(), 12);
			if (j != null && !enfriando(p, "tnt", 200)) {
				JustinityMemoria.agravio(p, 1.5, "puso dinamita cerca de mi");
				JustinityMemoria.contar(p, "puso dinamita cerca de mi");
				JustinityIA.reaccionar(p, "El jugador acaba de poner dinamita muy cerca de ti. Te asusta y te molesta.", "Eso es dinamita. Ponla lejos de mi.");
				particulas(j, false, 8, false);
				ULTIMO_ANIMO.put(p.getUUID(), animoDe(p));
			}
		}
	}

	// ---------- matar mobs ----------
	@SubscribeEvent
	public static void alMatar(LivingDeathEvent event) {
		if (esJustinity(event.getEntity())) { // no puede morir
			event.setCanceled(true);
			event.getEntity().setHealth(Math.max(event.getEntity().getHealth(), 2.0F));
			return;
		}
		if (!(event.getSource().getEntity() instanceof ServerPlayer p))
			return;
		String id = BuiltInRegistries.ENTITY_TYPE.getKey(event.getEntity().getType()).getPath();

		// mobs amables (los demas ya los castiga MCreator)
		if (MOBS_AMABLES.containsKey(id)) {
			JustinityMemoria.agravio(p, MOBS_AMABLES.get(id), "mato a " + NOMBRE_MOB.get(id));
			JustinityMemoria.contar(p, "mato animales o criaturas amables");
			reaccionar(p, false, 6, true);
			return;
		}

		// enemigos que le podian hacer dano (los slimes cuentan como amigos suyos)
		if (event.getEntity() instanceof Enemy && !id.equals("slime")) {
			Mob j = buscar(event.getEntity().level(), event.getEntity().blockPosition(), 10);
			if (j != null && !enfriando(p, "defensa", ESPERA_DEFENSA)) {
				JustinityMemoria.gestoAmable(p, 0.75, null, false);
				JustinityMemoria.contar(p, "me defendio de enemigos");
				JustinityIA.reaccionar(p, "El jugador acaba de matar un enemigo (" + id.replace('_', ' ') + ") que estaba cerca de ti y te protegio. Agradeceselo.", azar(DEFENSA));
				particulas(j, true, 6, false);
				ULTIMO_ANIMO.put(p.getUUID(), animoDe(p));
			}
		}
	}

	// ---------- dano a Justinity: animacion, pero nunca muere ----------
	@SubscribeEvent(priority = EventPriority.HIGHEST, receiveCanceled = true)
	public static void alRecibirDano(LivingIncomingDamageEvent event) {
		LivingEntity j = event.getEntity();
		if (!esJustinity(j))
			return;
		float vida = j.getHealth();
		if (vida - event.getAmount() < 1.0F) {
			j.setHealth(Math.max(vida, 2.0F));
			event.setAmount(Math.min(event.getAmount(), 0.5F));
		}
		MinecraftServer servidor = j.getServer();
		if (servidor != null) {
			// si otro procedimiento cancelo el golpe y no hubo animacion, se muestra aqui
			servidor.execute(() -> {
				if (j.isAlive() && j.hurtTime <= 0)
					j.level().broadcastEntityEvent(j, (byte) 2);
			});
		}
	}

	// ---------- vigilante: efectos por cambio de animo, enemigos cerca y compania ----------
	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		MinecraftServer servidor = event.getServer();
		int t = servidor.getTickCount();
		if (t % 5 != 0)
			return;
		for (ServerPlayer p : servidor.getPlayerList().getPlayers()) {
			UUID id = p.getUUID();
			double animo = animoDe(p);
			Double antes = ULTIMO_ANIMO.put(id, animo);
			if (antes != null && Math.abs(animo - antes) >= 0.9) {
				Mob j = buscar(p, 48);
				if (j != null) {
					boolean sube = animo > antes;
					particulas(j, sube, (int) Mth.clamp(3 + Math.abs(animo - antes) * 3, 3, 14), true);
				}
			}
			if (t % 20 != 0)
				continue;
			Mob j = buscar(p, 48);
			if (j == null)
				continue;
			// regeneracion lenta (nunca muere, pero se cura)
			if (t % 40 == 0 && j.getHealth() < j.getMaxHealth())
				j.heal(1.0F);
			// los enemigos cercanos lo atacan a el tambien
			List<Mob> enemigos = j.level().getEntitiesOfClass(Mob.class, j.getBoundingBox().inflate(14), e -> e instanceof Enemy && !esJustinity(e) && !isSlime(e) && e.isAlive());
			for (Mob e : enemigos)
				if (e.getTarget() == null)
					e.setTarget(j);
			// compania: rato largo cerca de el
			if (j.distanceTo(p) <= 8) {
				int acumulado = CERCA.merge(id, 20, Integer::sum);
				if (acumulado >= TIEMPO_COMPANIA) {
					CERCA.put(id, 0);
					JustinityMemoria.gestoAmable(p, 0.5, null, false);
					JustinityMemoria.contar(p, "se quedo a mi lado un buen rato");
					JustinityIA.reaccionar(p, "El jugador lleva un buen rato quedandose a tu lado. Comentale algo sobre su compania.", azar(COMPANIA));
					particulas(j, true, 5, false);
					ULTIMO_ANIMO.put(id, animoDe(p));
				}
			}
		}
	}

	private static boolean isSlime(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getPath().equals("slime");
	}
}
