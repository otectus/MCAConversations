package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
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
import net.minecraft.server.level.ServerPlayer;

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
                SocialJournalService.reconcilePlayerJournalIfNeeded(sender);
                SocialJournalService.sendSyncTo(sender, parseRequestedPage(message.argument()));
                yield true;
            }
            case INVITATION_ACCEPT -> message.targetId().map(id -> {
                boolean ok = InvitationManager.respond(sender, id, InvitationState.ACCEPTED);
                if (ok) SocialJournalService.sendSyncTo(sender);
                return ok;
            }).orElse(false);
            case INVITATION_DECLINE -> message.targetId().map(id -> {
                boolean ok = InvitationManager.respond(sender, id, InvitationState.DECLINED);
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
                SocialInitiativeEngine.recordDecision(
                        villagerId,
                        sender.getUUID(),
                        choice,
                        dev.otectus.mcaconversations.util.WorldClock.gameTime(sender.getServer()),
                        dev.otectus.mcaconversations.util.WorldClock.gameDay(sender.getServer()));
                return true;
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
                var life = SocialLifeSavedData.get(sender.getServer());
                if (life.markActionProcessedOrDuplicate(sender.getUUID(), "vouch:" + npcId + ":" + message.argument())) {
                    return false;
                }
                var res = GuarantorVouchInteraction.requestGuarantorVouch(
                        RelationshipSavedData.get(sender.getServer()),
                        npcId,
                        sender.getUUID(),
                        message.argument().isBlank() ? "general_vouch" : message.argument(),
                        SocialClockGovernor.businessDay(sender.getServer()));
                if (res.approved()) SocialJournalService.sendSyncTo(sender);
                return res.approved();
            }).orElse(false);
        };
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
