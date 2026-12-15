package dev.otectus.mcaconversations.client;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.atomic.AtomicInteger;

/** Monotonic cache token for language/font/resource-pack reloads. */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientUiResourceGeneration implements ResourceManagerReloadListener {

    private static final AtomicInteger GENERATION = new AtomicInteger();

    private ClientUiResourceGeneration() {
    }

    public static int current() {
        return GENERATION.get();
    }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new ClientUiResourceGeneration());
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        dev.otectus.mcaconversations.client.dialogue.emotion.EmotionProfileRegistry.INSTANCE
                .onResourceManagerReload(resourceManager);
        GENERATION.incrementAndGet();
    }
}
