package dev.otectus.mcaconversations.compat.supernatural;

import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver;
import dev.otectus.mcaconversations.compat.vampirism.VampirismCompat;
import dev.otectus.mcaconversations.compat.vampirism.VampirismSnapshot;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat;
import dev.otectus.mcaconversations.compat.werewolves.WerewolvesSnapshot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Authoritative precedence and privacy-aware identity resolver across MCA villagers, Mob
 * Compatibility backing persons, Townstead WildCostume replacements, native Vampirism/Werewolves
 * service NPCs, hostile mobs, and eligible native faction NPCs.
 */
public final class SupernaturalIdentityResolver {

    public enum Kind {
        MCA_VILLAGER,
        MOB_COMPAT_BACKED,
        TOWNSTEAD_WILD_COSTUME,
        NATIVE_VAMPIRISM_HUNTER,
        NATIVE_VAMPIRISM_VAMPIRE,
        NATIVE_WEREWOLF_HUMAN,
        NATIVE_SERVICE_NPC,
        HOSTILE_OR_INELIGIBLE
    }

    public record Resolution(
            Kind kind,
            boolean canOpenNativeDialogue,
            boolean canUseChatMode,
            String reason,
            @Nullable Entity backingPerson,
            VampirismSnapshot vampirism,
            WerewolvesSnapshot werewolves) {
    }

    private static final String TOWNSTEAD_WILD_COSTUME = "com.aetherianartificer.townstead.replace.WildCostume";
    private static volatile boolean wildCostumeProbed;
    private static volatile Method wildCostumeHasMethod;
    private static volatile Method wildCostumePersonMethod;

    private SupernaturalIdentityResolver() {
    }

    public static Resolution resolve(@Nullable Entity entity, @Nullable Player viewer) {
        if (entity == null) {
            return new Resolution(
                    Kind.HOSTILE_OR_INELIGIBLE, false, false, "null_entity",
                    null, VampirismSnapshot.ABSENT, WerewolvesSnapshot.ABSENT);
        }
        boolean alive = entity.isAlive() && !entity.isRemoved();
        boolean sleeping = entity instanceof LivingEntity living && living.isSleeping();
        boolean townsteadCanTalk = Townstead.canTalk(entity);
        boolean isMca = McaCompat.isMcaVillager(entity);

        Optional<MobCompatProfile> mobCompatProfile = MobCompatResolver.profileOf(entity);
        boolean isMobCompatBacked = mobCompatProfile.isPresent();

        boolean isWildCostume = hasWildCostume(entity);
        Entity wildCostumePerson = isWildCostume ? wildCostumePerson(entity) : null;

        VampirismSnapshot vamp = VampirismCompat.snapshot(entity, viewer);
        WerewolvesSnapshot were = WerewolvesCompat.snapshot(entity, viewer);

        return resolvePure(
                alive,
                sleeping,
                townsteadCanTalk,
                isMca,
                isMobCompatBacked,
                isWildCostume,
                wildCostumePerson,
                VampirismCompat.nativeDialogueEnabled(),
                WerewolvesCompat.nativeDialogueEnabled(),
                vamp,
                were);
    }

