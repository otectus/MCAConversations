package dev.otectus.mcaconversations.interactioncheck;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.GenericDirtMessageScreen;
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
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/** Forge entry point: a disposable flat world, then {@link InteractionScenario}. */
@Mod("mca_interaction_checks")
public final class InteractionChecks {
    private static final String WORLD = "interaction-checks";
    private final Minecraft mc = Minecraft.getInstance();
    private InteractionScenario scenario;
    private boolean opened;
    private int inWorld;

    public InteractionChecks() {
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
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
                            .getOrThrow(WorldPresets.FLAT).createWorldDimensions());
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
        mc.clearLevel(new GenericDirtMessageScreen(Component.literal("Reopening")));
        open();
    }

    private void open() {
        mc.createWorldOpenFlows().loadLevel(new TitleScreen(), WORLD);
    }
}
