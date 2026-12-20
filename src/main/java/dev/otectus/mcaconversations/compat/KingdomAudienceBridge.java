package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.util.*;

/**
 * Reflection-only bridge to MCA: Kingdoms 0.6.0's {@code KingdomAudienceApi} (contract v1).
 *
 * <p>Zero static links to any Kingdoms type. Resolves exact method descriptors once, verifies
 * {@code contractVersion() == 1}, rechecks live {@code capabilities(server)} cleanly across reloads,
 * and degrades safely to unavailable when Kingdoms is absent, older than 0.6.0, or disabled.
 */
public final class KingdomAudienceBridge {

    static final String API_CLASS = "dev.otectus.mcakingdoms.api.conversation.KingdomAudienceApi";
    public static final int CONTRACT_VERSION = 1;
    public static final int MAX_CATEGORIES = 8;
    public static final int MAX_OPTIONS_PER_CATEGORY = 8;
    public static final int MAX_PREFILL_ENTRIES = 8;

    private static volatile Boolean bound;
    private static volatile Method mContractVersion;
    private static volatile Method mCapabilities;
    private static volatile Method mOpen;
    private static volatile Method mChoose;
    private static volatile Method mCheck;
    private static volatile Method mClose;
    private static volatile boolean reportedFailure;
    private static volatile TestProvider testProvider;

    public interface TestProvider {
        Map<String, Object> capabilities(MinecraftServer server);
        Map<String, Object> open(ServerPlayer viewer, Entity speaker, UUID session);
        Map<String, Object> choose(ServerPlayer viewer, Entity speaker, UUID session, long pageRevision, UUID choice, String input);
        Map<String, Object> check(ServerPlayer viewer, UUID operation);
        void close(ServerPlayer viewer, UUID session);
    }

    public record Capabilities(
            boolean available,
            String accessMode,
            boolean politics,
            boolean realms,
            boolean civic,
            boolean warfare,
            boolean development,
            String reason) {
        public static final Capabilities UNAVAILABLE = new Capabilities(false, "OFF", false, false, false, false, false, "unavailable");

        public boolean allowsRead() {
            return available && !"OFF".equalsIgnoreCase(accessMode);
        }

        public boolean allowsWrite() {
            return available && "FULL".equalsIgnoreCase(accessMode);
        }
    }

    public record OptionView(
            UUID choiceHandle,
            String label,
            String subtitle,
            String disabledReason,
            String badgeText,
            boolean enabled,
            boolean highlighted,
            boolean requiresConfirmation,
            boolean acceptsInput,
            String handoffTarget,
            String handoffTaskId,
            Map<String, String> handoffPrefill) {
    }

    public record CategoryView(
            String id,
            String titleKey,
            String badgeText,
            int sortOrder,
            UUID switchHandle,
            List<OptionView> options) {
        public CategoryView(String id, String titleKey, String badgeText, int sortOrder, List<OptionView> options) {
            this(id, titleKey, badgeText, sortOrder, null, options);
        }
    }

    public record PageView(
            boolean ok,
            long pageRevision,
            String activeCategoryId,
            String activeSubjectKey,
            String speakerLine,
            String statusLine,
            boolean canBack,
            UUID backChoiceHandle,
            boolean acceptsInput,
            String inputHint,
            List<CategoryView> categories,
            String outcomeKind,
            UUID checkOperationId,
            String handoffTarget,
            String handoffTaskId,
            Map<String, String> handoffPrefill,
            String errorCode) {

        public static PageView refused(String errorCode, String message) {
            return new PageView(false, 0L, "", "", message == null ? "" : message, "",
                    false, null, false, "", List.of(), "REFUSED", null, "", "", Map.of(),
                    errorCode == null ? "unavailable" : errorCode);
        }
    }

    private KingdomAudienceBridge() {
    }

    /** Test-only seam to exercise bridge, packet, and service logic without Kingdoms on classpath. */
    public static void installTestProvider(TestProvider provider) {
        testProvider = provider;
        bound = provider != null ? Boolean.TRUE : null;
    }

    /** Clears cached reflection probe (e.g. for tests or clean reload). */
    public static void reset() {
        testProvider = null;
        bound = null;
        mContractVersion = null;
        mCapabilities = null;
        mOpen = null;
        mChoose = null;
        mCheck = null;
        mClose = null;
        reportedFailure = false;
    }

