package dev.otectus.mcaconversations.social.journal;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.policy.AudienceNames;
import dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy;
import dev.otectus.mcaconversations.social.CanonicalActorIds;
import dev.otectus.mcaconversations.social.ambition.AmbitionManager;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.correspondence.LetterKind;
import dev.otectus.mcaconversations.social.correspondence.LetterSenders;
import dev.otectus.mcaconversations.social.invitation.InvitationKind;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.invitation.PlayerQuietPreferences;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Bounded, zero-chunk-loading gameplay director that organically populates Social Journal
 * disclosures, non-punitive invitations, and route-delayed correspondence from real player
 * interactions while strictly honoring player quiet preferences, privacy masking, and config knobs.
 */
public final class OrganicSocialDirector {

    private static final int MAX_OPEN_ORGANIC_INVITES_PER_PLAYER = 3;
    private static final long MIN_ABSENCE_DAYS_FOR_RECONNECT = 4L;

    private OrganicSocialDirector() {
    }

    /**
     * Records strictly earned disclosures when a player completes a matching dialogue topic with
     * an eligible villager, and opportunistically issues an organic invitation for close friends.
     */
    public static void onSpokenExchange(Entity villager, ServerPlayer player, String question, String answer) {
        if (villager == null || player == null || player.getServer() == null || villager.level().isClientSide()) {
            return;
        }
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        UUID canonicalId = CanonicalActorIds.of(villager);
        String q = question == null ? "" : question.trim().toLowerCase(Locale.ROOT);
        String a = answer == null ? "" : answer.trim().toLowerCase(Locale.ROOT);
        String combined = q + ":" + a;

        Optional<String> interest = Optional.empty();
        Optional<String> ambition = Optional.empty();
        Optional<String> familyLink = Optional.empty();
        Optional<String> memoryKey = Optional.empty();
        Optional<String> milestoneKey = Optional.empty();

        // 1. Disclose interest ONLY when player asks about interests/food/hobbies/work
        if (combined.contains("interest") || combined.contains("hobby") || combined.contains("food")
                || combined.contains("work") || combined.contains("mastery")) {
            interest = deriveDisclosedInterest(villager);
        }
        // 2. Disclose ambition ONLY when player asks about dreams/future/hopes/life
        if (combined.contains("dream") || combined.contains("future") || combined.contains("hope")
                || combined.contains("ambition") || combined.contains("goals")) {
            ambition = AmbitionManager.getOrAssign(server, villager)
                    .map(rec -> "mcaconversations.ambition." + rec.kind().key());
        }
        // 3. Disclose family link ONLY when player asks about family/us/children/parents
        if (combined.contains("family") || combined.contains("parent") || combined.contains("child")
                || combined.contains("spouse") || combined.contains("us")) {
            familyLink = deriveSafeFamilyLink(level, villager, canonicalId, player);
        }
        // 4. Shared memory on memorable topic exchanges
        if (combined.contains("memories") || combined.contains("shared_history") || combined.contains("firstmet")) {
            memoryKey = Optional.of("mcaconversations.journal.memory.reminisced");
        } else if (combined.contains("story")) {
            memoryKey = Optional.of("mcaconversations.journal.memory.shared_story");
        }

        // 5. Relationship milestones (strictly earned from live authoritative MCA/relationship tier)
        var rel = RelationshipService.inspect(server, villager, player);
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        Optional<DisclosedNpcNote> existingNote = life.note(player.getUUID(), canonicalId);
        List<String> existingMilestones = existingNote.map(DisclosedNpcNote::milestoneKeys).orElse(List.of());
        if (McaCompat.isMarriedToPlayer(villager, player.getUUID())
                && !existingMilestones.contains("mcaconversations.journal.milestone.married")) {
            milestoneKey = Optional.of("mcaconversations.journal.milestone.married");
        } else if ((McaCompat.isEngagedWith(villager, player.getUUID()) || McaCompat.isPromisedTo(villager, player.getUUID()))
                && !existingMilestones.contains("mcaconversations.journal.milestone.engaged")) {
            milestoneKey = Optional.of("mcaconversations.journal.milestone.engaged");
        } else if (rel.activeRoles().contains("confidant")
                && !existingMilestones.contains("mcaconversations.journal.milestone.confidant")) {
            milestoneKey = Optional.of("mcaconversations.journal.milestone.confidant");
        } else if (rel.activeRoles().contains("close_friend")
                && !existingMilestones.contains("mcaconversations.journal.milestone.close_friend")) {
            milestoneKey = Optional.of("mcaconversations.journal.milestone.close_friend");
        } else if (rel.activeRoles().contains("friend")
                && !existingMilestones.contains("mcaconversations.journal.milestone.friend")) {
            milestoneKey = Optional.of("mcaconversations.journal.milestone.friend");
        }

        if (interest.isPresent() || ambition.isPresent() || familyLink.isPresent()
                || memoryKey.isPresent() || milestoneKey.isPresent()) {
            String rawName = McaCompat.getVillagerName(villager)
                    .filter(s -> !s.isBlank())
                    .orElseGet(() -> villager.getDisplayName().getString());
            String prof = McaCompat.getProfessionId(villager)
                    .map(p -> p.contains(":") ? p.substring(p.indexOf(':') + 1) : p)
                    .orElse("villager");
            SocialJournalService.recordDisclosure(
                    level, canonicalId, player, rawName, prof,
                    McaCompat.getHomeVillageName(villager),
                    interest, ambition, familyLink, memoryKey, milestoneKey);
        }

        // 6. Opportunistic organic invitation (bounded, opt-in, FRIEND+, respects quiet prefs & config)
        maybeIssueOrganicInvitation(server, level, villager, canonicalId, player, rel.activeRoles());
    }

