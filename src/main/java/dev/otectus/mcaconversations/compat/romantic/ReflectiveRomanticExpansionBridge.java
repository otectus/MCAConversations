package dev.otectus.mcaconversations.compat.romantic;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.RomanticExpansionBridge;
import dev.otectus.mcaconversations.compat.RomanticExpansionCapability;
import dev.otectus.mcaconversations.compat.RomanticExpansionCompat;
import dev.otectus.mcaconversations.compat.RomanticExpansionSnapshot;
import dev.otectus.mcaconversations.compat.RomanticExpansionStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reflection/MethodHandle implementation of {@link RomanticExpansionBridge}.
 */
public final class ReflectiveRomanticExpansionBridge implements RomanticExpansionBridge {

    private final RomanticExpansionBinding.Bound bound;
    private final String modVersion;
    private final Optional<String> apiVer;

    public ReflectiveRomanticExpansionBridge() {
        this.bound = RomanticExpansionBinding.probeAgainst(ReflectiveRomanticExpansionBridge.class.getClassLoader());
        this.modVersion = ModList.get().getModContainerById(RomanticExpansionCompat.MOD_ID)
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("unknown");
        String v = null;
        if (bound.apiVersion() != null) {
            try {
                v = (String) bound.apiVersion().invokeExact();
            } catch (Throwable ignored) {
                try {
                    Object res = bound.apiVersion().invoke();
                    v = res == null ? null : res.toString();
                } catch (Throwable ignored2) {
                }
            }
        }
        this.apiVer = Optional.ofNullable(v);
    }

    @Override
    public RomanticExpansionStatus status() {
        return bound.status();
    }

    @Override
    public String detectedVersion() {
        return modVersion;
    }

    @Override
    public Optional<String> apiVersion() {
        return apiVer;
    }

    @Override
    public Set<RomanticExpansionCapability> declaredCapabilities() {
        return RomanticExpansionBridge.Holder.allCapabilities();
    }

    @Override
    public Set<RomanticExpansionCapability> capabilities() {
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
        RomanticExpansionBinding.Bound fresh = RomanticExpansionBinding.probeAgainst(
                ReflectiveRomanticExpansionBridge.class.getClassLoader());
        return new ProbeResult(fresh.status(), fresh.capabilities().size(), fresh.unresolved());
    }

    @Override
    public void serverStarted(@Nullable MinecraftServer server) {
        RomanticExpansionEventObserver.serverStarted(isAvailable());
    }

    @Override
    public void serverStopped() {
        RomanticExpansionEventObserver.serverStopped();
    }

    @Override
    public RomanticExpansionSnapshot captureSnapshot(ServerPlayer player, long serverEpoch) {
        if (player == null || !isAvailable()) {
            return RomanticExpansionSnapshot.EMPTY;
        }
        // Authoritative MCA partner state first (avoids upstream IRelationshipManager.isEngaged bug on NPC marriages).
        McaCompat.PlayerPartnerView pv = McaCompat.playerPartner(player);
        Optional<UUID> partnerUuid = pv.partnerUuid();
        Optional<String> partnerName = pv.partnerName();
        boolean partnerIsPlayer = pv.partnerIsPlayer();

        if (partnerUuid.isEmpty()) {
            partnerUuid = readPartnerUuidFromExpansion(player);
            if (partnerUuid.isPresent()) {
                partnerIsPlayer = McaCompat.isFamilyNodePlayer(player.serverLevel(), partnerUuid.get());
            }
        }

        int toPartner = -1;
        int fromPartner = -1;
        if (partnerUuid.isPresent() && partnerIsPlayer && player.getServer() != null) {
            ServerPlayer partnerOnline = player.getServer().getPlayerList().getPlayer(partnerUuid.get());
            if (partnerOnline != null) {
                toPartner = getAffection(player, partnerOnline);
                fromPartner = getAffection(partnerOnline, player);
                if (partnerName.isEmpty()) {
                    partnerName = Optional.of(partnerOnline.getGameProfile().getName());
                }
            }
        }

        boolean inUmbrella = isInSharedUmbrella(player);
        Optional<UUID> umbPartner = inUmbrella ? sharedUmbrellaPartnerUuid(player) : Optional.empty();
        int umbTicks = inUmbrella ? sharedUmbrellaDuration(player) : 0;

        return new RomanticExpansionSnapshot(
                serverEpoch,
                player.getUUID(),
                true,
                partnerUuid,
                partnerName,
                partnerIsPlayer,
                pv.engagedWithPlayer(),
                pv.marriedToPlayer(),
                pv.marriedToVillager(),
                pv.engagedWithVillager(),
                toPartner,
                fromPartner,
                inUmbrella,
                umbPartner,
                umbTicks,
                isCarryingOrCarried(player),
                isPregnant(player),
                isPregnancyMarriageRequired(player),
                isSameGenderMarriageAllowed(player));
    }