    public static boolean isAvailable() {
        if (testProvider != null) {
            return true;
        }
        Boolean cached = bound;
        if (cached != null) {
            return cached;
        }
        boolean ok = false;
        if (KingdomsIdentity.installed().filter(g -> g == KingdomsIdentity.Generation.CURRENT).isPresent()) {
            try {
                Class<?> api = Class.forName(API_CLASS);
                Method ver = api.getMethod("contractVersion");
                int v = ((Number) ver.invoke(null)).intValue();
                if (v == CONTRACT_VERSION) {
                    mContractVersion = ver;
                    mCapabilities = api.getMethod("capabilities", MinecraftServer.class);
                    mOpen = api.getMethod("open", ServerPlayer.class, Entity.class, UUID.class);
                    mChoose = api.getMethod("choose", ServerPlayer.class, Entity.class, UUID.class, long.class, UUID.class, String.class);
                    mCheck = api.getMethod("check", ServerPlayer.class, UUID.class);
                    mClose = api.getMethod("close", ServerPlayer.class, UUID.class);
                    ok = true;
                }
            } catch (Throwable absent) {
                ok = false;
            }
        }
        bound = ok;
        return ok;
    }

    @SuppressWarnings("unchecked")
    public static Capabilities capabilities(MinecraftServer server) {
        if (!isAvailable() || server == null) {
            return Capabilities.UNAVAILABLE;
        }
        try {
            Map<String, Object> raw = testProvider != null
                    ? testProvider.capabilities(server)
                    : (Map<String, Object>) mCapabilities.invoke(null, server);
            if (raw == null || !bool(raw.get("available"))) {
                return Capabilities.UNAVAILABLE;
            }
            return new Capabilities(
                    true,
                    str(raw.get("accessMode"), "OFF", 32),
                    bool(raw.get("politics")),
                    bool(raw.get("realms")),
                    bool(raw.get("civic")),
                    bool(raw.get("warfare")),
                    bool(raw.get("development")),
                    str(raw.get("reason"), "", 128));
        } catch (Throwable failure) {
            report(failure);
            return Capabilities.UNAVAILABLE;
        }
    }

    @SuppressWarnings("unchecked")
    public static PageView open(ServerPlayer viewer, Entity speaker, UUID sessionId) {
        if (!isAvailable() || viewer == null || speaker == null || sessionId == null) {
            return PageView.refused("unavailable", "");
        }
        try {
            Map<String, Object> raw = testProvider != null
                    ? testProvider.open(viewer, speaker, sessionId)
                    : (Map<String, Object>) mOpen.invoke(null, viewer, speaker, sessionId);
            return parsePage(raw);
        } catch (Throwable failure) {
            report(failure);
            return PageView.refused("bridge_error", "");
        }
    }

