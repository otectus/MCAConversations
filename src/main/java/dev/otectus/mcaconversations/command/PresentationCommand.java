package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.attention.AttentionCategory;
import dev.otectus.mcaconversations.attention.AttentionService;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.conversation.ContentOperation;
import dev.otectus.mcaconversations.expression.ExpressionCatalog;
import dev.otectus.mcaconversations.expression.ExpressionDirector;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Optional;

/**
 * {@code /conversations expressions ...} and {@code /conversations attention ...} (handoff §10).
 *
 * <p>Diagnostics ({@code status}, {@code inspect}, {@code preview}) are level 2: an attention inspect
 * lists sources the caller may not have been told about, so it is an operator's view, scoped to the
 * operator's own records. The two preferences ({@code snooze}, {@code clear-snooze}) are every player's
 * own and change nothing but what that player is shown. Output carries counts, ids and reasons, never a
 * line of dialogue.
 */
public final class PresentationCommand {

    private static final double LOOK_RADIUS = 12.0D;

    private PresentationCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> expressions() {
        return Commands.literal("expressions")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("status").executes(ctx -> expressionStatus(ctx.getSource())))
                .then(Commands.literal("inspect")
                        .executes(ctx -> expressionInspect(ctx, false))
                        .then(Commands.argument("villager", EntityArgument.entity())
                                .executes(ctx -> expressionInspect(ctx, true))))
                .then(Commands.literal("preview")
                        .then(Commands.argument("profile", StringArgumentType.greedyString())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        ContentOperation.bundle().expressions().profiles().keySet(), builder))
                                .executes(ctx -> expressionPreview(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "profile")))));
    }

    public static LiteralArgumentBuilder<CommandSourceStack> attention() {
        return Commands.literal("attention")
                .then(Commands.literal("status").executes(ctx -> quietStatus(ctx.getSource())))
                .then(Commands.literal("inspect")
                        .requires(source -> source.hasPermission(2))
                        .executes(ctx -> attentionInspect(ctx, false))
                        .then(Commands.argument("villager", EntityArgument.entity())
                                .executes(ctx -> attentionInspect(ctx, true))))
                .then(Commands.literal("snooze")
                        .executes(ctx -> attentionSnooze(ctx.getSource(), Optional.empty()))
                        .then(Commands.argument("category", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        java.util.stream.Stream.concat(
                                                java.util.Arrays.stream(AttentionCategory.values())
                                                        .map(AttentionCategory::key),
                                                java.util.stream.Stream.of("all")).toList(), builder))
                                .executes(ctx -> attentionSnoozeCategory(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "category")))))
                .then(Commands.literal("clear-snooze").executes(ctx -> attentionClear(ctx.getSource())));
    }

    /**
     * Player-safe (permission level 0, strictly self-only) quiet preference and unsolicited-speech
     * summary subtree: {@code /conversations quiet [status|dnd on|off|nights on|off]}.
     */
    public static LiteralArgumentBuilder<CommandSourceStack> quiet() {
        return Commands.literal("quiet")
                .executes(ctx -> quietStatus(ctx.getSource()))
                .then(Commands.literal("status").executes(ctx -> quietStatus(ctx.getSource())))
                .then(Commands.literal("dnd")
                        .then(Commands.literal("on").executes(ctx -> setQuietDnd(ctx.getSource(), true)))
                        .then(Commands.literal("off").executes(ctx -> setQuietDnd(ctx.getSource(), false))))
                .then(Commands.literal("nights")
                        .then(Commands.literal("on").executes(ctx -> setQuietNights(ctx.getSource(), true)))
                        .then(Commands.literal("off").executes(ctx -> setQuietNights(ctx.getSource(), false))));
    }

    private static int quietStatus(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var life = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(player.getServer());
        var prefs = life.quietPreferences().get(player.getUUID());
        long now = player.getServer().overworld().getGameTime();
        long remTicks = dev.otectus.mcaconversations.scene.InitiativeGate
                .sharedCooldownRemainingTicks(player.getUUID(), now);
        long remSec = (remTicks + 19L) / 20L;
        boolean serverInit = McaConversationsConfig.enableSocialInitiative();
        boolean serverApproach = McaConversationsConfig.COMMON.chatModeGreetOnApproach.get();
        boolean chatOptIn = dev.otectus.mcaconversations.chat.ChatModeDispatcher.isOptedIn(player);
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.quiet.status.prefs",
                onOffComp(prefs.doNotDisturb()),
                onOffComp(prefs.quietHoursOnly()),
                prefs.mutedVillagers().size(),
                prefs.mutedSettlements().size()), false);
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.quiet.status.gates",
                onOffComp(serverInit),
                onOffComp(serverApproach),
                onOffComp(chatOptIn),
                remSec), false);
        var traceOpt = dev.otectus.mcaconversations.scene.InitiativeGate.lastTrace(player.getUUID());
        if (traceOpt.isPresent()) {
            var t = traceOpt.get();
            source.sendSuccess(() -> Component.translatable(
                    "commands.mcaconversations.quiet.status.last",
                    t.source(),
                    t.purpose(),
                    t.outcome(),
                    plainTraceReason(t.reason())), false);
        } else {
            source.sendSuccess(() -> Component.translatable(
                    "commands.mcaconversations.quiet.status.last_none"), false);
        }
        source.sendSuccess(() -> Component.translatable(
                "commands.mcaconversations.quiet.status.hint"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setQuietDnd(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var life = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(player.getServer());
        life.quietPreferences().setDoNotDisturb(player.getUUID(), enabled);
        life.setDirty();
        dev.otectus.mcaconversations.social.journal.SocialJournalService.sendSyncTo(player);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "commands.mcaconversations.quiet.dnd.enabled"
                : "commands.mcaconversations.quiet.dnd.disabled"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int setQuietNights(CommandSourceStack source, boolean enabled) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var life = dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(player.getServer());
        life.quietPreferences().setQuietHoursOnly(player.getUUID(), enabled);
        life.setDirty();
        dev.otectus.mcaconversations.social.journal.SocialJournalService.sendSyncTo(player);
        source.sendSuccess(() -> Component.translatable(enabled
                ? "commands.mcaconversations.quiet.nights.enabled"
                : "commands.mcaconversations.quiet.nights.disabled"), false);
        return Command.SINGLE_SUCCESS;
    }

    private static Component onOffComp(boolean on) {
        return Component.translatable(on ? "commands.mcaconversations.chat.on" : "commands.mcaconversations.chat.off");
    }

    private static String plainTraceReason(String raw) {
        if (raw == null || raw.isBlank()) {
            return "ready";
        }
        return switch (raw) {
            case "delivered" -> "spoken naturally";
            case "shared_player_cooldown_or_pending", "ambient_player_cooldown" -> "pacing cooldown active";
            case "dropped_before_delivery" -> "cancelled before speaking (out of range or busy)";
            default -> raw;
        };
    }

    // --- expressions ------------------------------------------------------------------------------

    private static int expressionStatus(CommandSourceStack source) {
        ExpressionCatalog catalog = ContentOperation.bundle().expressions();
        say(source, "--- expressions: " + (McaConversationsConfig.expressionsEnabled() ? "enabled" : "disabled")
                + ", backend " + McaConversationsConfig.expressionBackend().name().toLowerCase(java.util.Locale.ROOT)
                + ", outcome gestures " + (McaConversationsConfig.outcomeExpressionsOn() ? "on" : "off")
                + ", intensity " + McaConversationsConfig.expressionIntensity().name().toLowerCase(java.util.Locale.ROOT)
                + ", ambient " + (McaConversationsConfig.ambientExpressionsEnabled() ? "on" : "off"));
        say(source, "  catalog   generation " + ContentOperation.bundle().generation() + ": "
                + catalog.profiles().size() + " profile(s), " + catalog.ruleCount() + " rule(s) " + catalog.ruleCounts());
        say(source, "  live      " + ExpressionDirector.activeCount() + " playing, " + ExpressionDirector.pendingJoins()
                + " half-joined repl(ies)");
        Map<String, Long> stats = ExpressionDirector.stats();
        say(source, "  counters  " + (stats.isEmpty() ? "none yet" : new java.util.TreeMap<>(stats)));
        say(source, "  townstead " + (dev.otectus.mcaconversations.compat.Townstead.active()
                ? "present; reactions " + (dev.otectus.mcaconversations.compat.Townstead.reactionsEnabled() ? "on" : "off")
                + " (explicit conversations_townstead_react only, unless backend is townstead_legacy)"
                : "absent"));
        say(source, "  emotes    player-emote responses "
                + dev.otectus.mcaconversations.expression.PlayerEmoteResponses.status());
        return Command.SINGLE_SUCCESS;
    }

    private static int expressionInspect(CommandContext<CommandSourceStack> ctx, boolean explicit)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity villager = explicit ? EntityArgument.getEntity(ctx, "villager") : lookedAt(player);
        if (villager == null || !McaCompat.isMcaVillager(villager) || MobCompatPersons.isHostilePerson(villager)) {
            say(ctx.getSource(), "No MCA villager targeted (look at one within " + (int) LOOK_RADIUS + " blocks).");
            return 0;
        }
        say(ctx.getSource(), "--- " + McaCompat.getVillagerName(villager).orElse("villager") + " (" + villager.getUUID() + ")");
        for (String line : ExpressionDirector.inspect(villager, player)) {
            say(ctx.getSource(), "  " + line);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int expressionPreview(CommandSourceStack source, String profile) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Entity villager = lookedAt(player);
        if (villager == null || !McaCompat.isMcaVillager(villager) || MobCompatPersons.isHostilePerson(villager)) {
            say(source, "Look at an MCA villager within " + (int) LOOK_RADIUS + " blocks to preview on them.");
            return 0;
        }
        // Shown to the sender only, through every gate but the cooldowns; changes no relationship.
        say(source, "preview " + profile.trim() + ": " + ExpressionDirector.preview(villager, player, profile.trim()));
        return Command.SINGLE_SUCCESS;
    }

    // --- attention --------------------------------------------------------------------------------

    private static int attentionInspect(CommandContext<CommandSourceStack> ctx, boolean explicit)
            throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        Entity villager = explicit ? EntityArgument.getEntity(ctx, "villager") : lookedAt(player);
        if (villager == null || !McaCompat.isMcaVillager(villager) || MobCompatPersons.isHostilePerson(villager)) {
            say(ctx.getSource(), "No MCA villager targeted (look at one within " + (int) LOOK_RADIUS + " blocks).");
            return 0;
        }
        say(ctx.getSource(), "--- your signals from " + McaCompat.getVillagerName(villager).orElse("villager")
                + ": attention " + (McaConversationsConfig.attentionEnabled() ? "enabled" : "disabled") + ", "
                + AttentionService.viewers() + " viewer(s), " + AttentionService.queued() + " queued pair(s)");
        for (String line : AttentionService.inspect(villager, player)) {
            say(ctx.getSource(), "  " + line);
        }
        Map<String, Long> stats = AttentionService.stats();
        say(ctx.getSource(), "  counters " + (stats.isEmpty() ? "none yet" : new java.util.TreeMap<>(stats)));
        long now = player.getServer() == null ? 0L : player.getServer().overworld().getGameTime();
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(player.level());
        var lastInit = dev.otectus.mcaconversations.scene.InitiativeGate.lastTrace(player.getUUID());
        long sharedRem = dev.otectus.mcaconversations.scene.InitiativeGate.lastPlayerAmbientTick(player.getUUID())
                .map(t -> Math.max(0L, dev.otectus.mcaconversations.scene.InitiativeGate.sharedPlayerCooldownTicks() - (now - t)))
                .orElse(0L);
        var life = player.getServer() == null ? null
                : dev.otectus.mcaconversations.social.journal.SocialLifeSavedData.get(player.getServer());
        java.util.UUID canonicalId = dev.otectus.mcaconversations.social.journal.SocialJournalService
                .resolveCanonicalCharacterId(villager);
        String followUp = life == null ? "none"
                : life.stateChangeNotices().activeFollowUp(player.getUUID(), canonicalId, today)
                        .map(n -> n.topic() + " (rev=" + n.revision() + ")")
                        .orElse("none");
        boolean hasPending = dev.otectus.mcaconversations.scene.InitiativePlanner
                .hasPlayerPendingReservation(player.getUUID(), now);
        say(ctx.getSource(), "  initiative enabled=" + McaConversationsConfig.enableSocialInitiative()
                + " sharedCooldownRem=" + sharedRem + "t pending=" + hasPending + " passiveFollowUp=" + followUp
                + " last=" + lastInit.map(t -> t.source() + "/" + t.purpose()
                + (t.speakerShortId().isEmpty() ? "" : "@" + t.speakerShortId())
                + " " + t.outcome()
                + (t.quietSuppressed() ? "[quiet]" : "")
                + " (" + t.reason() + ")").orElse("none"));
        return Command.SINGLE_SUCCESS;
    }

    private static int attentionSnoozeCategory(CommandSourceStack source, String rawCategory)
            throws CommandSyntaxException {
        if (rawCategory != null && rawCategory.trim().equalsIgnoreCase("all")) {
            return attentionSnooze(source, Optional.empty());
        }
        Optional<AttentionCategory> parsed = AttentionCategory.byId(rawCategory);
        if (parsed.isEmpty()) {
            source.sendFailure(Component.literal("Unknown attention category '" + rawCategory + "'."));
            return 0;
        }
        return attentionSnooze(source, parsed);
    }

    private static int attentionSnooze(CommandSourceStack source, Optional<AttentionCategory> category)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Entity villager = lookedAt(player);
        if (villager == null || !McaCompat.isMcaVillager(villager) || MobCompatPersons.isHostilePerson(villager)) {
            say(source, "Look at the villager whose signal you want to snooze.");
            return 0;
        }
        boolean done = AttentionService.snoozeCurrent(player, villager, category);
        say(source, done ? "Snoozed. It stays new and comes back after the snooze."
                : "That villager is not showing you a signal" + category.map(c -> " of that kind").orElse("") + ".");
        return done ? Command.SINGLE_SUCCESS : 0;
    }

    private static int attentionClear(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Entity villager = lookedAt(player);
        if (villager == null || !McaCompat.isMcaVillager(villager) || MobCompatPersons.isHostilePerson(villager)) {
            say(source, "Look at the villager whose snoozes you want to clear.");
            return 0;
        }
        int cleared = AttentionService.clearSnooze(player, villager);
        say(source, cleared == 0 ? "Nothing was snoozed or hidden for that villager."
                : "Cleared " + cleared + " snooze(s); nothing about the conversation itself changed.");
        return Command.SINGLE_SUCCESS;
    }

    // --- helpers ----------------------------------------------------------------------------------

    /** The villager the player is looking at, else the nearest within the look radius. */
    static Entity lookedAt(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        AABB box = player.getBoundingBox().inflate(LOOK_RADIUS);
        Entity best = null;
        double bestScore = Double.MAX_VALUE;
        for (Entity entity : player.level().getEntities(player, box,
                e -> McaCompat.isMcaVillager(e) && !MobCompatPersons.isHostilePerson(e))) {
            Vec3 to = entity.getEyePosition().subtract(eye);
            double distance = to.length();
            if (distance > LOOK_RADIUS || distance < 1.0E-4) {
                continue;
            }
            double alignment = look.dot(to.scale(1.0D / distance));
            double score = alignment > 0.95D ? distance - 100.0D : distance;
            if (score < bestScore) {
                bestScore = score;
                best = entity;
            }
        }
        return best;
    }

    private static void say(CommandSourceStack source, String line) {
        source.sendSuccess(() -> Component.literal(line), false);
    }
}
