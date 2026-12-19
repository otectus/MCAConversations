package dev.otectus.mcaconversations.social.journal;

import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.api.v1.model.SocialJournalSummaryView;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.OpenSocialJournalS2CPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.network.SocialRunecraftSyncS2CPacket;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.chronicle.PerspectiveVoiceRenderer;
import dev.otectus.mcaconversations.social.chronicle.ReturnSummaryService;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.correspondence.LetterRecord;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.invitation.InvitationRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipRole;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.social.standing.SixAudienceStandingResolver;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Restrained player social journal service recording strictly what villagers have actually shared
 * or disclosed. Never exposes hidden personality numbers, private secrets, or raw score meters.
 */
public final class SocialJournalService {

    private SocialJournalService() {
    }

    public static void recordDisclosure(
            ServerLevel level,
            UUID villagerId,
            ServerPlayer player,
            String displayName,
            String knownProfession,
            Optional<String> settlementName,
            Optional<String> disclosedInterest,
            Optional<String> disclosedAmbition,
            Optional<String> familyLink,
            Optional<String> sharedMemoryKey,
            Optional<String> milestoneKey) {
        if (level == null || level.getServer() == null || villagerId == null || player == null) {
            return;
        }
        long today = WorldClock.gameDay(level.getServer());
        SocialLifeSavedData data = SocialLifeSavedData.get(level.getServer());
        RelationshipView rel = RelationshipService.inspectById(level, villagerId, player.getUUID())
                .orElse(null);
        recordDisclosurePure(
                data,
                player.getUUID(),
                villagerId,
                displayName,
                knownProfession,
                settlementName,
                disclosedInterest,
                disclosedAmbition,
                familyLink,
                sharedMemoryKey,
                milestoneKey,
                describeRelationship(rel),
                today);
    }

    public static DisclosedNpcNote recordDisclosurePure(
            SocialLifeSavedData data,
            UUID playerId,
            UUID villagerId,
            String displayName,
            String knownProfession,
            Optional<String> settlementName,
            Optional<String> disclosedInterest,
            Optional<String> disclosedAmbition,
            Optional<String> familyLink,
            Optional<String> sharedMemoryKey,
            Optional<String> milestoneKey,
            String relationshipLabelKey,
            long today) {
        Optional<DisclosedNpcNote> existingOpt = data.note(playerId, villagerId);
        DisclosedNpcNote existing = existingOpt.orElse(null);

        String resolvedName = (displayName != null && !displayName.isBlank())
                ? displayName
                : (existing != null ? existing.displayName() : "Villager");
        String resolvedProf = (knownProfession != null && !knownProfession.isBlank())
                ? knownProfession
                : (existing != null ? existing.knownProfession() : "villager");
        Optional<String> resolvedSettlement = (settlementName != null && settlementName.isPresent())
                ? settlementName
                : (existing != null ? existing.lastKnownSettlement() : Optional.empty());

        Set<String> interests = existing == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(existing.disclosedInterests());
        if (disclosedInterest != null) {
            disclosedInterest.filter(s -> !s.isBlank()).ifPresent(interests::add);
        }

        Optional<String> resolvedAmbition = (disclosedAmbition != null && disclosedAmbition.isPresent())
                ? disclosedAmbition
                : (existing != null ? existing.disclosedAmbition() : Optional.empty());

        Set<String> family = existing == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(existing.knownFamilyLinks());
        if (familyLink != null) {
            familyLink.filter(s -> !s.isBlank()).ifPresent(family::add);
        }

        List<String> memories = existing == null
                ? new ArrayList<>() : new ArrayList<>(existing.sharedMemoryKeys());
        if (sharedMemoryKey != null && sharedMemoryKey.isPresent() && !sharedMemoryKey.get().isBlank()) {
            String key = sharedMemoryKey.get();
            if (!memories.contains(key)) {
                memories.add(key);
                while (memories.size() > DisclosedNpcNote.MAX_SHARED_MEMORY_KEYS) {
                    memories.remove(0);
                }
            }
        }

        List<String> milestones = existing == null
                ? new ArrayList<>() : new ArrayList<>(existing.milestoneKeys());
        if (milestoneKey != null && milestoneKey.isPresent() && !milestoneKey.get().isBlank()) {
            String key = milestoneKey.get();
            if (!milestones.contains(key)) {
                milestones.add(key);
                while (milestones.size() > DisclosedNpcNote.MAX_MILESTONE_KEYS) {
                    milestones.remove(0);
                }
            }
        }

        long firstMet = existing != null && existing.firstMetDay() > 0L ? existing.firstMetDay() : today;
        String safeRelLabel = relationshipLabelKey == null || relationshipLabelKey.isBlank()
                ? (existing != null ? existing.relationshipLabelKey() : "acquaintance")
                : relationshipLabelKey;

        DisclosedNpcNote next = new DisclosedNpcNote(
                villagerId,
                resolvedName,
                resolvedProf,
                resolvedSettlement,
                interests,
                resolvedAmbition,
                family,
                safeRelLabel,
                memories,
                milestones,
                firstMet,
                today,
                existing != null && existing.deceased());
        data.putNote(playerId, next, today);
        return next;
    }