    /** Records a thank-you milestone/letter opportunity after an accepted gift. */
    public static void onGiftAccepted(Entity villager, ServerPlayer player) {
        if (villager == null || player == null || player.getServer() == null) {
            return;
        }
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        UUID canonicalId = CanonicalActorIds.of(villager);
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        Optional<DisclosedNpcNote> existing = life.note(player.getUUID(), canonicalId);
        List<String> memories = existing.map(DisclosedNpcNote::sharedMemoryKeys).orElse(List.of());
        if (!memories.contains("mcaconversations.journal.memory.exchanged_gift")) {
            String rawName = McaCompat.getVillagerName(villager)
                    .filter(s -> !s.isBlank())
                    .orElseGet(() -> villager.getDisplayName().getString());
            String prof = McaCompat.getProfessionId(villager)
                    .map(p -> p.contains(":") ? p.substring(p.indexOf(':') + 1) : p)
                    .orElse("villager");
            SocialJournalService.recordDisclosure(
                    level, canonicalId, player, rawName, prof,
                    McaCompat.getHomeVillageName(villager),
                    Optional.empty(), Optional.empty(), Optional.empty(),
                    Optional.of("mcaconversations.journal.memory.exchanged_gift"),
                    Optional.empty());
        }
        // Send a warm thank-you letter once a friend has reached >= 50 hearts and offscreen social is on
        if (McaConversationsConfig.enableOffscreenSocialDevelopment()
                && McaCompat.getHearts(player, villager) >= 50
                && !hasRecentLetterFrom(life, player.getUUID(), canonicalId, LetterKind.THANK_YOU)) {
            PlayerQuietPreferences.Entry quiet = life.quietPreferences().get(player.getUUID());
            Optional<String> settlement = McaCompat.getHomeVillageName(villager);
            if (!quiet.isSuppressedFor(canonicalId, settlement, isNight(level))) {
                String rawName = McaCompat.getVillagerName(villager)
                        .filter(s -> !s.isBlank())
                        .orElseGet(() -> villager.getDisplayName().getString());
                CorrespondenceManager.composeAndQueue(
                        level, canonicalId, rawName, player.getUUID(),
                        LetterKind.THANK_YOU,
                        "mcaconversations.letter.subject.thank_you",
                        "mcaconversations.letter.body.thank_you",
                        Map.of(), settlement, Optional.of(villager.blockPosition()));
                SocialJournalService.markPlayerDirty(player.getUUID());
            }
        }
    }

