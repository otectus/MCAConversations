package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.compat.QuestsBridge;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Reflection-only ecosystem facade for MCA: Quests (including 2.0.0 world-aware {@code NarrativeApi}
 * &amp; {@code IntegrationContracts} when installed), never bypassing authoritative quest validation.
 */
public final class QuestsNarrativeBridge {

    private static volatile Class<?> narrativeApiClass;
    private static volatile Method canAcceptHintMethod;

    private QuestsNarrativeBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        boolean loaded = IntegrationRegistry.isModLoaded("mcaquests");
        if (!loaded) {
            narrativeApiClass = null;
            canAcceptHintMethod = null;
            return new IntegrationRegistry.Entry("mca_quests", "mcaquests", "MCA: Quests",
                    IntegrationStatus.ABSENT, "Mod not installed; standalone quest state inactive.");
        }
        Optional<Class<?>> api2 = IntegrationRegistry.findClass(
                "dev.otectus.mcaquests.api.narrative.NarrativeApi",
                "dev.otectus.mcaquests.api.integration.IntegrationContracts");
        narrativeApiClass = api2.orElse(null);
        Optional<Method> opportunitiesMethod = api2.flatMap(
                c -> IntegrationRegistry.findMethodByNameAndArity(c, "availableOpportunities", 1));
        canAcceptHintMethod = api2.flatMap(c -> IntegrationRegistry.findMethodByNameAndArity(c, "hasNarrativeOpportunity", 2))
                .orElse(null);

        if (QuestsBridge.isAvailable() || api2.isPresent()) {
            String detail = api2.isPresent()
                    ? (opportunitiesMethod.isPresent()
                        ? "Bound Quests 2.0 NarrativeApi + core queries."
                        : "Bound Quests 2.0 contracts + core queries.")
                    : "Bound MCA: Quests 1.x queries.";
            return new IntegrationRegistry.Entry("mca_quests", "mcaquests", "MCA: Quests",
                    IntegrationStatus.ACTIVE, detail);
        }
        return new IntegrationRegistry.Entry("mca_quests", "mcaquests", "MCA: Quests",
                IntegrationStatus.DEGRADED, "MCA: Quests mod present but query facade not registered.");
    }

    public static boolean hasEligibleOpportunity(ServerPlayer player, Entity villager) {
        if (player == null || villager == null) {
            return false;
        }
        QuestsBridge.QuestQueries queries = QuestsBridge.queries();
        if (QuestsBridge.isAvailable() && queries != null) {
            try {
                if (queries.hasEligibleOffer(player, villager) || queries.hasReadyTurnIn(player, villager, true)) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        if (canAcceptHintMethod != null) {
            try {
                Object res = canAcceptHintMethod.invoke(null, player, villager);
                return Boolean.TRUE.equals(res);
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    public static int activeQuestsWithVillager(ServerPlayer player, Entity villager) {
        if (player == null || villager == null || !QuestsBridge.isAvailable() || QuestsBridge.queries() == null) {
            return 0;
        }
        try {
            return QuestsBridge.queries().hasActive(player, villager, true, 1) ? 1 : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    public static Optional<Class<?>> narrativeApiClass() {
        return Optional.ofNullable(narrativeApiClass);
    }
}
