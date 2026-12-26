package dev.otectus.mcaconversations.social.invitation;

import dev.otectus.mcaconversations.api.v1.model.InvitationView;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Persistent invitation or commitment record separating flexible casual outings from explicit
 * strict commitments.
 */
public record InvitationRecord(
        UUID invitationId,
        UUID issuerVillagerId,
        Set<UUID> participantIds,
        InvitationKind kind,
        InvitationState state,
        ResourceLocation topicOrActivityId,
        Optional<BlockPos> proposedLocation,
        Optional<String> settlementName,
        long issuedGameDay,
        Optional<Long> windowStartTick,
        Optional<Long> windowEndTick,
        boolean strictCommitment,
        Optional<String> noteKey,
        long expiryDay) {

    public InvitationRecord {
        participantIds = participantIds == null ? Set.of() : Set.copyOf(participantIds);
        proposedLocation = proposedLocation == null ? Optional.empty() : proposedLocation;
        settlementName = settlementName == null ? Optional.empty() : settlementName;
        windowStartTick = windowStartTick == null ? Optional.empty() : windowStartTick;
        windowEndTick = windowEndTick == null ? Optional.empty() : windowEndTick;
        noteKey = noteKey == null ? Optional.empty() : noteKey;
    }

    public InvitationView toApiView() {
        return new InvitationView(
                invitationId,
                issuerVillagerId,
                participantIds,
                kind.key(),
                state.name().toLowerCase(java.util.Locale.ROOT),
                topicOrActivityId,
                proposedLocation,
                settlementName,
                issuedGameDay,
                windowStartTick,
                windowEndTick,
                strictCommitment,
                noteKey);
    }

    public InvitationRecord withState(InvitationState nextState) {
        return new InvitationRecord(invitationId, issuerVillagerId, participantIds, kind, nextState,
                topicOrActivityId, proposedLocation, settlementName, issuedGameDay,
                windowStartTick, windowEndTick, strictCommitment, noteKey, expiryDay);
    }

    public InvitationRecord postponed(long extraDays, long extraTicks) {
        long safeExtraDays = Math.max(0L, extraDays);
        long safeExtraTicks = Math.max(0L, extraTicks);
        long nextExpiry = expiryDay > Long.MAX_VALUE - safeExtraDays ? Long.MAX_VALUE : expiryDay + safeExtraDays;
        return new InvitationRecord(
                invitationId,
                issuerVillagerId,
                participantIds,
                kind,
                InvitationState.POSTPONED,
                topicOrActivityId,
                proposedLocation,
                settlementName,
                issuedGameDay,
                windowStartTick,
                windowEndTick.map(end -> end > Long.MAX_VALUE - safeExtraTicks ? Long.MAX_VALUE : end + safeExtraTicks),
                strictCommitment,
                noteKey,
                nextExpiry);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", invitationId);
        tag.putUUID("issuer", issuerVillagerId);
        ListTag parts = new ListTag();
        TreeSet<String> sorted = new TreeSet<>();
        participantIds.forEach(u -> sorted.add(u.toString()));
        sorted.forEach(s -> parts.add(StringTag.valueOf(s)));
        tag.put("participants", parts);
        tag.putString("kind", kind.key());
        tag.putString("state", state.name());
        tag.putString("activity", topicOrActivityId.toString());
        proposedLocation.ifPresent(p -> tag.putLong("pos", p.asLong()));
        settlementName.ifPresent(s -> tag.putString("settlement", s));
        tag.putLong("issued", issuedGameDay);
        windowStartTick.ifPresent(t -> tag.putLong("w_start", t));
        windowEndTick.ifPresent(t -> tag.putLong("w_end", t));
        tag.putBoolean("strict", strictCommitment);
        noteKey.ifPresent(n -> tag.putString("note", n));
        tag.putLong("expiry", expiryDay);
        return tag;
    }

    public static InvitationRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("id") || !tag.hasUUID("issuer")) {
            return null;
        }
        InvitationKind kind = InvitationKind.byKey(tag.getString("kind")).orElse(InvitationKind.DINNER);
        InvitationState state;
        try {
            state = InvitationState.valueOf(tag.getString("state"));
        } catch (IllegalArgumentException ignored) {
            state = InvitationState.PENDING;
        }
        ResourceLocation act = ResourceLocation.tryParse(tag.getString("activity"));
        if (act == null) {
            act = ResourceLocation.tryBuild("mcaconversations", "social");
        }
        Set<UUID> parts = new LinkedHashSet<>();
        if (tag.contains("participants", Tag.TAG_LIST)) {
            ListTag list = tag.getList("participants", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                try {
                    parts.add(UUID.fromString(list.getString(i)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return new InvitationRecord(
                tag.getUUID("id"),
                tag.getUUID("issuer"),
                parts,
                kind,
                state,
                act,
                tag.contains("pos", Tag.TAG_LONG) ? Optional.of(BlockPos.of(tag.getLong("pos"))) : Optional.empty(),
                tag.contains("settlement", Tag.TAG_STRING) ? Optional.of(tag.getString("settlement")) : Optional.empty(),
                tag.getLong("issued"),
                tag.contains("w_start", Tag.TAG_LONG) ? Optional.of(tag.getLong("w_start")) : Optional.empty(),
                tag.contains("w_end", Tag.TAG_LONG) ? Optional.of(tag.getLong("w_end")) : Optional.empty(),
                tag.getBoolean("strict"),
                tag.contains("note", Tag.TAG_STRING) ? Optional.of(tag.getString("note")) : Optional.empty(),
                tag.getLong("expiry"));
    }
}