    public static SocialJournalSummaryView summarize(ServerLevel level, UUID playerId) {
        if (level == null || level.getServer() == null || playerId == null) {
            return new SocialJournalSummaryView(playerId, 0, 0, 0, 0, 0, 0, 0, 0, 0L);
        }
        return summarizePure(SocialLifeSavedData.get(level.getServer()), playerId);
    }

    public static SocialJournalSummaryView summarizePure(SocialLifeSavedData data, UUID playerId) {
        if (data == null || playerId == null) {
            return new SocialJournalSummaryView(playerId, 0, 0, 0, 0, 0, 0, 0, 0, 0L);
        }
        var notes = data.journalForPlayer(playerId).values();
        int friends = 0;
        int family = 0;
        int professional = 0;
        int memories = 0;
        int milestones = 0;
        for (DisclosedNpcNote note : notes) {
            String lbl = note.relationshipLabelKey();
            if ("friend".equals(lbl) || "close_friend".equals(lbl) || "confidant".equals(lbl)) {
                friends++;
            }
            if ("family_member".equals(lbl) || !note.knownFamilyLinks().isEmpty()) {
                family++;
            }
            if ("business_associate".equals(lbl) || "mentor".equals(lbl) || "apprentice".equals(lbl)) {
                professional++;
            }
            memories += note.sharedMemoryKeys().size();
            milestones += note.milestoneKeys().size();
        }
        int pendingInvites = 0;
        for (InvitationRecord inv : data.allInvitations()) {
            if (inv.state().isOpen() && inv.participantIds().contains(playerId)) {
                pendingInvites++;
            }
        }
        int unreadLetters = 0;
        for (LetterRecord letter : data.lettersForPlayer(playerId)) {
            if (letter.delivered() && !letter.read()) {
                unreadLetters++;
            }
        }
        return new SocialJournalSummaryView(
                playerId,
                notes.size(),
                friends,
                family,
                professional,
                pendingInvites,
                unreadLetters,
                memories,
                milestones,
                data.lastJournalUpdateDay(playerId));
    }

    /** Translates internal dimensional/role state into human prose rather than numeric meters. */
    public static String describeRelationship(RelationshipView view) {
        if (view == null || view.activeRoles() == null) {
            return "stranger";
        }
        Set<String> roles = view.activeRoles();
        if (roles.contains(RelationshipRole.ROMANTIC_PARTNER.key())) return "romantic_partner";
        if (roles.contains(RelationshipRole.FAMILY_MEMBER.key())) return "family_member";
        if (roles.contains(RelationshipRole.CONFIDANT.key())) return "confidant";
        if (roles.contains(RelationshipRole.CLOSE_FRIEND.key())) return "close_friend";
        if (roles.contains(RelationshipRole.FRIEND.key())) return "friend";
        if (roles.contains(RelationshipRole.MENTOR.key())) return "mentor";
        if (roles.contains(RelationshipRole.APPRENTICE.key())) return "apprentice";
        if (roles.contains(RelationshipRole.BUSINESS_ASSOCIATE.key())) return "business_associate";
        if (roles.contains(RelationshipRole.NEIGHBOR.key())) return "neighbor";
        if (roles.contains(RelationshipRole.RIVAL.key())) return "rival";
        if (roles.contains(RelationshipRole.ADVERSARY.key())) return "adversary";
        if (roles.contains(RelationshipRole.ACQUAINTANCE.key())) return "acquaintance";
        return "stranger";
    }

