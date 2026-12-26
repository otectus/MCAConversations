package dev.otectus.mcaconversations.social.relationship;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates multidimensional relationships while delegating marriage/hearts/family truth to MCA
 * Reborn. Enforces diminishing returns, interaction variety, romance gating, and role derivation.
 */
public final class RelationshipService {

    public static final long COOLDOWN_TICKS = 40L;
    private static final ResourceLocation SOURCE_REL = ResourceLocation.tryBuild("mcaconversations", "relationship");

    private RelationshipService() {
    }

    /** Pure, non-mutating snapshot reading stored dimensions and authoritative MCA relationship flags. */
    public static RelationshipView inspect(MinecraftServer server, Entity villager, ServerPlayer player) {
        if (villager == null || player == null) {
            return emptyView(villager == null ? new UUID(0L, 0L) : villager.getUUID(),
                    player == null ? new UUID(0L, 0L) : player.getUUID());
        }
        UUID canonicalId = dev.otectus.mcaconversations.social.CanonicalActorIds.of(villager);
        RelationshipRecord base = server == null ? new RelationshipRecord()
                : RelationshipSavedData.get(server).peek(canonicalId, player.getUUID())
                        .or(() -> canonicalId.equals(villager.getUUID())
                                ? Optional.empty()
                                : RelationshipSavedData.get(server).peek(villager.getUUID(), player.getUUID()))
                        .orElseGet(RelationshipRecord::new);

        int hearts = McaCompat.getHearts(player, villager);
        String state = McaCompat.relationshipState(villager).orElse("single");
        boolean marriedTo = McaCompat.isMarriedToPlayer(villager, player.getUUID());
        boolean engagedWith = McaCompat.isEngagedWith(villager, player.getUUID());
        boolean promisedTo = McaCompat.isPromisedTo(villager, player.getUUID());
        boolean relative = player.serverLevel() != null
                && (McaCompat.isRelative(player.serverLevel(), canonicalId, player.getUUID())
                || McaCompat.isRelative(player.serverLevel(), villager.getUUID(), player.getUUID()));

        RelationshipRecord snapshot = RelationshipRecord.load(base.save());
        syncAuthoritativeRoles(snapshot, hearts, marriedTo, engagedWith, promisedTo, relative);
        return snapshot.toApiView(canonicalId, player.getUUID(), hearts, state);
    }

    /** Inspects by UUID for API queries, including unloaded villagers. */
    public static Optional<RelationshipView> inspectById(ServerLevel level, UUID villagerId, UUID playerId) {
        if (level == null || villagerId == null || playerId == null || level.getServer() == null) {
            return Optional.empty();
        }
        Entity loaded = level.getEntity(villagerId);
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
        if (loaded != null && player != null) {
            return Optional.of(inspect(level.getServer(), loaded, player));
        }
        Optional<RelationshipRecord> opt = RelationshipSavedData.get(level.getServer()).peek(villagerId, playerId);
        McaCompat.PlayerPartnerView partner = McaCompat.playerPartner(level, playerId);
        boolean isPartner = partner.partnerUuid().map(villagerId::equals).orElse(false);
        boolean marriedTo = isPartner && partner.marriedToVillager();
        boolean engagedWith = isPartner && partner.engagedWithVillager() && "engaged".equals(partner.relationshipState());
        boolean promisedTo = isPartner && partner.engagedWithVillager() && "promised".equals(partner.relationshipState());
        boolean relative = McaCompat.isRelative(level, villagerId, playerId);
        if (opt.isEmpty() && !marriedTo && !engagedWith && !promisedTo && !relative) {
            return Optional.empty();
        }
        RelationshipRecord snapshot = opt.map(r -> RelationshipRecord.load(r.save())).orElseGet(RelationshipRecord::new);
        syncAuthoritativeRoles(snapshot, 0, false, marriedTo, engagedWith, promisedTo, relative);
        String state = marriedTo ? "married" : (engagedWith ? "engaged" : (promisedTo ? "promised" : "single"));
        return Optional.of(snapshot.toApiView(villagerId, playerId, 0, state));
    }

