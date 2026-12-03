package net.mcreator.justinity;

import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.bus.api.SubscribeEvent;

import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.List;
import java.util.ArrayList;

/**
 * Justinity es unico: no debe aparecer de forma natural (de noche, al generar chunks, etc.)
 * y si por cualquier motivo hay varios en una dimension, se queda el mas antiguo.
 */
@EventBusSubscriber
public class JustinityAparicion {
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

	@SubscribeEvent
	public static void alTick(ServerTickEvent.Post event) {
		if (event.getServer().getTickCount() % 200 != 0)
			return;
		for (ServerLevel nivel : event.getServer().getAllLevels()) {
			List<Mob> varios = new ArrayList<>();
			for (Entity e : nivel.getAllEntities())
				if (e instanceof Mob m && esJustinity(m) && m.isAlive())
					varios.add(m);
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
}
