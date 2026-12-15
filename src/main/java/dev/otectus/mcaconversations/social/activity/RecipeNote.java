package dev.otectus.mcaconversations.social.activity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Optional;

/**
 * Culinary note earned during a shared cooking, baking, or tavern meal activity.
 */
public record RecipeNote(
        String recipeId,
        String noteKey,
        Optional<String> partnerName,
        long learnedDay) {

    public RecipeNote {
        recipeId = recipeId == null ? "" : recipeId.trim();
        noteKey = noteKey == null ? "" : noteKey.trim();
        partnerName = partnerName == null ? Optional.empty() : partnerName;
        learnedDay = Math.max(0L, learnedDay);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", recipeId);
        tag.putString("note", noteKey);
        partnerName.ifPresent(p -> tag.putString("partner", p));
        tag.putLong("day", learnedDay);
        return tag;
    }

    public static RecipeNote load(CompoundTag tag) {
        if (tag == null || tag.getString("id").isBlank()) {
            return null;
        }
        Optional<String> partner = tag.contains("partner", Tag.TAG_STRING)
                ? Optional.of(tag.getString("partner")) : Optional.empty();
        return new RecipeNote(tag.getString("id"), tag.getString("note"), partner, tag.getLong("day"));
    }
}
