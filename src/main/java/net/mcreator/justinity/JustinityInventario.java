package net.mcreator.justinity;

import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;

import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.Items;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Container;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.TagParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;

import net.mcreator.justinity.network.JustinityModVariables;

import com.mojang.logging.LogUtils;
import com.google.gson.reflect.TypeToken;
import com.google.gson.GsonBuilder;
import com.google.gson.Gson;

import org.slf4j.Logger;

import java.util.UUID;
import java.util.function.Predicate;
import java.util.Map;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.file.Path;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.io.IOException;

/**
 * Equipo de Justinity (solo aliado): casco, pechera, mallas, botas y UNA herramienta.
 * Se abre con clic derecho con la mano vacia. Se guarda por jugador en el mundo (justinity_inventario.json).
 * La herramienta define lo que puede hacer por orden: espada = pelea mejor, pico = mina, hacha = tala (ver JustinityTrabajo).
 */
@EventBusSubscriber
public class JustinityInventario {
	private static final Logger LOG = LogUtils.getLogger();
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final EquipmentSlot[] RANURAS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
	private static final int HERRAMIENTA = 4;
	private static final int TAM = 32; // 5 de equipo + 27 de mochila
	private static final int INICIO_MOCHILA = 5;

	private static final Map<UUID, SimpleContainer> INVENTARIOS = new ConcurrentHashMap<>();
	private static MinecraftServer servidor;
	private static Path archivo;

	private static boolean esJustinity(Entity e) {
		ResourceLocation k = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return k != null && k.getNamespace().equals("justinity");
	}

	// ---------- carga y guardado ----------
	@SubscribeEvent
	public static void alIniciar(ServerStartedEvent event) {
		servidor = event.getServer();
		INVENTARIOS.clear();
		archivo = servidor.getWorldPath(LevelResource.ROOT).resolve("justinity_inventario.json");
		try {
			if (Files.exists(archivo)) {
				Map<String, List<String>> leido = GSON.fromJson(Files.readString(archivo, StandardCharsets.UTF_8), new TypeToken<LinkedHashMap<String, List<String>>>() {
				}.getType());
				if (leido != null) {
					for (Map.Entry<String, List<String>> e : leido.entrySet()) {
						UUID id = UUID.fromString(e.getKey());
						SimpleContainer c = nuevo(id);
						for (int i = 0; i < TAM && i < e.getValue().size(); i++) {
							String snbt = e.getValue().get(i);
							if (snbt == null || snbt.isBlank())
								continue;
							CompoundTag tag = TagParser.parseTag(snbt);
							c.setItem(i, ItemStack.parseOptional(servidor.registryAccess(), tag));
						}
						INVENTARIOS.put(id, c);
					}
				}
			}
		} catch (Exception e) {
			LOG.warn("[JustinityInventario] No se pudo leer el equipo: {}", String.valueOf(e));
		}
	}

	@SubscribeEvent
	public static void alCerrar(ServerStoppedEvent event) {
		guardar();
		INVENTARIOS.clear();
		archivo = null;
		servidor = null;
	}

	public static void guardar() {
		if (archivo == null || servidor == null)
			return;
		try {
			Map<String, List<String>> salida = new LinkedHashMap<>();
			for (Map.Entry<UUID, SimpleContainer> e : INVENTARIOS.entrySet()) {
				List<String> l = new ArrayList<>();
				for (int i = 0; i < TAM; i++) {
					ItemStack s = e.getValue().getItem(i);
					l.add(s.isEmpty() ? "" : s.save(servidor.registryAccess()).toString());
				}
				salida.put(e.getKey().toString(), l);
			}
			Files.writeString(archivo, GSON.toJson(salida), StandardCharsets.UTF_8);
		} catch (IOException e) {
			LOG.warn("[JustinityInventario] No se pudo guardar el equipo: {}", String.valueOf(e));
		}
	}

