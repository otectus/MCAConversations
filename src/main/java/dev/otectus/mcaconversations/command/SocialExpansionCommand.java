package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.SocialExpansion;
import dev.otectus.mcaconversations.compat.SocialExpansionBridge;
import dev.otectus.mcaconversations.compat.SocialExpansionCapability;
import dev.otectus.mcaconversations.compat.SocialExpansionStatus;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.EnumSet;
import java.util.Set;

/**
 * {@code /conversations compat socialexpansion ...}: status and privileged capability probe for
 * MCA Social Expansion ({@code mcasocial}) without exposing private inbox contents.
 */
public final class SocialExpansionCommand {

    private SocialExpansionCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("socialexpansion")
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("probe")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> probe(ctx.getSource())));
    }

    private static int status(CommandSourceStack source) {
        SocialExpansionBridge bridge = SocialExpansion.bridge();
        SocialExpansionStatus st = !McaConversationsConfig.socialExpansionEnabled()
                && bridge.status() != SocialExpansionStatus.ABSENT
                ? SocialExpansionStatus.DISABLED : bridge.status();
        say(source, "MCA Social Expansion (mcasocial): " + st.name().toLowerCase()
                + (bridge.status() != SocialExpansionStatus.ABSENT ? " (v" + bridge.detectedVersion() + ")" : ""));
        bridge.degradedReason().ifPresent(r -> say(source, "  degraded: " + r));
        Set<SocialExpansionCapability> declared = bridge.declaredCapabilities();
        Set<SocialExpansionCapability> missing = EnumSet.copyOf(declared);
        missing.removeAll(bridge.capabilities());
        say(source, "  capabilities " + bridge.capabilities().size() + "/" + declared.size()
                + (missing.isEmpty() ? "" : "; missing " + missing.stream().map(SocialExpansionCapability::key).toList()));
        say(source, "  ingestedExchanges=" + SocialExpansion.ingestedExchanges()
                + " delegatedConflictSteps=" + SocialExpansion.delegatedConflictSteps()
                + " purgedContacts=" + SocialExpansion.purgedContacts());
        if (source.getEntity() instanceof ServerPlayer player && SocialExpansion.active()) {
            say(source, "  player activeContacts=" + bridge.currentContactUuids(player).size());
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int probe(CommandSourceStack source) {
        SocialExpansionBridge.ProbeResult b = SocialExpansion.bridge().runLiveProbe();
        say(source, "Social Expansion live probe: status=" + b.status().name().toLowerCase()
                + " caps=" + b.capabilityCount()
                + " unresolved=" + b.unresolved().size());
        for (String miss : b.unresolved()) {
            say(source, "  unresolved: " + miss);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static void say(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
    }
}
