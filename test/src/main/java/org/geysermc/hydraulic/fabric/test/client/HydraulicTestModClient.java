package org.geysermc.hydraulic.fabric.test.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.entity.EntityRenderers;
import org.geysermc.hydraulic.fabric.test.ModEntities;

public class HydraulicTestModClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ModelLayerRegistry.registerModelLayer(CritterModel.LAYER, CritterModel::createBodyLayer);
        ModelLayerRegistry.registerModelLayer(GolemModel.LAYER, GolemModel::createBodyLayer);

        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.CRITTER, context -> new CritterRenderer<>(context, CritterModel::new));
        EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.GOLEM, GolemRenderer::new);
    }
}