	private static SimpleContainer nuevo(UUID id) {
		SimpleContainer c = new SimpleContainer(TAM);
		c.addListener(cambiado -> {
			guardar();
			if (servidor != null) {
				ServerPlayer p = servidor.getPlayerList().getPlayer(id);
				if (p != null) {
					List<Mob> l = p.level().getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(100), JustinityInventario::esJustinity);
					if (!l.isEmpty())
						aplicar(p, l.get(0));
				}
			}
		});
		return c;
	}

	private static SimpleContainer de(UUID id) {
		return INVENTARIOS.computeIfAbsent(id, JustinityInventario::nuevo);
	}

	/** La herramienta que tiene equipada (ItemStack.EMPTY si no tiene). */
	public static ItemStack herramienta(ServerPlayer p) {
		SimpleContainer c = INVENTARIOS.get(p.getUUID());
		return c == null ? ItemStack.EMPTY : c.getItem(HERRAMIENTA);
	}

	/** Lo que lleva, en texto para el modelo de lenguaje (para que no invente lo que tiene). */
	public static String mochilaTexto(ServerPlayer p) {
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		if (!v.justinity_aliado_fijo)
			return "todavia no llevas mochila ni equipo (eso es solo para sus aliados).";
		SimpleContainer c = INVENTARIOS.get(p.getUUID());
		if (c == null)
			return "tu mochila esta vacia y no llevas equipo.";
		Map<String, Integer> cuenta = new LinkedHashMap<>();
		for (int i = INICIO_MOCHILA; i < TAM; i++) {
			ItemStack s = c.getItem(i);
			if (!s.isEmpty())
				cuenta.merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
		}
		StringBuilder sb = new StringBuilder();
		if (cuenta.isEmpty())
			sb.append("tu mochila esta vacia");
		else {
			sb.append("en tu mochila llevas: ");
			boolean primero = true;
			for (Map.Entry<String, Integer> e : cuenta.entrySet()) {
				if (!primero)
					sb.append(", ");
				sb.append(e.getValue()).append(" x ").append(e.getKey());
				primero = false;
			}
		}
		StringBuilder eq = new StringBuilder();
		for (int i = 0; i < 5; i++) {
			ItemStack s = c.getItem(i);
			if (!s.isEmpty())
				eq.append(eq.length() > 0 ? ", " : "").append(s.getHoverName().getString());
		}
		sb.append(eq.length() > 0 ? ". Equipo puesto: " + eq + "." : ". No llevas equipo puesto.");
		return sb.toString();
	}

	/** true si en la mochila cabe al menos algo de ese item. */
	public static boolean puedeAlmacenar(UUID id, ItemStack s) {
		SimpleContainer c = de(id);
		for (int i = INICIO_MOCHILA; i < TAM; i++) {
			ItemStack it = c.getItem(i);
			if (it.isEmpty() || (ItemStack.isSameItemSameComponents(it, s) && it.getCount() < it.getMaxStackSize()))
				return true;
		}
		return false;
	}

	/** Mete el item en la mochila y devuelve lo que no cupo (EMPTY si cupo todo). */
	public static ItemStack almacenar(UUID id, ItemStack s) {
		SimpleContainer c = de(id);
		ItemStack resto = s.copy();
		for (int i = INICIO_MOCHILA; i < TAM && !resto.isEmpty(); i++) {
			ItemStack it = c.getItem(i);
			if (!it.isEmpty() && ItemStack.isSameItemSameComponents(it, resto) && it.getCount() < it.getMaxStackSize()) {
				int paso = Math.min(resto.getCount(), it.getMaxStackSize() - it.getCount());
				it.grow(paso);
				resto.shrink(paso);
				c.setChanged();
			}
		}
		for (int i = INICIO_MOCHILA; i < TAM && !resto.isEmpty(); i++) {
			if (c.getItem(i).isEmpty()) {
				int paso = Math.min(resto.getCount(), resto.getMaxStackSize());
				c.setItem(i, resto.split(paso));
			}
		}
		return resto;
	}

	/** Saca hasta 'max' unidades del primer stack de la mochila que cumpla la condicion (EMPTY si no hay). */
	public static ItemStack tomar(UUID id, Predicate<ItemStack> condicion, int max) {
		SimpleContainer c = de(id);
		for (int i = INICIO_MOCHILA; i < TAM; i++) {
			ItemStack it = c.getItem(i);
			if (!it.isEmpty() && condicion.test(it)) {
				ItemStack parte = it.split(Math.min(max, it.getCount()));
				c.setChanged();
				return parte;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Saca una unidad del primer item de la mochila que cumpla la condicion (EMPTY si no hay). */
	public static ItemStack tomarUno(UUID id, Predicate<ItemStack> condicion) {
		SimpleContainer c = de(id);
		for (int i = INICIO_MOCHILA; i < TAM; i++) {
			ItemStack it = c.getItem(i);
			if (!it.isEmpty() && condicion.test(it)) {
				ItemStack uno = it.split(1);
				c.setChanged();
				return uno;
			}
		}
		return ItemStack.EMPTY;
	}

	/** Pone lo que tiene guardado en el cuerpo de Justinity (para que cuente la armadura y la herramienta). */
	public static void aplicar(ServerPlayer p, Mob j) {
		SimpleContainer c = INVENTARIOS.get(p.getUUID());
		if (c == null)
			return;
		for (int i = 0; i < 5; i++) {
			ItemStack s = c.getItem(i);
			if (j.getItemBySlot(RANURAS[i]) != s)
				j.setItemSlot(RANURAS[i], s);
		}
	}

	// ---------- abrir con clic derecho (mano vacia) ----------
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void alInteractuar(PlayerInteractEvent.EntityInteract event) {
		if (event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer p))
			return;
		if (!esJustinity(event.getTarget()) || !event.getItemStack().isEmpty())
			return;
		JustinityModVariables.PlayerVariables v = p.getData(JustinityModVariables.PLAYER_VARIABLES);
		if (!v.justinity_aliado_fijo || v.justinity_enemigo_fijo)
			return; // solo se desbloquea cuando es aliado
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		SimpleContainer c = de(p.getUUID());
		p.openMenu(new SimpleMenuProvider((id, inv, jugador) -> new Menu(id, inv, c), Component.literal("Equipo y mochila")));
		p.sendSystemMessage(Component.literal("Fila de arriba: casco, pechera, mallas, botas y herramienta. Abajo: su mochila."));
	}

	// ---------- ventana: 5 ranuras (la del tolva de Minecraft) con restriccion por tipo ----------
	private static class Ranura extends Slot {
		private final int tipo;

		Ranura(Container c, int i, int x, int y, int tipo) {
			super(c, i, x, y);
			this.tipo = tipo;
		}

		@Override
		public boolean mayPlace(ItemStack s) {
			if (s.isEmpty())
				return false;
			if (tipo == HERRAMIENTA)
				return s.getItem() instanceof TieredItem;
			return s.getItem() instanceof ArmorItem a && a.getEquipmentSlot() == RANURAS[tipo];
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}
	}

	/** Casilla decorativa (no se puede tocar) para rellenar la fila del equipo. */
	private static class Relleno extends Slot {
		private static ItemStack relleno;

		Relleno(Container c, int x, int y) {
			super(c, 0, x, y);
		}

		@Override
		public ItemStack getItem() {
			if (relleno == null) {
				relleno = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
				relleno.set(DataComponents.CUSTOM_NAME, Component.literal("Justinity"));
			}
			return relleno;
		}

		@Override
		public boolean mayPlace(ItemStack s) {
			return false;
		}

		@Override
		public boolean mayPickup(Player p) {
			return false;
		}

		@Override
		public void set(ItemStack s) {
		}

		@Override
		public void setByPlayer(ItemStack s) {
		}

		@Override
		public ItemStack remove(int n) {
			return ItemStack.EMPTY;
		}

		@Override
		public int getMaxStackSize() {
			return 1;
		}
	}

	// Cofre de 9x4: fila 0 = equipo (5 casillas) + 4 de relleno; filas 1 a 3 = mochila (27).
	private static class Menu extends AbstractContainerMenu {
		private final Container cont;

		Menu(int id, Inventory inv, Container cont) {
			super(MenuType.GENERIC_9x4, id);
			this.cont = cont;
			cont.startOpen(inv.player);
			for (int fila = 0; fila < 4; fila++) {
				for (int col = 0; col < 9; col++) {
					int i = fila * 9 + col;
					int px = 8 + col * 18;
					int py = 18 + fila * 18;
					if (i < 5)
						this.addSlot(new Ranura(cont, i, px, py, i));
					else if (i < 9)
						this.addSlot(new Relleno(cont, px, py));
					else
						this.addSlot(new Slot(cont, i - 4, px, py));
				}
			}
			for (int k = 0; k < 3; k++)
				for (int l = 0; l < 9; l++)
					this.addSlot(new Slot(inv, l + k * 9 + 9, 8 + l * 18, 103 + k * 18));
			for (int i = 0; i < 9; i++)
				this.addSlot(new Slot(inv, i, 8 + i * 18, 161));
		}

		@Override
		public boolean stillValid(Player jugador) {
			return true;
		}

		@Override
		public void removed(Player jugador) {
			super.removed(jugador);
			cont.stopOpen(jugador);
			guardar();
		}

		@Override
		public ItemStack quickMoveStack(Player jugador, int indice) {
			Slot origen = this.slots.get(indice);
			if (origen == null || !origen.hasItem() || (indice >= 5 && indice < 9))
				return ItemStack.EMPTY;
			ItemStack original = origen.getItem();
			ItemStack copia = original.copy();
			if (indice < 36) {
				if (!this.moveItemStackTo(original, 36, this.slots.size(), true))
					return ItemStack.EMPTY;
			} else {
				boolean movido = false;
				for (int i = 0; i < 5; i++) {
					Slot destino = this.slots.get(i);
					if (!destino.hasItem() && destino.mayPlace(original)) {
						destino.set(original.split(1));
						movido = true;
						break;
					}
				}
				if (!movido && !this.moveItemStackTo(original, 9, 36, false))
					return ItemStack.EMPTY;
			}
			if (original.isEmpty())
				origen.setByPlayer(ItemStack.EMPTY);
			else
				origen.setChanged();
			return copia;
		}
	}
}