    /**
     * Sends at most one gentle catch-up / family letter on login when a player has been away from
     * a known Friend/Spouse/Family contact for >= 4 in-game days, respecting caps & quiet settings.
     */
    public static void maybeSendReturnLetters(ServerPlayer player) {
        if (player == null || player.getServer() == null || !McaConversationsConfig.enableOffscreenSocialDevelopment()) {
            return;
        }
        MinecraftServer server = player.getServer();
        ServerLevel level = player.serverLevel();
        long today = WorldClock.gameDay(server);
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        UUID playerId = player.getUUID();
        if (life.lettersSentToPlayerOnDay(playerId, today) >= Math.max(0, McaConversationsConfig.correspondenceDailyCap())) {
            return;
        }
        PlayerQuietPreferences.Entry quiet = life.quietPreferences().get(playerId);
        if (quiet.doNotDisturb()) {
            return;
        }
        boolean night = isNight(level);
        for (DisclosedNpcNote note : life.journalForPlayer(playerId).values()) {
            if (note.deceased()) {
                continue;
            }
            String rel = note.relationshipLabelKey();
            boolean closeBond = "spouse".equals(rel) || "engaged".equals(rel) || "promised".equals(rel)
                    || "family_member".equals(rel) || "friend".equals(rel)
                    || "close_friend".equals(rel) || "confidant".equals(rel);
            if (!closeBond) {
                continue;
            }
            long lastContact = Math.max(note.lastSpokenDay(), note.firstMetDay());
            if (lastContact < 0L || (today - lastContact) < MIN_ABSENCE_DAYS_FOR_RECONNECT) {
                continue;
            }
            if (quiet.isSuppressedFor(note.villagerId(), note.lastKnownSettlement(), night)) {
                continue;
            }
            LetterKind kind = ("spouse".equals(rel) || "family_member".equals(rel))
                    ? LetterKind.FAMILY_UPDATE : LetterKind.RECONNECT_REQUEST;
            if (hasRecentLetterFrom(life, playerId, note.villagerId(), kind)) {
                continue;
            }
            String subjectKey = kind == LetterKind.FAMILY_UPDATE
                    ? "mcaconversations.letter.subject.family_update"
                    : "mcaconversations.letter.subject.reconnect_request";
            String bodyKey = kind == LetterKind.FAMILY_UPDATE
                    ? "mcaconversations.letter.body.family_update"
                    : "mcaconversations.letter.body.reconnect_request";
            Optional<?> queued = CorrespondenceManager.composeAndQueue(
                    level, note.villagerId(), note.displayName(), playerId,
                    kind, subjectKey, bodyKey, Map.of(), note.lastKnownSettlement(), Optional.empty());
            if (queued.isPresent()) {
                SocialJournalService.markPlayerDirty(playerId);
                return;
            }
        }
    }