    @SuppressWarnings("unchecked")
    public static PageView choose(ServerPlayer viewer, Entity speaker, UUID sessionId,
                                  long pageRevision, UUID choiceHandle, String optionalInput) {
        if (!isAvailable() || viewer == null || speaker == null || sessionId == null || choiceHandle == null) {
            return PageView.refused("unavailable", "");
        }
        String safeInput = optionalInput == null ? "" : clamp(optionalInput, 256);
        try {
            Map<String, Object> raw = testProvider != null
                    ? testProvider.choose(viewer, speaker, sessionId, pageRevision, choiceHandle, safeInput)
                    : (Map<String, Object>) mChoose.invoke(null, viewer, speaker, sessionId, pageRevision, choiceHandle, safeInput);
            return parsePage(raw);
        } catch (Throwable failure) {
            report(failure);
            return PageView.refused("bridge_error", "");
        }
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> check(ServerPlayer viewer, UUID operationId) {
        if (!isAvailable() || viewer == null || operationId == null) {
            return Map.of("ok", false, "status", "UNKNOWN", "summary", "");
        }
        try {
            Map<String, Object> raw = testProvider != null
                    ? testProvider.check(viewer, operationId)
                    : (Map<String, Object>) mCheck.invoke(null, viewer, operationId);
            return raw == null ? Map.of("ok", false, "status", "UNKNOWN", "summary", "") : raw;
        } catch (Throwable failure) {
            report(failure);
            return Map.of("ok", false, "status", "UNKNOWN", "summary", "");
        }
    }

    public static void close(ServerPlayer viewer, UUID sessionId) {
        if (!isAvailable() || viewer == null || sessionId == null) {
            return;
        }
        try {
            if (testProvider != null) {
                testProvider.close(viewer, sessionId);
            } else {
                mClose.invoke(null, viewer, sessionId);
            }
        } catch (Throwable failure) {
            report(failure);
        }
    }

    @SuppressWarnings("unchecked")
    public static PageView parsePage(Map<String, Object> raw) {
        if (raw == null) {
            return PageView.refused("empty", "");
        }
        boolean ok = bool(raw.get("ok"));
        long pageRevision = num(raw.get("pageRevision"));
        String activeCategoryId = str(raw.get("activeCategoryId"), "", 64);
        String activeSubjectKey = str(raw.get("activeSubjectKey"), "root", 64);
        String speakerLine = str(raw.get("speakerLine"), "", 512);
        String statusLine = str(raw.get("statusLine"), "", 256);
        boolean canBack = bool(raw.get("canBack"));
        UUID backHandle = parseUuid(raw.get("backChoiceHandle"));
        boolean acceptsInput = bool(raw.get("acceptsInput"));
        String inputHint = str(raw.get("inputHint"), "", 128);
        String outcomeKind = str(raw.get("outcomeKind"), "", 32);
        UUID checkOp = parseUuid(raw.get("checkOperationId"));
        String handoffTarget = str(raw.get("handoffTarget"), "", 32);
        String handoffTaskId = str(raw.get("handoffTaskId"), "", 64);
        Map<String, String> handoffPrefill = parseStringMap(raw.get("handoffPrefill"));
        String errorCode = str(raw.get("errorCode"), ok ? "" : "refused", 64);

        List<CategoryView> cats = new ArrayList<>();
        Object rawCats = raw.get("categories");
        if (rawCats instanceof List<?> list) {
            for (Object item : list) {
                if (cats.size() >= MAX_CATEGORIES) break;
                if (!(item instanceof Map<?, ?> cm)) continue;
                String catId = str(cm.get("id"), "", 64);
                if (catId.isBlank()) continue;
                String titleKey = str(cm.get("titleKey"), catId, 128);
                String badgeText = str(cm.get("badgeText"), str(cm.get("badge"), "", 32), 32);
                int sortOrder = (int) num(cm.get("sortOrder"));
                UUID switchHandle = parseUuid(cm.get("switchHandle"));
                List<OptionView> opts = new ArrayList<>();
                Object rawOpts = cm.get("options");
                if (rawOpts instanceof List<?> oList) {
                    for (Object oi : oList) {
                        if (opts.size() >= MAX_OPTIONS_PER_CATEGORY) break;
                        if (!(oi instanceof Map<?, ?> om)) continue;
                        UUID ch = parseUuid(om.get("choiceHandle"));
                        if (ch == null) ch = parseUuid(om.get("handle"));
                        if (ch == null) continue;
                        String label = str(om.get("label"), "", 160);
                        if (label.isBlank()) continue;
                        opts.add(new OptionView(
                                ch,
                                label,
                                str(om.get("subtitle"), str(om.get("detail"), "", 192), 192),
                                str(om.get("disabledReason"), "", 192),
                                str(om.get("badgeText"), str(om.get("badge"), "", 32), 32),
                                !om.containsKey("enabled") || bool(om.get("enabled")),
                                bool(om.get("highlighted")),
                                bool(om.get("requiresConfirmation")) || bool(om.get("isConfirm")),
                                bool(om.get("acceptsInput")),
                                str(om.get("handoffTarget"), "", 32),
                                str(om.get("handoffTaskId"), "", 64),
                                parseStringMap(om.get("handoffPrefill"))));
                    }
                }
                cats.add(new CategoryView(catId, titleKey, badgeText, sortOrder, switchHandle, List.copyOf(opts)));
            }
        }
        return new PageView(ok, pageRevision, activeCategoryId, activeSubjectKey,
                speakerLine, statusLine, canBack, backHandle, acceptsInput, inputHint,
                List.copyOf(cats), outcomeKind, checkOp, handoffTarget, handoffTaskId,
                handoffPrefill, errorCode);
    }

    private static Map<String, String> parseStringMap(Object raw) {
        if (!(raw instanceof Map<?, ?> map) || map.isEmpty()) {
            return Map.of();
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : map.entrySet()) {
            if (out.size() >= MAX_PREFILL_ENTRIES) break;
            if (e.getKey() == null || e.getValue() == null) continue;
            String k = clamp(String.valueOf(e.getKey()), 64);
            String v = clamp(String.valueOf(e.getValue()), 160);
            if (!k.isBlank()) out.put(k, v);
        }
        return Map.copyOf(out);
    }

    private static boolean bool(Object o) {
        return Boolean.TRUE.equals(o);
    }

    private static long num(Object o) {
        return o instanceof Number n ? n.longValue() : 0L;
    }

    private static UUID parseUuid(Object o) {
        if (o instanceof UUID u) return u;
        if (o == null) return null;
        String s = String.valueOf(o).trim();
        if (s.isEmpty()) return null;
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException bad) {
            return null;
        }
    }

    private static String str(Object o, String fallback, int maxLen) {
        if (o == null) return fallback;
        String s = String.valueOf(o);
        return s.isBlank() ? fallback : clamp(s, maxLen);
    }

    private static String clamp(String s, int maxLen) {
        if (s == null) return "";
        return s.length() <= maxLen ? s : s.substring(0, maxLen);
    }

    private static void report(Throwable failure) {
        if (!reportedFailure) {
            reportedFailure = true;
            McaConversations.LOGGER.warn("MCA: Kingdoms audience contract call failed; degrading gracefully: {}",
                    failure.toString());
        }
    }
}
