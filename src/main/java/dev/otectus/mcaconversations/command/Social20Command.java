package dev.otectus.mcaconversations.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.chat.ChatModeSession;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationRegistry;
import dev.otectus.mcaconversations.conversation.CloseReason;
import dev.otectus.mcaconversations.conversation.ConversationSessions;
import dev.otectus.mcaconversations.debug.PerfCounters;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.social.ambition.AmbitionManager;
import dev.otectus.mcaconversations.social.budget.SocialBudgets;
import dev.otectus.mcaconversations.social.dialogue.SocialDialogueCatalog;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.group.GroupConversationManager;
import dev.otectus.mcaconversations.social.information.InformationLedger;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.migration.SocialMigrationManager;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.relationship.SocialIntroductionService;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * MCA: Conversations 2.0 player-facing {@code /conversations journal} opener and operator
 * diagnostic/repair subtree {@code /conversations social20}.
 */
public final class Social20Command {

    private static final double INSPECT_RADIUS = 16.0D;

    private Social20Command() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> journalSubtree() {
        return Commands.literal("journal")
                .then(Commands.literal("introduction").executes(ctx -> introduction(ctx.getSource())))
                .then(Commands.literal("apologize").executes(ctx -> apologize(ctx.getSource())))
                .then(Commands.literal("traditions").executes(ctx -> traditions(ctx.getSource())))
                .then(Commands.literal("inspect").executes(ctx -> inspectJournal(ctx.getSource())))
                .then(Commands.literal("open")
                        .executes(ctx -> openJournal(ctx.getSource(), 0))
                        .then(Commands.argument("tab", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 4))
                                .executes(ctx -> openJournal(ctx.getSource(),
                                        com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "tab")))))
                .executes(ctx -> openJournal(ctx.getSource(), 0));
    }

    private static int inspectJournal(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        SocialLifeSavedData life = SocialLifeSavedData.get(player.getServer());
        java.util.UUID pid = player.getUUID();
        var summary = SocialJournalService.summarizePure(life, pid);
        int recoveryVer = life.journalRecoveryVersion(pid);
        int pendingRefs = life.pendingRecoveryRefs(pid).size();
        int notices = life.stateChangeNotices().countForPlayer(pid);
        var lastTrace = SocialJournalService.lastContactTrace(pid);
        var curPages = SocialJournalService.currentPagesFor(pid);
        var previewPacket = SocialJournalService.buildSyncPacket(
                player.serverLevel(), pid, 0L, curPages.notesPage(), curPages.invitesPage(), curPages.lettersPage());
        int wireBytes = dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket
                .measureEncodedBytes(previewPacket);
        source.sendSuccess(() -> Component.literal(
                "[Social Journal] known=" + summary.knownIndividuals()
                        + " friends=" + summary.friendsCount()
                        + " family=" + summary.familyCount()
                        + " openInvites=" + summary.pendingInvitationsCount()
                        + " unreadLetters=" + summary.unreadLettersCount()
                        + " revision=" + life.journalRevision(pid)), false);
        source.sendSuccess(() -> Component.literal(
                "  pages=notes:" + (previewPacket.pageIndex() + 1) + "/" + previewPacket.pageCount()
                        + " invites:" + (previewPacket.invitesPageIndex() + 1) + "/" + previewPacket.invitesPageCount()
                        + " letters:" + (previewPacket.lettersPageIndex() + 1) + "/" + previewPacket.lettersPageCount()
                        + " wireBytes=" + wireBytes + "/" + dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket.MAX_ENCODED_BYTES), false);
        source.sendSuccess(() -> Component.literal(
                "  recovery=v" + recoveryVer + " pendingUnloaded=" + pendingRefs
                        + " deliveredNotices=" + notices
                        + " lastContact=" + lastTrace.map(t -> t.source() + ":" + t.outcome()
                        + "@t" + t.gameTick() + " (notes=" + t.noteCountAfter() + ")").orElse("none")), false);
        return Command.SINGLE_SUCCESS;
    }

    public static LiteralArgumentBuilder<CommandSourceStack> subtree() {
        return Commands.literal("social20")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("inspect").executes(ctx -> inspectNearest(ctx.getSource())))
                .then(Commands.literal("relationship").executes(ctx -> inspectRelationship(ctx.getSource())))
                .then(Commands.literal("memories").executes(ctx -> inspectMemories(ctx.getSource())))
                .then(Commands.literal("emotion").executes(ctx -> inspectEmotion(ctx.getSource())))
                .then(Commands.literal("info").executes(ctx -> inspectInfo(ctx.getSource())))
                .then(Commands.literal("invitations").executes(ctx -> inspectInvitations(ctx.getSource())))
                .then(Commands.literal("activities").executes(ctx -> inspectActivities(ctx.getSource())))
                .then(Commands.literal("integrations").executes(ctx -> inspectIntegrations(ctx.getSource())))
                .then(Commands.literal("events").executes(ctx -> inspectEvents(ctx.getSource())))
                .then(Commands.literal("perf").executes(ctx -> inspectPerf(ctx.getSource())))
                .then(Commands.literal("trace").executes(ctx -> traceDialogue(ctx.getSource())))
                .then(Commands.literal("dialogue")
                        .then(Commands.literal("open")
                                .executes(ctx -> openSocialDialogue(ctx.getSource(), Optional.empty()))
                                .then(Commands.argument("topic", com.mojang.brigadier.arguments.StringArgumentType.word())
                                        .executes(ctx -> openSocialDialogue(ctx.getSource(),
                                                Optional.of(com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "topic")))))))
                .then(Commands.literal("repair").executes(ctx -> repairState(ctx.getSource())))
                .then(Commands.literal("terminate").executes(ctx -> terminateSessions(ctx.getSource())))
                .then(Commands.literal("migrate").executes(ctx -> runMigration(ctx.getSource())))
                .then(Commands.literal("export-diagnostics").executes(ctx -> exportDiagnostics(ctx.getSource())));
    }

    private static int introduction(CommandSourceStack source) throws CommandSyntaxException {
        var player = source.getPlayerOrException();
        if (!McaConversationsConfig.enableSocialJournal() || !McaConversationsConfig.relationshipAwareDialogue()
                || !player.isAlive() || player.isSpectator()) return 0;
        var level = player.serverLevel();
        var server = source.getServer();
        var contact = nearestVillager(player).filter(v -> v.isAlive() && !MobCompatPersons.isHostilePerson(v)
                && player.distanceToSqr(v) <= 25 && player.hasLineOfSight(v)).orElse(null);
        if (contact != null && McaCompat.getHomeVillageId(contact).isPresent()) {
            int village = McaCompat.getHomeVillageId(contact).getAsInt();
            var scope = Optional.of(level.dimension().location() + "|" + village);
            var life = SocialLifeSavedData.get(server);
            var network = SocialNetworkSavedData.get(server);
            var playerId = player.getUUID();
            long day = WorldClock.gameDay(server);
            var relationship = RelationshipService.inspect(server, contact, player);
            if (relationship.activeRoles().contains("stranger")
                    && SocialIntroductionService.redeemIntroduction(life, network, RelationshipSavedData.get(server),
                    playerId, dev.otectus.mcaconversations.social.CanonicalActorIds.of(contact), "", scope, day).redeemed()) {
                SocialJournalService.recordInteractionContact(
                        contact, player, SocialJournalService.ContactKind.RELATIONSHIP_LINK);
                SocialJournalService.recordDisclosure(
                        level, dev.otectus.mcaconversations.social.CanonicalActorIds.of(contact), player,
                        McaCompat.getVillagerName(contact).orElse(contact.getDisplayName().getString()),
                        McaCompat.getProfessionId(contact).orElse("villager"),
                        McaCompat.getHomeVillageName(contact),
                        Optional.empty(), Optional.empty(), Optional.empty(),
                        Optional.of("mcaconversations.journal.memory.met_via_introduction"),
                        Optional.empty());
                SocialJournalService.sendSyncTo(player);
                player.sendSystemMessage(Component.translatable("mcaconversations.journal.met", contact.getName()));
                return Command.SINGLE_SUCCESS;
            }
            if (relationship.activeRoles().contains("friend") && relationship.resentment() <= 0) {
                var letters = life.introductionsForPlayer(playerId);
                var candidate = McaCompat.loadedVillageResidents(level, village).stream()
                        .filter(v -> v.isAlive() && v != contact && McaCompat.isMcaVillager(v)
                                && !MobCompatPersons.isHostilePerson(v) && McaCompat.isAdult(v)
                                && network.peek(contact.getUUID(), v.getUUID()).isPresent()
                                && RelationshipService.inspect(server, v, player).activeRoles().contains("stranger")
                                && letters.stream().noneMatch(letter -> letter.targetNpcOrRole().equals(v.getStringUUID())))
                        .min(Comparator.comparingDouble(v -> v.distanceToSqr(player)));
                if (candidate.isPresent()) {
                    var villager = candidate.get();
                    if (SocialIntroductionService.issueIntroduction(life, playerId, contact.getUUID(),
                            villager.getStringUUID(), scope, "friend", day).isPresent()) {
                        player.sendSystemMessage(Component.translatable("mcaconversations.journal.vouched",
                                contact.getName(), villager.getName()));
                        return Command.SINGLE_SUCCESS;
                    }
                }
            }
        }
        source.sendFailure(Component.translatable("mcaconversations.journal.no_introduction"));
        return 0;
    }

    private static int apologize(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        var target = nearestVillager(player).filter(v -> v.isAlive() && player.distanceToSqr(v) <= 25
                && player.hasLineOfSight(v) && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons.isHostilePerson(v));
        if (!McaConversationsConfig.enableSocialJournal() || !McaConversationsConfig.relationshipAwareDialogue()
                || !McaConversationsConfig.COMMON.enableStates.get() || player.isSpectator() || !player.isAlive()
                || target.isEmpty() || RelationshipService.inspect(source.getServer(), target.get(), player).resentment() <= 0) {
            source.sendFailure(Component.translatable("mcaconversations.journal.no_conflict"));
            return 0;
        }
        var outcome = dev.otectus.mcaconversations.social.conflict.ConflictService.offerApology(target.get(), player,
                dev.otectus.mcaconversations.social.conflict.ConflictSeverity.MINOR_DISAGREEMENT, false);
        player.sendSystemMessage(Component.translatable(switch (outcome) {
            case RECONCILED -> "mcaconversations.social20.apologies.accepted";
            case ACKNOWLEDGED_STILL_HURT -> "mcaconversations.journal.still_hurt";
            case REFUSED -> "mcaconversations.journal.refused";
        }));
        return Command.SINGLE_SUCCESS;
    }

    private static int traditions(CommandSourceStack source) throws CommandSyntaxException {
        if (!McaConversationsConfig.enableSocialJournal()) return 0;
        var player = source.getPlayerOrException();
        var village = nearestVillager(player).map(McaCompat::getHomeVillageId).orElse(java.util.OptionalInt.empty());
        var entries = dev.otectus.mcaconversations.social.tradition.TraditionsService.upcomingObservances(
                player.serverLevel(), village, WorldClock.gameDay(source.getServer()));
        for (var entry : entries) {
            player.sendSystemMessage(Component.translatable(entry.activeToday() ? "mcaconversations.journal.today"
                    : "mcaconversations.journal.upcoming", Component.translatableWithFallback(entry.displayKey(),
                    entry.observanceId().replace('_', ' '))));
        }
        return entries.size();
    }

    private static int openJournal(CommandSourceStack source, int tab) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!McaConversationsConfig.enableSocialJournal()) {
            source.sendFailure(Component.literal("Social Journal is disabled in server configuration."));
            return 0;
        }
        SocialJournalService.openJournalFor(player, Math.max(0, Math.min(4, tab)));
        return Command.SINGLE_SUCCESS;
    }

    private static Optional<Entity> nearestVillager(ServerPlayer player) {
        AABB box = player.getBoundingBox().inflate(INSPECT_RADIUS);
        return player.serverLevel().getEntities(player, box, McaCompat::isMcaVillager).stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
    }

    private static int inspectNearest(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Optional<Entity> targetOpt = nearestVillager(player);
        if (targetOpt.isEmpty()) {
            source.sendFailure(Component.literal("No MCA villager within " + (int) INSPECT_RADIUS + " blocks."));
            return 0;
        }
        Entity v = targetOpt.get();
        MinecraftServer server = source.getServer();
        Optional<VillagerIdentityRecord> idOpt = Identity.of(v);
        PersonalityVector vec = Identity.personalityVector(v);
        EmotionalStateView em = EmotionEngine.evaluate(server, v);
        var ambition = AmbitionManager.getOrAssign(server, v);
        source.sendSuccess(() -> Component.literal("[Social 2.0] " + v.getDisplayName().getString()
                + " (" + v.getUUID() + ") schema=" + idOpt.map(VillagerIdentityRecord::schemaVersion).orElse(0)
                + " hobbies=" + idOpt.map(VillagerIdentityRecord::hobbies).orElse(Set.of())
                + " emotion=" + em.dominantEmotion() + "(" + String.format("%.2f", em.intensity()) + ")"
                + " ambition=" + ambition.map(a -> a.kind().key() + ":" + a.stage().name()).orElse("none")), false);
        StringBuilder sb = new StringBuilder("  personality: ");
        for (PersonalityDimension dim : PersonalityDimension.values()) {
            sb.append(dim.key()).append('=').append(String.format("%.2f ", vec.get(dim)));
        }
        source.sendSuccess(() -> Component.literal(sb.toString()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectRelationship(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Optional<Entity> targetOpt = nearestVillager(player);
        if (targetOpt.isEmpty()) {
            source.sendFailure(Component.literal("No MCA villager nearby."));
            return 0;
        }
        RelationshipView r = RelationshipService.inspect(source.getServer(), targetOpt.get(), player);
        source.sendSuccess(() -> Component.literal(String.format(
                "[Relationship] hearts=%d state=%s roles=%s fam=%.2f trust=%.2f respect=%.2f aff=%.2f prof=%.2f grat=%.2f res=%.2f riv=%.2f rom=%.2f rel=%.2f",
                r.mcaHearts(), r.relationshipState(), r.activeRoles(),
                r.familiarity(), r.trust(), r.respect(), r.affection(),
                r.professionalConfidence(), r.gratitude(), r.resentment(),
                r.rivalry(), r.romanticInterest(), r.reliability())), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectMemories(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Optional<Entity> targetOpt = nearestVillager(player);
        if (targetOpt.isEmpty()) {
            source.sendFailure(Component.literal("No MCA villager nearby."));
            return 0;
        }
        List<MemoryView> mems = SocialMemoryService.query(source.getServer(), targetOpt.get().getUUID(), Optional.empty(), 12);
        source.sendSuccess(() -> Component.literal("[Memories] count=" + mems.size()), false);
        for (MemoryView m : mems) {
            source.sendSuccess(() -> Component.literal("  [" + m.tier() + "] " + m.category()
                    + " day=" + m.recordedGameDay() + " sig=" + String.format("%.2f", m.emotionalSignificance())
                    + " prov=" + m.provenance()), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectEmotion(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Optional<Entity> targetOpt = nearestVillager(player);
        if (targetOpt.isEmpty()) {
            source.sendFailure(Component.literal("No MCA villager nearby."));
            return 0;
        }
        EmotionalStateView em = EmotionEngine.evaluate(source.getServer(), targetOpt.get());
        source.sendSuccess(() -> Component.literal("[Emotion] dominant=" + em.dominantEmotion()
                + " intensity=" + String.format("%.2f", em.intensity())
                + " cause=" + em.primaryCauseKey()
                + " active=" + em.activeEmotions()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectInfo(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        List<InformationView> list = InformationLedger.query(player.serverLevel(), Optional.empty(), Optional.empty(), 20);
        source.sendSuccess(() -> Component.literal("[Information Ledger] public_active=" + list.size()), false);
        for (InformationView v : list) {
            source.sendSuccess(() -> Component.literal("  " + v.claimKey() + " [" + v.epistemicLevel()
                    + ", rel=" + String.format("%.2f", v.reliability()) + ", origin=" + v.originMod() + "]"), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectInvitations(CommandSourceStack source) {
        var all = SocialLifeSavedData.get(source.getServer()).allInvitations();
        source.sendSuccess(() -> Component.literal("[Invitations] total=" + all.size()), false);
        all.stream().limit(15).forEach(inv -> source.sendSuccess(() -> Component.literal("  "
                + inv.kind().key() + " state=" + inv.state() + " strict=" + inv.strictCommitment()
                + " expiresDay=" + inv.expiryDay()), false));
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectActivities(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        source.sendSuccess(() -> Component.literal("[Activities] registeredAdapters="
                + dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance().activityAdapters().size()
                + " playerActiveSession="
                + dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator
                        .activeSessionForPlayer(player.getUUID()).map(s -> s.activityId() + ":" + s.progressSteps() + "/" + s.targetSteps()).orElse("none")), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectIntegrations(CommandSourceStack source) {
        IntegrationRegistry.refresh();
        var entries = IntegrationRegistry.all().values();
        source.sendSuccess(() -> Component.literal("[Ecosystem Integrations] total=" + entries.size()), false);
        for (var e : entries) {
            source.sendSuccess(() -> Component.literal("  " + e.id() + " [" + e.status() + "] — " + e.detail()), false);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectEvents(CommandSourceStack source) {
        SocialBudgets.Snapshot snap = SocialBudgets.snapshot();
        source.sendSuccess(() -> Component.literal("[SocialEventBus] pending=" + SocialEventBus.pendingCount()
                + " published=" + snap.eventsPublished()
                + " drained=" + snap.eventsDrained()
                + " deduped=" + snap.eventsDeduped()
                + " overflowed=" + snap.eventsOverflowed()
                + " recursionGuarded=" + snap.eventsRecursionGuarded()
                + " hopTruncated=" + snap.eventsHopTruncated()
                + " listenerErrors=" + snap.listenerErrors()), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int inspectPerf(CommandSourceStack source) {
        PerfCounters.Stats stats = PerfCounters.SERVER.all().get(PerfCounters.Section.SOCIAL_SYSTEMS);
        int npcs = SocialNetworkSavedData.get(source.getServer()).totalEdgeCount();
        int queueDepth = SocialEventBus.pendingCount();
        long oldestAge = SocialEventBus.oldestQueuedAgeTicks(WorldClock.gameTime(source.getServer()));
        var backpressure = SocialBudgets.evaluateBackpressure(stats.p95() / 1000L, queueDepth);
        long forcedByConversations = PerfCounters.SERVER.count(PerfCounters.Count.FORCED_CHUNK_TICKETS_ADDED);
        Map<String, Long> saveBytes = SocialBudgets.estimateSocialSaveBytes(source.getServer());
        source.sendSuccess(() -> Component.literal("[Social 2.0 Perf] SOCIAL_SYSTEMS p50="
                + String.format("%.1f", stats.p50() / 1000.0D) + "us p95="
                + String.format("%.1f", stats.p95() / 1000.0D) + "us p99="
                + String.format("%.1f", stats.p99() / 1000.0D) + "us max="
                + String.format("%.1f", stats.max() / 1000.0D) + "us | queue=" + queueDepth
                + " (oldest=" + oldestAge + "t) stage=" + backpressure
                + " forcedTickets=" + forcedByConversations
                + " networkEdges=" + npcs
                + " saveBytes=" + saveBytes), false);
        return Command.SINGLE_SUCCESS;
    }

    private static int traceDialogue(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Optional<Entity> targetOpt = nearestVillager(player);
        if (targetOpt.isEmpty()) {
            source.sendFailure(Component.literal("No MCA villager nearby."));
            return 0;
        }
        Entity v = targetOpt.get();
        SocialDialogueCatalog.EvaluationContext ctx =
                dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner
                        .buildContext(source.getServer(), v, player);
        SocialDialogueCatalog catalog = SocialDialogueCatalog.active();
        Optional<SocialDialogueCatalog.TopicEntry> chosen = catalog.selectBest(ctx, WorldClock.gameDay(source.getServer()));
        source.sendSuccess(() -> Component.literal("[Dialogue Trace] total=" + catalog.size()
                + " selected=" + chosen.map(SocialDialogueCatalog.TopicEntry::id).orElse("none")), false);
        for (SocialDialogueCatalog.TopicEntry topic : catalog.all()) {
            Optional<String> reason = catalog.rejectionReason(topic, ctx);
            if (reason.isPresent()) {
                source.sendSuccess(() -> Component.literal("  REJECTED " + topic.id() + " -> " + reason.get()), false);
            }
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int openSocialDialogue(CommandSourceStack source, Optional<String> topicId)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        Optional<Entity> targetOpt = nearestVillager(player);
        if (targetOpt.isEmpty()) {
            source.sendFailure(Component.literal("No MCA villager nearby."));
            return 0;
        }
        boolean opened = dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner
                .tryOpen(targetOpt.get(), player, topicId);
        if (!opened) {
            source.sendFailure(Component.literal("No eligible Social 2.0 dialogue topic matched for that villager."));
            return 0;
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int repairState(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        long today = WorldClock.gameDay(server);
        SocialLifeSavedData data = SocialLifeSavedData.get(server);
        int prunedInfo = data.pruneExpiredInformation(today);
        int expiredInv = InvitationManager.tickExpiry(server);
        source.sendSuccess(() -> Component.literal("[Social 2.0 Repair] prunedExpiredInfo=" + prunedInfo
                + ", resolvedExpiredInvitations=" + expiredInv + "."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int terminateSessions(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ConversationSessions.close(player.getUUID(), CloseReason.DISCONNECTED);
        ChatModeSession.clear(player.getUUID(), CloseReason.DISCONNECTED);
        GroupConversationManager.leaveOrRemove(player.getUUID());
        dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator.onPlayerLogout(player.serverLevel(), player.getUUID());
        dev.otectus.mcaconversations.social.dialogue.SocialDialogueRunner.close(player);
        source.sendSuccess(() -> Component.literal("[Social 2.0 Terminate] Cleared all active dialogue, group, and activity sessions for "
                + player.getName().getString() + "."), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int runMigration(CommandSourceStack source) {
        SocialMigrationManager.MigrationReport report = SocialMigrationManager.verifyOrMigrateAll(source.getServer());
        source.sendSuccess(() -> Component.literal("[Social 2.0 Migration] identities=" + report.identityCount()
                + " upgraded=" + report.upgradedIdentityCount() + " clean=" + report.clean()), true);
        return Command.SINGLE_SUCCESS;
    }

    private static int exportDiagnostics(CommandSourceStack source) {
        Path outDir = Path.of("logs");
        Path outFile = outDir.resolve("mcaconversations-social20-diagnostics.txt");
        try {
            Files.createDirectories(outDir);
            StringBuilder sb = new StringBuilder();
            sb.append("MCA: Conversations 2.0.0 Diagnostics\n");
            sb.append("GameDay=").append(WorldClock.gameDay(source.getServer())).append('\n');
            sb.append("SocialCatalogTopics=").append(SocialDialogueCatalog.active().size()).append('\n');
            sb.append("NetworkEdges=").append(SocialNetworkSavedData.get(source.getServer()).totalEdgeCount()).append('\n');
            sb.append("EventSnapshot=").append(SocialBudgets.snapshot()).append('\n');
            for (var e : IntegrationRegistry.all().values()) {
                sb.append("Integration ").append(e.id()).append('=').append(e.status()).append('\n');
            }
            Files.writeString(outFile, sb.toString(), StandardCharsets.UTF_8);
            source.sendSuccess(() -> Component.literal("Exported diagnostics to " + outFile), true);
            return Command.SINGLE_SUCCESS;
        } catch (IOException e) {
            source.sendFailure(Component.literal("Failed to write diagnostics: " + e.getMessage()));
            return 0;
        }
    }
}
