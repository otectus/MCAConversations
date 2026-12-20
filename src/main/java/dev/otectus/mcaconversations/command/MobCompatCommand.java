package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatEventObserver;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatTendencies;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatVoice;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.Locale;
import java.util.Optional;

/**
 * {@code /conversations mobcompat status|inspect}: read-only diagnostics for
 * {@code MCA: Mob Compatibility} bridge state, config switches, species/role classification,
 * behavioral tendencies, and chat-mode voice remapping.
 */
public final class MobCompatCommand {

    private static final double LOOK_RADIUS = 12.0D;

    private MobCompatCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("mobcompat")
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("inspect")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> inspect(ctx.getSource())));
    }

    private static int status(CommandSourceStack source) {
        boolean loaded = MobCompatBridge.isLoaded();
        boolean bound = MobCompatBridge.isBound();
        String detail = MobCompatBridge.statusDetail();
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.mobcompat.status.header",
                loaded, bound, detail), false);
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.mobcompat.status.flags",
                McaConversationsConfig.mobCompatEnabled(),
                McaConversationsConfig.mobCompatVoicesEnabled(),
                McaConversationsConfig.mobCompatMannerismsEnabled(),
                McaConversationsConfig.mobCompatTopicsEnabled(),
                McaConversationsConfig.mobCompatBehaviorEnabled(),
                McaConversationsConfig.mobCompatRootGreetingsEnabled(),
                McaConversationsConfig.mobCompatSurrenderDialogueEnabled(),
                McaConversationsConfig.mobCompatSurrenderGossipEnabled(),
                McaConversationsConfig.mobCompatSurrenderMemoriesEnabled(),
                MobCompatEventObserver.isActive()), false);
        source.sendSuccess(() -> Component.literal(
                "  families: fantasyFactions(topics=" + McaConversationsConfig.mobCompatFantasyFactionsTopics()
                        + ", voices=" + McaConversationsConfig.mobCompatFantasyFactionsVoices()
                        + "), millager(topics=" + McaConversationsConfig.mobCompatMillagerTopics()
                        + ", voices=" + McaConversationsConfig.mobCompatMillagerVoices()
                        + "), excludedTypes=" + McaConversationsConfig.mobCompatExcludedActorTypes().size()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int inspect(CommandSourceStack source) {
        ServerPlayer player;
        try {
            player = source.getPlayerOrException();
        } catch (Exception e) {
            source.sendFailure(Component.translatable("commands.mcaconversations.mobcompat.inspect.player_only"));
            return 0;
        }
        Entity target = nearestTarget(player);
        if (target == null) {
            source.sendFailure(Component.translatable("commands.mcaconversations.mobcompat.inspect.none_found"));
            return 0;
        }
        Optional<MobCompatProfile> opt = MobCompatResolver.profileOf(target);
        if (opt.isEmpty()) {
            source.sendFailure(Component.translatable(
                    "commands.mcaconversations.mobcompat.inspect.not_mobcompat",
                    target.getDisplayName()));
            return 0;
        }
        MobCompatProfile profile = opt.get();
        MobCompatTendencies.Tendency tendency = MobCompatTendencies.of(profile);
        String sampleVoice = MobCompatVoice.phrase("chatmode.hail.stranger", target);
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.mobcompat.inspect.profile",
                target.getDisplayName(),
                profile.species().id(),
                profile.subRole().id(),
                orDash(profile.adapter()),
                orDash(profile.actorType()),
                orDash(profile.standing()),
                orDash(profile.lifecycle()),
                profile.hostileRole(),
                profile.nativeTrader(),
                profile.cultureId()), false);
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.mobcompat.inspect.behavior",
                fmt(tendency.greetFrequencyMultiplier()),
                fmt(tendency.replyDelayMultiplier()),
                fmt(tendency.mannerismProbability()),
                tendency.allowWarmWave(),
                sampleVoice), false);
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.mobcompat.inspect.surrender",
                profile.surrenderStage(),
                orDash(profile.effectiveSurrenderCause()),
                profile.betrayalCount(),
                profile.isRedeemedResident(),
                orDash(profile.formerActorType())), false);
        String canonicalShort = profile.canonicalCharacterUuid().map(u -> u.toString().substring(0, 8)).orElse("-");
        String actorShort = profile.actorUuid().map(u -> u.toString().substring(0, 8)).orElse("-");
        String maySoc = MobCompatBridge.maySocialize(target, player).map(Object::toString).orElse("unbound");
        source.sendSuccess(() -> Component.literal(
                "  identity: canonical=" + canonicalShort + " actor=" + actorShort
                        + " gen=" + profile.associationGeneration()
                        + " civilian=" + profile.civilian()
                        + " questGiver=" + profile.questGiver()
                        + " maySocialize=" + maySoc
                        + " alignment=" + orDash(profile.factionAlignment())), false);
        return Command.SINGLE_SUCCESS;
    }

    private static Entity nearestTarget(ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(LOOK_RADIUS);
        Entity best = null;
        double bestDist = Double.MAX_VALUE;
        for (Entity candidate : player.level().getEntities(player, box,
                e -> McaCompat.isMcaVillager(e) || MobCompatResolver.profileOf(e).isPresent())) {
            double dist = candidate.distanceToSqr(player);
            if (dist < bestDist) {
                bestDist = dist;
                best = candidate;
            }
        }
        return best;
    }

    private static String orDash(String value) {
        return value == null || value.isBlank() ? "-" : value;
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }
}
