package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadIdentityView;
import dev.otectus.mcaconversations.compat.HeartsteadPetZooView;
import dev.otectus.mcaconversations.compat.HeartsteadRpgView;
import dev.otectus.mcaconversations.compat.HeartsteadSnapshot;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import net.minecraft.world.entity.Entity;

import java.util.EnumMap;
import java.util.Map;

/**
 * Computes bounded, deterministic additive personality facet modifiers from Heartstead traits,
 * skills, tastes, pets, and RPG identity without mutating or regenerating saved identities.
 */
public final class HeartsteadPersonalityBridge {

    private HeartsteadPersonalityBridge() {
    }

    public static Map<PersonalityDimension, Float> additiveFacets(@NullableOrEmpty Entity villager) {
        if (villager == null || !McaConversationsConfig.heartsteadPersonalityFacets()
                || !Heartstead.active()) {
            return Map.of();
        }
        return additiveFacetsFromSnapshot(Heartstead.snapshot(villager, null));
    }

    /** Pure deterministic mapping from a Heartstead snapshot to bounded {@code [-0.25, +0.25]} modifiers. */
    public static Map<PersonalityDimension, Float> additiveFacetsFromSnapshot(HeartsteadSnapshot s) {
        if (s == null || !s.known() || !McaConversationsConfig.heartsteadPersonalityFacets()) {
            return Map.of();
        }
        EnumMap<PersonalityDimension, Float> mods = new EnumMap<>(PersonalityDimension.class);
        HeartsteadIdentityView id = s.identity();
        if (id.known()) {
            if ("social".equals(id.favTaste1()) || "social".equals(id.favTaste2())
                    || id.skillLevel("carisma") >= 3) {
                add(mods, PersonalityDimension.SOCIABILITY, 0.12F);
                add(mods, PersonalityDimension.EXPRESSIVENESS, 0.08F);
            }
            if (id.skillLevel("comedia") >= 3) {
                add(mods, PersonalityDimension.HUMOR, 0.15F);
            }
            if (id.skillLevel("lectura") >= 3 || "books".equals(id.favTaste1())) {
                add(mods, PersonalityDimension.CURIOSITY, 0.12F);
                add(mods, PersonalityDimension.PATIENCE, 0.08F);
            }
            if (id.skillLevel("espiritualidad") >= 3) {
                add(mods, PersonalityDimension.EMPATHY, 0.10F);
                add(mods, PersonalityDimension.TRADITIONALISM, 0.08F);
            }
            if (id.skillLevel("cocina") >= 3 || id.skillLevel("mineria") >= 3) {
                add(mods, PersonalityDimension.AMBITION, 0.08F);
            }
            if ("night".equals(id.chronotype())) {
                add(mods, PersonalityDimension.RESERVEDNESS, 0.08F);
            }
        }
        HeartsteadPetZooView pet = s.petZoo();
        if (pet.known() && pet.hasPet()) {
            add(mods, PersonalityDimension.EMPATHY, 0.10F);
            add(mods, PersonalityDimension.LOYALTY, 0.08F);
        }
        HeartsteadRpgView rpg = s.rpg();
        if (rpg.known() && rpg.isCombatant()) {
            add(mods, PersonalityDimension.CONFIDENCE, 0.12F);
            add(mods, PersonalityDimension.RISK_TOLERANCE, 0.12F);
            if (rpg.soldier()) {
                add(mods, PersonalityDimension.LOYALTY, 0.10F);
            }
        }
        return Map.copyOf(mods);
    }

    private static void add(EnumMap<PersonalityDimension, Float> map, PersonalityDimension dim, float delta) {
        float next = Math.max(-0.25F, Math.min(0.25F, map.getOrDefault(dim, 0.0F) + delta));
        map.put(dim, next);
    }

    private @interface NullableOrEmpty {
    }
}
