package dev.factorycrane.client;

import dev.factorycrane.FactoryCrane;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = FactoryCrane.ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class CraneClient {
    private CraneClient() {}

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(FactoryCrane.CRANE_MENU.get(), CraneScreen::new);
        event.register(FactoryCrane.FREIGHT_MENU.get(), FreightContainerScreen::new);
    }

    @SubscribeEvent
    public static void registerModels(ModelEvent.RegisterAdditional event) {
        CraneRenderer.registerModels(event);
        event.register(PalletModel.WOOD_EDGES);
    }

    @SubscribeEvent
    public static void connectPallets(ModelEvent.ModifyBakingResult event) {
        var state = FactoryCrane.PALLET.get().defaultBlockState();
        var key = net.minecraft.client.renderer.block.BlockModelShaper.stateToModelLocation(state);
        var wood = event.getModels().get(PalletModel.WOOD_EDGES);
        event.getModels().computeIfPresent(key, (id, model) -> new PalletModel(model, wood, state));
    }

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(FactoryCrane.CRANE.get(), CraneRenderer::new);
    }
}
