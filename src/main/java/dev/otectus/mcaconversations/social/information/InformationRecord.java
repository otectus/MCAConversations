package dev.otectus.mcaconversations.social.information;

import dev.otectus.mcaconversations.api.v1.model.EpistemicLevel;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Provenance-tracked epistemic knowledge unit with holder tracking and bounded reliability decay.
 */
public record InformationRecord(
        UUID infoId,
        EpistemicLevel epistemicLevel,
        ResourceLocation originMod,
        Optional<UUID> immediateSourceId,
        Set<UUID> involvedIds,
        Optional<Integer> settlementId,
        float reliability,
        long createdGameDay,
        long expiresGameDay,
        boolean privateRecord,
        ResourceLocation claimKey,
        Map<String, String> attributes,
        Set<UUID> holderVillagerIds) {

    public static final int MAX_HOLDERS_PER_RECORD = 32;

    public InformationRecord {
        immediateSourceId = immediateSourceId == null ? Optional.empty() : immediateSourceId;
        involvedIds = involvedIds == null ? Set.of() : Set.copyOf(involvedIds);
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        reliability = Math.max(0.0F, Math.min(1.0F, reliability));
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        holderVillagerIds = holderVillagerIds == null ? Set.of() : Set.copyOf(holderVillagerIds);
    }

    public static InformationRecord fromView(InformationView view, Set<UUID> initialHolders) {
        Set<UUID> holders = new LinkedHashSet<>();
        if (initialHolders != null) {
            holders.addAll(initialHolders);
        }
        view.immediateSourceId().ifPresent(holders::add);
        return new InformationRecord(
                view.infoId(),
                view.epistemicLevel(),
                view.originMod(),
                view.immediateSourceId(),
                view.involvedIds(),
                view.settlementId(),
                view.reliability(),
                view.createdGameDay(),
                view.expiresGameDay(),
                view.privateRecord(),
                view.claimKey(),
                view.attributes(),
                holders);
    }

    public InformationView toApiView() {
        return new InformationView(
                infoId,
                epistemicLevel,
                originMod,
                immediateSourceId,
                involvedIds,
                settlementId,
                reliability,
                createdGameDay,
                expiresGameDay,
                privateRecord,
                claimKey,
                attributes);
    }

    public boolean isExpired(long currentDay) {
        return expiresGameDay > 0L && currentDay > expiresGameDay;
    }

    public boolean holdsVillager(UUID villagerId) {
        return villagerId != null && (holderVillagerIds.contains(villagerId)
                || immediateSourceId.filter(villagerId::equals).isPresent());
    }

    public InformationRecord withAdditionalHolder(UUID villagerId, float updatedReliability, EpistemicLevel transmittedTier) {
        if (villagerId == null || holderVillagerIds.contains(villagerId)
                || holderVillagerIds.size() >= MAX_HOLDERS_PER_RECORD) {
            return this;
        }
        Set<UUID> nextHolders = new LinkedHashSet<>(holderVillagerIds);
        nextHolders.add(villagerId);
        return new InformationRecord(
                infoId,
                transmittedTier != null ? transmittedTier : epistemicLevel,
                originMod,
                immediateSourceId,
                involvedIds,
                settlementId,
                Math.max(0.0F, Math.min(1.0F, updatedReliability)),
                createdGameDay,
                expiresGameDay,
                privateRecord,
                claimKey,
                attributes,
                nextHolders);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", infoId);
        tag.putString("level", epistemicLevel.name());
        tag.putString("origin", originMod.toString());
        immediateSourceId.ifPresent(u -> tag.putUUID("source", u));
        tag.put("involved", writeUuids(involvedIds));
        settlementId.ifPresent(s -> tag.putInt("settlement", s));
        tag.putFloat("reliability", reliability);
        tag.putLong("created", createdGameDay);
        tag.putLong("expires", expiresGameDay);
        tag.putBoolean("private", privateRecord);
        tag.putString("claim", claimKey.toString());
        CompoundTag attrs = new CompoundTag();
        for (Map.Entry<String, String> e : new TreeMap<>(attributes).entrySet()) {
            attrs.putString(e.getKey(), e.getValue());
        }
        tag.put("attrs", attrs);
        tag.put("holders", writeUuids(holderVillagerIds));
        return tag;
    }

    public static InformationRecord load(CompoundTag tag) {
        if (tag == null || !tag.hasUUID("id")) {
            return null;
        }
        EpistemicLevel level;
        try {
            level = EpistemicLevel.valueOf(tag.getString("level"));
        } catch (IllegalArgumentException ignored) {
            level = EpistemicLevel.SECONDHAND_ACCOUNT;
        }
        ResourceLocation origin = ResourceLocation.tryParse(tag.getString("origin"));
        ResourceLocation claim = ResourceLocation.tryParse(tag.getString("claim"));
        if (origin == null || claim == null) {
            return null;
        }
        Map<String, String> attrs = new LinkedHashMap<>();
        if (tag.contains("attrs", Tag.TAG_COMPOUND)) {
            CompoundTag aTag = tag.getCompound("attrs");
            for (String k : aTag.getAllKeys()) {
                attrs.put(k, aTag.getString(k));
            }
        }
        return new InformationRecord(
                tag.getUUID("id"),
                level,
                origin,
                tag.hasUUID("source") ? Optional.of(tag.getUUID("source")) : Optional.empty(),
                readUuids(tag, "involved"),
                tag.contains("settlement", Tag.TAG_INT) ? Optional.of(tag.getInt("settlement")) : Optional.empty(),
                tag.getFloat("reliability"),
                tag.getLong("created"),
                tag.getLong("expires"),
                tag.getBoolean("private"),
                claim,
                attrs,
                readUuids(tag, "holders"));
    }

    private static ListTag writeUuids(Set<UUID> ids) {
        ListTag list = new ListTag();
        TreeSet<String> sorted = new TreeSet<>();
        ids.forEach(u -> sorted.add(u.toString()));
        sorted.forEach(s -> list.add(StringTag.valueOf(s)));
        return list;
    }

    private static Set<UUID> readUuids(CompoundTag tag, String key) {
        Set<UUID> out = new LinkedHashSet<>();
        if (tag.contains(key, Tag.TAG_LIST)) {
            ListTag list = tag.getList(key, Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                try {
                    out.add(UUID.fromString(list.getString(i)));
                } catch (IllegalArgumentException ignored) {
                }
            }
        }
        return out;
    }
}