    /**
     * Applies multidimensional deltas to a persisted pair with diminishing returns, variety scaling,
     * and MCA romance eligibility guards. Never auto-converts friendship into romance.
     */
    public static RelationshipView applyInteraction(
            Entity villager,
            ServerPlayer player,
            String categoryTag,
            Map<RelationshipDimension, Float> rawDeltas,
            boolean explicitRomanticAction) {
        if (villager == null || player == null || villager.getServer() == null) {
            return inspect(null, villager, player);
        }
        MinecraftServer server = villager.getServer();
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        UUID canonicalId = dev.otectus.mcaconversations.social.CanonicalActorIds.of(villager);
        RelationshipSavedData data = RelationshipSavedData.get(server);
        RelationshipRecord record = data.getOrCreate(canonicalId, player.getUUID());

        boolean offCooldown = (nowTick - record.lastGainTick()) >= COOLDOWN_TICKS || record.lastGainTick() == 0L;
        float progressionMult = 1.0F;
        try {
            progressionMult = Math.max(0.0F, (float) dev.otectus.mcaconversations.McaConversationsConfig
                    .relationshipProgressionMultiplier());
            var policyProviders = dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry
                    .instance().packPolicyProviders();
            for (var provider : policyProviders) {
                var policy = provider.resolvePolicy(server);
                if (policy != null && policy.relationshipGainMultiplier().isPresent()) {
                    progressionMult *= Math.max(0.0F, Math.min(4.0F, policy.relationshipGainMultiplier().get().floatValue()));
                }
            }
        } catch (Throwable ignored) {
        }
        float scale = offCooldown ? record.computeGainMultiplier(categoryTag, today) * progressionMult : 0.0F;
        boolean romanceEligible = McaCompat.isRomanceEligible(villager, player);

        float oldTrust = record.get(RelationshipDimension.TRUST);
        float oldFam = record.get(RelationshipDimension.FAMILIARITY);
        boolean wasFriend = record.hasRole(RelationshipRole.FRIEND);
        boolean anyGain = false;

        if (rawDeltas != null && !rawDeltas.isEmpty()) {
            for (Map.Entry<RelationshipDimension, Float> entry : rawDeltas.entrySet()) {
                RelationshipDimension dim = entry.getKey();
                float delta = entry.getValue() == null ? 0.0F : entry.getValue();
                if (dim == null || delta == 0.0F) {
                    continue;
                }
                if (dim == RelationshipDimension.ROMANTIC_INTEREST && delta > 0.0F) {
                    if (!explicitRomanticAction || !romanceEligible) {
                        continue; // Hard gate: adult & eligible & explicit flirt/romantic action only
                    }
                }
                float effectiveDelta = delta > 0.0F ? delta * scale : delta;
                if (Math.abs(effectiveDelta) > 0.0001F) {
                    record.add(dim, effectiveDelta);
                    anyGain = true;
                }
            }
        }
        // Passive small familiarity growth on new dialogue turns (diminishes cleanly per day)
        if (offCooldown && scale > 0.0F && (rawDeltas == null || !rawDeltas.containsKey(RelationshipDimension.FAMILIARITY))) {
            record.add(RelationshipDimension.FAMILIARITY, 0.03F * scale);
            anyGain = true;
        }

        record.recordInteractionMetadata(categoryTag, today, nowTick, anyGain);
        int hearts = McaCompat.getHearts(player, villager);
        boolean marriedTo = McaCompat.isMarriedToPlayer(villager, player.getUUID());
        boolean engagedWith = McaCompat.isEngagedWith(villager, player.getUUID());
        boolean promisedTo = McaCompat.isPromisedTo(villager, player.getUUID());
        boolean relative = player.serverLevel() != null
                && (McaCompat.isRelative(player.serverLevel(), canonicalId, player.getUUID())
                || (!canonicalId.equals(villager.getUUID())
                        && McaCompat.isRelative(player.serverLevel(), villager.getUUID(), player.getUUID())));

        syncAuthoritativeRoles(record, hearts, true, marriedTo, engagedWith, promisedTo, relative);
        if (explicitRomanticAction && romanceEligible) {
            float rom = record.get(RelationshipDimension.ROMANTIC_INTEREST);
            if (rom >= 0.55F
                    && (record.courtshipStage() == CourtshipStage.NONE
                    || record.courtshipStage() == CourtshipStage.INTERESTED)) {
                record.setCourtshipStage(CourtshipStage.COURTING);
            } else if (rom >= 0.25F && record.courtshipStage() == CourtshipStage.NONE) {
                record.setCourtshipStage(CourtshipStage.INTERESTED);
            }
        }
        data.markModified();

        if (!wasFriend && record.hasRole(RelationshipRole.FRIEND)) {
            SocialEventBus.emit(SocialEventType.FRIENDSHIP_MILESTONE_REACHED, SOURCE_REL,
                    Optional.of(canonicalId), Optional.of(player.getUUID()),
                    Set.of(canonicalId, player.getUUID()), Optional.empty(),
                    today, nowTick, SocialEventVisibility.PARTICIPANTS_ONLY,
                    Map.of("role", "friend", "target", "friendship:friend"));
        }
        float trustDelta = record.get(RelationshipDimension.TRUST) - oldTrust;
        if (Math.abs(trustDelta) >= 0.10F || (oldFam < 0.25F && record.get(RelationshipDimension.FAMILIARITY) >= 0.25F)) {
            SocialEventBus.emit(SocialEventType.TRUST_CHANGED, SOURCE_REL,
                    Optional.of(canonicalId), Optional.of(player.getUUID()),
                    Set.of(canonicalId, player.getUUID()), Optional.empty(),
                    today, nowTick, SocialEventVisibility.PARTICIPANTS_ONLY,
                    Map.of("delta", Float.toString(trustDelta)));
        }

        String state = McaCompat.relationshipState(villager).orElse("single");
        return record.toApiView(canonicalId, player.getUUID(), hearts, state);
    }

