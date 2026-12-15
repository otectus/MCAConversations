package dev.otectus.mcaconversations.social.correspondence;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Optional;

/**
 * Pure descriptor for an enclosure or token gift attached to a {@link LetterRecord}.
 */
public record LetterAttachment(
        String itemId,
        int count,
        Optional<String> displayTagKey,
        Optional<String> provenanceNote) {

    public LetterAttachment {
        itemId = itemId == null ? "" : itemId.trim();
        count = Math.max(1, count);
        displayTagKey = displayTagKey == null ? Optional.empty() : displayTagKey;
        provenanceNote = provenanceNote == null ? Optional.empty() : provenanceNote;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("item", itemId);
        tag.putInt("count", count);
        displayTagKey.ifPresent(k -> tag.putString("display", k));
        provenanceNote.ifPresent(n -> tag.putString("provenance", n));
        return tag;
    }

    public static LetterAttachment load(CompoundTag tag) {
        if (tag == null || tag.getString("item").isBlank()) {
            return null;
        }
        Optional<String> display = tag.contains("display", Tag.TAG_STRING)
                ? Optional.of(tag.getString("display")) : Optional.empty();
        Optional<String> prov = tag.contains("provenance", Tag.TAG_STRING)
                ? Optional.of(tag.getString("provenance")) : Optional.empty();
        return new LetterAttachment(tag.getString("item"), Math.max(1, tag.getInt("count")), display, prov);
    }
}