    public static SocialJournalSyncS2CPacket buildSyncPacket(ServerLevel level, UUID playerId) {
        if (level == null || level.getServer() == null || playerId == null) {
            return new SocialJournalSyncS2CPacket(0, 0, 0, 0, 0, 0, 0L, List.of(), List.of(), List.of());
        }
        net.minecraft.server.MinecraftServer server = level.getServer();
        net.minecraft.server.level.ServerPlayer reader = server.getPlayerList().getPlayer(playerId);
        // Rechecked at every send: names and free text are masked for this reader, and an invitation
        // whose issuer may no longer contact this player is not shown (it stays stored).
        dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.GiverCache givers =
                new dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.GiverCache();
        return buildSyncPacketPure(SocialLifeSavedData.get(server), playerId,
                letter -> dev.otectus.mcaconversations.social.correspondence.LetterSenders.present(
                        server, reader, letter),
                invitation -> dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.contact(
                        server, invitation.issuerVillagerId(), playerId, givers).blocked()
                        ? java.util.Optional.empty()
                        // Free text: masked for this reader, blank when that cannot be done safely.
                        : java.util.Optional.of(dev.otectus.mcaconversations.compat.policy.AudienceNames
                                .forViewer(reader, invitation.settlementName().orElse("")).orElse("")));
    }

    public static SocialJournalSyncS2CPacket buildSyncPacketPure(SocialLifeSavedData data, UUID playerId) {
        return buildSyncPacketPure(data, playerId,
                letter -> new dev.otectus.mcaconversations.social.correspondence.LetterSenders.Presentation(true,
                        letter.senderName(), letter.subjectKey(), letter.bodyKey(),
                        letter.settlementName().orElse("")),
                invitation -> java.util.Optional.of(invitation.settlementName().orElse("")));
    }

    /**
     * As above, with each letter presented by {@code present} (masked for its reader) and each
     * invitation's settlement chosen by {@code invitationSettlement}: empty leaves the invitation out.
     */
    public static SocialJournalSyncS2CPacket buildSyncPacketPure(SocialLifeSavedData data, UUID playerId,
            java.util.function.Function<LetterRecord,
                    dev.otectus.mcaconversations.social.correspondence.LetterSenders.Presentation> present,
            java.util.function.Function<InvitationRecord, java.util.Optional<String>> invitationSettlement) {
        SocialJournalSummaryView summary = summarizePure(data, playerId);
        List<SocialJournalSyncS2CPacket.NoteEntry> noteEntries = new ArrayList<>();
        for (DisclosedNpcNote n : data.journalForPlayer(playerId).values()) {
            if (noteEntries.size() >= SocialJournalSyncS2CPacket.MAX_NOTES) {
                break;
            }
            noteEntries.add(new SocialJournalSyncS2CPacket.NoteEntry(
                    n.villagerId(),
                    n.displayName(),
                    n.knownProfession(),
                    n.lastKnownSettlement().orElse(""),
                    n.relationshipLabelKey(),
                    n.disclosedAmbition().orElse(""),
                    List.copyOf(n.disclosedInterests()),
                    List.copyOf(n.knownFamilyLinks()),
                    n.sharedMemoryKeys(),
                    n.milestoneKeys(),
                    n.firstMetDay(),
                    n.lastSpokenDay(),
                    n.deceased()));
        }
        List<SocialJournalSyncS2CPacket.InviteEntry> inviteEntries = new ArrayList<>();
        for (InvitationRecord inv : data.allInvitations()) {
            if (!inv.participantIds().contains(playerId)) {
                continue;
            }
            java.util.Optional<String> settlement = invitationSettlement.apply(inv);
            if (settlement.isEmpty()) {
                continue;
            }
            if (inviteEntries.size() >= SocialJournalSyncS2CPacket.MAX_INVITES) {
                break;
            }
            inviteEntries.add(new SocialJournalSyncS2CPacket.InviteEntry(
                    inv.invitationId(),
                    inv.issuerVillagerId(),
                    inv.kind().key(),
                    inv.state().name().toLowerCase(java.util.Locale.ROOT),
                    settlement.get(),
                    inv.issuedGameDay(),
                    inv.expiryDay(),
                    inv.strictCommitment(),
                    inv.noteKey().orElse("")));
        }
        List<SocialJournalSyncS2CPacket.LetterEntry> letterEntries = new ArrayList<>();
        for (LetterRecord letter : data.lettersForPlayer(playerId)) {
            if (!letter.delivered()) {
                continue;
            }
            if (letterEntries.size() >= SocialJournalSyncS2CPacket.MAX_LETTERS) {
                break;
            }
            dev.otectus.mcaconversations.social.correspondence.LetterSenders.Presentation shown = present.apply(letter);
            letterEntries.add(new SocialJournalSyncS2CPacket.LetterEntry(
                    letter.letterId(),
                    letter.senderVillagerId(),
                    shown.sender(),
                    letter.kind().key(),
                    shown.subject(),
                    shown.body(),
                    shown.settlement(),
                    letter.sentGameDay(),
                    letter.read(),
                    letter.playerReplyKey().orElse("")));
        }
        return new SocialJournalSyncS2CPacket(
                summary.knownIndividuals(),
                summary.friendsCount(),
                summary.familyCount(),
                summary.professionalContactsCount(),
                summary.pendingInvitationsCount(),
                summary.unreadLettersCount(),
                summary.lastUpdatedDay(),
                noteEntries,
                inviteEntries,
                letterEntries);
    }

