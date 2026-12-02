package net.mcreator.justinity.procedures;

import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;

import net.mcreator.justinity.network.JustinityModVariables;

public class JustinityRegaloProcedure {
	public static void execute(LevelAccessor world, Entity sourceentity) {
		if (sourceentity == null)
			return;
		if ((sourceentity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getItem() == Items.GOLDEN_APPLE) {
			if (sourceentity instanceof Player _player) {
				ItemStack _stktoremove = new ItemStack(Items.GOLDEN_APPLE);
				_player.getInventory().clearOrCountMatchingItems(p -> _stktoremove.getItem() == p.getItem(), 1, _player.inventoryMenu.getCraftSlots());
			}
			{
				JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ultimo_gesto = world.dayTime();
				_vars.markSyncDirty();
			}
			if (sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo < 6) {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 3, -10, 6);
					_vars.markSyncDirty();
				}
				if (sourceentity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			} else {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.25, -10, 10);
					_vars.markSyncDirty();
				}
				if (sourceentity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			}
		} else if ((sourceentity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getItem() == Items.DIAMOND) {
			if (sourceentity instanceof Player _player) {
				ItemStack _stktoremove = new ItemStack(Items.DIAMOND);
				_player.getInventory().clearOrCountMatchingItems(p -> _stktoremove.getItem() == p.getItem(), 1, _player.inventoryMenu.getCraftSlots());
			}
			{
				JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ultimo_gesto = world.dayTime();
				_vars.markSyncDirty();
			}
			if (sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo < 6) {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 2, -10, 6);
					_vars.markSyncDirty();
				}
				if (sourceentity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			} else {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.25, -10, 10);
					_vars.markSyncDirty();
				}
				if (sourceentity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			}
		} else if ((sourceentity instanceof LivingEntity _livEnt ? _livEnt.getMainHandItem() : ItemStack.EMPTY).getItem() == Items.BREAD) {
			if (sourceentity instanceof Player _player) {
				ItemStack _stktoremove = new ItemStack(Items.BREAD);
				_player.getInventory().clearOrCountMatchingItems(p -> _stktoremove.getItem() == p.getItem(), 1, _player.inventoryMenu.getCraftSlots());
			}
			{
				JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
				_vars.justinity_ultimo_gesto = world.dayTime();
				_vars.markSyncDirty();
			}
			if (sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo < 6) {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 1, -10, 6);
					_vars.markSyncDirty();
				}
				if (sourceentity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			} else {
				{
					JustinityModVariables.PlayerVariables _vars = sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES);
					_vars.justinity_animo = Mth.clamp(sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo + 0.25, -10, 10);
					_vars.markSyncDirty();
				}
				if (sourceentity instanceof Player _player && !_player.level().isClientSide())
					_player.displayClientMessage(Component.literal(("Animo de Justinity: " + sourceentity.getData(JustinityModVariables.PLAYER_VARIABLES).justinity_animo)), false);
			}
		}
	}
}