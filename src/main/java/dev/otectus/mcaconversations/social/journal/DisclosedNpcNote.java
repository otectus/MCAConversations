package dev.otectus.mcaconversations.social.journal;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Restrained player-facing note holding strictly what an NPC has voluntarily disclosed or shared with
 * that player. Never stores hidden personality vectors, raw numerical scores, or secrets.
 */
public record DisclosedNpcNote(
        UUID villagerId,
        String displayName,
        String knownProfession,
        Optional<String> lastKnownSettlement,
        Set<String> disclosedInterests,
        Optional<String> disclosedAmbition,
        Set<String> knownFamilyLinks,
        String relationshipLabelKey,
        List<String> sharedMemoryKeys,
        List<String> milestoneKeys,
        long firstMetDay,
        long lastSpokenDay,
        boolean deceased) {

    public static final int MAX_SHARED_MEMORY_KEYS = 8;
    public static final int MAX_MILESTONE_KEYS = 8;
    /** Explicit sentinel for an unknown meeting or spoken day, preserving day 0 as valid. */
    public static final long UNKNOWN_DAY = -1L;

    public DisclosedNpcNote {
        displayName = displayName == null ? "" : displayName;
        knownProfession = knownProfession == null ? "villager" : knownProfession;
        lastKnownSettlement = lastKnownSettlement == null ? Optional.empty() : lastKnownSettlement;
        disclosedInterests = disclosedInterests == null ? Set.of() : Set.copyOf(disclosedInterests);
        disclosedAmbition = disclosedAmbition == null ? Optional.empty() : disclosedAmbition;
        knownFamilyLinks = knownFamilyLinks == null ? Set.of() : Set.copyOf(knownFamilyLinks);
        relationshipLabelKey = relationshipLabelKey == null || relationshipLabelKey.isBlank()
                ? "stranger" : relationshipLabelKey;
        sharedMemoryKeys = sharedMemoryKeys == null ? List.of() : List.copyOf(sharedMemoryKeys);
        milestoneKeys = milestoneKeys == null ? List.of() : List.copyOf(milestoneKeys);
    }

    public DisclosedNpcNote markDeceased() {
        return deceased ? this : new DisclosedNpcNote(
                villagerId, displayName, knownProfession, lastKnownSettlement,
                disclosedInterests, disclosedAmbition, knownFamilyLinks,
                relationshipLabelKey, sharedMemoryKeys, milestoneKeys,
                firstMetDay, lastSpokenDay, true);
    }

    public DisclosedNpcNote markAlive() {
        return !deceased ? this : new DisclosedNpcNote(
                villagerId, displayName, knownProfession, lastKnownSettlement,
                disclosedInterests, disclosedAmbition, knownFamilyLinks,
                relationshipLabelKey, sharedMemoryKeys, milestoneKeys,
                firstMetDay, lastSpokenDay, false);
    }

    public boolean hasKnownFirstMetDay() {
        return firstMetDay >= 0L;
    }

    public boolean hasKnownLastSpokenDay() {
        return lastSpokenDay >= 0L;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("villager", villagerId);
        tag.putString("name", displayName);
        tag.putString("prof", knownProfession);
        lastKnownSettlement.ifPresent(s -> tag.putString("settlement", s));
        tag.put("interests", writeStrings(disclosedInterests));
        disclosedAmbition.ifPresent(a -> tag.putString("ambition", a));
        tag.put("family", writeStrings(knownFamilyLinks));
        tag.putString("rel_label", relationshipLabelKey);
        tag.put("memories", writeStrings(sharedMemoryKeys));
        tag.put("milestones", writeStrings(milestoneKeys));
        tag.putLong("first_met", firstMetDay);
        tag.putLong("last_spoken", lastSpokenDay);
        tag.putBoolean("deceased", deceased);
        return tag;
    }

    public static DisclosedNpcNote load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("villager")) {
            return null;
        }
        return new DisclosedNpcNote(
                tag.getUUID("villager"),
                tag.getString("name"),
                tag.getString("prof"),
                tag.contains("settlement", Tag.TAG_STRING) ? Optional.of(tag.getString("settlement")) : Optional.empty(),
                new LinkedHashSet<>(readStrings(tag, "interests")),
                tag.contains("ambition", Tag.TAG_STRING) ? Optional.of(tag.getString("ambition")) : Optional.empty(),
                new LinkedHashSet<>(readStrings(tag, "family")),
                tag.getString("rel_label"),
                readStrings(tag, "memories"),
                readStrings(tag, "milestones"),
                tag.contains("first_met", Tag.TAG_LONG) ? tag.getLong("first_met") : UNKNOWN_DAY,
                tag.contains("last_spoken", Tag.TAG_LONG) ? tag.getLong("last_spoken") : UNKNOWN_DAY,
                tag.getBoolean("deceased"));
    }

    private static ListTag writeStrings(Iterable<String> items) {
        ListTag list = new ListTag();
        for (String item : items) {
            if (item != null && !item.isBlank()) {
                list.add(StringTag.valueOf(item));
            }
        }
        return list;
    }

    private static List<String> readStrings(CompoundTag tag, String key) {
        List<String> out = new ArrayList<>();
        if (tag.contains(key, Tag.TAG_LIST)) {
            ListTag list = tag.getList(key, Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                String v = list.getString(i);
                if (!v.isBlank()) {
                    out.add(v);
                }
            }
        }
        return out;
    }
}
