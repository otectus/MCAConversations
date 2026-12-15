package dev.otectus.mcaconversations.social.memory;

import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.MemoryView;
import dev.otectus.mcaconversations.api.v1.model.PromiseState;
import dev.otectus.mcaconversations.api.v1.model.PublicRecordRef;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistent provenance-backed personal memory entry supporting both legacy 3-tier retention and the
 * Runecraft 5-tier memory taxonomy ({@link MemoryArchetype}).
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
        Optional<ResourceLocation> externalReference,
        int schemaVersion,
        MemoryArchetype archetype,
        VisibilityScope visibilityScope,
        long firstRecordedDay,
        Optional<String> originEventId,
        Optional<UUID> originWitnessId,
        Optional<UUID> immediateSpeakerId,
        int routeHops,
        float confidence,
        Optional<UUID> supersededByCorrectionId,
        Optional<PublicRecordRef> publicRecordRef,
        Optional<PromiseState> promiseState,
        Optional<Long> dueWindowStart,
        Optional<Long> dueWindowEnd,
        Optional<Long> graceEndDay,
        Optional<String> excuseOrResolution,
        float decayedWeight) {

    public static final int SCHEMA_VERSION = 200;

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
        schemaVersion = schemaVersion <= 0 ? SCHEMA_VERSION : schemaVersion;
        archetype = archetype == null ? MemoryArchetype.fromLegacy(tier, category) : archetype;
        visibilityScope = visibilityScope == null
                ? (privateToParticipants ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES)
                : visibilityScope;
        firstRecordedDay = firstRecordedDay <= 0L ? recordedGameDay : Math.min(firstRecordedDay, recordedGameDay);
        originEventId = originEventId == null ? Optional.empty() : originEventId;
        originWitnessId = originWitnessId == null ? Optional.empty() : originWitnessId;
        immediateSpeakerId = immediateSpeakerId == null ? Optional.empty() : immediateSpeakerId;
        routeHops = Math.max(0, routeHops);
        confidence = Math.max(0.0F, Math.min(1.0F, confidence));
        supersededByCorrectionId = supersededByCorrectionId == null ? Optional.empty() : supersededByCorrectionId;
        publicRecordRef = publicRecordRef == null ? Optional.empty() : publicRecordRef;
        promiseState = promiseState == null ? Optional.empty() : promiseState;
        dueWindowStart = dueWindowStart == null ? Optional.empty() : dueWindowStart;
        dueWindowEnd = dueWindowEnd == null ? Optional.empty() : dueWindowEnd;
        graceEndDay = graceEndDay == null ? Optional.empty() : graceEndDay;
        excuseOrResolution = excuseOrResolution == null ? Optional.empty() : excuseOrResolution;
        decayedWeight = Math.max(0.0F, Math.min(1.0F, decayedWeight));
    }

    /** Backwards-compatible 16-argument constructor for legacy callers and unit fixtures. */
    public SocialMemoryRecord(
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
        this(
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
                externalReference,
                1,
                MemoryArchetype.fromLegacy(tier, category),
                privateToParticipants ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES,
                recordedGameDay,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                1.0F,
                Optional.empty(),
                Optional.empty(),
                category == MemoryCategory.PROMISE ? Optional.of(PromiseState.ACTIVE) : Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Math.max(0.10F, emotionalSignificance));
    }

    public static SocialMemoryRecord fromApiView(MemoryView view) {
        return new SocialMemoryRecord(
                view.memoryId() == null ? UUID.randomUUID() : view.memoryId(),
                view.ownerVillagerId(),
                view.otherParticipantId(),
                view.dimension(),
                view.location(),
                view.recordedGameDay(),
                view.category(),
                view.tier() != null ? view.tier() : view.archetype().defaultTier(),
                view.emotionalSignificance(),
                view.relationshipRelevance(),
                view.provenance(),
                view.sourceMod(),
                view.topicOrTag(),
                view.recurrenceCount(),
                view.privateToParticipants(),
                view.externalReference(),
                SCHEMA_VERSION,
                view.archetype(),
                view.visibilityScope(),
                view.recordedGameDay(),
                view.originEventId(),
                view.originWitnessId(),
                view.immediateSpeakerId(),
                view.routeHops(),
                view.confidence(),
                view.supersededByCorrectionId(),
                view.publicRecordRef(),
                view.promiseState(),
                view.dueWindowStart(),
                view.dueWindowEnd(),
                view.graceEndDay(),
                view.excuseOrResolution(),
                view.decayedWeight());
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
                externalReference,
                archetype,
                visibilityScope,
                originEventId,
                originWitnessId,
                immediateSpeakerId,
                routeHops,
                confidence,
                supersededByCorrectionId,
                publicRecordRef,
                promiseState,
                dueWindowStart,
                dueWindowEnd,
                graceEndDay,
                excuseOrResolution,
                decayedWeight);
    }

    public String valenceTag() {
        return switch (category) {
            case DISAGREEMENT, BETRAYAL, DANGER, LONG_ABSENCE -> "negative";
            default -> "positive";
        };
    }

    public boolean matchesDedupeKey(Optional<UUID> other, MemoryCategory cat, String tag) {
        return this.category == cat
                && this.otherParticipantId.equals(other == null ? Optional.empty() : other)
                && this.topicOrTag.equals(tag == null ? "" : tag.trim().toLowerCase(Locale.ROOT));
    }

    public boolean matchesImpressionKey(Optional<UUID> other, String subjectTag, String valence) {
        return this.archetype == MemoryArchetype.IMPRESSION
                && this.otherParticipantId.equals(other == null ? Optional.empty() : other)
                && this.topicOrTag.equals(subjectTag == null ? "" : subjectTag.trim().toLowerCase(Locale.ROOT))
                && this.valenceTag().equals(valence == null ? "positive" : valence);
    }

    public boolean matchesOrigin(String eventId, UUID witnessId) {
        if (eventId == null || eventId.isBlank() || originEventId.isEmpty()) {
            return false;
        }
        if (!originEventId.get().equals(eventId.trim())) {
            return false;
        }
        return witnessId == null || originWitnessId.filter(witnessId::equals).isPresent();
    }

    public float evaluateDecayedWeight(long currentDay, double halfLifeDays) {
        if (archetype != MemoryArchetype.IMPRESSION && tier != MemoryTier.SHORT_TERM) {
            return decayedWeight;
        }
        long elapsed = Math.max(0L, currentDay - recordedGameDay);
        if (elapsed == 0L) {
            return decayedWeight;
        }
        return (float) Math.max(0.0D, decayedWeight * Math.exp(-Math.log(2.0D) * elapsed / Math.max(1.0D, halfLifeDays)));
    }

    public SocialMemoryRecord withDecayedWeight(float nextWeight) {
        return new SocialMemoryRecord(
                memoryId, ownerVillagerId, otherParticipantId, dimension, location,
                recordedGameDay, category, tier, emotionalSignificance, relationshipRelevance,
                provenance, sourceMod, topicOrTag, recurrenceCount, privateToParticipants, externalReference,
                schemaVersion, archetype, visibilityScope, firstRecordedDay,
                originEventId, originWitnessId, immediateSpeakerId, routeHops, confidence,
                supersededByCorrectionId, publicRecordRef, promiseState, dueWindowStart, dueWindowEnd,
                graceEndDay, excuseOrResolution, nextWeight);
    }

    public SocialMemoryRecord withPromiseResolution(PromiseState nextState, String resolutionText, long day) {
        return new SocialMemoryRecord(
                memoryId, ownerVillagerId, otherParticipantId, dimension, location,
                Math.max(recordedGameDay, day), category, tier, emotionalSignificance, relationshipRelevance,
                provenance, sourceMod, topicOrTag, recurrenceCount, privateToParticipants, externalReference,
                SCHEMA_VERSION, MemoryArchetype.PROMISE, visibilityScope, firstRecordedDay,
                originEventId, originWitnessId, immediateSpeakerId, routeHops, confidence,
                supersededByCorrectionId, publicRecordRef, Optional.ofNullable(nextState), dueWindowStart, dueWindowEnd,
                graceEndDay, Optional.ofNullable(resolutionText), decayedWeight);
    }

    public SocialMemoryRecord withSupersededBy(UUID correctionId, long amendedDay) {
        return new SocialMemoryRecord(
                memoryId, ownerVillagerId, otherParticipantId, dimension, location,
                Math.max(recordedGameDay, amendedDay), category, tier, emotionalSignificance, relationshipRelevance,
                provenance, sourceMod, topicOrTag, recurrenceCount, privateToParticipants, externalReference,
                SCHEMA_VERSION, archetype, visibilityScope, firstRecordedDay,
                originEventId, originWitnessId, immediateSpeakerId, routeHops, confidence,
                Optional.ofNullable(correctionId), publicRecordRef, promiseState, dueWindowStart, dueWindowEnd,
                graceEndDay, excuseOrResolution, decayedWeight);
    }

    public SocialMemoryRecord withUpdatedPublicRefRevision(int nextRevision, long day) {
        Optional<PublicRecordRef> updatedRef = publicRecordRef.map(ref ->
                new PublicRecordRef(ref.domainOwner(), ref.recordId(), ref.settlementId(), nextRevision));
        return new SocialMemoryRecord(
                memoryId, ownerVillagerId, otherParticipantId, dimension, location,
                Math.max(recordedGameDay, day), category, tier, emotionalSignificance, relationshipRelevance,
                provenance, sourceMod, topicOrTag, recurrenceCount, privateToParticipants, externalReference,
                SCHEMA_VERSION, archetype, visibilityScope, firstRecordedDay,
                originEventId, originWitnessId, immediateSpeakerId, routeHops, confidence,
                supersededByCorrectionId, updatedRef, promiseState, dueWindowStart, dueWindowEnd,
                graceEndDay, excuseOrResolution, decayedWeight);
    }

    public SocialMemoryRecord consolidatedWith(long day, float nextSignificance, float nextRelevance) {
        int nextCount = recurrenceCount + 1;
        MemoryTier nextTier = tier;
        if (tier == MemoryTier.SHORT_TERM && (nextCount >= 3 || nextSignificance >= 0.50F)) {
            nextTier = MemoryTier.RECURRING;
        }
        float boostedWeight = Math.min(1.0F, Math.max(decayedWeight, nextSignificance) + 0.12F);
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
                externalReference,
                schemaVersion,
                archetype,
                visibilityScope,
                Math.min(firstRecordedDay, day),
                originEventId,
                originWitnessId,
                immediateSpeakerId,
                routeHops,
                confidence,
                supersededByCorrectionId,
                publicRecordRef,
                promiseState,
                dueWindowStart,
                dueWindowEnd,
                graceEndDay,
                excuseOrResolution,
                boostedWeight);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("v", schemaVersion);
        tag.putUUID("id", memoryId);
        tag.putUUID("owner", ownerVillagerId);
        otherParticipantId.ifPresent(id -> tag.putUUID("other", id));
        dimension.ifPresent(dim -> tag.putString("dim", dim.toString()));
        location.ifPresent(pos -> tag.putLong("pos", pos.asLong()));
        tag.putLong("day", recordedGameDay);
        tag.putLong("first_day", firstRecordedDay);
        tag.putString("cat", category.name());
        tag.putString("tier", tier.name());
        tag.putString("archetype", archetype.name());
        tag.putString("vis_scope", visibilityScope.name());
        tag.putFloat("emo_sig", emotionalSignificance);
        tag.putFloat("rel_rel", relationshipRelevance);
        tag.putFloat("weight", decayedWeight);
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

        originEventId.ifPresent(oe -> tag.putString("origin_event", oe));
        originWitnessId.ifPresent(ow -> tag.putUUID("origin_witness", ow));
        immediateSpeakerId.ifPresent(sp -> tag.putUUID("immediate_speaker", sp));
        tag.putInt("hops", routeHops);
        tag.putFloat("conf", confidence);
        supersededByCorrectionId.ifPresent(c -> tag.putUUID("superseded_by", c));

        publicRecordRef.ifPresent(ref -> {
            CompoundTag pTag = new CompoundTag();
            if (ref.domainOwner() != null) {
                pTag.putString("domain", ref.domainOwner().toString());
            }
            pTag.putString("record_id", ref.recordId());
            ref.settlementId().ifPresent(s -> pTag.putString("settlement", s));
            pTag.putInt("rev", ref.lastKnownRevision());
            tag.put("public_ref", pTag);
        });

        promiseState.ifPresent(ps -> tag.putString("promise_state", ps.name()));
        dueWindowStart.ifPresent(d -> tag.putLong("due_start", d));
        dueWindowEnd.ifPresent(d -> tag.putLong("due_end", d));
        graceEndDay.ifPresent(d -> tag.putLong("grace_end", d));
        excuseOrResolution.ifPresent(ex -> tag.putString("excuse", ex));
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
        int ver = tag.contains("v", Tag.TAG_INT) ? tag.getInt("v") : 1;
        MemoryArchetype arch = MemoryArchetype.fromLegacy(tier, cat);
        if (tag.contains("archetype", Tag.TAG_STRING)) {
            try {
                arch = MemoryArchetype.valueOf(tag.getString("archetype"));
            } catch (IllegalArgumentException ignored) {
            }
        }
        boolean priv = tag.getBoolean("priv");
        VisibilityScope scope = priv ? VisibilityScope.PARTICIPANTS_ONLY : VisibilityScope.LOCAL_WITNESSES;
        if (tag.contains("vis_scope", Tag.TAG_STRING)) {
            try {
                scope = VisibilityScope.valueOf(tag.getString("vis_scope"));
            } catch (IllegalArgumentException ignored) {
            }
        }
        String rawProv = tag.getString("prov");
        if (ver < SCHEMA_VERSION && (rawProv == null || rawProv.isBlank())) {
            rawProv = "UNKNOWN_LEGACY";
        }
        Optional<UUID> other = tag.hasUUID("other") ? Optional.of(tag.getUUID("other")) : Optional.empty();
        Optional<ResourceLocation> dim = tag.contains("dim", Tag.TAG_STRING)
                ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("dim"))) : Optional.empty();
        Optional<BlockPos> pos = tag.contains("pos", Tag.TAG_LONG)
                ? Optional.of(BlockPos.of(tag.getLong("pos"))) : Optional.empty();
        Optional<ResourceLocation> ext = tag.contains("ext", Tag.TAG_STRING)
                ? Optional.ofNullable(ResourceLocation.tryParse(tag.getString("ext"))) : Optional.empty();

        long day = tag.getLong("day");
        long firstDay = tag.contains("first_day", Tag.TAG_LONG) ? tag.getLong("first_day") : day;
        Optional<String> originEvent = tag.contains("origin_event", Tag.TAG_STRING)
                ? Optional.of(tag.getString("origin_event"))
                : (ver < SCHEMA_VERSION ? Optional.of("UNKNOWN_LEGACY") : Optional.empty());
        Optional<UUID> originWitness = tag.hasUUID("origin_witness")
                ? Optional.of(tag.getUUID("origin_witness")) : Optional.empty();
        Optional<UUID> immediateSpeaker = tag.hasUUID("immediate_speaker")
                ? Optional.of(tag.getUUID("immediate_speaker")) : Optional.empty();
        int hops = tag.contains("hops", Tag.TAG_INT) ? tag.getInt("hops") : 0;
        float conf = tag.contains("conf", Tag.TAG_FLOAT) ? tag.getFloat("conf") : 1.0F;
        Optional<UUID> superseded = tag.hasUUID("superseded_by")
                ? Optional.of(tag.getUUID("superseded_by")) : Optional.empty();

        Optional<PublicRecordRef> publicRef = Optional.empty();
        if (tag.contains("public_ref", Tag.TAG_COMPOUND)) {
            CompoundTag pTag = tag.getCompound("public_ref");
            ResourceLocation domain = ResourceLocation.tryParse(pTag.getString("domain"));
            if (domain != null) {
                publicRef = Optional.of(new PublicRecordRef(
                        domain,
                        pTag.getString("record_id"),
                        pTag.contains("settlement", Tag.TAG_STRING)
                                ? Optional.of(pTag.getString("settlement")) : Optional.empty(),
                        pTag.getInt("rev")));
            }
        }

        Optional<PromiseState> pState = Optional.empty();
        if (tag.contains("promise_state", Tag.TAG_STRING)) {
            try {
                pState = Optional.of(PromiseState.valueOf(tag.getString("promise_state")));
            } catch (IllegalArgumentException ignored) {
            }
        } else if (cat == MemoryCategory.PROMISE) {
            pState = Optional.of(PromiseState.ACTIVE);
        }
        Optional<Long> dueStart = tag.contains("due_start", Tag.TAG_LONG)
                ? Optional.of(tag.getLong("due_start")) : Optional.empty();
        Optional<Long> dueEnd = tag.contains("due_end", Tag.TAG_LONG)
                ? Optional.of(tag.getLong("due_end")) : Optional.empty();
        Optional<Long> graceEnd = tag.contains("grace_end", Tag.TAG_LONG)
                ? Optional.of(tag.getLong("grace_end")) : Optional.empty();
        Optional<String> excuse = tag.contains("excuse", Tag.TAG_STRING)
                ? Optional.of(tag.getString("excuse")) : Optional.empty();

        float emoSig = tag.getFloat("emo_sig");
        float weight = tag.contains("weight", Tag.TAG_FLOAT) ? tag.getFloat("weight") : Math.max(0.10F, emoSig);

        return new SocialMemoryRecord(
                tag.getUUID("id"),
                tag.getUUID("owner"),
                other,
                dim,
                pos,
                day,
                cat,
                tier,
                emoSig,
                tag.getFloat("rel_rel"),
                rawProv,
                src,
                tag.getString("topic"),
                tag.getInt("rec"),
                priv,
                ext,
                ver,
                arch,
                scope,
                firstDay,
                originEvent,
                originWitness,
                immediateSpeaker,
                hops,
                conf,
                superseded,
                publicRef,
                pState,
                dueStart,
                dueEnd,
                graceEnd,
                excuse,
                weight);
    }
}
