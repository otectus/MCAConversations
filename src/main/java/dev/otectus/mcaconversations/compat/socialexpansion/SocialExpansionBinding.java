package dev.otectus.mcaconversations.compat.socialexpansion;

import dev.otectus.mcaconversations.compat.SocialExpansionCapability;
import dev.otectus.mcaconversations.compat.SocialExpansionStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-reflection binding manifest for MCA Social Expansion ({@code mcasocial}).
 * Supports offline real-JAR verification via {@link #probeAgainst(ClassLoader)}.
 */
public final class SocialExpansionBinding {

    public static final String C_CONTACTS_CAP = "com.joelj.mcasocial.social.SocialContactsCapability";
    public static final String C_ENTITY_CAP = "com.joelj.mcasocial.social.SocialCapability";
    public static final String C_ISOCIAL_CONTACTS = "com.joelj.mcasocial.social.ISocialContacts";
    public static final String C_SOCIAL_CONTACT = "com.joelj.mcasocial.social.SocialContact";
    public static final String C_ISOCIAL_DATA = "com.joelj.mcasocial.social.ISocialData";
    public static final String C_SOCIAL_MEMORY = "com.joelj.mcasocial.social.SocialMemory";
    public static final String C_HISTORY = "com.joelj.mcasocial.social.RelationshipHistory";
    public static final String C_MOMENT = "com.joelj.mcasocial.social.RelationshipHistory$Moment";
    public static final String C_MILESTONES = "com.joelj.mcasocial.social.RelationshipMilestones";
    public static final String C_SPONTANEOUS = "com.joelj.mcasocial.social.SpontaneousSocialMessage";
    public static final String C_ROSTER = "com.joelj.mcasocial.social.ContactRosterService";
    public static final String C_DEVICES = "com.joelj.mcasocial.social.SocialDevices";
    public static final String C_ACTION_SERVICE = "com.joelj.mcasocial.social.SocialActionService";
    public static final String C_ROLE_INFO = "com.joelj.mcasocial.social.SocialActionService$RoleInfo";
    public static final String C_CHANNEL = "com.joelj.mcasocial.social.SocialActionService$InteractionChannel";
    public static final String C_REL_SERVICE = "com.joelj.mcasocial.social.SocialRelationshipService";
    public static final String C_GIFT_PREF = "com.joelj.mcasocial.social.GiftPreferenceProfile";
    public static final String C_AGE_STAGE = "com.joelj.mcasocial.social.SocialAgeStage";
    public static final String C_OPEN_SCREEN_PKT = "com.joelj.mcasocial.network.OpenSocialScreenPacket";
    public static final String C_REQ_OPEN_CONTACT_PKT = "com.joelj.mcasocial.network.RequestOpenContactPacket";
    public static final String C_MOD_MESSAGES = "com.joelj.mcasocial.network.ModMessages";

    public static final List<String> CLIENT_SCREEN_CLASSES = List.of(
            "com.joelj.mcasocial.client.SocialScreen",
            "com.joelj.mcasocial.client.CardSocialScreen",
            "com.joelj.mcasocial.client.CrystalSocialScreen",
            "com.joelj.mcasocial.client.MagicMirrorSocialScreen",
            "com.joelj.mcasocial.client.GrimoireScreen",
            "com.joelj.mcasocial.client.ContactListScreen",
            "com.joelj.mcasocial.client.InboxScreen",
            "com.joelj.mcasocial.client.SpontaneousMessageScreen",
            "com.joelj.mcasocial.client.ConflictScreen",
            "com.joelj.mcasocial.client.GiftScreen",
            "com.joelj.mcasocial.client.SocialHomeScreen",
            "com.joelj.mcasocial.client.RelationshipScreen",
            "com.joelj.mcasocial.client.FriendshipScreen",
            "com.joelj.mcasocial.client.HumorScreen",
            "com.joelj.mcasocial.client.InterfaceSettingsScreen",
            "com.joelj.mcasocial.client.SocialSettingsScreen",
            "com.joelj.mcasocial.client.ContactInsightScreen",
            "com.joelj.mcasocial.client.NarrativeChoiceScreen"
    );

    public record Bound(
            SocialExpansionStatus status,
            Set<SocialExpansionCapability> capabilities,
            List<String> unresolved,
            String reason,
            @Nullable Field contactsCapField,
            @Nullable Field entityDataCapField,
            MethodHandle contactsGetAll,
            MethodHandle contactsGetOne,
            MethodHandle contactsPreferredIface,
            MethodHandle contactsSpontaneous,
            MethodHandle contactUuid,
            MethodHandle contactAffinity,
            MethodHandle contactTrust,
            MethodHandle contactRomance,
            MethodHandle contactRep,
            MethodHandle contactSpam,
            MethodHandle contactLockout,
            MethodHandle contactSelectedIface,
            MethodHandle contactFavorite,
            MethodHandle contactMemory,
            MethodHandle contactKnowledge,
            MethodHandle contactFavGift,
            MethodHandle contactLikedGift,
            MethodHandle contactDislikedGift,
            MethodHandle contactObservedGifts,
            MethodHandle contactName,
            MethodHandle contactPersonality,
            MethodHandle contactIsBaby,
            MethodHandle contactIsMinor,
            MethodHandle contactIsFamily,
            MethodHandle contactIsSpouse,
            MethodHandle contactAgeStage,
            MethodHandle memHistory,
            MethodHandle memMilestones,
            MethodHandle memTension,
            MethodHandle memApologyAccepted,
            MethodHandle memLastConflict,
            MethodHandle memLastApologyAttempt,
            MethodHandle memLastApologyTime,
            MethodHandle memLastReconcileAttempt,
            MethodHandle histMoments,
            MethodHandle momentKind,
            MethodHandle momentTime,
            MethodHandle msgId,
            MethodHandle msgContactUuid,
            MethodHandle msgIfaceType,
            MethodHandle msgDelivered,
            MethodHandle msgReplied,
            MethodHandle msgRespDelivered,
            MethodHandle rosterIsDeceased,
            MethodHandle devicesIsDevice,
            MethodHandle devicesType,
            MethodHandle actionInspectRole,
            MethodHandle actionPerform,
            MethodHandle relChanged,
            MethodHandle giftPrefEnsure,
            @Nullable Object channelFaceToFace,
            @Nullable Constructor<?> openScreenCtor17,
            MethodHandle messagesSendToPlayer) {
    }

    private SocialExpansionBinding() {
    }

    public static Bound probeAgainst(ClassLoader loader) {
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        List<String> unresolved = new ArrayList<>();
        EnumSet<SocialExpansionCapability> caps = EnumSet.noneOf(SocialExpansionCapability.class);

        Class<?> cContactsCap = cls(loader, C_CONTACTS_CAP, unresolved);
        Class<?> cEntityCap = cls(loader, C_ENTITY_CAP, unresolved);
        Class<?> cIContacts = cls(loader, C_ISOCIAL_CONTACTS, unresolved);
        Class<?> cContact = cls(loader, C_SOCIAL_CONTACT, unresolved);
        Class<?> cIData = cls(loader, C_ISOCIAL_DATA, unresolved);
        Class<?> cMem = cls(loader, C_SOCIAL_MEMORY, unresolved);
        Class<?> cHist = cls(loader, C_HISTORY, unresolved);
        Class<?> cMoment = cls(loader, C_MOMENT, unresolved);
        Class<?> cMsg = cls(loader, C_SPONTANEOUS, unresolved);

        Field contactsCapField = staticFieldRef(cContactsCap, "SOCIAL_CONTACTS", unresolved, C_CONTACTS_CAP + ".SOCIAL_CONTACTS");
        Field entityCapField = staticFieldRef(cEntityCap, "SOCIAL_CAPABILITY", unresolved, C_ENTITY_CAP + ".SOCIAL_CAPABILITY");
        if (contactsCapField != null) {
            caps.add(SocialExpansionCapability.CONTACTS_CAPABILITY);
        }
        if (entityCapField != null) {
            caps.add(SocialExpansionCapability.ENTITY_DATA_CAPABILITY);
        }

        MethodHandle hGetAll = virtual(lookup, cIContacts, "getContacts", unresolved, C_ISOCIAL_CONTACTS + ".getContacts");
        MethodHandle hGetOne = virtual(lookup, cIContacts, "getContact", unresolved, C_ISOCIAL_CONTACTS + ".getContact", UUID.class);
        MethodHandle hPrefIface = virtual(lookup, cIContacts, "getPreferredInterfaceId", unresolved, C_ISOCIAL_CONTACTS + ".getPreferredInterfaceId");
        MethodHandle hSpont = virtual(lookup, cIContacts, "getSpontaneousMessages", unresolved, C_ISOCIAL_CONTACTS + ".getSpontaneousMessages");

        MethodHandle hCUuid = virtual(lookup, cContact, "getUuid", unresolved, C_SOCIAL_CONTACT + ".getUuid");
        MethodHandle hCAff = virtual(lookup, cContact, "getAffinity", unresolved, C_SOCIAL_CONTACT + ".getAffinity");
        MethodHandle hCTrust = virtual(lookup, cContact, "getTrust", unresolved, C_SOCIAL_CONTACT + ".getTrust");
        MethodHandle hCRom = virtual(lookup, cContact, "getRomance", unresolved, C_SOCIAL_CONTACT + ".getRomance");
        MethodHandle hCRep = virtual(lookup, cContact, "getReputation", unresolved, C_SOCIAL_CONTACT + ".getReputation");
        MethodHandle hCSpam = virtual(lookup, cContact, "getSpamCount", unresolved, C_SOCIAL_CONTACT + ".getSpamCount");
        MethodHandle hCLock = virtual(lookup, cContact, "getLockoutTime", unresolved, C_SOCIAL_CONTACT + ".getLockoutTime");
        MethodHandle hCSel = virtual(lookup, cContact, "getSelectedInterfaceId", unresolved, C_SOCIAL_CONTACT + ".getSelectedInterfaceId");
        MethodHandle hCFav = virtual(lookup, cContact, "isFavorite", unresolved, C_SOCIAL_CONTACT + ".isFavorite");
        MethodHandle hCMem = virtual(lookup, cContact, "getSocialMemory", unresolved, C_SOCIAL_CONTACT + ".getSocialMemory");
        MethodHandle hCKnow = virtual(lookup, cContact, "getKnowledgeLevel", unresolved, C_SOCIAL_CONTACT + ".getKnowledgeLevel");
        MethodHandle hCFavGift = virtual(lookup, cContact, "getFavoriteGiftCategory", unresolved, C_SOCIAL_CONTACT + ".getFavoriteGiftCategory");
        MethodHandle hCLikeGift = virtual(lookup, cContact, "getLikedGiftCategory", unresolved, C_SOCIAL_CONTACT + ".getLikedGiftCategory");
        MethodHandle hCDisGift = virtual(lookup, cContact, "getDislikedGiftCategory", unresolved, C_SOCIAL_CONTACT + ".getDislikedGiftCategory");
        MethodHandle hCObs = virtual(lookup, cContact, "getObservedGiftCategories", unresolved, C_SOCIAL_CONTACT + ".getObservedGiftCategories");
        MethodHandle hCName = virtual(lookup, cContact, "getName", unresolved, C_SOCIAL_CONTACT + ".getName");
        MethodHandle hCPers = virtual(lookup, cContact, "getPersonality", unresolved, C_SOCIAL_CONTACT + ".getPersonality");
        MethodHandle hCBaby = virtual(lookup, cContact, "isBaby", unresolved, C_SOCIAL_CONTACT + ".isBaby");
        MethodHandle hCMinor = virtual(lookup, cContact, "isMinor", unresolved, C_SOCIAL_CONTACT + ".isMinor");
        MethodHandle hCFamily = virtual(lookup, cContact, "isFamily", unresolved, C_SOCIAL_CONTACT + ".isFamily");
        MethodHandle hCSpouse = virtual(lookup, cContact, "isSpouse", unresolved, C_SOCIAL_CONTACT + ".isSpouse");
        MethodHandle hCAge = virtual(lookup, cContact, "getAgeStage", unresolved, C_SOCIAL_CONTACT + ".getAgeStage");

        if (hCKnow != null && hCFavGift != null && hCObs != null) {
            caps.add(SocialExpansionCapability.DISCOVERY_READ);
        }

        MethodHandle hMemHist = virtual(lookup, cMem, "history", unresolved, C_SOCIAL_MEMORY + ".history");
        MethodHandle hMemMile = virtual(lookup, cMem, "milestones", unresolved, C_SOCIAL_MEMORY + ".milestones");
        MethodHandle hMemTension = virtual(lookup, cMem, "tension", unresolved, C_SOCIAL_MEMORY + ".tension");
        MethodHandle hMemApolAcc = virtual(lookup, cMem, "apologyAccepted", unresolved, C_SOCIAL_MEMORY + ".apologyAccepted");
        MethodHandle hMemLastConf = virtual(lookup, cMem, "lastConflictTime", unresolved, C_SOCIAL_MEMORY + ".lastConflictTime");
        MethodHandle hMemLastApolAtt = virtual(lookup, cMem, "lastApologyAttempt", unresolved, C_SOCIAL_MEMORY + ".lastApologyAttempt");
        MethodHandle hMemLastApolTime = virtual(lookup, cMem, "lastApologyTime", unresolved, C_SOCIAL_MEMORY + ".lastApologyTime");
        MethodHandle hMemLastRecAtt = virtual(lookup, cMem, "lastReconciliationAttempt", unresolved, C_SOCIAL_MEMORY + ".lastReconciliationAttempt");
        MethodHandle hHistMom = virtual(lookup, cHist, "moments", unresolved, C_HISTORY + ".moments");
        MethodHandle hMomKind = virtual(lookup, cMoment, "kind", unresolved, C_MOMENT + ".kind");
        MethodHandle hMomTime = virtual(lookup, cMoment, "time", unresolved, C_MOMENT + ".time");

        if (hCMem != null && hMemTension != null && hMemHist != null && hHistMom != null && hMomKind != null) {
            caps.add(SocialExpansionCapability.MEMORY_AND_TENSION_READ);
        }

        MethodHandle hMsgId = virtual(lookup, cMsg, "id", unresolved, C_SPONTANEOUS + ".id");
        MethodHandle hMsgContact = virtual(lookup, cMsg, "contactUuid", unresolved, C_SPONTANEOUS + ".contactUuid");
        MethodHandle hMsgIface = virtual(lookup, cMsg, "interfaceType", unresolved, C_SPONTANEOUS + ".interfaceType");
        MethodHandle hMsgDeliv = virtual(lookup, cMsg, "delivered", unresolved, C_SPONTANEOUS + ".delivered");
        MethodHandle hMsgReplied = virtual(lookup, cMsg, "replied", unresolved, C_SPONTANEOUS + ".replied");
        MethodHandle hMsgRespDeliv = virtual(lookup, cMsg, "responseDelivered", unresolved, C_SPONTANEOUS + ".responseDelivered");
        if (hSpont != null && hMsgId != null && hMsgDeliv != null && hMsgReplied != null && hMsgRespDeliv != null) {
            caps.add(SocialExpansionCapability.SPONTANEOUS_READ);
        }

        Class<?> cRoster = cls(loader, C_ROSTER, unresolved);
        MethodHandle hDeceased = statik(lookup, cRoster, "isDeceased", unresolved, C_ROSTER + ".isDeceased", MinecraftServer.class, UUID.class);
        if (hDeceased != null) {
            caps.add(SocialExpansionCapability.ROSTER_DECEASED);
        }

        Class<?> cDevices = cls(loader, C_DEVICES, unresolved);
        MethodHandle hIsDevice = statik(lookup, cDevices, "isDevice", unresolved, C_DEVICES + ".isDevice", ItemStack.class);
        MethodHandle hDevType = statik(lookup, cDevices, "type", unresolved, C_DEVICES + ".type", ItemStack.class);
        if (hIsDevice != null && hDevType != null) {
            caps.add(SocialExpansionCapability.DEVICE_DETECTION);
        }

        Class<?> cActSvc = cls(loader, C_ACTION_SERVICE, unresolved);
        Class<?> cRoleInfo = cls(loader, C_ROLE_INFO, unresolved);
        Class<?> cChannel = cls(loader, C_CHANNEL, unresolved);
        Class<?> cRelSvc = cls(loader, C_REL_SERVICE, unresolved);
        MethodHandle hInspectRole = (cActSvc != null)
                ? statik(lookup, cActSvc, "inspectRole", unresolved, C_ACTION_SERVICE + ".inspectRole", Entity.class, Player.class, boolean.class) : null;
        MethodHandle hPerform = (cActSvc != null && cIData != null && cRoleInfo != null && cChannel != null)
                ? statik(lookup, cActSvc, "perform", unresolved, C_ACTION_SERVICE + ".perform",
                ServerPlayer.class, Entity.class, cIData, String.class, cRoleInfo, cChannel) : null;
        MethodHandle hRelChanged = (cRelSvc != null && cContact != null && cChannel != null)
                ? statik(lookup, cRelSvc, "changed", unresolved, C_REL_SERVICE + ".changed",
                ServerPlayer.class, Entity.class, cContact, cChannel) : null;
        Object faceChannel = enumConst(cChannel, "FACE_TO_FACE", unresolved, C_CHANNEL + ".FACE_TO_FACE");
        if (hInspectRole != null && hPerform != null && hRelChanged != null && faceChannel != null) {
            caps.add(SocialExpansionCapability.CONFLICT_ACTION_ROUTE);
        }

        Class<?> cGiftPref = cls(loader, C_GIFT_PREF, unresolved);
        Class<?> cAgeStage = cls(loader, C_AGE_STAGE, unresolved);
        Class<?> cOpenPkt = cls(loader, C_OPEN_SCREEN_PKT, unresolved);
        Class<?> cModMsg = cls(loader, C_MOD_MESSAGES, unresolved);
        cls(loader, C_REQ_OPEN_CONTACT_PKT, unresolved);

        MethodHandle hGiftEnsure = cGiftPref == null || cContact == null ? null
                : statik(lookup, cGiftPref, "ensure", unresolved, C_GIFT_PREF + ".ensure", cContact);
        Constructor<?> openCtor17 = findOpenScreenCtor(cOpenPkt, cAgeStage, unresolved);
        MethodHandle hSendToPlayer = statik(lookup, cModMsg, "sendToPlayer", unresolved,
                C_MOD_MESSAGES + ".sendToPlayer", Object.class, ServerPlayer.class);
        if (hGiftEnsure != null && openCtor17 != null && hSendToPlayer != null) {
            caps.add(SocialExpansionCapability.CONTACT_SCREEN_OPEN);
        }

        boolean coreOk = contactsCapField != null && hGetAll != null && hGetOne != null && cContact != null;
        SocialExpansionStatus status = !coreOk
                ? SocialExpansionStatus.INCOMPATIBLE
                : (unresolved.isEmpty() ? SocialExpansionStatus.BOUND : SocialExpansionStatus.PARTIAL);

        return new Bound(status, EnumSet.copyOf(caps), List.copyOf(unresolved),
                unresolved.isEmpty() ? "" : "Unresolved: " + unresolved.size(),
                contactsCapField, entityCapField,
                hGetAll, hGetOne, hPrefIface, hSpont,
                hCUuid, hCAff, hCTrust, hCRom, hCRep, hCSpam, hCLock, hCSel, hCFav, hCMem,
                hCKnow, hCFavGift, hCLikeGift, hCDisGift, hCObs,
                hCName, hCPers, hCBaby, hCMinor, hCFamily, hCSpouse, hCAge,
                hMemHist, hMemMile, hMemTension, hMemApolAcc, hMemLastConf, hMemLastApolAtt,
                hMemLastApolTime, hMemLastRecAtt, hHistMom, hMomKind, hMomTime,
                hMsgId, hMsgContact, hMsgIface, hMsgDeliv, hMsgReplied, hMsgRespDeliv,
                hDeceased, hIsDevice, hDevType,
                hInspectRole, hPerform, hRelChanged, hGiftEnsure, faceChannel, openCtor17, hSendToPlayer);
    }

    private static Constructor<?> findOpenScreenCtor(Class<?> cls, Class<?> ageStage, List<String> unresolved) {
        if (cls == null || ageStage == null) {
            return null;
        }
        try {
            return cls.getConstructor(
                    int.class, String.class, String.class, int.class, int.class, int.class,
                    boolean.class, boolean.class, boolean.class, boolean.class, ageStage,
                    int.class, UUID.class, int.class, String.class, String.class, String.class);
        } catch (Throwable t) {
            unresolved.add(C_OPEN_SCREEN_PKT + ".<init>(17)");
            return null;
        }
    }

    @Nullable
    private static Field staticFieldRef(@Nullable Class<?> cls, String fieldName, List<String> unresolved, String label) {
        if (cls == null) {
            return null;
        }
        try {
            Field f = cls.getField(fieldName);
            if (!Modifier.isStatic(f.getModifiers())) {
                unresolved.add(label);
                return null;
            }
            return f;
        } catch (Throwable t) {
            unresolved.add(label);
            return null;
        }
    }

    private static Object enumConst(@Nullable Class<?> cls, String name, List<String> unresolved, String label) {
        if (cls == null || !cls.isEnum()) {
            return null;
        }
        for (Object c : cls.getEnumConstants()) {
            if (c instanceof Enum<?> e && e.name().equals(name)) {
                return c;
            }
        }
        unresolved.add(label);
        return null;
    }

    private static Class<?> cls(ClassLoader loader, String name, List<String> unresolved) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            unresolved.add(name);
            return null;
        }
    }

    private static MethodHandle statik(MethodHandles.Lookup lookup, @Nullable Class<?> owner, String name,
                                       List<String> unresolved, String label, Class<?>... params) {
        if (owner == null) {
            return null;
        }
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

    private static MethodHandle virtual(MethodHandles.Lookup lookup, @Nullable Class<?> owner, String name,
                                        List<String> unresolved, String label, Class<?>... params) {
        if (owner == null) {
            return null;
        }
        try {
            return lookup.unreflect(owner.getMethod(name, params));
        } catch (Throwable t) {
            unresolved.add(label);
            return null;
        }
    }
}
