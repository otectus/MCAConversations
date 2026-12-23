package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.conversation.ConversationHandle;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.social.CanonicalActorIds;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.chronicle.ReturnSummaryService;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import dev.otectus.mcaconversations.social.standing.GuarantorVouchInteraction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Protocol 7 packet 17: bounded player social-action C2S request validated strictly server-side
 * against player ownership and live state.
 */
public record SocialJournalActionC2SPacket(
        Action action,
        Optional<UUID> targetId,
        String argument) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SocialJournalActionC2SPacket> TYPE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(
                    McaConversations.MOD_ID, "social_journal_action"));

    public static final StreamCodec<FriendlyByteBuf, SocialJournalActionC2SPacket> STREAM_CODEC =
            StreamCodec.of(SocialJournalActionC2SPacket::encode, SocialJournalActionC2SPacket::decode);

    public static final int MAX_ARGUMENT_LENGTH = 128;
    public static final int MAX_OBLIGATION_KEY_LENGTH = 64;
    public static final long SYNC_IDENTICAL_MIN_TICKS = 10L;
    public static final long SYNC_BURST_WINDOW_TICKS = 20L;
    public static final int SYNC_BURST_MAX = 6;
    public static final long VOUCH_MIN_INTERVAL_TICKS = 20L;
    public static final double VOUCH_MAX_DISTANCE_SQ = 100.0D;
    private static final int MAX_TRACKED_PLAYERS = 512;

    private static final Object RATE_LOCK = new Object();

    private static final Map<UUID, SyncRateState> SYNC_RATE_STATE =
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, SyncRateState> eldest) {
                    return size() > MAX_TRACKED_PLAYERS;
                }
            };

    private static final Map<UUID, Long> LAST_VOUCH_TICK =
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Long> eldest) {
                    return size() > MAX_TRACKED_PLAYERS;
                }
            };

    private static final class SyncRateState {
        String lastSignature;
        long lastTick;
        long windowStartTick;
        int windowCount;

        SyncRateState(String lastSignature, long lastTick, long windowStartTick, int windowCount) {
            this.lastSignature = lastSignature;
            this.lastTick = lastTick;
            this.windowStartTick = windowStartTick;
            this.windowCount = windowCount;
        }
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (RATE_LOCK) {
            SYNC_RATE_STATE.remove(playerId);
            LAST_VOUCH_TICK.remove(playerId);
        }
    }

    public static void reset() {
        synchronized (RATE_LOCK) {
            SYNC_RATE_STATE.clear();
            LAST_VOUCH_TICK.clear();
        }
    }

    /**
     * Per-player rate limiter for {@link Action#REQUEST_SYNC}: throttles identical page/query
     * signatures within {@value #SYNC_IDENTICAL_MIN_TICKS} ticks and caps total sync bursts across
     * changing filters/pages to {@value #SYNC_BURST_MAX} per {@value #SYNC_BURST_WINDOW_TICKS} ticks.
     */
    public static boolean allowSyncRequest(UUID playerId, SyncRequest req, long nowTick) {
        if (playerId == null || req == null) {
            return false;
        }
        String sig = req.notesPage() + "|" + req.invitesPage() + "|" + req.lettersPage()
                + "|" + req.filterMode() + "|" + req.sortMode() + "|" + req.searchQuery();
        synchronized (RATE_LOCK) {
            SyncRateState state = SYNC_RATE_STATE.get(playerId);
            if (state == null) {
                SYNC_RATE_STATE.put(playerId, new SyncRateState(sig, nowTick, nowTick, 1));
                return true;
            }
            if (sig.equals(state.lastSignature)
                    && nowTick >= state.lastTick
                    && (nowTick - state.lastTick) < SYNC_IDENTICAL_MIN_TICKS) {
                return false;
            }
            if (nowTick < state.windowStartTick
                    || (nowTick - state.windowStartTick) >= SYNC_BURST_WINDOW_TICKS) {
                state.windowStartTick = nowTick;
                state.windowCount = 0;
            }
            if (state.windowCount >= SYNC_BURST_MAX) {
                return false;
            }
            state.lastSignature = sig;
            state.lastTick = nowTick;
            state.windowCount++;
            return true;
        }
    }

    /** Per-player rate limiter for {@link Action#GUARANTOR_VOUCH_REQUEST}. */
    public static boolean allowVouchRequest(UUID playerId, long nowTick) {
        if (playerId == null) {
            return false;
        }
        synchronized (RATE_LOCK) {
            Long last = LAST_VOUCH_TICK.get(playerId);
            if (last != null && nowTick >= last && (nowTick - last) < VOUCH_MIN_INTERVAL_TICKS) {
                return false;
            }
            LAST_VOUCH_TICK.put(playerId, nowTick);
            return true;
        }
    }

    /** Validates and normalizes a client-supplied guarantor vouch obligation key. */
    public static Optional<String> sanitizeObligationKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.of("general_vouch");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_OBLIGATION_KEY_LENGTH) {
            return Optional.empty();
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '.' || c == ':' || c == '-';
            if (!ok) {
                return Optional.empty();
            }
        }
        return Optional.of(trimmed);
    }

    private static boolean isAuthorizedVouchTarget(ServerPlayer sender, UUID npcId) {
        if (sender == null || npcId == null || !sender.isAlive() || sender.isRemoved()) {
            return false;
        }
        ServerLevel level = sender.serverLevel();
        if (level == null) {
            return false;
        }
        Entity direct = level.getEntity(npcId);
        if (direct != null && direct.isAlive() && !direct.isRemoved()
                && sender.distanceToSqr(direct) <= VOUCH_MAX_DISTANCE_SQ) {
            return true;
        }
        Optional<ConversationHandle> active = ConversationPresence.ofPlayer(sender.getUUID());
        if (active.isPresent()) {
            Entity partner = level.getEntity(active.get().villagerId());
            if (partner != null && partner.isAlive() && !partner.isRemoved()) {
                if (npcId.equals(active.get().villagerId()) || npcId.equals(CanonicalActorIds.of(partner))) {
                    return true;
                }
                if (MobCompatBridge.isLoaded()) {
                    Entity nativeActor = MobCompatBridge.resolveNativeActor(partner);
                    if (nativeActor != null && npcId.equals(nativeActor.getUUID())) {
                        return true;
                    }
                }
            }
        }
        if (MobCompatBridge.isLoaded()) {
            for (Entity nearby : level.getEntities(sender, sender.getBoundingBox().inflate(10.0D),
                    e -> e != null && e.isAlive() && !e.isRemoved())) {
                if (sender.distanceToSqr(nearby) <= VOUCH_MAX_DISTANCE_SQ
                        && npcId.equals(CanonicalActorIds.of(nearby))) {
                    return true;
                }
            }
        }
        return false;
    }

    public enum Action {
        REQUEST_SYNC,
        INVITATION_ACCEPT,
        INVITATION_DECLINE,
        INVITATION_POSTPONE,
        LETTER_MARK_READ,
        LETTER_REPLY,
        ACTIVITY_STEP,
        ACTIVITY_CANCEL,
        INITIATIVE_RESPOND,
        LETTER_CLAIM_ATTACHMENT,
        LETTER_LATE_PIVOT,
        ACTIVITY_MICRO_CHOICE,
        QUIET_PREF_UPDATE,
        RETURN_SUMMARY_DISMISS,
        GUARANTOR_VOUCH_REQUEST
    }

    public SocialJournalActionC2SPacket {
        if (action == null) {
            throw new IllegalArgumentException("action required");
        }
        targetId = targetId == null ? Optional.empty() : targetId;
        argument = argument == null ? "" : (argument.length() <= MAX_ARGUMENT_LENGTH ? argument : argument.substring(0, MAX_ARGUMENT_LENGTH));
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    private static void encode(FriendlyByteBuf buf, SocialJournalActionC2SPacket m) {
        buf.writeEnum(m.action());
        buf.writeBoolean(m.targetId().isPresent());
        m.targetId().ifPresent(buf::writeUUID);
        buf.writeUtf(m.argument(), MAX_ARGUMENT_LENGTH);
    }

    private static SocialJournalActionC2SPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        Optional<UUID> id = buf.readBoolean() ? Optional.of(buf.readUUID()) : Optional.empty();
        String arg = buf.readUtf(MAX_ARGUMENT_LENGTH);
        return new SocialJournalActionC2SPacket(action, id, arg);
    }

    /** Executes C2S action strictly server-side. Invocable directly in security unit tests. */
    public static boolean executeServer(ServerPlayer sender, SocialJournalActionC2SPacket message) {
        if (sender == null || message == null || sender.getServer() == null) {
            return false;
        }
        return switch (message.action()) {
            case REQUEST_SYNC -> {
                SyncRequest req = parseSyncRequest(message.argument());
                long nowTick = dev.otectus.mcaconversations.util.WorldClock.gameTime(sender.getServer());
                if (!allowSyncRequest(sender.getUUID(), req, nowTick)) {
                    yield false;
                }
                SocialJournalService.reconcilePlayerJournalIfNeeded(sender);
                SocialJournalService.sendSyncTo(
                        sender, req.requestId(), req.notesPage(), req.invitesPage(), req.lettersPage(),
                        req.searchQuery(), req.filterMode(), req.sortMode());
                yield true;
            }
            case INVITATION_ACCEPT -> message.targetId().map(id -> {
                boolean ok = InvitationManager.respond(sender, id, InvitationState.ACCEPTED);
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case INVITATION_DECLINE -> message.targetId().map(id -> {
                var existing = SocialLifeSavedData.get(sender.getServer()).invitation(id);
                boolean cancel = "cancel".equalsIgnoreCase(message.argument().trim())
                        || existing.map(inv -> inv.state() == InvitationState.ACCEPTED).orElse(false);
                boolean ok = InvitationManager.respond(sender, id,
                        cancel ? InvitationState.CANCELLED : InvitationState.DECLINED);
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case INVITATION_POSTPONE -> message.targetId().map(id -> {
                boolean ok = InvitationManager.respond(sender, id, InvitationState.POSTPONED);
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case LETTER_MARK_READ -> message.targetId().map(id -> {
                boolean ok = CorrespondenceManager.markRead(sender, id);
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case LETTER_REPLY -> message.targetId().map(id -> {
                boolean ok = CorrespondenceManager.replyToLetter(sender, id, message.argument());
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case ACTIVITY_STEP -> message.targetId()
                    .flatMap(id -> SocialActivityOrchestrator.advanceStep(sender.serverLevel(), id, sender))
                    .isPresent();
            case ACTIVITY_CANCEL -> message.targetId()
                    .map(id -> SocialActivityOrchestrator.cancelSession(sender.getServer(), id, sender.getUUID()))
                    .orElse(false);
            case INITIATIVE_RESPOND -> message.targetId().map(villagerId -> {
                SocialInitiativeEngine.PlayerDecision choice;
                try {
                    choice = SocialInitiativeEngine.PlayerDecision.valueOf(
                            message.argument().trim().toUpperCase(java.util.Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    return false;
                }
                return SocialInitiativeEngine.consumePendingOfferAndRecordDecision(
                        villagerId,
                        sender.getUUID(),
                        choice,
                        dev.otectus.mcaconversations.util.WorldClock.gameTime(sender.getServer()),
                        dev.otectus.mcaconversations.util.WorldClock.gameDay(sender.getServer()));
            }).orElse(false);
            case LETTER_CLAIM_ATTACHMENT -> message.targetId().map(id -> {
                boolean ok = CorrespondenceManager.claimAttachments(sender, id, message.argument()).isPresent();
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case LETTER_LATE_PIVOT -> message.targetId().map(id -> {
                var life = SocialLifeSavedData.get(sender.getServer());
                var rels = RelationshipSavedData.get(sender.getServer());
                boolean ok = CorrespondenceManager.respondToLateLetterPure(
                        life, rels, sender.getUUID(), id, message.argument(),
                        SocialClockGovernor.businessDay(sender.getServer()),
                        dev.otectus.mcaconversations.util.WorldClock.gameTime(sender.getServer()),
                        dev.otectus.mcaconversations.compat.policy.CorrespondencePolicy.gate(sender.getServer()));
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case ACTIVITY_MICRO_CHOICE -> message.targetId().map(sessionId -> {
                boolean ok = SocialActivityOrchestrator.selectMicroChoice(
                        sender.serverLevel(), sessionId, sender, message.argument()).isPresent();
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case QUIET_PREF_UPDATE -> {
                var life = SocialLifeSavedData.get(sender.getServer());
                String arg = message.argument().trim().toLowerCase(java.util.Locale.ROOT);
                if ("toggle_dnd".equals(arg)) {
                    var cur = life.quietPreferences().get(sender.getUUID());
                    life.setQuietPreferences(sender.getUUID(), life.quietPreferences().setDoNotDisturb(sender.getUUID(), !cur.doNotDisturb()));
                    SocialJournalService.sendSyncTo(sender);
                    yield true;
                }
                if ("toggle_quiet_hours".equals(arg)) {
                    var cur = life.quietPreferences().get(sender.getUUID());
                    life.setQuietPreferences(sender.getUUID(), life.quietPreferences().setQuietHoursOnly(sender.getUUID(), !cur.quietHoursOnly()));
                    SocialJournalService.sendSyncTo(sender);
                    yield true;
                }
                yield false;
            }
            case RETURN_SUMMARY_DISMISS -> {
                var life = SocialLifeSavedData.get(sender.getServer());
                boolean ok = ReturnSummaryService.dismissCard(life, sender.getUUID(), message.argument());
                if (ok) SocialJournalService.sendSyncTo(sender);
                yield ok;
            }
            case GUARANTOR_VOUCH_REQUEST -> message.targetId().map(npcId -> {
                Optional<String> obligationOpt = sanitizeObligationKey(message.argument());
                if (obligationOpt.isEmpty()) {
                    return false;
                }
                long nowTick = dev.otectus.mcaconversations.util.WorldClock.gameTime(sender.getServer());
                if (!allowVouchRequest(sender.getUUID(), nowTick)) {
                    return false;
                }
                if (!isAuthorizedVouchTarget(sender, npcId)) {
                    return false;
                }
                String obligationKey = obligationOpt.get();
                var life = SocialLifeSavedData.get(sender.getServer());
                if (life.markActionProcessedOrDuplicate(sender.getUUID(), "vouch:" + npcId + ":" + obligationKey)) {
                    return false;
                }
                var res = GuarantorVouchInteraction.requestGuarantorVouch(
                        RelationshipSavedData.get(sender.getServer()),
                        npcId,
                        sender.getUUID(),
                        obligationKey,
                        SocialClockGovernor.businessDay(sender.getServer()));
                if (res.approved()) SocialJournalService.sendSyncTo(sender);
                return res.approved();
            }).orElse(false);
        };
    }

    public record SyncRequest(
            long requestId,
            int notesPage,
            int invitesPage,
            int lettersPage,
            String searchQuery,
            int filterMode,
            int sortMode) {

        /** Backwards-compatible 4-arg constructor. */
        public SyncRequest(long requestId, int notesPage, int invitesPage, int lettersPage) {
            this(requestId, notesPage, invitesPage, lettersPage, "", 0, 0);
        }

        public SyncRequest {
            searchQuery = sanitizeQuery(searchQuery);
            filterMode = Math.max(0, Math.min(3, filterMode));
            sortMode = Math.max(0, Math.min(2, sortMode));
        }
    }

    public static String formatSyncArgument(long requestId, int notesPage, int invitesPage, int lettersPage) {
        return formatSyncArgument(requestId, notesPage, invitesPage, lettersPage, "", 0, 0);
    }

    public static String formatSyncArgument(
            long requestId, int notesPage, int invitesPage, int lettersPage,
            String searchQuery, int filterMode, int sortMode) {
        StringBuilder sb = new StringBuilder();
        sb.append("req=").append(Math.max(0L, requestId))
                .append("&notes=").append(Math.max(0, notesPage))
                .append("&invites=").append(Math.max(0, invitesPage))
                .append("&letters=").append(Math.max(0, lettersPage));
        int safeFilter = Math.max(0, Math.min(3, filterMode));
        int safeSort = Math.max(0, Math.min(2, sortMode));
        String safeQuery = sanitizeQuery(searchQuery);
        if (safeFilter != 0) {
            sb.append("&f=").append(safeFilter);
        }
        if (safeSort != 0) {
            sb.append("&s=").append(safeSort);
        }
        if (!safeQuery.isEmpty()) {
            sb.append("&q=").append(safeQuery);
        }
        return sb.toString();
    }

    private static String sanitizeQuery(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String cleaned = raw.replace('&', ' ').replace('=', ' ').trim();
        return cleaned.length() <= 40 ? cleaned : cleaned.substring(0, 40);
    }

    public static SyncRequest parseSyncRequest(String arg) {
        if (arg == null || arg.isBlank()) {
            return new SyncRequest(0L, 0, 0, 0, "", 0, 0);
        }
        String trimmed = arg.trim();
        if (trimmed.contains("=") && (trimmed.contains("&")
                || trimmed.startsWith("req=") || trimmed.startsWith("notes=")
                || trimmed.startsWith("invites=") || trimmed.startsWith("letters=")
                || trimmed.startsWith("q=") || trimmed.startsWith("f=") || trimmed.startsWith("s="))) {
            long reqId = 0L;
            int notes = 0;
            int invites = 0;
            int letters = 0;
            String query = "";
            int filter = 0;
            int sort = 0;
            for (String part : trimmed.split("&")) {
                int eq = part.indexOf('=');
                if (eq <= 0) {
                    continue;
                }
                String k = part.substring(0, eq).trim();
                String v = part.substring(eq + 1).trim();
                try {
                    switch (k) {
                        case "req" -> reqId = Math.max(0L, Long.parseLong(v));
                        case "notes", "page" -> notes = Math.max(0, Integer.parseInt(v));
                        case "invites" -> invites = Math.max(0, Integer.parseInt(v));
                        case "letters" -> letters = Math.max(0, Integer.parseInt(v));
                        case "f" -> filter = Math.max(0, Math.min(3, Integer.parseInt(v)));
                        case "s" -> sort = Math.max(0, Math.min(2, Integer.parseInt(v)));
                        case "q" -> query = sanitizeQuery(v);
                        default -> { }
                    }
                } catch (NumberFormatException ignored) {
                }
            }
            return new SyncRequest(reqId, notes, invites, letters, query, filter, sort);
        }
        return new SyncRequest(0L, parseRequestedPage(trimmed), 0, 0, "", 0, 0);
    }

    private static int parseRequestedPage(String arg) {
        if (arg == null || arg.isBlank()) {
            return 0;
        }
        String trimmed = arg.trim();
        if (trimmed.startsWith("page=")) {
            trimmed = trimmed.substring("page=".length()).trim();
        }
        try {
            return Math.max(0, Integer.parseInt(trimmed));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
