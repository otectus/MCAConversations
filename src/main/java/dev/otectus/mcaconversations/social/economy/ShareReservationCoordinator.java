package dev.otectus.mcaconversations.social.economy;

import dev.otectus.mcaconversations.debug.PerfCounters;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Atomic per-share reservation & settlement guard preventing double-reservations and duplicate
 * delivery payouts across concurrent multi-player turns (T01-T03, CONV-202).
 */
public final class ShareReservationCoordinator {

    public enum ReservationOutcome {
        RESERVED,
        SETTLED,
        BLOCKED_ALREADY_RESERVED,
        BLOCKED_ALREADY_SETTLED,
        BLOCKED_DUPLICATE_TOKEN
    }

    public record ShareSlotState(
            String key,
            UUID holderPlayerId,
            boolean settled,
            Optional<String> settlementReceiptId,
            long updatedTick) {
    }

    private static final Map<String, ShareSlotState> SLOTS = new ConcurrentHashMap<>();
    private static final Map<String, String> RECEIPT_INDEX = new ConcurrentHashMap<>();

    private ShareReservationCoordinator() {
    }

    public static ReservationOutcome tryReserveShare(
            String contractId,
            String shareId,
            UUID playerId,
            long nowTick) {
        if (contractId == null || contractId.isBlank() || shareId == null || shareId.isBlank() || playerId == null) {
            return ReservationOutcome.BLOCKED_ALREADY_RESERVED;
        }
        String key = slotKey(contractId, shareId);
        final ReservationOutcome[] outcome = {ReservationOutcome.RESERVED};
        SLOTS.compute(key, (k, existing) -> {
            if (existing == null) {
                outcome[0] = ReservationOutcome.RESERVED;
                return new ShareSlotState(k, playerId, false, Optional.empty(), nowTick);
            }
            if (existing.settled()) {
                outcome[0] = ReservationOutcome.BLOCKED_ALREADY_SETTLED;
                return existing;
            }
            if (!playerId.equals(existing.holderPlayerId())) {
                outcome[0] = ReservationOutcome.BLOCKED_ALREADY_RESERVED;
                return existing;
            }
            outcome[0] = ReservationOutcome.RESERVED;
            return existing;
        });
        return outcome[0];
    }

    public static ReservationOutcome trySettleShare(
            String contractId,
            String shareId,
            UUID playerId,
            String receiptId) {
        if (contractId == null || contractId.isBlank() || shareId == null || shareId.isBlank()
                || playerId == null || receiptId == null || receiptId.isBlank()) {
            return ReservationOutcome.BLOCKED_ALREADY_RESERVED;
        }
        String normReceipt = receiptId.trim();
        String existingReceiptOwner = RECEIPT_INDEX.putIfAbsent(normReceipt, slotKey(contractId, shareId));
        if (existingReceiptOwner != null) {
            PerfCounters.SERVER.count(PerfCounters.Count.DUPLICATE_SETTLEMENT_BLOCKED, 1L);
            return ReservationOutcome.BLOCKED_DUPLICATE_TOKEN;
        }

        String key = slotKey(contractId, shareId);
        final ReservationOutcome[] outcome = {ReservationOutcome.SETTLED};
        SLOTS.compute(key, (k, existing) -> {
            if (existing != null && existing.settled()) {
                outcome[0] = ReservationOutcome.BLOCKED_ALREADY_SETTLED;
                return existing;
            }
            if (existing != null && !playerId.equals(existing.holderPlayerId())) {
                outcome[0] = ReservationOutcome.BLOCKED_ALREADY_RESERVED;
                return existing;
            }
            outcome[0] = ReservationOutcome.SETTLED;
            return new ShareSlotState(k, playerId, true, Optional.of(normReceipt),
                    existing == null ? 0L : existing.updatedTick());
        });

        if (outcome[0] != ReservationOutcome.SETTLED) {
            RECEIPT_INDEX.remove(normReceipt, key);
            PerfCounters.SERVER.count(PerfCounters.Count.DUPLICATE_SETTLEMENT_BLOCKED, 1L);
        }
        return outcome[0];
    }

    public static boolean releaseReservation(String contractId, String shareId, UUID playerId) {
        if (contractId == null || shareId == null || playerId == null) {
            return false;
        }
        String key = slotKey(contractId, shareId);
        return SLOTS.computeIfPresent(key, (k, existing) ->
                (!existing.settled() && playerId.equals(existing.holderPlayerId())) ? null : existing) == null;
    }

    public static Optional<ShareSlotState> getSlot(String contractId, String shareId) {
        if (contractId == null || shareId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(SLOTS.get(slotKey(contractId, shareId)));
    }

    public static void reset() {
        SLOTS.clear();
        RECEIPT_INDEX.clear();
    }

    private static String slotKey(String contractId, String shareId) {
        return contractId.trim() + "|" + shareId.trim();
    }
}