    /** Sends a condolence note from a surviving friend in the same settlement when a known contact dies. */
    public static void onKnownContactDied(MinecraftServer server, ServerLevel level, UUID deceasedId, Optional<String> settlementName) {
        if (server == null || level == null || deceasedId == null
                || !McaConversationsConfig.enableOffscreenSocialDevelopment()) {
            return;
        }
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID playerId = player.getUUID();
            Optional<DisclosedNpcNote> deadNote = life.note(playerId, deceasedId);
            if (deadNote.isEmpty()) {
                continue;
            }
            PlayerQuietPreferences.Entry quiet = life.quietPreferences().get(playerId);
            if (quiet.doNotDisturb()) {
                continue;
            }
            for (DisclosedNpcNote friend : life.journalForPlayer(playerId).values()) {
                if (friend.deceased() || friend.villagerId().equals(deceasedId)) {
                    continue;
                }
                String rel = friend.relationshipLabelKey();
                if (!("friend".equals(rel) || "close_friend".equals(rel) || "confidant".equals(rel)
                        || "spouse".equals(rel) || "family_member".equals(rel))) {
                    continue;
                }
                if (hasRecentLetterFrom(life, playerId, friend.villagerId(), LetterKind.CONDOLENCES)) {
                    continue;
                }
                CorrespondenceManager.composeAndQueue(
                        level, friend.villagerId(), friend.displayName(), playerId,
                        LetterKind.CONDOLENCES,
                        "mcaconversations.letter.subject.condolences",
                        "mcaconversations.letter.body.condolences",
                        Map.of(), friend.lastKnownSettlement().or(() -> settlementName), Optional.empty());
                SocialJournalService.markPlayerDirty(playerId);
                break;
            }
        }
    }

    /** Issues an organic invitation respecting config, quiet prefs, and anti-spam cooldowns. */
    public static boolean maybeIssueOrganicInvitation(
            MinecraftServer server,
            ServerLevel level,
            Entity villager,
            UUID canonicalId,
            ServerPlayer player,
            Set<String> activeRoles) {
        if (!McaConversationsConfig.enableSharedActivities()) {
            return false;
        }
        double freqMult = McaConversationsConfig.invitationFrequencyMultiplier();
        if (Heartstead.active() && McaConversationsConfig.heartsteadActivitiesAndInvitations()) {
            freqMult *= McaConversationsConfig.heartsteadAutonomousFrequencyScale();
        }
        if (freqMult <= 0.0D) {
            return false;
        }
        boolean friendOrCloser = activeRoles.contains("friend")
                || activeRoles.contains("close_friend")
                || activeRoles.contains("confidant")
                || activeRoles.contains("romantic_partner")
                || activeRoles.contains("family_member")
                || McaCompat.getHearts(player, villager) >= 45;
        if (!friendOrCloser) {
            return false;
        }
        SocialLifeSavedData life = SocialLifeSavedData.get(server);
        UUID playerId = player.getUUID();
        long today = WorldClock.gameDay(server);
        PlayerQuietPreferences.Entry quiet = life.quietPreferences().get(playerId);
        Optional<String> settlement = McaCompat.getHomeVillageName(villager);
        if (quiet.isSuppressedFor(canonicalId, settlement, isNight(level))) {
            return false;
        }

        int openForPlayer = 0;
        for (InvitationRecord inv : life.allInvitations()) {
            if (inv.state().isOpen() && inv.participantIds().contains(playerId)) {
                openForPlayer++;
                if (canonicalId.equals(inv.issuerVillagerId())) {
                    return false; // Already has an open invite from this villager
                }
            }
        }
        if (openForPlayer >= MAX_OPEN_ORGANIC_INVITES_PER_PLAYER) {
            return false;
        }

        int maxPer14d = Math.max(1, (int) Math.round(2.0D * freqMult));
        if (life.invitationsSent14d(canonicalId, today) >= maxPer14d) {
            return false;
        }
        if (!CorrespondencePolicy.contact(server, canonicalId, playerId).allowed()) {
            return false;
        }

        // Deterministic gentle cadence (~25% scaled by invitationFrequencyMultiplier)
        long seed = canonicalId.getMostSignificantBits() ^ playerId.getLeastSignificantBits() ^ (today * 31L);
        int roll = (int) Math.floorMod(seed, 100);
        int threshold = (int) Math.min(85, Math.max(5, Math.round(25.0D * freqMult)));
        if (roll >= threshold) {
            return false;
        }

        InvitationKind kind = chooseInvitationKind(villager, activeRoles);
        ResourceLocation activityId = ResourceLocation.tryBuild(McaConversations.MOD_ID, kind.key());
        long graceDays = Math.max(2L, McaConversationsConfig.personalGraceDays());
        Optional<BlockPos> meetingPos = McaCompat.getWorkplace(villager)
                .or(() -> McaCompat.getHomePos(villager))
                .or(() -> Optional.of(villager.blockPosition()));
        try {
            InvitationManager.issueById(
                    server, canonicalId, Set.of(playerId), kind, activityId,
                    meetingPos, settlement, Optional.empty(), Optional.empty(),
                    false, Optional.empty(), graceDays);
            SocialJournalService.markPlayerDirty(playerId);
            return true;
        } catch (IllegalStateException ignored) {
            return false;
        }
    }

    private static InvitationKind chooseInvitationKind(Entity villager, Set<String> roles) {
        if (roles.contains("romantic_partner")) {
            return InvitationKind.SUNSET_WATCH;
        }
        if (roles.contains("family_member")) {
            return InvitationKind.FAMILY_VISIT;
        }
        String prof = McaCompat.getProfessionId(villager)
                .map(p -> p.contains(":") ? p.substring(p.indexOf(':') + 1) : p)
                .orElse("")
                .toLowerCase(Locale.ROOT);
        return switch (prof) {
            case "fisherman" -> InvitationKind.FISHING_TRIP;
            case "armorer", "weaponsmith", "toolsmith", "mason", "fletcher" -> InvitationKind.WORKSHOP_TOUR;
            case "farmer", "butcher", "baker" -> InvitationKind.DINNER;
            case "merchant", "cartographer" -> InvitationKind.MERCHANT_MEETING;
            default -> InvitationKind.TAVERN_EVENING;
        };
    }

    private static Optional<String> deriveDisclosedInterest(Entity villager) {
        String prof = McaCompat.getProfessionId(villager)
                .map(p -> p.contains(":") ? p.substring(p.indexOf(':') + 1) : p)
                .orElse("")
                .toLowerCase(Locale.ROOT);
        return switch (prof) {
            case "farmer" -> Optional.of("mcaconversations.journal.interest.gardening");
            case "librarian", "scribe" -> Optional.of("mcaconversations.journal.interest.reading");
            case "armorer", "weaponsmith", "toolsmith" -> Optional.of("mcaconversations.journal.interest.smithing");
            case "fisherman" -> Optional.of("mcaconversations.journal.interest.fishing");
            case "cleric" -> Optional.of("mcaconversations.journal.interest.herbalism");
            case "guard", "archer", "knight" -> Optional.of("mcaconversations.journal.interest.sparring");
            case "butcher", "baker", "delightchef", "delightcook" -> Optional.of("mcaconversations.journal.interest.cooking");
            case "mason", "carpenter" -> Optional.of("mcaconversations.journal.interest.woodcraft");
            case "cartographer", "adventurer" -> Optional.of("mcaconversations.journal.interest.travel");
            default -> McaCompat.getPersonality(villager)
                    .map(p -> "mcaconversations.journal.interest.stories");
        };
    }

    private static Optional<String> deriveSafeFamilyLink(
            ServerLevel level, Entity villager, UUID canonicalId, ServerPlayer player) {
        Optional<UUID> partner = McaCompat.getPartnerUuid(villager);
        if (partner.isPresent() && !partner.get().equals(player.getUUID())) {
            String raw = McaCompat.getSpouseName(villager)
                    .or(() -> McaCompat.familyTreeName(level, partner.get()))
                    .orElse("");
            if (!raw.isBlank()) {
                String safe = AudienceNames.forViewer(player, raw).orElse(LetterSenders.NEUTRAL_KEY);
                if (!LetterSenders.NEUTRAL_KEY.equals(safe)) {
                    return Optional.of("spouse:" + safe);
                }
            }
        }
        for (UUID childId : McaCompat.getChildren(level, canonicalId)) {
            if (!childId.equals(player.getUUID())) {
                String raw = McaCompat.familyTreeName(level, childId).orElse("");
                if (!raw.isBlank()) {
                    String safe = AudienceNames.forViewer(player, raw).orElse(LetterSenders.NEUTRAL_KEY);
                    if (!LetterSenders.NEUTRAL_KEY.equals(safe)) {
                        return Optional.of("child:" + safe);
                    }
                }
            }
        }
        for (UUID parentId : McaCompat.getParents(level, canonicalId)) {
            if (!parentId.equals(player.getUUID())) {
                String raw = McaCompat.familyTreeName(level, parentId).orElse("");
                if (!raw.isBlank()) {
                    String safe = AudienceNames.forViewer(player, raw).orElse(LetterSenders.NEUTRAL_KEY);
                    if (!LetterSenders.NEUTRAL_KEY.equals(safe)) {
                        return Optional.of("parent:" + safe);
                    }
                }
            }
        }
        return Optional.empty();
    }

    private static boolean hasRecentLetterFrom(
            SocialLifeSavedData life, UUID playerId, UUID senderId, LetterKind kind) {
        for (var l : life.lettersForPlayer(playerId)) {
            if (senderId.equals(l.senderVillagerId()) && l.kind() == kind && !l.read()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isNight(ServerLevel level) {
        long timeOfDay = Math.floorMod(level.getDayTime(), 24_000L);
        return timeOfDay >= 13_000L && timeOfDay < 23_000L;
    }
}
