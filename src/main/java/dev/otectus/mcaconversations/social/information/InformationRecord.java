package dev.otectus.mcaconversations.social.information;

import dev.otectus.mcaconversations.api.v1.event.SocialEventView;
import dev.otectus.mcaconversations.api.v1.model.EpistemicLevel;
import dev.otectus.mcaconversations.api.v1.model.InformationView;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Provenance-tracked epistemic knowledge unit with immutable {@code (originEventId, originWitnessId)},
 * per-holder knowledge fidelity, visibility-scoped public summaries, and route correction trails.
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
        Set<UUID> holderVillagerIds,
        int schemaVersion,
        VisibilityScope visibilityScope,
        String originEventId,
        Optional<UUID> originWitnessId,
        int routeHops,
        Optional<UUID> supersededByCorrectionId,
        Map<String, String> publicSummary,
        Map<UUID, HolderKnowledge> holderKnowledge) {

    public static final int SCHEMA_VERSION = 200;
    public static final int MAX_HOLDERS_PER_RECORD = 32;

    public record HolderKnowledge(
            EpistemicLevel level,
            Optional<UUID> immediateSpeakerId,
            int routeHops,
            float confidence,
            long learnedDay,
            Optional<UUID> supersededByCorrectionId) {

        public HolderKnowledge {
            level = level == null ? EpistemicLevel.SECONDHAND_ACCOUNT : level;
            immediateSpeakerId = immediateSpeakerId == null ? Optional.empty() : immediateSpeakerId;
            routeHops = Math.max(0, routeHops);
            confidence = Math.max(0.0F, Math.min(1.0F, confidence));
            supersededByCorrectionId = supersededByCorrectionId == null ? Optional.empty() : supersededByCorrectionId;
        }
    }

    public InformationRecord {
        immediateSourceId = immediateSourceId == null ? Optional.empty() : immediateSourceId;
        involvedIds = involvedIds == null ? Set.of() : Set.copyOf(involvedIds);
        settlementId = settlementId == null ? Optional.empty() : settlementId;
        reliability = Math.max(0.0F, Math.min(1.0F, reliability));
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
        holderVillagerIds = holderVillagerIds == null ? Set.of() : Set.copyOf(holderVillagerIds);
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
        visibilityScope = visibilityScope == null
                ? (privateRecord ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES)
                : visibilityScope;
        originEventId = originEventId == null || originEventId.isBlank()
                ? (infoId != null ? infoId.toString() : "unknown")
                : originEventId.trim();
        originWitnessId = originWitnessId == null ? immediateSourceId : originWitnessId;
        routeHops = Math.max(0, routeHops);
        supersededByCorrectionId = supersededByCorrectionId == null ? Optional.empty() : supersededByCorrectionId;
        publicSummary = (publicSummary == null || publicSummary.isEmpty())
                ? SocialEventView.sanitizePublicSummary(attributes)
                : Map.copyOf(publicSummary);
        holderKnowledge = holderKnowledge == null ? Map.of() : Map.copyOf(holderKnowledge);
    }

    /** Backwards-compatible 13-argument constructor. */
    public InformationRecord(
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
        this(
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
                attributes,
                holderVillagerIds,
                SCHEMA_VERSION,
                privateRecord ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES,
                attributes != null && attributes.containsKey("origin_event_id")
                        ? attributes.get("origin_event_id")
                        : (infoId != null ? infoId.toString() : "unknown"),
                immediateSourceId,
                0,
                Optional.empty(),
                SocialEventView.sanitizePublicSummary(attributes),
                buildInitialHolderMap(holderVillagerIds, epistemicLevel, immediateSourceId, reliability, createdGameDay));
    }

    private static Map<UUID, HolderKnowledge> buildInitialHolderMap(
            Set<UUID> holders,
            EpistemicLevel level,
            Optional<UUID> source,
            float reliability,
            long day) {
        if (holders == null || holders.isEmpty()) {
            return Map.of();
        }
        Map<UUID, HolderKnowledge> map = new LinkedHashMap<>();
        for (UUID h : holders) {
            if (h != null) {
                map.put(h, new HolderKnowledge(level, source, 0, reliability, day, Optional.empty()));
            }
        }
        return Map.copyOf(map);
    }

    public static InformationRecord fromView(InformationView view, Set<UUID> initialHolders) {
        Set<UUID> holders = new LinkedHashSet<>();
        if (initialHolders != null) {
            holders.addAll(initialHolders);
        }
        view.immediateSourceId().ifPresent(holders::add);
        view.originWitnessId().ifPresent(holders::add);

        Map<UUID, HolderKnowledge> knowledge = new LinkedHashMap<>();
        for (UUID h : holders) {
            knowledge.put(h, new HolderKnowledge(
                    view.epistemicLevel(),
                    view.immediateSourceId(),
                    view.routeHops(),
                    view.reliability(),
                    view.createdGameDay(),
                    view.supersededByCorrectionId()));
        }
        Map<String, String> summary = view.publicSummary().isEmpty()
                ? SocialEventView.sanitizePublicSummary(view.attributes())
                : view.publicSummary();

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
                holders,
                SCHEMA_VERSION,
                view.visibilityScope(),
                view.originEventId(),
                view.originWitnessId(),
                view.routeHops(),
                view.supersededByCorrectionId(),
                summary,
                knowledge);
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
                attributes,
                visibilityScope,
                originEventId,
                originWitnessId,
                routeHops,
                supersededByCorrectionId,
                publicSummary);
    }

    public InformationView toApiViewForHolder(UUID holderId) {
        HolderKnowledge hk = holderId == null ? null : holderKnowledge.get(holderId);
        if (hk == null) {
            return visibilityScope == VisibilityScope.PUBLIC_SUMMARY ? toPublicSummaryView() : toApiView();
        }
        return new InformationView(
                infoId,
                hk.level(),
                originMod,
                hk.immediateSpeakerId(),
                involvedIds,
                settlementId,
                hk.confidence(),
                hk.learnedDay(),
                expiresGameDay,
                privateRecord,
                claimKey,
                attributes,
                visibilityScope,
                originEventId,
                originWitnessId,
                hk.routeHops(),
                hk.supersededByCorrectionId(),
                publicSummary);
    }

    /** Actor-stripped view safe for distant strangers (Runecraft II-01 Three-Voice Test). */
    public InformationView toPublicSummaryView() {
        return new InformationView(
                infoId,
                EpistemicLevel.OFFICIAL_ANNOUNCEMENT,
                originMod,
                Optional.empty(),
                Set.of(),
                settlementId,
                reliability,
                createdGameDay,
                expiresGameDay,
                false,
                claimKey,
                publicSummary,
                VisibilityScope.PUBLIC_SUMMARY,
                originEventId,
                Optional.empty(),
                routeHops,
                supersededByCorrectionId,
                publicSummary);
    }

    public Optional<HolderKnowledge> knowledgeOf(UUID holderId) {
        return holderId == null ? Optional.empty() : Optional.ofNullable(holderKnowledge.get(holderId));
    }

    public boolean isExpired(long currentDay) {
        return expiresGameDay > 0L && currentDay > expiresGameDay;
    }

    public boolean holdsVillager(UUID villagerId) {
        return villagerId != null && (holderVillagerIds.contains(villagerId)
                || holderKnowledge.containsKey(villagerId)
                || immediateSourceId.filter(villagerId::equals).isPresent());
    }

    public InformationRecord withAdditionalHolder(UUID villagerId, float updatedReliability, EpistemicLevel transmittedTier) {
        return withRelayedHolder(villagerId, immediateSourceId.orElse(null), updatedReliability, transmittedTier, createdGameDay);
    }

    public InformationRecord withRelayedHolder(
            UUID listenerId,
            UUID tellerId,
            float updatedReliability,
            EpistemicLevel transmittedTier,
            long learnedDay) {
        if (listenerId == null || holderVillagerIds.contains(listenerId)
                || holderVillagerIds.size() >= MAX_HOLDERS_PER_RECORD) {
            return this;
        }
        Set<UUID> nextHolders = new LinkedHashSet<>(holderVillagerIds);
        nextHolders.add(listenerId);
        int tellerHops = tellerId != null && holderKnowledge.containsKey(tellerId)
                ? holderKnowledge.get(tellerId).routeHops()
                : routeHops;
        EpistemicLevel nextLevel = transmittedTier != null ? transmittedTier : epistemicLevel;
        float clampedRel = Math.max(0.0F, Math.min(1.0F, updatedReliability));

        Map<UUID, HolderKnowledge> nextKnowledge = new LinkedHashMap<>(holderKnowledge);
        nextKnowledge.put(listenerId, new HolderKnowledge(
                nextLevel,
                Optional.ofNullable(tellerId),
                tellerHops + 1,
                clampedRel,
                Math.max(createdGameDay, learnedDay),
                Optional.empty()));

        return new InformationRecord(
                infoId,
                nextLevel,
                originMod,
                immediateSourceId,
                involvedIds,
                settlementId,
                clampedRel,
                createdGameDay,
                expiresGameDay,
                privateRecord,
                claimKey,
                attributes,
                nextHolders,
                SCHEMA_VERSION,
                visibilityScope,
                originEventId,
                originWitnessId,
                routeHops,
                supersededByCorrectionId,
                publicSummary,
                nextKnowledge);
    }

    public InformationRecord withCorrectionForHolders(Collection<UUID> targetHolders, UUID correctionId, long amendedDay) {
        if (correctionId == null) {
            return this;
        }
        Map<UUID, HolderKnowledge> nextKnowledge = new LinkedHashMap<>(holderKnowledge);
        boolean allAmended = targetHolders == null;
        if (allAmended) {
            for (Map.Entry<UUID, HolderKnowledge> e : nextKnowledge.entrySet()) {
                HolderKnowledge hk = e.getValue();
                nextKnowledge.put(e.getKey(), new HolderKnowledge(
                        hk.level(), hk.immediateSpeakerId(), hk.routeHops(), hk.confidence(),
                        Math.max(hk.learnedDay(), amendedDay), Optional.of(correctionId)));
            }
        } else {
            for (UUID h : targetHolders) {
                HolderKnowledge hk = nextKnowledge.get(h);
                if (hk != null) {
                    nextKnowledge.put(h, new HolderKnowledge(
                            hk.level(), hk.immediateSpeakerId(), hk.routeHops(), hk.confidence(),
                            Math.max(hk.learnedDay(), amendedDay), Optional.of(correctionId)));
                }
            }
        }
        Optional<UUID> topSuperseded = allAmended ? Optional.of(correctionId) : supersededByCorrectionId;
        return new InformationRecord(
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
                attributes,
                holderVillagerIds,
                SCHEMA_VERSION,
                visibilityScope,
                originEventId,
                originWitnessId,
                routeHops,
                topSuperseded,
                publicSummary,
                nextKnowledge);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", schemaVersion);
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
        tag.putString("vis_scope", visibilityScope.name());
        tag.putString("origin_event", originEventId);
        originWitnessId.ifPresent(u -> tag.putUUID("origin_witness", u));
        tag.putInt("hops", routeHops);
        supersededByCorrectionId.ifPresent(c -> tag.putUUID("superseded_by", c));

        CompoundTag attrs = new CompoundTag();
        for (Map.Entry<String, String> e : new TreeMap<>(attributes).entrySet()) {
            attrs.putString(e.getKey(), e.getValue());
        }
        tag.put("attrs", attrs);

        CompoundTag pub = new CompoundTag();
        for (Map.Entry<String, String> e : new TreeMap<>(publicSummary).entrySet()) {
            pub.putString(e.getKey(), e.getValue());
        }
        tag.put("public_summary", pub);

        tag.put("holders", writeUuids(holderVillagerIds));

        ListTag hkList = new ListTag();
        for (Map.Entry<UUID, HolderKnowledge> entry : new TreeMap<>(holderKnowledge).entrySet()) {
            CompoundTag row = new CompoundTag();
            row.putUUID("holder", entry.getKey());
            HolderKnowledge hk = entry.getValue();
            row.putString("level", hk.level().name());
            hk.immediateSpeakerId().ifPresent(sp -> row.putUUID("speaker", sp));
            row.putInt("hops", hk.routeHops());
            row.putFloat("conf", hk.confidence());
            row.putLong("day", hk.learnedDay());
            hk.supersededByCorrectionId().ifPresent(c -> row.putUUID("superseded_by", c));
            hkList.add(row);
        }
        tag.put("holder_knowledge", hkList);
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
        Map<String, String> pub = new LinkedHashMap<>();
        if (tag.contains("public_summary", Tag.TAG_COMPOUND)) {
            CompoundTag pTag = tag.getCompound("public_summary");
            for (String k : pTag.getAllKeys()) {
                pub.put(k, pTag.getString(k));
            }
        }
        boolean priv = tag.getBoolean("private");
        VisibilityScope scope = priv ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES;
        if (tag.contains("vis_scope", Tag.TAG_STRING)) {
            try {
                scope = VisibilityScope.valueOf(tag.getString("vis_scope"));
            } catch (IllegalArgumentException ignored) {
            }
        }
        Optional<UUID> source = tag.hasUUID("source") ? Optional.of(tag.getUUID("source")) : Optional.empty();
        String originEvt = tag.contains("origin_event", Tag.TAG_STRING)
                ? tag.getString("origin_event")
                : tag.getUUID("id").toString();
        Optional<UUID> witness = tag.hasUUID("origin_witness") ? Optional.of(tag.getUUID("origin_witness")) : source;
        Set<UUID> holders = readUuids(tag, "holders");
        long created = tag.getLong("created");
        float rel = tag.getFloat("reliability");

        Map<UUID, HolderKnowledge> hkMap = new LinkedHashMap<>();
        if (tag.contains("holder_knowledge", Tag.TAG_LIST)) {
            ListTag hkList = tag.getList("holder_knowledge", Tag.TAG_COMPOUND);
            for (int i = 0; i < hkList.size(); i++) {
                CompoundTag row = hkList.getCompound(i);
                if (!row.hasUUID("holder")) {
                    continue;
                }
                EpistemicLevel hLevel;
                try {
                    hLevel = EpistemicLevel.valueOf(row.getString("level"));
                } catch (IllegalArgumentException ignored) {
                    hLevel = level;
                }
                hkMap.put(row.getUUID("holder"), new HolderKnowledge(
                        hLevel,
                        row.hasUUID("speaker") ? Optional.of(row.getUUID("speaker")) : Optional.empty(),
                        row.getInt("hops"),
                        row.getFloat("conf"),
                        row.getLong("day"),
                        row.hasUUID("superseded_by") ? Optional.of(row.getUUID("superseded_by")) : Optional.empty()));
            }
        } else {
            hkMap.putAll(buildInitialHolderMap(holders, level, source, rel, created));
        }

        return new InformationRecord(
                tag.getUUID("id"),
                level,
                origin,
                source,
                readUuids(tag, "involved"),
                tag.contains("settlement", Tag.TAG_INT) ? Optional.of(tag.getInt("settlement")) : Optional.empty(),
                rel,
                created,
                tag.getLong("expires"),
                priv,
                claim,
                attrs,
                holders,
                tag.contains("v", Tag.TAG_INT) ? tag.getInt("v") : SCHEMA_VERSION,
                scope,
                originEvt,
                witness,
                tag.getInt("hops"),
                tag.hasUUID("superseded_by") ? Optional.of(tag.getUUID("superseded_by")) : Optional.empty(),
                pub,
                hkMap);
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
