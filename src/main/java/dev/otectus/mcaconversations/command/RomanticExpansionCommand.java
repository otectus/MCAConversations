package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.RomanticExpansion;
import dev.otectus.mcaconversations.compat.RomanticExpansionBridge;
import dev.otectus.mcaconversations.compat.RomanticExpansionCapability;
import dev.otectus.mcaconversations.compat.RomanticExpansionSnapshot;
import dev.otectus.mcaconversations.compat.RomanticExpansionStatus;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.EnumSet;
import java.util.Set;

/**
 * {@code /conversations compat romantic ...}: status and privileged capability probe for MCA:
 * Romantic Expansion ({@code mcaromanticexpansion}) without logging private letter/gift payloads.
 */
public final class RomanticExpansionCommand {

    private RomanticExpansionCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("romantic")
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("probe")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> probe(ctx.getSource())));
    }

    private static int status(CommandSourceStack source) {
        RomanticExpansionBridge bridge = RomanticExpansion.bridge();
        RomanticExpansionStatus st = !McaConversationsConfig.romanticExpansionEnabled()
                && bridge.status() != RomanticExpansionStatus.ABSENT
                ? RomanticExpansionStatus.DISABLED : bridge.status();
        say(source, "Romantic Expansion (mcaromanticexpansion): " + st.name().toLowerCase()
                + (bridge.status() != RomanticExpansionStatus.ABSENT
                ? " (v" + bridge.detectedVersion() + ", API " + bridge.apiVersion().orElse("none") + ")"
                : ""));
        bridge.degradedReason().ifPresent(r -> say(source, "  degraded: " + r));
        Set<RomanticExpansionCapability> declared = bridge.declaredCapabilities();
        Set<RomanticExpansionCapability> missing = EnumSet.copyOf(declared);
        missing.removeAll(bridge.capabilities());
        say(source, "  capabilities " + bridge.capabilities().size() + "/" + declared.size()
                + (missing.isEmpty() ? "" : "; missing " + missing.stream().map(RomanticExpansionCapability::key).toList()));
        say(source, "  observedEvents=" + RomanticExpansion.observedEvents()
                + " suppressedDuplicates=" + RomanticExpansion.suppressedDuplicates());
        if (source.getEntity() instanceof ServerPlayer player && RomanticExpansion.active()) {
            RomanticExpansionSnapshot s = RomanticExpansion.snapshot(player);
            say(source, "  player partnership: partnerIsPlayer=" + s.partnerIsPlayer()
                    + " engagedToPlayer=" + s.engagedToPlayer()
                    + " marriedToPlayer=" + s.marriedToPlayer()
                    + " sharedUmbrella=" + s.inSharedUmbrella()
                    + " carrying=" + s.carryingOrCarried());
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int probe(CommandSourceStack source) {
        RomanticExpansionBridge.ProbeResult b = RomanticExpansion.bridge().runLiveProbe();
        say(source, "Romantic Expansion live probe: status=" + b.status().name().toLowerCase()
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
