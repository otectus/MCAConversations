package dev.otectus.mcaconversations.social.emotion;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;
import java.util.UUID;

/**
 * Verifiable cause explaining why an emotional state emerged. Random extreme states without
 * provenance are rejected.
 */
public record EmotionCause(
        ResourceLocation causeId,
        String category,
        long occurredGameTime,
        float initialIntensity,
        Optional<UUID> subjectId) {

    public EmotionCause {
        category = category == null ? "" : category;
        initialIntensity = Math.max(0.0F, Math.min(1.0F, initialIntensity));
        subjectId = subjectId == null ? Optional.empty() : subjectId;
    }

    public boolean isValid() {
        return causeId != null && !category.isBlank() && initialIntensity > 0.0F;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (causeId != null) {
            tag.putString("id", causeId.toString());
        }
        tag.putString("cat", category);
        tag.putLong("tick", occurredGameTime);
        tag.putFloat("intensity", initialIntensity);
        subjectId.ifPresent(uuid -> tag.putUUID("subject", uuid));
        return tag;
    }

    public static EmotionCause load(CompoundTag tag) {
        if (tag == null) {
            return null;
        }
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("id"));
        if (id == null) {
            return null;
        }
        Optional<UUID> subject = tag.hasUUID("subject") ? Optional.of(tag.getUUID("subject")) : Optional.empty();
        return new EmotionCause(id, tag.getString("cat"), tag.getLong("tick"), tag.getFloat("intensity"), subject);
    }
}