    @Override
    public int getAffection(@Nullable ServerPlayer observer, @Nullable ServerPlayer target) {
        if (observer == null || target == null || bound.getAffectionMgr() == null || bound.getAffection() == null) {
            return -1;
        }
        try {
            Object mgr = bound.getAffectionMgr().invoke();
            if (mgr == null) {
                return -1;
            }
            Object val = bound.getAffection().invoke(mgr, (Player) observer, (Player) target);
            return val instanceof Number n ? n.intValue() : -1;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("RomanticExpansion getAffection failed", t);
            return -1;
        }
    }

    @Override
    public boolean isInSharedUmbrella(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (bound.umbIsInShared() != null) {
            try {
                return Boolean.TRUE.equals(bound.umbIsInShared().invoke((Player) player));
            } catch (Throwable ignored) {
            }
        }
        Object relMgr = relManager();
        if (relMgr != null && bound.relIsSharedUmbrella() != null) {
            try {
                return Boolean.TRUE.equals(bound.relIsSharedUmbrella().invoke(relMgr, (Player) player));
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private Optional<UUID> sharedUmbrellaPartnerUuid(ServerPlayer player) {
        if (bound.umbGetPartner() != null) {
            try {
                Object p = bound.umbGetPartner().invoke((Player) player);
                if (p instanceof Player pl) {
                    return Optional.of(pl.getUUID());
                }
            } catch (Throwable ignored) {
            }
        }
        Object relMgr = relManager();
        if (relMgr != null && bound.relGetUmbrellaPartner() != null) {
            try {
                Object opt = bound.relGetUmbrellaPartner().invoke(relMgr, (Player) player);
                if (opt instanceof Optional<?> o && o.isPresent() && o.get() instanceof Player pl) {
                    return Optional.of(pl.getUUID());
                }
            } catch (Throwable ignored) {
            }
        }
        return Optional.empty();
    }

    private int sharedUmbrellaDuration(ServerPlayer player) {
        if (bound.umbGetDuration() == null) {
            return 0;
        }
        try {
            Object val = bound.umbGetDuration().invoke((Player) player);
            return val instanceof Number n ? n.intValue() : 0;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    @Override
    public boolean isCarryingOrCarried(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID id = player.getUUID();
        return boolCall(bound.carryIsCarrier(), id) || boolCall(bound.carryIsCarried(), id);
    }

    @Override
    public boolean isPregnant(@Nullable ServerPlayer player) {
        if (player == null) {
            return false;
        }
        if (bound.pregIsInPeriod() != null && boolCall(bound.pregIsInPeriod(), player.getUUID())) {
            return true;
        }
        Object relMgr = relManager();
        if (relMgr != null && bound.relIsPregnant() != null) {
            try {
                return Boolean.TRUE.equals(bound.relIsPregnant().invoke(relMgr, (Player) player));
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    @Override
    public boolean isPregnancyMarriageRequired(@Nullable ServerPlayer player) {
        if (bound.cfgPregnancyReqMarriage() != null) {
            try {
                return Boolean.TRUE.equals(bound.cfgPregnancyReqMarriage().invoke());
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    @Override
    public boolean isSameGenderMarriageAllowed(@Nullable ServerPlayer player) {
        if (player != null && bound.cfgSameGenderPlayer() != null) {
            try {
                return Boolean.TRUE.equals(bound.cfgSameGenderPlayer().invoke(player));
            } catch (Throwable ignored) {
            }
        }
        Object relMgr = relManager();
        if (player != null && relMgr != null && bound.relSameGenderAllowed() != null) {
            try {
                return Boolean.TRUE.equals(bound.relSameGenderAllowed().invoke(relMgr, (Player) player));
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    @Override
    public long remainingCooldownSeconds(@Nullable UUID playerUuid, String interactionKey) {
        if (playerUuid == null || interactionKey == null || bound.getRemainingCooldown() == null) {
            return 0L;
        }
        try {
            Object val = bound.getRemainingCooldown().invoke(playerUuid, interactionKey);
            return val instanceof Number n ? n.longValue() : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }

    private Optional<UUID> readPartnerUuidFromExpansion(ServerPlayer player) {
        Object relMgr = relManager();
        if (relMgr == null || bound.relGetPartnerUuid() == null) {
            return Optional.empty();
        }
        try {
            Object opt = bound.relGetPartnerUuid().invoke(relMgr, (Player) player);
            if (opt instanceof Optional<?> o && o.isPresent() && o.get() instanceof UUID id) {
                return Optional.of(id);
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    @Nullable
    private Object relManager() {
        if (bound.getRelationshipMgr() == null) {
            return null;
        }
        try {
            return bound.getRelationshipMgr().invoke();
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean boolCall(@Nullable MethodHandle handle, UUID arg) {
        if (handle == null || arg == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(handle.invoke(arg));
        } catch (Throwable t) {
            return false;
        }
    }
}