    /**
     * Pure precedence resolver used by both runtime code and isolated JUnit fixtures.
     */
    public static Resolution resolvePure(
            boolean alive,
            boolean sleeping,
            boolean townsteadCanTalk,
            boolean isMcaVillager,
            boolean isMobCompatBacked,
            boolean isWildCostume,
            @Nullable Entity wildCostumePerson,
            boolean vampirismNativeDialogueEnabled,
            boolean werewolvesNativeDialogueEnabled,
            @Nullable VampirismSnapshot vampSnapshot,
            @Nullable WerewolvesSnapshot wereSnapshot) {

        VampirismSnapshot vamp = vampSnapshot == null ? VampirismSnapshot.ABSENT : vampSnapshot;
        WerewolvesSnapshot were = wereSnapshot == null ? WerewolvesSnapshot.ABSENT : wereSnapshot;

        if (!alive || sleeping) {
            return new Resolution(
                    Kind.HOSTILE_OR_INELIGIBLE, false, false, "inactive_or_sleeping",
                    null, vamp, were);
        }
        if (!townsteadCanTalk || (were.loaded() && !were.speakerCanTalk())) {
            return new Resolution(
                    Kind.HOSTILE_OR_INELIGIBLE, false, false, "transformed_or_cannot_talk",
                    null, vamp, were);
        }
        if (isMcaVillager) {
            return new Resolution(
                    Kind.MCA_VILLAGER, false, true, "mca_villager_owner",
                    null, vamp, were);
        }
        if (isMobCompatBacked) {
            return new Resolution(
                    Kind.MOB_COMPAT_BACKED, false, false, "mobcompat_owner",
                    null, vamp, were);
        }
        if (isWildCostume) {
            return new Resolution(
                    Kind.TOWNSTEAD_WILD_COSTUME, false, false, "townstead_wild_costume",
                    wildCostumePerson, vamp, were);
        }
        if (vamp.speakerIsServiceNpc() || were.speakerIsTaskMaster()) {
            return new Resolution(
                    Kind.NATIVE_SERVICE_NPC, false, false, "native_service_npc",
                    null, vamp, were);
        }
        if (were.loaded() && were.speakerIsWerewolf()) {
            if (were.speakerTransformed() || !were.speakerHumanLike() || were.speakerIsAlpha()
                    || vamp.speakerHostileToViewer()) {
                return new Resolution(
                        Kind.HOSTILE_OR_INELIGIBLE, false, false, "werewolf_transformed_or_hostile",
                        null, vamp, were);
            }
            if (!werewolvesNativeDialogueEnabled) {
                return new Resolution(
                        Kind.HOSTILE_OR_INELIGIBLE, false, false, "werewolves_native_dialogue_disabled",
                        null, vamp, were);
            }
            return new Resolution(
                    Kind.NATIVE_WEREWOLF_HUMAN, true, true, "eligible_human_werewolf",
                    null, vamp, were);
        }
        if (vamp.loaded() && (vamp.speakerIsHunter() || vamp.speakerIsVampire())) {
            if (vamp.speakerIsHostileNpc() || vamp.speakerHostileToViewer()) {
                return new Resolution(
                        Kind.HOSTILE_OR_INELIGIBLE, false, false, "vampirism_hostile_or_boss",
                        null, vamp, were);
            }
            if (!vampirismNativeDialogueEnabled) {
                return new Resolution(
                        Kind.HOSTILE_OR_INELIGIBLE, false, false, "vampirism_native_dialogue_disabled",
                        null, vamp, were);
            }
            Kind kind = vamp.speakerIsHunter()
                    ? Kind.NATIVE_VAMPIRISM_HUNTER
                    : Kind.NATIVE_VAMPIRISM_VAMPIRE;
            return new Resolution(
                    kind, true, true,
                    kind == Kind.NATIVE_VAMPIRISM_HUNTER ? "eligible_hunter" : "eligible_vampire",
                    null, vamp, were);
        }
        return new Resolution(
                Kind.HOSTILE_OR_INELIGIBLE, false, false, "unsupported_entity",
                null, vamp, were);
    }

    private static boolean hasWildCostume(Entity entity) {
        probeWildCostume();
        if (wildCostumeHasMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(wildCostumeHasMethod.invoke(null, entity));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    private static Entity wildCostumePerson(Entity entity) {
        probeWildCostume();
        if (wildCostumePersonMethod == null || !(entity instanceof net.minecraft.world.entity.Mob mob)) {
            return null;
        }
        try {
            Object person = wildCostumePersonMethod.invoke(null, mob);
            return person instanceof Entity e ? e : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void probeWildCostume() {
        if (wildCostumeProbed) {
            return;
        }
        synchronized (SupernaturalIdentityResolver.class) {
            if (wildCostumeProbed) {
                return;
            }
            try {
                boolean townsteadLoaded = net.minecraftforge.fml.ModList.get() != null
                        && net.minecraftforge.fml.ModList.get().isLoaded("townstead");
                if (townsteadLoaded) {
                    Class<?> wc = Class.forName(TOWNSTEAD_WILD_COSTUME, false,
                            SupernaturalIdentityResolver.class.getClassLoader());
                    wildCostumeHasMethod = wc.getMethod("has", Entity.class);
                    wildCostumePersonMethod = wc.getMethod("person", net.minecraft.world.entity.Mob.class);
                }
            } catch (Throwable ignored) {
            }
            wildCostumeProbed = true;
        }
    }
}
