package com.example.alec;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod("alec")
public class AlecMod {
    static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, "alec");

    public static final DeferredHolder<EntityType<?>, EntityType<AlecEntity>> ALEC =
            ENTITIES.register("alec", () -> EntityType.Builder
                    .of(AlecEntity::new, MobCategory.MONSTER)
                    .sized(0.6f, 1.8f)
                    .build("alec"));

    public AlecMod(IEventBus bus) {
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) ->
                e.put(ALEC.get(), AlecEntity.createAttributes().build()));
    }

    // Placeholder Steve body until the GeckoLib model is ready.
    @EventBusSubscriber(modid = "alec", bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    static class Client {
        @SubscribeEvent
        static void renderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ALEC.get(), ctx ->
                    new HumanoidMobRenderer<AlecEntity, HumanoidModel<AlecEntity>>(
                            ctx, new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER)), 0.5f) {
                        @Override
                        public ResourceLocation getTextureLocation(AlecEntity entity) {
                            return ResourceLocation.withDefaultNamespace(
                                    "textures/entity/player/wide/steve.png");
                        }
                    });
        }
    }
}
