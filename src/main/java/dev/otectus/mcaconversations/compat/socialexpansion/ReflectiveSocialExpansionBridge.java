package dev.otectus.mcaconversations.compat.socialexpansion;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.SocialExpansion;
import dev.otectus.mcaconversations.compat.SocialExpansionBridge;
import dev.otectus.mcaconversations.compat.SocialExpansionCapability;
import dev.otectus.mcaconversations.compat.SocialExpansionCompat;
import dev.otectus.mcaconversations.compat.SocialExpansionSnapshot;
import dev.otectus.mcaconversations.compat.SocialExpansionStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reflection/MethodHandle Forge 1.20.1 bridge for MCA Social Expansion ({@code mcasocial}).
 */
public final class ReflectiveSocialExpansionBridge implements SocialExpansionBridge {

    private static final long CONFLICT_AFTER_MS = 100L;
    private static final long APOLOGY_ATTEMPT_CD_MS = 1200L;
    private static final long APOLOGY_BEFORE_RECONCILE_MS = 200L;
    private static final long RECONCILE_ATTEMPT_CD_MS = 1200L;

    private final SocialExpansionBinding.Bound bound;
    private final String modVersion;
    private volatile Object cachedContactsCap;

    public ReflectiveSocialExpansionBridge() {
        this.bound = SocialExpansionBinding.probeAgainst(ReflectiveSocialExpansionBridge.class.getClassLoader());
        this.modVersion = ModList.get().getModContainerById(SocialExpansionCompat.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("unknown");
    }

    @Override
    public SocialExpansionStatus status() {
        return bound.status();
    }

    @Override
    public String detectedVersion() {
        return modVersion;
    }

    @Override
    public Set<SocialExpansionCapability> declaredCapabilities() {
        return SocialExpansionBridge.Holder.allCapabilities();
    }

    @Override
    public Set<SocialExpansionCapability> capabilities() {
        return bound.capabilities();
    }

    @Override
    public List<String> unresolvedMembers() {
        return bound.unresolved();
    }

    @Override
    public Optional<String> degradedReason() {
        return bound.reason() == null || bound.reason().isBlank()
                ? Optional.empty() : Optional.of(bound.reason());
    }

    @Override
    public ProbeResult runLiveProbe() {
        SocialExpansionBinding.Bound fresh = SocialExpansionBinding.probeAgainst(
                ReflectiveSocialExpansionBridge.class.getClassLoader());
        return new ProbeResult(fresh.status(), fresh.capabilities().size(), fresh.unresolved());
    }

    @Override
    public SocialExpansionSnapshot captureSnapshot(ServerPlayer player, Entity villager, long serverEpoch) {
        if (player == null || villager == null || !isAvailable()) {
            return SocialExpansionSnapshot.EMPTY;
        }
        return captureSnapshotInternal(player, villager.getUUID(), serverEpoch);
    }

    @Override
    public SocialExpansionSnapshot captureSnapshotById(ServerPlayer player, UUID contactUuid, long serverEpoch) {
        if (player == null || contactUuid == null || !isAvailable()) {
            return SocialExpansionSnapshot.EMPTY;
        }
        return captureSnapshotInternal(player, contactUuid, serverEpoch);
    }

    private SocialExpansionSnapshot captureSnapshotInternal(ServerPlayer player, UUID contactUuid, long epoch) {
        Object contacts = contactsCap(player);
        if (contacts == null || bound.contactsGetOne() == null) {
            return SocialExpansionSnapshot.EMPTY;
        }
        Object contact = invoke(bound.contactsGetOne(), contacts, contactUuid);
        int preferredIface = intOf(bound.contactsPreferredIface(), contacts, 0);
        boolean deceased = isDeceased(player.getServer(), contactUuid);
        if (contact == null) {
            // Contact is absent, forgotten, or archived — NEVER auto-register!
            return new SocialExpansionSnapshot(
                    epoch, player.getUUID(), contactUuid, true, false, deceased,
                    preferredIface, preferredIface, SocialExpansionSnapshot.interfaceName(preferredIface),
                    0, 0, 0, 0, 0, 0, false,
                    0, false, false, false, 0L, 0L, 0L,
                    "", "", "", false, Optional.empty(), "", false,
                    false, 0L, false, false, false, false);
        }

        int selIface = intOf(bound.contactSelectedIface(), contact, preferredIface);
        int aff = intOf(bound.contactAffinity(), contact, 0);
        int trust = intOf(bound.contactTrust(), contact, 0);
        int rom = intOf(bound.contactRomance(), contact, 0);
        int rep = intOf(bound.contactRep(), contact, 0);
        int spam = intOf(bound.contactSpam(), contact, 0);
        long lockout = longOf(bound.contactLockout(), contact, 0L);
        long nowMs = System.currentTimeMillis();
        boolean lockedOut = lockout > nowMs;
        boolean favorite = boolOf(bound.contactFavorite(), contact);
        int knowledge = intOf(bound.contactKnowledge(), contact, 0);

        String favRaw = strOf(bound.contactFavGift(), contact);
        String likedRaw = strOf(bound.contactLikedGift(), contact);
        String dislikedRaw = strOf(bound.contactDislikedGift(), contact);
        Set<String> observed = setOfStrings(invoke(bound.contactObservedGifts(), contact));

        // Strict discovery gating matching mcasocial's ContactInsightScreen:
        String discFav = (knowledge >= 2 || (!favRaw.isBlank() && observed.contains(favRaw))) ? favRaw : "";
        String discLiked = (knowledge >= 3 || (!likedRaw.isBlank() && observed.contains(likedRaw))) ? likedRaw : "";
        String discDisliked = (knowledge >= 4 || (!dislikedRaw.isBlank() && observed.contains(dislikedRaw))) ? dislikedRaw : "";

        int tension = 0;
        boolean apologyAcc = false;
        long lastConflict = 0L;
        long lastApolAttempt = 0L;
        long lastApolTime = 0L;
        long lastRecAttempt = 0L;
        boolean recMoment = false;
        long lastRecMomentTime = 0L;
        boolean reunionMoment = false;
        boolean favGiftMoment = false;
        boolean hasMilestone = false;

        Object mem = invoke(bound.contactMemory(), contact);
        if (mem != null) {
            tension = intOf(bound.memTension(), mem, 0);
            apologyAcc = boolOf(bound.memApologyAccepted(), mem);
            lastConflict = longOf(bound.memLastConflict(), mem, 0L);
            lastApolAttempt = longOf(bound.memLastApologyAttempt(), mem, 0L);
            lastApolTime = longOf(bound.memLastApologyTime(), mem, 0L);
            lastRecAttempt = longOf(bound.memLastReconcileAttempt(), mem, 0L);

            Object hist = invoke(bound.memHistory(), mem);
            if (hist != null && bound.histMoments() != null) {
                Object rawMoments = invoke(bound.histMoments(), hist);
                if (rawMoments instanceof Iterable<?> it) {
                    for (Object m : it) {
                        String k = enumName(invoke(bound.momentKind(), m));
                        long t = longOf(bound.momentTime(), m, 0L);
                        hasMilestone = true;
                        if ("RECONCILIATION".equals(k)) {
                            recMoment = true;
                            if (t > lastRecMomentTime) {
                                lastRecMomentTime = t;
                            }
                        } else if ("REUNION".equals(k)) {
                            reunionMoment = true;
                        } else if ("FAVORITE_GIFT".equals(k)) {
                            favGiftMoment = true;
                        }
                    }
                }
            }
        }

        boolean canApologize = !deceased && tension > 0 && !apologyAcc
                && (nowMs - lastConflict) >= CONFLICT_AFTER_MS
                && (nowMs - lastApolAttempt) >= APOLOGY_ATTEMPT_CD_MS;
        boolean canReconcile = !deceased && tension > 0 && apologyAcc
                && (nowMs - lastApolTime) >= APOLOGY_BEFORE_RECONCILE_MS
                && (nowMs - lastRecAttempt) >= RECONCILE_ATTEMPT_CD_MS;

        boolean completedExchange = false;
        UUID lastCompId = null;
        String lastCompChannel = "";
        boolean unrepliedDelivered = false;
        Object rawMsgs = invoke(bound.contactsSpontaneous(), contacts);
        if (rawMsgs instanceof Iterable<?> msgs) {
            for (Object msg : msgs) {
                if (!(invoke(bound.msgContactUuid(), msg) instanceof UUID cId) || !contactUuid.equals(cId)) {
                    continue;
                }
                boolean deliv = boolOf(bound.msgDelivered(), msg);
                boolean repl = boolOf(bound.msgReplied(), msg);
                boolean respDeliv = boolOf(bound.msgRespDelivered(), msg);
                if (deliv && !repl) {
                    unrepliedDelivered = true;
                }
                // Strictly finished exchange only (prompt §4 & key findings)
                if (deliv && repl && respDeliv) {
                    completedExchange = true;
                    Object idObj = invoke(bound.msgId(), msg);
                    lastCompId = idObj instanceof UUID u ? u : lastCompId;
                    lastCompChannel = SocialExpansionSnapshot.interfaceName(intOf(bound.msgIfaceType(), msg, selIface));
                }
            }
        }

        String channelName = !lastCompChannel.isBlank()
                ? lastCompChannel : SocialExpansionSnapshot.interfaceName(selIface);

        return new SocialExpansionSnapshot(
                epoch, player.getUUID(), contactUuid, true, true, deceased,
                preferredIface, selIface, channelName,
                aff, trust, rom, rep, knowledge, spam, lockedOut,
                tension, apologyAcc, canApologize, canReconcile,
                lastConflict, lastApolTime, lastRecAttempt,
                discFav, discLiked, discDisliked,
                completedExchange, Optional.ofNullable(lastCompId), lastCompChannel,
                unrepliedDelivered, recMoment, lastRecMomentTime,
                reunionMoment, favGiftMoment, hasMilestone, favorite);
    }

    @Override
    public Set<UUID> currentContactUuids(ServerPlayer player) {
        if (player == null || !isAvailable()) {
            return Set.of();
        }
        Object contacts = contactsCap(player);
        if (contacts == null || bound.contactsGetAll() == null) {
            return Set.of();
        }
        Object raw = invoke(bound.contactsGetAll(), contacts);
        if (!(raw instanceof Collection<?> col) || col.isEmpty()) {
            return Set.of();
        }
        Set<UUID> out = new LinkedHashSet<>();
        for (Object c : col) {
            if (invoke(bound.contactUuid(), c) instanceof UUID u) {
                out.add(u);
            }
        }
        return Set.copyOf(out);
    }

    @Override
    public boolean isDeceased(@Nullable MinecraftServer server, @Nullable UUID contactUuid) {
        if (server == null || contactUuid == null || bound.rosterIsDeceased() == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(bound.rosterIsDeceased().invoke(server, contactUuid));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public boolean isSocialDevice(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || bound.devicesIsDevice() == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(bound.devicesIsDevice().invoke(stack));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    public int deviceType(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || bound.devicesType() == null) {
            return -1;
        }
        try {
            Object res = bound.devicesType().invoke(stack);
            return res instanceof Number n ? n.intValue() : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    @Override
    public boolean executeNativeConflictStep(ServerPlayer player, Entity villager, String actionId) {
        if (player == null || villager == null || actionId == null || !villager.isAlive()
                || !hasCapability(SocialExpansionCapability.CONFLICT_ACTION_ROUTE)) {
            return false;
        }
        if (isDeceased(player.getServer(), villager.getUUID())) {
            return false;
        }
        Object contacts = contactsCap(player);
        if (contacts == null) {
            return false;
        }
        Object contact = invoke(bound.contactsGetOne(), contacts, villager.getUUID());
        if (contact == null) {
            return false;
        }
        try {
            Object roleInfo = bound.actionInspectRole().invoke(villager, (Player) player, false);
            bound.actionPerform().invoke(player, villager, contact, actionId, roleInfo, bound.channelFaceToFace());
            bound.relChanged().invoke(player, villager, contact, bound.channelFaceToFace());
            SocialExpansion.recordDelegatedConflictStep();
            SocialExpansion.invalidatePair(player.getUUID(), villager.getUUID());
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("SocialExpansion executeNativeConflictStep failed for {}", actionId, t);
            return false;
        }
    }

    @Override
    public boolean openNativeContactScreen(ServerPlayer player, Entity villager, int preferredDeviceType) {
        if (player == null || villager == null || !villager.isAlive()
                || !hasCapability(SocialExpansionCapability.CONTACT_SCREEN_OPEN)) {
            return false;
        }
        if (isDeceased(player.getServer(), villager.getUUID())) {
            return false;
        }
        int heldDeviceType = findHeldDeviceType(player, preferredDeviceType);
        if (heldDeviceType < 0) {
            return false; // Require player to carry a valid social device
        }
        Object contacts = contactsCap(player);
        if (contacts == null) {
            return false;
        }
        Object contact = invoke(bound.contactsGetOne(), contacts, villager.getUUID());
        if (contact == null) {
            return false; // Forgotten/unregistered contacts cannot be opened via shortcut
        }
        try {
            bound.giftPrefEnsure().invoke(contact);
            Object ageStage = invoke(bound.contactAgeStage(), contact);
            if (ageStage == null) {
                return false;
            }
            Object pkt = bound.openScreenCtor17().newInstance(
                    villager.getId(),
                    strOf(bound.contactName(), contact),
                    strOf(bound.contactPersonality(), contact),
                    intOf(bound.contactAffinity(), contact, 0),
                    intOf(bound.contactRomance(), contact, 0),
                    intOf(bound.contactTrust(), contact, 0),
                    boolOf(bound.contactIsBaby(), contact),
                    boolOf(bound.contactIsMinor(), contact),
                    boolOf(bound.contactIsFamily(), contact),
                    boolOf(bound.contactIsSpouse(), contact),
                    ageStage,
                    heldDeviceType,
                    villager.getUUID(),
                    intOf(bound.contactKnowledge(), contact, 0),
                    strOf(bound.contactFavGift(), contact),
                    strOf(bound.contactLikedGift(), contact),
                    strOf(bound.contactDislikedGift(), contact));
            bound.messagesSendToPlayer().invoke(pkt, player);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("SocialExpansion openNativeContactScreen failed", t);
            return false;
        }
    }

    private int findHeldDeviceType(ServerPlayer player, int preferred) {
        int main = deviceType(player.getMainHandItem());
        if (main >= 0 && (preferred < 0 || preferred == main)) {
            return main;
        }
        int off = deviceType(player.getOffhandItem());
        if (off >= 0 && (preferred < 0 || preferred == off)) {
            return off;
        }
        return main >= 0 ? main : off;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Nullable
    private Object contactsCap(ServerPlayer player) {
        Object capObj = cachedContactsCap;
        if (capObj == null && bound.contactsCapField() != null) {
            try {
                capObj = bound.contactsCapField().get(null);
                cachedContactsCap = capObj;
            } catch (Throwable t) {
                return null;
            }
        }
        if (!(capObj instanceof Capability cap)) {
            return null;
        }
        try {
            return player.getCapability(cap).orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    private static Object invoke(@Nullable MethodHandle h, Object receiver) {
        if (h == null || receiver == null) {
            return null;
        }
        try {
            return h.invoke(receiver);
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    private static Object invoke(@Nullable MethodHandle h, Object receiver, Object arg) {
        if (h == null || receiver == null || arg == null) {
            return null;
        }
        try {
            return h.invoke(receiver, arg);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int intOf(@Nullable MethodHandle h, Object receiver, int def) {
        Object res = invoke(h, receiver);
        return res instanceof Number n ? n.intValue() : def;
    }

    private static long longOf(@Nullable MethodHandle h, Object receiver, long def) {
        Object res = invoke(h, receiver);
        return res instanceof Number n ? n.longValue() : def;
    }

    private static boolean boolOf(@Nullable MethodHandle h, Object receiver) {
        return Boolean.TRUE.equals(invoke(h, receiver));
    }

    private static String strOf(@Nullable MethodHandle h, Object receiver) {
        Object res = invoke(h, receiver);
        return res == null ? "" : res.toString();
    }

    private static String enumName(@Nullable Object obj) {
        return obj instanceof Enum<?> e ? e.name() : "";
    }

    private static Set<String> setOfStrings(@Nullable Object raw) {
        if (!(raw instanceof Iterable<?> it)) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (Object item : it) {
            if (item != null) {
                out.add(item.toString());
            }
        }
        return Set.copyOf(out);
    }
}
