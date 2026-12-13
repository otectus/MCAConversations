package dev.otectus.mcaconversations.social.memory;

import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistent provenance-backed personal memory entry supporting three retention tiers and
 * consolidation.
 */
public record SocialMemoryRecord(
        UUID memoryId,
        UUID ownerVillagerId,
        Optional<UUID> otherParticipantId,
        Optional<ResourceLocation> dimension,
        Optional<BlockPos> location,
        long recordedGameDay,
        MemoryCategory category,
        MemoryTier tier,
        float emotionalSignificance,
        float relationshipRelevance,
        String provenance,
        ResourceLocation sourceMod,
        String topicOrTag,
        int recurrenceCount,
        boolean privateToParticipants,
        Optional<ResourceLocation> externalReference) {

    public SocialMemoryRecord {
        otherParticipantId = otherParticipantId == null ? Optional.empty() : otherParticipantId;
        dimension = dimension == null ? Optional.empty() : dimension;
        location = location == null ? Optional.empty() : location;
        emotionalSignificance = Math.max(0.0F, Math.min(1.0F, emotionalSignificance));
        relationshipRelevance = Math.max(0.0F, Math.min(1.0F, relationshipRelevance));
        provenance = provenance == null ? "" : provenance.trim();
        topicOrTag = topicOrTag == null ? "" : topicOrTag.trim().toLowerCase(Locale.ROOT);
        recurrenceCount = Math.max(1, recurrenceCount);
        externalReference = externalReference == null ? Optional.empty() : externalReference;
    }

    public MemoryView toApiView() {
        return new MemoryView(
                memoryId,
                ownerVillagerId,
                otherParticipantId,
                dimension,
                location,
                recordedGameDay,
                category,
                tier,
                emotionalSignificance,
                relationshipRelevance,
                provenance,
                sourceMod,
                topicOrTag,
                recurrenceCount,
                privateToParticipants,
                externalReference);
    }

    public boolean matchesDedupeKey(Optional<UUID> other, MemoryCategory cat, String tag) {
        return this.category == cat
                && this.otherParticipantId.equals(other == null ? Optional.empty() : other)
                && this.topicOrTag.equals(tag == null ? "" : tag.trim().toLowerCase(Locale.ROOT));
    }

    public SocialMemoryRecord consolidatedWith(long day, float nextSignificance, float nextRelevance) {
        int nextCount = recurrenceCount + 1;
        MemoryTier nextTier = tier;
        if (tier == MemoryTier.SHORT_TERM && (nextCount >= 3 || nextSignificance >= 0.50F)) {
            nextTier = MemoryTier.RECURRING;
        }
        return new SocialMemoryRecord(
                memoryId,
                ownerVillagerId,
                otherParticipantId,
                dimension,
                location,
                Math.max(recordedGameDay, day),
                category,
                nextTier,
                Math.max(emotionalSignificance, nextSignificance),
                Math.max(relationshipRelevance, nextRelevance),
                provenance,
                sourceMod,
                topicOrTag,
                nextCount,
                privateToParticipants,
                externalReference);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", memoryId);
        tag.putUUID("owner", ownerVillagerId);
        otherParticipantId.ifPresent(id -> tag.putUUID("other", id));
        dimension.ifPresent(dim -> tag.putString("dim", dim.toString()));
        location.ifPresent(pos -> tag.putLong("pos", pos.asLong()));
        tag.putLong("day", recordedGameDay);
        tag.putString("cat", category.name());
        tag.putString("tier", tier.name());
        tag.putFloat("emo_sig", emotionalSignificance);
        tag.putFloat("rel_rel", relationshipRelevance);
        tag.putString("prov", provenance);
        if (sourceMod != null) {
            tag.putString("src", sourceMod.toString());
        }
        if (!topicOrTag.isEmpty()) {
            tag.putString("topic", topicOrTag);
        }
        tag.putInt("rec", recurrenceCount);
        tag.putBoolean("priv", privateToParticipants);
        externalReference.ifPresent(ref -> tag.putString("ext", ref.toString()));
        return tag;
    }

    public static SocialMemoryRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("id") || !tag.hasUUID("owner")) {
            return null;
        }
        MemoryCategory cat;
        MemoryTier tier;
        try {
            cat = MemoryCategory.valueOf(tag.getString("cat"));
            tier = MemoryTier.valueOf(tag.getString("tier"));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
        ResourceLocation src = ResourceLocation.tryParse(tag.getString("src"));
        if (src == null) {
            return null;
        }
        Optional<UUID> other = tag.hasUUID("other") ? Optional.of(tag.getUUID("other")) : Optional.empty();
        Optional<ResourceLocation> dim = tag.contains("dim", Tag.TAG_STRING)
                ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("dim"))) : Optional.empty();
        Optional<BlockPos> pos = tag.contains("pos", Tag.TAG_LONG)
                ? Optional.of(BlockPos.of(tag.getLong("pos"))) : Optional.empty();
        Optional<ResourceLocation> ext = tag.contains("ext", Tag.TAG_STRING)
                ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("ext"))) : Optional.empty();
        return new SocialMemoryRecord(
                tag.getUUID("id"),
                tag.getUUID("owner"),
                other,
                dim,
                pos,
                tag.getLong("day"),
                cat,
                tier,
                tag.getFloat("emo_sig"),
                tag.getFloat("rel_rel"),
                tag.getString("prov"),
                src,
                tag.getString("topic"),
                tag.getInt("rec"),
                tag.getBoolean("priv"),
                ext);
    }
}