    /** Assigns or clears explicit contextual roles such as MENTOR, APPRENTICE, NEIGHBOR, BUSINESS_ASSOCIATE. */
    public static void assignRole(MinecraftServer server, UUID villagerId, UUID playerId,
                                  RelationshipRole role, boolean present) {
        if (server == null || villagerId == null || playerId == null || role == null) {
            return;
        }
        RelationshipSavedData data = RelationshipSavedData.get(server);
        RelationshipRecord record = data.getOrCreate(villagerId, playerId);
        boolean changed = present ? record.addRole(role) : record.removeRole(role);
        if (changed) {
            data.markModified();
        }
    }

    public static void syncAuthoritativeRoles(
            RelationshipRecord record,
            int mcaHearts,
            boolean marriedToPlayer,
            boolean engagedWithPlayer,
            boolean promisedToPlayer,
            boolean relative) {
        syncAuthoritativeRoles(record, mcaHearts, true, marriedToPlayer, engagedWithPlayer, promisedToPlayer, relative);
    }

    public static void syncAuthoritativeRoles(
            RelationshipRecord record,
            int mcaHearts,
            boolean heartsAuthoritative,
            boolean marriedToPlayer,
            boolean engagedWithPlayer,
            boolean promisedToPlayer,
            boolean relative) {
        if (record == null) {
            return;
        }
        float fam = record.get(RelationshipDimension.FAMILIARITY);
        float aff = record.get(RelationshipDimension.AFFECTION);
        float trust = record.get(RelationshipDimension.TRUST);
        float prof = record.get(RelationshipDimension.PROFESSIONAL_CONFIDENCE);
        float riv = record.get(RelationshipDimension.RIVALRY);
        float res = record.get(RelationshipDimension.RESENTMENT);

        if (fam >= 0.12F || record.interactionCount() >= 1
                || (heartsAuthoritative && (mcaHearts >= 10 || mcaHearts <= -10))) {
            record.removeRole(RelationshipRole.STRANGER);
            record.addRole(RelationshipRole.ACQUAINTANCE);
        }

        // Negative / hostile heart & resentment roles (prevents -100 hearts showing "Acquaintance").
        boolean adversary = (heartsAuthoritative && mcaHearts <= -50) || (res >= 0.75F && trust <= -0.35F);
        boolean rival = !adversary && ((heartsAuthoritative && mcaHearts <= -20) || riv >= 0.45F || res >= 0.50F);
        if (adversary) {
            record.addRole(RelationshipRole.ADVERSARY);
            record.removeRole(RelationshipRole.RIVAL);
            record.removeRole(RelationshipRole.FRIEND);
            record.removeRole(RelationshipRole.CLOSE_FRIEND);
            record.removeRole(RelationshipRole.CONFIDANT);
        } else {
            record.removeRole(RelationshipRole.ADVERSARY);
        }
        if (rival) {
            record.addRole(RelationshipRole.RIVAL);
            record.removeRole(RelationshipRole.CLOSE_FRIEND);
            record.removeRole(RelationshipRole.CONFIDANT);
            if (heartsAuthoritative && mcaHearts <= -20) {
                record.removeRole(RelationshipRole.FRIEND);
            }
        } else {
            record.removeRole(RelationshipRole.RIVAL);
        }

        // Positive progression aligned with MCA hearts + dimensions, WITH demotion on drops.
        // When hearts are not authoritative (unloaded villager), preserve existing heart-earned roles
        // unless rival/adversary conditions invalidate them.
        if (heartsAuthoritative) {
            if (!adversary && !rival && mcaHearts >= 0
                    && ((fam >= 0.40F && (aff >= 0.30F || mcaHearts >= 35)) || mcaHearts >= 45)) {
                record.addRole(RelationshipRole.FRIEND);
            } else if (mcaHearts < 0 || (mcaHearts < 15 && fam < 0.35F)) {
                record.removeRole(RelationshipRole.FRIEND);
            }
            if (!adversary && !rival && mcaHearts >= 0
                    && (mcaHearts >= 65
                    || (fam >= 0.65F && (aff >= 0.50F || mcaHearts >= 55) && trust >= 0.35F))) {
                record.addRole(RelationshipRole.CLOSE_FRIEND);
            } else if (mcaHearts < 0 || (mcaHearts < 40 && fam < 0.55F)) {
                record.removeRole(RelationshipRole.CLOSE_FRIEND);
            }
            if (!adversary && !rival && mcaHearts >= 0
                    && (mcaHearts >= 80
                    || (trust >= 0.70F && fam >= 0.60F && res < 0.25F))) {
                record.addRole(RelationshipRole.CONFIDANT);
            } else if (mcaHearts < 0 || (mcaHearts < 50 && trust < 0.55F)) {
                record.removeRole(RelationshipRole.CONFIDANT);
            }
        } else if (!adversary && !rival) {
            if (fam >= 0.40F && aff >= 0.30F) {
                record.addRole(RelationshipRole.FRIEND);
            }
            if (fam >= 0.65F && aff >= 0.50F && trust >= 0.35F) {
                record.addRole(RelationshipRole.CLOSE_FRIEND);
            }
            if (trust >= 0.70F && fam >= 0.60F && res < 0.25F) {
                record.addRole(RelationshipRole.CONFIDANT);
            }
        }
        if (prof >= 0.45F) {
            record.addRole(RelationshipRole.BUSINESS_ASSOCIATE);
        }
        if (relative) {
            record.addRole(RelationshipRole.FAMILY_MEMBER);
        }
        if (marriedToPlayer) {
            record.addRole(RelationshipRole.ROMANTIC_PARTNER);
            record.removeRole(RelationshipRole.FORMER_PARTNER);
            record.setCourtshipStage(CourtshipStage.PARTNERED);
        } else if (engagedWithPlayer) {
            record.setCourtshipStage(CourtshipStage.ENGAGED);
        } else if (promisedToPlayer) {
            record.setCourtshipStage(CourtshipStage.PROMISED);
        } else if (record.courtshipStage() == CourtshipStage.PARTNERED) {
            record.removeRole(RelationshipRole.ROMANTIC_PARTNER);
            record.addRole(RelationshipRole.FORMER_PARTNER);
            record.setCourtshipStage(CourtshipStage.FORMER_PARTNER);
        } else if (record.courtshipStage() == CourtshipStage.ENGAGED
                || record.courtshipStage() == CourtshipStage.PROMISED) {
            float rom = record.get(RelationshipDimension.ROMANTIC_INTEREST);
            record.setCourtshipStage(rom >= 0.25F ? CourtshipStage.INTERESTED : CourtshipStage.NONE);
        }
    }

