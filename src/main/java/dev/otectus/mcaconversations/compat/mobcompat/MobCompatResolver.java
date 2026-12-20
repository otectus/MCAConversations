package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraft.world.entity.Entity;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side facade resolving MobCompat species, roles, surrender/redemption state, and
 * category/gate eligibility while respecting {@code [mobcompat]} configuration switches.
 */
public final class MobCompatResolver {

    private MobCompatResolver() {
    }

    public static boolean enabled() {
        return McaConversationsConfig.mobCompatEnabled() && MobCompatBridge.isLoaded();
    }

    public static Optional<MobCompatProfile> profileOf(Entity villager) {
        if (villager == null || !enabled()) {
            return Optional.empty();
        }
        return MobCompatBridge.resolve(villager);
    }

    public static boolean shouldShowMobCompatCategory(Entity villager) {
        if (villager == null || !enabled() || !McaConversationsConfig.mobCompatTopicsEnabled()) {
            return false;
        }
        return profileOf(villager)
                .map(p -> (p.isSocialActive() || p.isCalmlySurrendered()) && isFamilyTopicsEnabled(p.species()))
                .orElse(false);
    }

    public static boolean isFamilyTopicsEnabled(MobCompatSpecies species) {
        if (species == MobCompatSpecies.FANTASY_FACTION) {
            return McaConversationsConfig.mobCompatFantasyFactionsTopics();
        }
        if (species == MobCompatSpecies.MILLAGER) {
            return McaConversationsConfig.mobCompatMillagerTopics();
        }
        return true;
    }

    public static boolean isFamilyVoicesEnabled(MobCompatSpecies species) {
        if (species == MobCompatSpecies.FANTASY_FACTION) {
            return McaConversationsConfig.mobCompatFantasyFactionsVoices();
        }
        if (species == MobCompatSpecies.MILLAGER) {
            return McaConversationsConfig.mobCompatMillagerVoices();
        }
        return true;
    }

    public static boolean matchesSubRoleIds(Entity villager, Set<String> subRoleIds) {
        if (subRoleIds == null || subRoleIds.isEmpty()) {
            return true;
        }
        return profileOf(villager)
                .map(p -> subRoleIds.contains(p.subRole().id().toLowerCase(Locale.ROOT)))
                .orElse(false);
    }

    public static boolean matchesAdapterIds(Entity villager, Set<String> adapterIds) {
        if (adapterIds == null || adapterIds.isEmpty()) {
            return true;
        }
        return profileOf(villager)
                .map(p -> {
                    String a = p.adapter() == null ? "" : p.adapter().trim().toLowerCase(Locale.ROOT);
                    int colon = a.indexOf(':');
                    String shortA = colon >= 0 ? a.substring(colon + 1) : a;
                    return adapterIds.contains(a) || adapterIds.contains(shortA);
                })
                .orElse(false);
    }

    public static boolean isCalmlySurrendered(Entity villager) {
        if (villager == null || !enabled()) {
            return false;
        }
        return MobCompatBridge.isCalmlySurrendered(villager);
    }

    public static boolean isRedeemed(Entity villager) {
        if (villager == null || !enabled()) {
            return false;
        }
        return MobCompatBridge.isRedeemedCharacter(villager);
    }

    /** Evaluates catalog {@code mobcompat_surrender_state} tokens against a resolved profile/player pair. */
    public static boolean matchesSurrenderState(Entity villager, Set<String> states, UUID playerId) {
        if (states == null || states.isEmpty()) {
            return true;
        }
        Optional<MobCompatProfile> opt = profileOf(villager);
        if (opt.isEmpty()) {
            return states.contains("none");
        }
        MobCompatProfile p = opt.get();
        for (String token : states) {
            if (token == null) {
                continue;
            }
            boolean match = switch (token.trim().toLowerCase(Locale.ROOT)) {
                case "calmly_surrendered", "surrendered" -> p.isCalmlySurrendered();
                case "retaliating" -> p.isRetaliating();
                case "redeemed" -> p.isRedeemedResident();
                case "ever_surrendered" -> p.hasSurrenderHistory();
                case "betrayed" -> p.betrayalCount() > 0;
                case "triggered_by_player" -> p.triggeredBy(playerId);
                case "none" -> !p.hasSurrenderHistory();
                default -> false;
            };
            if (match) {
                return true;
            }
        }
        return false;
    }

    public static boolean matchesSpeciesIds(Entity villager, Set<String> speciesIds) {
        if (speciesIds == null || speciesIds.isEmpty()) {
            return true;
        }
        return profileOf(villager)
                .map(p -> speciesIds.contains(p.species().id().toLowerCase(Locale.ROOT)))
                .orElse(false);
    }

    public static boolean matchesSpecies(Entity villager, Set<MobCompatSpecies> allowed) {
        if (allowed == null || allowed.isEmpty()) {
            return true;
        }
        return profileOf(villager)
                .map(p -> allowed.contains(p.species()))
                .orElse(false);
    }
}
