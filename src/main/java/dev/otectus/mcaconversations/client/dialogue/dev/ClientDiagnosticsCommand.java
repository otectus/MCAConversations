package dev.otectus.mcaconversations.client.dialogue.dev;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientUtteranceLedger;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code /conversations client diagnose} and {@code /conversations client speech-trace on|off}: what
 * this client's dialogue and speech path looks like, for a bug report (feedback remediation WP0).
 *
 * <p>A client command, registered on the physical client only, so it lives here rather than in the
 * common {@code ConversationsCommand} tree; Forge's client handler passes every other
 * {@code /conversations} subcommand on to the server. Operator diagnostics, so the wording is literal
 * English like the server's own. Dialogue text is never printed unless the JVM was started with
 * {@code -Dmcaconversations.diag.text=true}; keys are reported as hashes.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class ClientDiagnosticsCommand {

    private ClientDiagnosticsCommand() {
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("conversations")
                .then(Commands.literal("client")
                        .executes(ClientDiagnosticsCommand::clientHelp)
                        .then(Commands.literal("help").executes(ClientDiagnosticsCommand::clientHelp))
                        .then(Commands.literal("diagnose").executes(ClientDiagnosticsCommand::diagnose))
                        .then(Commands.literal("settings").executes(ClientDiagnosticsCommand::openSettings))
                        .then(Commands.literal("style")
                                .executes(ClientDiagnosticsCommand::styleStatus)
                                .then(Commands.literal("restore")
                                        .executes(ClientDiagnosticsCommand::restoreStyle))
                                .then(Commands.literal("cinematic")
                                        .executes(ctx -> setStyle(ctx,
                                                McaConversationsConfig.DialogueMenuStyle.CINEMATIC)))
                                .then(Commands.literal("responsive")
                                        .executes(ctx -> setStyle(ctx,
                                                McaConversationsConfig.DialogueMenuStyle.RESPONSIVE)))
                                .then(Commands.literal("minimal")
                                        .executes(ctx -> setStyle(ctx,
                                                McaConversationsConfig.DialogueMenuStyle.MINIMAL)))
                                .then(Commands.literal("mca_original")
                                        .executes(ctx -> setStyle(ctx,
                                                McaConversationsConfig.DialogueMenuStyle.MCA_ORIGINAL))))
                        .then(Commands.literal("menu")
                                .executes(ClientDiagnosticsCommand::menuStatus)
                                .then(Commands.literal("conversations")
                                        .executes(ctx -> setMenu(ctx,
                                                dev.otectus.mcaconversations.client.townstead
                                                        .DialogueMenuResolver.Choice.CONVERSATIONS)))
                                .then(Commands.literal("townstead")
                                        .executes(ctx -> setMenu(ctx,
                                                dev.otectus.mcaconversations.client.townstead
                                                        .DialogueMenuResolver.Choice.TOWNSTEAD_RPG))))
                        .then(Commands.literal("speech-trace")
                                .then(Commands.literal("on").executes(ctx -> trace(ctx, true)))
                                .then(Commands.literal("off").executes(ctx -> trace(ctx, false))))
                        .then(Commands.literal("trace")
                                .then(Commands.literal("on").executes(ctx -> dialogueTrace(ctx, true)))
                                .then(Commands.literal("off").executes(ctx -> dialogueTrace(ctx, false)))
                                .then(Commands.literal("dump").executes(ClientDiagnosticsCommand::dumpDialogueTrace)))));
    }

    private static int clientHelp(CommandContext<CommandSourceStack> ctx) {
        String key = dev.otectus.mcaconversations.client.dialogue.ConversationSettingsKeybind.keyLabel();
        sayComponent(Component.translatable("commands.mcaconversations.client.help.header", key));
        sayComponent(Component.translatable("commands.mcaconversations.client.help.settings"));
        sayComponent(Component.translatable("commands.mcaconversations.client.help.style"));
        sayComponent(Component.translatable("commands.mcaconversations.client.help.menu"));
        return Command.SINGLE_SUCCESS;
    }

    private static int openSettings(CommandContext<CommandSourceStack> ctx) {
        Minecraft mc = Minecraft.getInstance();
        dev.otectus.mcaconversations.client.dialogue.ConversationsClientSettingsScreen
                .openClosingActiveDialogue(mc, mc.screen);
        return Command.SINGLE_SUCCESS;
    }

    private static int styleStatus(CommandContext<CommandSourceStack> ctx) {
        var settings = new dev.otectus.mcaconversations.client.dialogue.PresentationSettings(
                dev.otectus.mcaconversations.client.dialogue.ConfigPresentationStore.INSTANCE);
        if (settings.hasLegacyOverride()) {
            sayComponent(Component.translatable("gui.mcaconversations.settings.style.legacy_active",
                    dev.otectus.mcaconversations.client.dialogue.PresentationSettings
                            .styleName(settings.configuredStyle()),
                    dev.otectus.mcaconversations.client.dialogue.PresentationSettings
                            .styleName(settings.effectiveStyle())));
        } else {
            sayComponent(Component.translatable("gui.mcaconversations.settings.style.active",
                    dev.otectus.mcaconversations.client.dialogue.PresentationSettings
                            .styleName(settings.effectiveStyle())));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int setStyle(
            CommandContext<CommandSourceStack> ctx,
            McaConversationsConfig.DialogueMenuStyle wanted) {
        var settings = new dev.otectus.mcaconversations.client.dialogue.PresentationSettings(
                dev.otectus.mcaconversations.client.dialogue.ConfigPresentationStore.INSTANCE);
        var res = settings.selectStyle(wanted);
        sayComponent(res.statusMessage());
        return res.saved() ? Command.SINGLE_SUCCESS : 0;
    }

    private static int restoreStyle(CommandContext<CommandSourceStack> ctx) {
        var settings = new dev.otectus.mcaconversations.client.dialogue.PresentationSettings(
                dev.otectus.mcaconversations.client.dialogue.ConfigPresentationStore.INSTANCE);
        var res = settings.restoreDefaultStyle();
        sayComponent(res.statusMessage());
        return res.saved() ? Command.SINGLE_SUCCESS : 0;
    }

    private static int menuStatus(CommandContext<CommandSourceStack> ctx) {
        var res = dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.resolveCurrent();
        sayComponent(dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.activeSummary(res));
        Component note = dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.statusNote(res);
        if (note != null) {
            sayComponent(note);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int setMenu(
            CommandContext<CommandSourceStack> ctx,
            dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.Choice choice) {
        var settings = new dev.otectus.mcaconversations.client.dialogue.PresentationSettings(
                dev.otectus.mcaconversations.client.dialogue.ConfigPresentationStore.INSTANCE);
        Minecraft mc = Minecraft.getInstance();
        boolean open = mc != null && mc.screen != null;
        var res = settings.selectMenuHost(choice, open);
        sayComponent(res.statusMessage());
        return res.saved() ? Command.SINGLE_SUCCESS : 0;
    }

    private static void sayComponent(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.displayClientMessage(message, false);
        }
    }

    private static int trace(CommandContext<CommandSourceStack> ctx, boolean on) {
        ClientDiagnostics.speechTrace(on);
        say("speech-trace " + (on ? "on: one INFO line per speech hand-off in latest.log" : "off"));
        return Command.SINGLE_SUCCESS;
    }

    private static int dialogueTrace(CommandContext<CommandSourceStack> ctx, boolean on) {
        DialogueTraceLog.setEnabled(on);
        say("dialogue trace " + (on
                ? "on (run=" + DialogueTraceLog.runId() + ", ring=" + DialogueTraceLog.CAPACITY + ", zero-PII)"
                : "off (buffered=" + DialogueTraceLog.size() + ")"));
        return Command.SINGLE_SUCCESS;
    }

    private static int dumpDialogueTrace(CommandContext<CommandSourceStack> ctx) {
        List<String> lines = DialogueTraceLog.recent(32);
        say("dialogue trace dump (run=" + DialogueTraceLog.runId()
                + ", enabled=" + DialogueTraceLog.enabled()
                + ", showing=" + lines.size() + "/" + DialogueTraceLog.size() + "):");
        for (String line : lines) {
            say("  " + line);
            McaConversations.LOGGER.info("[dialogue-trace-dump] {}", line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int diagnose(CommandContext<CommandSourceStack> ctx) {
        for (String line : report()) {
            say(line);
        }
        return Command.SINGLE_SUCCESS;
    }

    /** The report, line by line. Also written to the log so it can be attached as text. */
    static List<String> report() {
        List<String> lines = new ArrayList<>();
        lines.add("MCA: Conversations client diagnose");
        lines.add("  versions: " + dev.otectus.mcaconversations.compat.InstalledVersions.describe()
                + " autoOpen=" + ClientChoiceController.cinematicAutoOpenDialogue());
        lines.add("  mca root=" + McaHandles.resolution().root() + " status=" + McaHandles.resolution().status()
                + " speech-binding=" + McaHandles.Speech.resolution().status()
                + (McaHandles.Speech.resolution().unresolvedRequired().isEmpty() ? ""
                        : " missing=" + McaHandles.Speech.resolution().unresolvedRequired()));
        StringBuilder hooks = new StringBuilder("  hooks fired:");
        for (ClientDiagnostics.Hook hook : ClientDiagnostics.Hook.values()) {
            hooks.append(' ').append(hook.mixin()).append('=').append(ClientDiagnostics.hasFired(hook));
        }
        lines.add(hooks.toString());
        Minecraft minecraft = Minecraft.getInstance();
        boolean voicePack = false;
        try {
            voicePack = minecraft.getResourceManager().listPacks()
                    .anyMatch(pack -> pack.packId().contains("MCAVoices"));
        } catch (Throwable ignored) {
            // A diagnostic, not a requirement.
        }
        String screen = minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName();
        lines.add("  style=" + ClientChoiceController.dialogueMenuStyle() + " screen=" + screen
                + " townstead=" + ModList.get().isLoaded("townstead")
                + " overrideTownsteadGui=" + McaConversationsConfig.overrideTownsteadDialogueGui()
                + " heartstead=" + ModList.get().isLoaded("pueblovivo")
                + " heartsteadBridge=" + dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge.isLoaded()
                + " heartsteadOwnership=" + McaConversationsConfig.heartsteadInteractionOwnership()
                + " heartsteadBubbles=" + McaConversationsConfig.heartsteadSpeechBubbleOwner()
                + " heartsteadAnim=" + McaConversationsConfig.heartsteadAnimationOwner()
                + " onlineTTS=" + McaHandles.onlineTtsEnabled() + " model=" + McaHandles.Speech.onlineTtsModel()
                + " voicePack=" + voicePack + " chatModeSpeech=" + McaConversationsConfig.chatModeSpeech()
                + " speechTrace=" + ClientDiagnostics.speechTrace());
        lines.add("  heartsteadPose: "
                + dev.otectus.mcaconversations.client.heartstead.HeartsteadPoseRoute.describe());
        lines.add("  romanticExpansion=" + dev.otectus.mcaconversations.client.romantic.RomanticExpansionClientBridge.isLoaded()
                + " yieldCamera=" + dev.otectus.mcaconversations.client.romantic.RomanticExpansionClientBridge.shouldYieldCameraOrFocus());
        lines.add("  socialExpansion=" + dev.otectus.mcaconversations.client.socialexpansion.SocialExpansionClientBridge.isLoaded()
                + " yieldCamera=" + dev.otectus.mcaconversations.client.socialexpansion.SocialExpansionClientBridge.shouldYieldCameraToScreen());
        lines.add("  shoulderSurfing: "
                + dev.otectus.mcaconversations.client.camera.DialogueShoulderSurfingHandler.statusSummary());
        // 1.8.3: gestures and signals on this client (counts only).
        lines.add("  gestures: amplitude=" + McaConversationsConfig.gestureAmplitude() + " clips="
                + dev.otectus.mcaconversations.client.expression.AnimationAssets.current().clips().size()
                + " (generation " + dev.otectus.mcaconversations.client.expression.AnimationAssets.current().id()
                + ", " + dev.otectus.mcaconversations.client.expression.AnimationAssets.current().problems().size()
                + " problem(s)) playing=" + dev.otectus.mcaconversations.client.expression.VillagerExpressionController.activeCount()
                + " " + dev.otectus.mcaconversations.client.expression.TownsteadPoseRoute.describe()
                + " counts=" + new java.util.TreeMap<>(
                        dev.otectus.mcaconversations.client.expression.VillagerExpressionController.counts()));
        lines.add("  signals: bubbles=" + McaConversationsConfig.attentionBubbles() + " held="
                + dev.otectus.mcaconversations.client.attention.ClientAttentionState.all().size() + " discarded="
                + dev.otectus.mcaconversations.client.attention.ClientAttentionState.discarded() + " muted="
                + McaConversationsConfig.mutedSignalCategories() + " spokenLines="
                + McaConversationsConfig.spokenLineBubbles() + " showing="
                + dev.otectus.mcaconversations.client.attention.SpokenLines.size()
                + " intercepted=" + ClientDiagnostics.bubblesIntercepted()
                + " suppressed=" + ClientDiagnostics.chatSuppressed());
        List<ClientUtteranceLedger.Entry> recent = ClientUtteranceLedger.get().recent(8);
        lines.add("  ledger: " + ClientUtteranceLedger.get().size() + " held, last displayed="
                + ClientUtteranceLedger.get().lastDisplayed().map(Object::toString).orElse("none"));
        boolean text = ClientDiagnostics.textAllowed();
        for (ClientUtteranceLedger.Entry entry : recent) {
            UtteranceTag.Id id = entry.id();
            lines.add("    " + id.identity().toString().substring(0, 8) + "/" + id.seq() + " " + id.kind()
                    + " key#" + keyHash(entry.display()) + " seen=" + entry.seenBy()
                    + (text ? " text=\"" + entry.speechText() + "\"" : ""));
        }
        lines.add("  " + dev.otectus.mcaconversations.client.townstead.DialogueMenuResolver.diagnoseLine());
        lines.add("  " + dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.diagnoseLine()
                + " " + dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient.diagnoseLine()
                + " traceRun=" + DialogueTraceLog.runId()
                + " traceOn=" + DialogueTraceLog.enabled()
                + " traceBuffered=" + DialogueTraceLog.size());
        lines.forEach(line -> McaConversations.LOGGER.info("[diagnose] {}", line));
        return lines;
    }

    /** A stable hash of the line's lang key, so a report can match keys without carrying text. */
    private static String keyHash(Component display) {
        Component carrier = UtteranceTag.locate(display).map(UtteranceTag.Located::carrier).orElse(display);
        if (carrier != null && UtteranceTag.speechCarrier(carrier).getContents() instanceof TranslatableContents tc) {
            return Integer.toHexString(tc.getKey().hashCode());
        }
        return "literal";
    }

    private static void say(String line) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal(line), false);
        }
    }
}