    /** Dialogue condition parser for {@code conversations_relationship_v2}. */
    public record DimensionCondition(Map<RelationshipDimension, Float> mins, Map<RelationshipDimension, Float> maxes) {
        public static DimensionCondition fromJson(JsonElement json) {
            if (json == null || !json.isJsonObject()) {
                throw new IllegalArgumentException("conversations_relationship_v2 expects a JSON object");
            }
            JsonObject obj = json.getAsJsonObject();
            EnumMap<RelationshipDimension, Float> mins = new EnumMap<>(RelationshipDimension.class);
            EnumMap<RelationshipDimension, Float> maxes = new EnumMap<>(RelationshipDimension.class);
            if (obj.has("min")) {
                if (!obj.get("min").isJsonObject()) {
                    throw new IllegalArgumentException("conversations_relationship_v2.min expects an object");
                }
                for (Map.Entry<String, JsonElement> e : obj.getAsJsonObject("min").entrySet()) {
                    RelationshipDimension dim = RelationshipDimension.byKey(e.getKey())
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Unknown relationship dimension in min: " + e.getKey()));
                    mins.put(dim, e.getValue().getAsFloat());
                }
            }
            if (obj.has("max")) {
                if (!obj.get("max").isJsonObject()) {
                    throw new IllegalArgumentException("conversations_relationship_v2.max expects an object");
                }
                for (Map.Entry<String, JsonElement> e : obj.getAsJsonObject("max").entrySet()) {
                    RelationshipDimension dim = RelationshipDimension.byKey(e.getKey())
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Unknown relationship dimension in max: " + e.getKey()));
                    maxes.put(dim, e.getValue().getAsFloat());
                }
            }
            if (mins.isEmpty() && maxes.isEmpty()) {
                throw new IllegalArgumentException("conversations_relationship_v2 requires at least one min/max bound");
            }
            return new DimensionCondition(Map.copyOf(mins), Map.copyOf(maxes));
        }

