package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import dev.otectus.mcaconversations.social.correspondence.CorrespondenceManager;
import dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine;
import dev.otectus.mcaconversations.social.invitation.InvitationManager;
import dev.otectus.mcaconversations.social.invitation.InvitationState;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Protocol 7 packet 17: bounded player social-action C2S request validated strictly server-side
 * against player ownership and live state.
 */
public record SocialJournalActionC2SPacket(
        Action action,
        Optional<UUID> targetId,
        String argument) {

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
        INITIATIVE_RESPOND
    }

    public SocialJournalActionC2SPacket {
        if (action == null) {
            throw new IllegalArgumentException("action required");
        }
        targetId = targetId == null ? Optional.empty() : targetId;
        argument = argument == null ? "" : (argument.length() <= MAX_ARGUMENT_LENGTH ? argument : argument.substring(0, MAX_ARGUMENT_LENGTH));
    }

    static void encode(SocialJournalActionC2SPacket m, FriendlyByteBuf buf) {
        buf.writeEnum(m.action());
        buf.writeBoolean(m.targetId().isPresent());
        m.targetId().ifPresent(buf::writeUUID);
        buf.writeUtf(m.argument(), MAX_ARGUMENT_LENGTH);
    }

    static SocialJournalActionC2SPacket decode(FriendlyByteBuf buf) {
        Action action = buf.readEnum(Action.class);
        Optional<UUID> id = buf.readBoolean() ? Optional.of(buf.readUUID()) : Optional.empty();
        String arg = buf.readUtf(MAX_ARGUMENT_LENGTH);
        return new SocialJournalActionC2SPacket(action, id, arg);
    }

    static void handle(SocialJournalActionC2SPacket message, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context ctx = supplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                executeServer(sender, message);
            }
        });
        ctx.setPacketHandled(true);
    }

    /** Executes C2S action strictly server-side. Invocable directly in security unit tests. */
    public static boolean executeServer(ServerPlayer sender, SocialJournalActionC2SPacket message) {
        if (sender == null || message == null || sender.getServer() == null) {
            return false;
        }
        return switch (message.action()) {
            case REQUEST_SYNC -> {
                SocialJournalService.sendSyncTo(sender);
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
        };
    }
}
