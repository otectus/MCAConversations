package dev.otectus.mcaconversations.social.ambition;

import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Manages personal life aspirations cleanly separated from authoritative world simulation.
 */
public final class AmbitionManager {

    private static final ResourceLocation SOURCE_AMBITION = ResourceLocation.tryBuild("mcaconversations", "ambition");

    private AmbitionManager() {
    }

    /** Lazily computes or fetches a villager's active aspiration. Never pretends unconfirmed completion. */
    public static Optional<AmbitionRecord> getOrAssign(MinecraftServer server, Entity villager) {
        if (server == null || villager == null) {
            return Optional.empty();
        }
        AmbitionSavedData data = AmbitionSavedData.get(server);
        Optional<AmbitionRecord> existing = data.peek(villager.getUUID());
        if (existing.isPresent()) {
            return existing;
        }
        long today = WorldClock.gameDay(server);
        AmbitionKind chosen = deriveInitialAmbition(villager);
        AmbitionRecord created = new AmbitionRecord(chosen, AmbitionRecord.Stage.ASPIRING, today, today, Optional.empty());
        data.put(villager.getUUID(), created);
        return Optional.of(created);
    }

    public static AmbitionKind deriveInitialAmbition(Entity villager) {
        String age = McaCompat.getAgeGroup(villager).orElse("adult");
        if ("baby".equals(age) || "toddler".equals(age) || "child".equals(age)) {
            return AmbitionKind.FORM_FRIENDSHIPS;
        }
        if ("teen".equals(age)) {
            return AmbitionKind.LEARN_PROFESSION;
        }
        String prof = McaCompat.getProfessionId(villager).orElse("");
        PersonalityVector vec = Identity.personalityVector(villager);
        if (prof.contains("cleric")) {
            return AmbitionKind.PURSUE_RELIGION;
        }
        if (vec.get(PersonalityDimension.AMBITION) >= 0.35F) {
            return prof.isEmpty() || prof.endsWith("none") ? AmbitionKind.ESTABLISH_BUSINESS : AmbitionKind.IMPROVE_WORKSHOP;
        }
        if (vec.get(PersonalityDimension.CURIOSITY) >= 0.35F) {
            return AmbitionKind.TRAVEL_SETTLEMENT;
        }
        if (vec.get(PersonalityDimension.EMPATHY) >= 0.35F) {
            return AmbitionKind.RAISE_FAMILY;
        }
        int pick = Math.floorMod(villager.getUUID().hashCode(), 4);
        return switch (pick) {
            case 0 -> AmbitionKind.SAVE_FOR_HOME;
            case 1 -> AmbitionKind.FORM_FRIENDSHIPS;
            case 2 -> AmbitionKind.IMPROVE_WORKSHOP;
            default -> AmbitionKind.SEEK_APPRENTICE;
        };
    }

    /**
     * Marks an ambition realized ONLY when an authoritative simulation or world check provides
     * non-blank verified proof (e.g. "mca:building:bakery_id_3"). Returns false otherwise.
     */
    public static boolean markWorldConfirmedRealized(
            MinecraftServer server,
            UUID villagerId,
            AmbitionKind kind,
            ResourceLocation confirmingMod,
            String proofKey) {
        if (server == null || villagerId == null || kind == null
                || confirmingMod == null || proofKey == null || proofKey.isBlank()) {
            return false;
        }
        long today = WorldClock.gameDay(server);
        long nowTick = WorldClock.gameTime(server);
        AmbitionSavedData data = AmbitionSavedData.get(server);
        AmbitionRecord current = data.peek(villagerId)
                .orElse(new AmbitionRecord(kind, AmbitionRecord.Stage.PURSUING, today, today, Optional.empty()));
        if (current.kind() != kind) {
            return false;
        }
        String qualifiedEvidence = confirmingMod + "|" + proofKey.trim();
        AmbitionRecord realized = new AmbitionRecord(
                kind, AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED,
                current.startedDay(), today, Optional.of(qualifiedEvidence));
        data.put(villagerId, realized);

        SocialEventBus.emit(SocialEventType.PERSONAL_MILESTONE_ACHIEVED, confirmingMod,
                Optional.of(villagerId), Optional.empty(), Set.of(villagerId), Optional.empty(),
                today, nowTick, SocialEventVisibility.LOCAL_SETTLEMENT,
                Map.of("ambition", kind.key(), "evidence", qualifiedEvidence));
        return true;
    }
}
