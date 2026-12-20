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
        say(ctx.getSource(), "  initiative enabled=" + McaConversationsConfig.enableSocialInitiative()
                + " sharedCooldownRem=" + sharedRem + "t passiveFollowUp=" + followUp
                + " last=" + lastInit.map(t -> t.source() + "/" + t.purpose()
                + (t.permitted() ? " PERMITTED" : " SUPPRESSED") + " (" + t.reason() + ")").orElse("none"));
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
