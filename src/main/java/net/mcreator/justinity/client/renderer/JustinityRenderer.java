package net.mcreator.justinity.client.renderer;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.HumanoidModel;

import net.mcreator.justinity.entity.JustinityEntity;

public class JustinityRenderer extends HumanoidMobRenderer<JustinityEntity, HumanoidModel<JustinityEntity>> {
	private final ResourceLocation entityTexture = ResourceLocation.parse("justinity:textures/entities/justinity_skin_provisional.png");

	public JustinityRenderer(EntityRendererProvider.Context context) {
		super(context, new HumanoidModel<JustinityEntity>(context.bakeLayer(ModelLayers.PLAYER)), 0.5f);
		this.addLayer(new HumanoidArmorLayer(this, new HumanoidModel(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)), new HumanoidModel(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), context.getModelManager()));
	}

	@Override
	public ResourceLocation getTextureLocation(JustinityEntity entity) {
		return entityTexture;
	}
}