        public boolean matches(RelationshipView view) {
            if (view == null) {
                return false;
            }
            for (Map.Entry<RelationshipDimension, Float> e : mins.entrySet()) {
                if (valueOf(view, e.getKey()) < e.getValue()) {
                    return false;
                }
            }
            for (Map.Entry<RelationshipDimension, Float> e : maxes.entrySet()) {
                if (valueOf(view, e.getKey()) > e.getValue()) {
                    return false;
                }
            }
            return true;
        }
    }

    /** Dialogue condition parser for {@code conversations_role_v2}. */
    public record RoleCondition(Set<String> anyOf, Set<String> noneOf) {
        public static RoleCondition fromJson(JsonElement json) {
            if (json == null || json.isJsonNull()) {
                throw new IllegalArgumentException("conversations_role_v2 expects a role or object");
            }
            if (json.isJsonPrimitive()) {
                String role = RelationshipRole.byKey(json.getAsString())
                        .map(RelationshipRole::key)
                        .orElseThrow(() -> new IllegalArgumentException("Unknown role: " + json.getAsString()));
                return new RoleCondition(Set.of(role), Set.of());
            }
            if (!json.isJsonObject()) {
                throw new IllegalArgumentException("conversations_role_v2 expects a role string or object");
            }
            JsonObject obj = json.getAsJsonObject();
            Set<String> any = new LinkedHashSet<>();
            Set<String> none = new LinkedHashSet<>();
            if (obj.has("any_of")) {
                if (!obj.get("any_of").isJsonArray()) {
                    throw new IllegalArgumentException("conversations_role_v2.any_of expects an array");
                }
                for (JsonElement e : obj.getAsJsonArray("any_of")) {
                    String role = RelationshipRole.byKey(e.getAsString())
                            .map(RelationshipRole::key)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown role in any_of: " + e.getAsString()));
                    any.add(role);
                }
            }
            if (obj.has("not")) {
                if (!obj.get("not").isJsonArray()) {
                    throw new IllegalArgumentException("conversations_role_v2.not expects an array");
                }
                for (JsonElement e : obj.getAsJsonArray("not")) {
                    String role = RelationshipRole.byKey(e.getAsString())
                            .map(RelationshipRole::key)
                            .orElseThrow(() -> new IllegalArgumentException("Unknown role in not: " + e.getAsString()));
                    none.add(role);
                }
            }
            if (any.isEmpty() && none.isEmpty()) {
                throw new IllegalArgumentException("conversations_role_v2 requires at least one role in any_of or not");
            }
            return new RoleCondition(Set.copyOf(any), Set.copyOf(none));
        }

        public boolean matches(RelationshipView view) {
            if (view == null) {
                return false;
            }
            for (String blocked : noneOf) {
                if (view.activeRoles().contains(blocked)) {
                    return false;
                }
            }
            if (anyOf.isEmpty()) {
                return true;
            }
            for (String req : anyOf) {
                if (view.activeRoles().contains(req)) {
                    return true;
                }
            }
            return false;
        }
    }

    private static float valueOf(RelationshipView v, RelationshipDimension dim) {
        return switch (dim) {
            case FAMILIARITY -> v.familiarity();
            case TRUST -> v.trust();
            case RESPECT -> v.respect();
            case AFFECTION -> v.affection();
            case PROFESSIONAL_CONFIDENCE -> v.professionalConfidence();
            case GRATITUDE -> v.gratitude();
            case RESENTMENT -> v.resentment();
            case RIVALRY -> v.rivalry();
            case ROMANTIC_INTEREST -> v.romanticInterest();
            case RELIABILITY -> v.reliability();
        };
    }

    private static RelationshipView emptyView(UUID villagerId, UUID playerId) {
        return new RelationshipView(villagerId, playerId, 0, "single",
                0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F,
                Set.of(RelationshipRole.STRANGER.key()), CourtshipStage.NONE.key(), 0L, 0);
    }
}
