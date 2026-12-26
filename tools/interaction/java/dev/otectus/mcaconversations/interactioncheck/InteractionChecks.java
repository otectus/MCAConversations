package dev.otectus.mcaconversations.interactioncheck;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** NeoForge entry point: a disposable flat world, then {@link InteractionScenario}. */
@Mod("mca_interaction_checks")
public final class InteractionChecks {
    private static final String WORLD = "interaction-checks";
    private final Minecraft mc = Minecraft.getInstance();
    private InteractionScenario scenario;
    private boolean opened;
    private int inWorld;

    public InteractionChecks() {
        NeoForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void tick(ClientTickEvent.Post event) {
        if (Boolean.getBoolean("interaction.remote")) {
            opened = true; // the launcher connects to a server, see run_client.py --connect
            mc.options.pauseOnLostFocus = false;
        }
        if (!opened && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
            opened = true;
            mc.options.pauseOnLostFocus = false;
            mc.options.renderDistance().set(2);
            mc.getTutorial().setStep(TutorialSteps.NONE);
            if (mc.getLevelSource().levelExists(WORLD)) {
                open(); // a save from an earlier version, see run_client.py --world
                return;
            }
            mc.createWorldOpenFlows().createFreshLevel(WORLD,
                    new LevelSettings("Interaction checks", GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(73L, false, false), registry -> registry.registryOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), new TitleScreen());
        }
        if (scenario == null && (mc.player == null || mc.level == null || ++inWorld < 80)) {
            return;
        }
        if (scenario == null) {
            mc.setScreen(null);
            scenario = new InteractionScenario(id -> ModList.get().isLoaded(id), mc.getSingleplayerServer() != null, this::reopen);
        }
        scenario.tick();
    }

    private void reopen() {
        mc.level.disconnect();
        mc.disconnect(new GenericMessageScreen(Component.literal("Reopening")));
        open();
    }

    private void open() {
        mc.createWorldOpenFlows().openWorld(WORLD, () -> {
            throw new AssertionError("the saved world did not open");
        });
    }
}