    public static SocialRunecraftSyncS2CPacket buildRunecraftSyncPacket(ServerPlayer player) {
        if (player == null || player.getServer() == null) {
            return new SocialRunecraftSyncS2CPacket(List.of(), List.of(), false, false, List.of(), List.of());
        }
        var server = player.getServer();
        var life = SocialLifeSavedData.get(server);
        var memories = SocialMemorySavedData.get(server);
        var sites = SiteInstitutionSavedData.get(server);
        long businessDay = SocialClockGovernor.businessDay(server);

        var standingMap = SixAudienceStandingResolver.resolveAll(
                player.serverLevel(), player, Optional.empty(), null);
        List<SocialRunecraftSyncS2CPacket.StandingSummaryEntry> standing = new ArrayList<>();
        for (var view : standingMap.values()) {
            standing.add(new SocialRunecraftSyncS2CPacket.StandingSummaryEntry(
                    view.audience().key(),
                    view.standingBandKey(),
                    view.primaryReasonKey().orElse("")));
        }

        List<SocialRunecraftSyncS2CPacket.ReturnCardEntry> cards = new ArrayList<>();
        net.minecraft.server.MinecraftServer cardServer = player.getServer();
        for (var card : ReturnSummaryService.buildLetterCards(
                life, memories, sites, player.getUUID(),
                PerspectiveVoiceRenderer.Voice.SETTLEMENT_CHRONICLER, businessDay,
                letter -> {
                    if (!letter.delivered() && dev.otectus.mcaconversations.compat.policy.PersonaAccess.modern()) {
                        // Not yet through its delivery check, so not yet something to tell.
                        return java.util.Optional.empty();
                    }
                    var shown = dev.otectus.mcaconversations.social.correspondence.LetterSenders.present(
                            cardServer, player, letter);
                    // Server-rendered prose cannot carry the neutral key: leave such a card out.
                    return shown.senderVisible() && !dev.otectus.mcaconversations.social.correspondence
                            .LetterSenders.NEUTRAL_KEY.equals(shown.sender())
                            ? java.util.Optional.of(new ReturnSummaryService.LetterCardText(
                                    shown.sender(), shown.settlement(), shown.subject()))
                            : java.util.Optional.empty();
                })) {
            cards.add(new SocialRunecraftSyncS2CPacket.ReturnCardEntry(
                    card.cardId(), card.proseLine(), card.recordedDay()));
        }

        var quiet = life.quietPreferences().get(player.getUUID());
        List<String> choiceIds = SocialActivityOrchestrator.activeSessionForPlayer(player.getUUID())
                .map(s -> SocialActivityOrchestrator.availableMicroChoices(s.activityId())
                        .stream().map(c -> c.choiceId()).toList())
                .orElse(List.of());

        return new SocialRunecraftSyncS2CPacket(
                standing, cards, quiet.doNotDisturb(), quiet.quietHoursOnly(),
                List.copyOf(quiet.mutedSettlements()), choiceIds);
    }

    public static void sendSyncTo(ServerPlayer player) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        ConversationsNetwork.sendJournalSync(player, buildSyncPacket(player.serverLevel(), player.getUUID()));
        ConversationsNetwork.sendRunecraftSync(player, buildRunecraftSyncPacket(player));
    }

    public static void openJournalFor(ServerPlayer player, int tab) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        sendSyncTo(player);
        ConversationsNetwork.sendOpenJournal(player, new OpenSocialJournalS2CPacket(tab));
    }
}
