package dev.otectus.mcaconversations.compat.romantic;

import dev.otectus.mcaconversations.compat.RomanticExpansionCapability;
import dev.otectus.mcaconversations.compat.RomanticExpansionStatus;
import net.minecraft.world.entity.player.Player;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-reflection binding manifest for MCA: Romantic Expansion ({@code mcaromanticexpansion}).
 *
 * <p>All third-party class names stay in dotted string literals so no classloader resolves any
 * {@code com.xiaoshi2022.mcaromanticexpansion} type statically. Supports offline real-JAR probing via
 * {@link #probeAgainst(ClassLoader)}.
 */
public final class RomanticExpansionBinding {

    public static final String C_API = "com.xiaoshi2022.mcaromanticexpansion.api.RomanticExpansionAPI";
    public static final String C_AFFECTION_MGR = "com.xiaoshi2022.mcaromanticexpansion.api.IAffectionManager";
    public static final String C_RELATIONSHIP_MGR = "com.xiaoshi2022.mcaromanticexpansion.api.IRelationshipManager";
    public static final String C_UMBRELLA_MGR = "com.xiaoshi2022.mcaromanticexpansion.util.SharedUmbrellaManager";
    public static final String C_CARRY_RUNTIME = "com.xiaoshi2022.mcaromanticexpansion.util.CarryRuntime";
    public static final String C_MARRIAGE_CONFIG = "com.xiaoshi2022.mcaromanticexpansion.util.MarriageConfig";
    public static final String C_PREGNANCY_MGR = "com.xiaoshi2022.mcaromanticexpansion.util.PregnancyManager";

    public static final String C_EVT_PROPOSAL_SENT = "com.xiaoshi2022.mcaromanticexpansion.api.event.ProposalSentEvent";
    public static final String C_EVT_PROPOSAL_RESP = "com.xiaoshi2022.mcaromanticexpansion.api.event.ProposalRespondedEvent";
    public static final String C_EVT_MARRIAGE_CHANGED = "com.xiaoshi2022.mcaromanticexpansion.api.event.MarriageChangedEvent";
    public static final String C_EVT_AFFECTION_CHANGED = "com.xiaoshi2022.mcaromanticexpansion.api.event.AffectionChangedEvent";
    public static final String C_EVT_ROMANTIC_EVENT = "com.xiaoshi2022.mcaromanticexpansion.api.event.RomanticEventTriggeredEvent";
    public static final String C_EVT_UMBRELLA_REQ = "com.xiaoshi2022.mcaromanticexpansion.api.event.SharedUmbrellaRequestEvent";
    public static final String C_EVT_UMBRELLA_EST = "com.xiaoshi2022.mcaromanticexpansion.api.event.SharedUmbrellaEstablishedEvent";

    public static final List<String> REQUIRED_CLASSES = List.of(
            C_API, C_AFFECTION_MGR, C_RELATIONSHIP_MGR, C_EVT_PROPOSAL_RESP, C_EVT_MARRIAGE_CHANGED
    );

    public static final List<String> CLIENT_SCREEN_CLASSES = List.of(
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.BouquetScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.ProposalScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.MarriageScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.LoveLetterEditScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.LoveLetterReadScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.SharedUmbrellaRequestScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.PrincessCarryRequestScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.gui.HUDConfigScreen",
            "com.xiaoshi2022.mcaromanticexpansion.client.CarryClientState"
    );

    public record Bound(
            RomanticExpansionStatus status,
            Set<RomanticExpansionCapability> capabilities,
            List<String> unresolved,
            String reason,
            MethodHandle apiVersion,
            MethodHandle getAffectionMgr,
            MethodHandle getRelationshipMgr,
            MethodHandle isOnCooldown,
            MethodHandle getRemainingCooldown,
            MethodHandle getAffection,
            MethodHandle relIsMarried,
            MethodHandle relIsEngaged,
            MethodHandle relGetPartnerUuid,
            MethodHandle relIsPregnant,
            MethodHandle relIsSharedUmbrella,
            MethodHandle relGetUmbrellaPartner,
            MethodHandle relSameGenderAllowed,
            MethodHandle umbIsInShared,
            MethodHandle umbGetPartner,
            MethodHandle umbGetDuration,
            MethodHandle carryIsCarrier,
            MethodHandle carryIsCarried,
            MethodHandle pregIsInPeriod,
            MethodHandle cfgSameGenderPlayer,
            MethodHandle cfgPregnancyReqMarriage) {
    }

    private RomanticExpansionBinding() {
    }

    public static Bound probeAgainst(ClassLoader loader) {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        List<String> unresolved = new ArrayList<>();
        EnumSet<RomanticExpansionCapability> caps = EnumSet.noneOf(RomanticExpansionCapability.class);

        Class<?> cApi = cls(loader, C_API, unresolved);
        Class<?> cAff = cls(loader, C_AFFECTION_MGR, unresolved);
        Class<?> cRel = cls(loader, C_RELATIONSHIP_MGR, unresolved);
        if (cApi == null || cAff == null || cRel == null) {
            return new Bound(RomanticExpansionStatus.INCOMPATIBLE, EnumSet.noneOf(RomanticExpansionCapability.class),
                    List.copyOf(unresolved), "Core RomanticExpansionAPI classes missing",
                    null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null);
        }

        MethodHandle hApiVersion = statik(lookup, cApi, "getAPIVersion", unresolved, C_API + ".getAPIVersion");
        MethodHandle hGetAffMgr = statik(lookup, cApi, "getAffectionManager", unresolved, C_API + ".getAffectionManager");
        MethodHandle hGetRelMgr = statik(lookup, cApi, "getRelationshipManager", unresolved, C_API + ".getRelationshipManager");
        if (hApiVersion != null) {
            caps.add(RomanticExpansionCapability.API_VERSION);
        }

        MethodHandle hOnCd = statik(lookup, cApi, "isOnCooldown", unresolved, C_API + ".isOnCooldown", UUID.class, String.class);
        MethodHandle hRemCd = statik(lookup, cApi, "getRemainingCooldown", unresolved, C_API + ".getRemainingCooldown", UUID.class, String.class);
        if (hOnCd != null && hRemCd != null) {
            caps.add(RomanticExpansionCapability.COOLDOWNS);
        }

        MethodHandle hGetAff = virtual(lookup, cAff, "getAffection", unresolved, C_AFFECTION_MGR + ".getAffection", Player.class, Player.class);
        if (hGetAffMgr != null && hGetAff != null) {
            caps.add(RomanticExpansionCapability.AFFECTION_READ);
        }

        MethodHandle hRelMarried = virtual(lookup, cRel, "isMarried", unresolved, C_RELATIONSHIP_MGR + ".isMarried", Player.class);
        MethodHandle hRelEngaged = virtual(lookup, cRel, "isEngaged", unresolved, C_RELATIONSHIP_MGR + ".isEngaged", Player.class);
        MethodHandle hRelPartner = virtual(lookup, cRel, "getPartnerUUID", unresolved, C_RELATIONSHIP_MGR + ".getPartnerUUID", Player.class);
        MethodHandle hRelPreg = virtual(lookup, cRel, "isPregnant", unresolved, C_RELATIONSHIP_MGR + ".isPregnant", Player.class);
        MethodHandle hRelUmb = virtual(lookup, cRel, "isInSharedUmbrella", unresolved, C_RELATIONSHIP_MGR + ".isInSharedUmbrella", Player.class);
        MethodHandle hRelUmbP = virtual(lookup, cRel, "getSharedUmbrellaPartner", unresolved, C_RELATIONSHIP_MGR + ".getSharedUmbrellaPartner", Player.class);
        MethodHandle hRelSame = virtual(lookup, cRel, "isSameGenderMarriageAllowed", unresolved, C_RELATIONSHIP_MGR + ".isSameGenderMarriageAllowed", Player.class);
        if (hGetRelMgr != null && hRelMarried != null && hRelPartner != null) {
            caps.add(RomanticExpansionCapability.RELATIONSHIP_READ);
        }

        // Verify all 7 event classes & getters exist cleanly
        if (probeEventClasses(loader, unresolved)) {
            caps.add(RomanticExpansionCapability.EVENTS_OBSERVE);
        }

        Class<?> cUmb = cls(loader, C_UMBRELLA_MGR, unresolved);
        MethodHandle hUmbIn = cUmb == null ? null : statik(lookup, cUmb, "isInSharedUmbrella", unresolved, C_UMBRELLA_MGR + ".isInSharedUmbrella", Player.class);
        MethodHandle hUmbPartner = cUmb == null ? null : statik(lookup, cUmb, "getSharedPartner", unresolved, C_UMBRELLA_MGR + ".getSharedPartner", Player.class);
        MethodHandle hUmbDur = cUmb == null ? null : statik(lookup, cUmb, "getSharedUmbrellaDuration", unresolved, C_UMBRELLA_MGR + ".getSharedUmbrellaDuration", Player.class);
        if ((hUmbIn != null && hUmbPartner != null) || (hRelUmb != null && hRelUmbP != null)) {
            caps.add(RomanticExpansionCapability.SHARED_UMBRELLA);
        }

        Class<?> cCarry = cls(loader, C_CARRY_RUNTIME, unresolved);
        MethodHandle hCarryA = cCarry == null ? null : statik(lookup, cCarry, "isCarrier", unresolved, C_CARRY_RUNTIME + ".isCarrier", UUID.class);
        MethodHandle hCarryB = cCarry == null ? null : statik(lookup, cCarry, "isCarried", unresolved, C_CARRY_RUNTIME + ".isCarried", UUID.class);
        if (hCarryA != null && hCarryB != null) {
            caps.add(RomanticExpansionCapability.CARRY_STATE);
        }

        Class<?> cPreg = cls(loader, C_PREGNANCY_MGR, unresolved);
        MethodHandle hPregPeriod = cPreg == null ? null : statik(lookup, cPreg, "isPlayerInPregnancyPeriod", unresolved, C_PREGNANCY_MGR + ".isPlayerInPregnancyPeriod", UUID.class);
        if (hPregPeriod != null || hRelPreg != null) {
            caps.add(RomanticExpansionCapability.PREGNANCY_READ);
        }

        Class<?> cCfg = cls(loader, C_MARRIAGE_CONFIG, unresolved);
        MethodHandle hCfgSame = cCfg == null ? null : statik(lookup, cCfg, "isSameGenderMarriageAllowed", unresolved, C_MARRIAGE_CONFIG + ".isSameGenderMarriageAllowed", net.minecraft.server.level.ServerPlayer.class);
        MethodHandle hCfgPregReq = cCfg == null ? null : statik(lookup, cCfg, "isPregnancyRequiresMarriage", unresolved, C_MARRIAGE_CONFIG + ".isPregnancyRequiresMarriage");
        if (hCfgPregReq != null || hRelSame != null) {
            caps.add(RomanticExpansionCapability.CONFIG_READ);
        }

        boolean coreOk = hApiVersion != null && hGetAffMgr != null && hGetRelMgr != null
                && caps.contains(RomanticExpansionCapability.EVENTS_OBSERVE);
        RomanticExpansionStatus status = !coreOk
                ? RomanticExpansionStatus.INCOMPATIBLE
                : (unresolved.isEmpty() ? RomanticExpansionStatus.BOUND : RomanticExpansionStatus.PARTIAL);

        return new Bound(status, EnumSet.copyOf(caps), List.copyOf(unresolved),
                unresolved.isEmpty() ? "" : "Unresolved: " + unresolved.size(),
                hApiVersion, hGetAffMgr, hGetRelMgr, hOnCd, hRemCd, hGetAff,
                hRelMarried, hRelEngaged, hRelPartner, hRelPreg, hRelUmb, hRelUmbP, hRelSame,
                hUmbIn, hUmbPartner, hUmbDur, hCarryA, hCarryB, hPregPeriod, hCfgSame, hCfgPregReq);
    }

    private static boolean probeEventClasses(ClassLoader loader, List<String> unresolved) {
        boolean ok = true;
        ok &= hasMethods(loader, C_EVT_PROPOSAL_SENT, unresolved, "getProposer", "getTarget");
        ok &= hasMethods(loader, C_EVT_PROPOSAL_RESP, unresolved, "getResponder", "getProposer", "isAccepted");
        ok &= hasMethods(loader, C_EVT_MARRIAGE_CHANGED, unresolved, "getPlayerA", "getPlayerB", "getChangeType");
        ok &= hasMethods(loader, C_EVT_AFFECTION_CHANGED, unresolved, "getAffectionOwner", "getTarget", "getOldValue", "getNewValue", "getReason");
        ok &= hasMethods(loader, C_EVT_ROMANTIC_EVENT, unresolved, "getPlayer", "getPartner", "getEventId");
        ok &= hasMethods(loader, C_EVT_UMBRELLA_REQ, unresolved, "getInitiator", "getTarget");
        ok &= hasMethods(loader, C_EVT_UMBRELLA_EST, unresolved, "getPlayerA", "getPlayerB");
        return ok;
    }

    private static boolean hasMethods(ClassLoader loader, String className, List<String> unresolved, String... methods) {
        Class<?> c = cls(loader, className, unresolved);
        if (c == null) {
            return false;
        }
        boolean allOk = true;
        for (String name : methods) {
            try {
                c.getMethod(name);
            } catch (NoSuchMethodException e) {
                unresolved.add(className + "." + name);
                allOk = false;
            }
        }
        return allOk;
    }

    private static Class<?> cls(ClassLoader loader, String name, List<String> unresolved) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            unresolved.add(name);
            return null;
        }
    }

    private static MethodHandle statik(MethodHandles.Lookup lookup, Class<?> owner, String name,
                                       List<String> unresolved, String label, Class<?>... params) {
        try {
            Method m = owner.getMethod(name, params);
            if (!Modifier.isStatic(m.getModifiers())) {
                unresolved.add(label);
                return null;
            }
            return lookup.unreflect(m);
        } catch (Throwable t) {
            unresolved.add(label);
            return null;
        }
    }

    private static MethodHandle virtual(MethodHandles.Lookup lookup, Class<?> owner, String name,
                                        List<String> unresolved, String label, Class<?>... params) {
        try {
            Method m = owner.getMethod(name, params);
            return lookup.unreflect(m);
        } catch (Throwable t) {
            unresolved.add(label);
            return null;
        }
    }
}
