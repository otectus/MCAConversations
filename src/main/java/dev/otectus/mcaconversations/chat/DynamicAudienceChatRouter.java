package dev.otectus.mcaconversations.chat;

import dev.otectus.mcaconversations.compat.KingdomAudienceBridge;
import dev.otectus.mcaconversations.conversation.*;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Natural EN / PT-BR / PT-PT chat router for MCA: Kingdoms 0.6.0+ conversational governance (0.6.0 §9.3).
 *
 * <p>Safety invariants:
 * <ul>
 *   <li>Only fires on an addressed, directed turn (never ambient speech, never group broadcasts).</li>
 *   <li>All prompts, reviews, and numbered options are delivered privately to the single viewer.</li>
 *   <li>Fuzzy natural text ONLY opens or narrows a private governance view — it NEVER commits a
 *       world-changing mutation directly.</li>
 *   <li>World-changing commits require an explicit numbered selection matching the exact active
 *       {@code (sessionId, pageRevision, choiceHandle)} — NEVER bare "yes", "ok", "sim", or an
 *       unrelated number.</li>
 * </ul>
 */
public final class DynamicAudienceChatRouter {

    private static final long CHAT_PAGE_TTL_TICKS = 1_200L;

    private record ChatAudienceTurn(
            UUID sessionId,
            UUID villagerId,
            long pageRevision,
            String categoryId,
            List<KingdomAudienceBridge.OptionView> listedOptions,
            UUID backHandle,
            UUID checkOperationId,
            long updatedTick) {
    }

    private static final Map<UUID, ChatAudienceTurn> ACTIVE_TURNS = new ConcurrentHashMap<>();

    private DynamicAudienceChatRouter() {
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId != null) ACTIVE_TURNS.remove(playerId);
    }

    public static void clearAll() {
        ACTIVE_TURNS.clear();
    }

    /**
     * Pure, deterministic intent classifier supporting natural EN and PT-BR/PT-PT phrasing.
     * Returns the target Kingdoms category ID, or empty when the utterance is not a governance query.
     */
    public static Optional<String> classifyIntent(String rawMessage) {
        String s = normalize(rawMessage);
        if (s.isEmpty() || isBareAffirmation(s)) {
            return Optional.empty();
        }
        // Treasury (EN + PT)
        if (containsAny(s, "pay this off", "pay my tax", "pay tax", "my taxes", "owe the", "treasury",
                "tax bill", "posso pagar", "pagar imposto", "meus impostos", "tesouro", "minha divida")) {
            return Optional.of("mcakingdoms:treasury");
        }
        // Diplomacy (EN + PT)
        if (containsAny(s, "why are they angry", "angry with us", "treaty", "agreement", "diplomacy",
                "counter-draft", "hospitality", "por que eles estao zangados", "zangados conosco",
                "tratado", "acordo", "diplomacia", "rascunho")) {
            return Optional.of("mcakingdoms:diplomacy");
        }
        // Justice (EN + PT)
        if (containsAny(s, "warrant", "pay bail", "detained", "surrender", "justice", "court case",
                "mandado", "fianca", "detido", "me render", "justica")) {
            return Optional.of("mcakingdoms:justice");
        }
        // Espionage & frontier reconnaissance (EN + PT)
        if (containsAny(s, "espionage", "spymaster", "spy", "scout", "sabotage", "covert", "intel",
                "intelligence", "whispers", "frontier", "recon", "reconnaissance", "espionagem",
                "espiar", "espiao", "batedor", "sabotagem", "fronteira", "inteligencia")) {
            return Optional.of("mcakingdoms:espionage");
        }
        // Defence (EN + PT)
        if (containsAny(s, "defence", "defense", "garrison", "campaign", "patrol", "muster", "enlist",
                "defesa", "guarnicao", "campanha", "patrulha", "alistar")) {
            return Optional.of("mcakingdoms:defence");
        }
        // Politics & staffing (EN + PT)
        if (containsAny(s, "who can i put in charge", "put in charge", "appoint", "replace our",
                "replace the", "step down", "resign", "council", "envoy", "registrar", "works reeve",
                "commons speaker", "office offer", "quem posso colocar", "colocar no cargo",
                "nomear", "substituir", "renunciar", "conselho", "enviado", "oferta de cargo")) {
            return Optional.of("mcakingdoms:politics");
        }
        // Local affairs & petition check (EN + PT)
        if (containsAny(s, "how did my request go", "my petition", "public concern", "local affairs",
                "village affairs", "what needs doing", "como ficou meu pedido", "minha peticao",
                "assuntos locais", "preocupacao publica")) {
            return Optional.of("mcakingdoms:local_affairs");
        }
        return Optional.empty();
    }

    /** True for bare confirmations ("yes", "ok", "sim", etc.) which MUST NEVER trigger a world-changing commit. */
    public static boolean isBareAffirmation(String normalized) {
        return switch (normalized) {
            case "yes", "y", "yeah", "yep", "ok", "okay", "sure", "confirm", "do it",
                    "sim", "s", "claro", "confirmo", "pode", "beleza", "tudo bem" -> true;
            default -> false;
        };
    }

    /** Parses an explicit standalone choice number ("1".."99") for an active listed turn; rejects everything else. */
    public static OptionalInt parseExplicitNumber(String rawMessage, int maxOptions) {
        if (rawMessage == null || maxOptions <= 0) return OptionalInt.empty();
        String trimmed = rawMessage.strip();
        if (trimmed.isEmpty() || trimmed.length() > 2) {
            return OptionalInt.empty();
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (!Character.isDigit(trimmed.charAt(i))) {
                return OptionalInt.empty();
            }
        }
        int n = Integer.parseInt(trimmed);
        return (n >= 1 && n <= maxOptions) ? OptionalInt.of(n) : OptionalInt.empty();
    }

    /** Parses "<number> <search/note text>" strictly for options that declare {@code acceptsInput == true}. */
    public static Optional<Map.Entry<Integer, String>> parseNumberWithInput(String rawMessage, int maxOptions) {
        if (rawMessage == null || maxOptions <= 0) return Optional.empty();
        String trimmed = rawMessage.strip();
        int space = -1;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                space = i;
                break;
            }
        }
        if (space <= 0 || space > 2) {
            return Optional.empty();
        }
        String numPart = trimmed.substring(0, space);
        for (int i = 0; i < numPart.length(); i++) {
            if (!Character.isDigit(numPart.charAt(i))) {
                return Optional.empty();
            }
        }
        int n = Integer.parseInt(numPart);
        if (n < 1 || n > maxOptions) return Optional.empty();
        String rest = trimmed.substring(space + 1).strip();
        if (rest.isEmpty()) return Optional.empty();
        return Optional.of(Map.entry(n, rest.length() > 256 ? rest.substring(0, 256) : rest));
    }

    /**
     * Attempts to handle an already-addressed directed chat message via MCA: Kingdoms' dynamic audience.
     * Returns true iff this router consumed the message cleanly.
     */
    public static boolean tryHandleDirected(ServerPlayer player, Entity villager, String message, long now) {
        if (player == null || villager == null || message == null || player.getServer() == null) {
            return false;
        }
        if (!KingdomAudienceBridge.isAvailable()
                || !KingdomAudienceBridge.capabilities(player.getServer()).allowsRead()) {
            return false;
        }
        String norm = normalize(message);
        // 1. Check active private chat governance turn for this exact (player, villager)
        ChatAudienceTurn active = ACTIVE_TURNS.get(player.getUUID());
        if (active != null) {
            if (!active.villagerId().equals(villager.getUUID()) || now - active.updatedTick() > CHAT_PAGE_TTL_TICKS) {
                closeTurn(player, active, CloseReason.TIMED_OUT);
                active = null;
            }
        }
        if (active != null) {
            if ("cancel".equals(norm) || "cancelar".equals(norm) || "nevermind".equals(norm)) {
                closeTurn(player, active, CloseReason.COMPLETED);
                sendPrivateComponent(player, villager,
                        Component.translatable("mcaconversations.audience.chat.cancelled"));
                return true;
            }
            if (("check".equals(norm) || "status".equals(norm) || "verificar".equals(norm))
                    && active.checkOperationId() != null) {
                Map<String, Object> result = KingdomAudienceBridge.check(player, active.checkOperationId());
                Object rawSummary = result == null ? null : result.getOrDefault("summary", result.get("message"));
                String summary = rawSummary == null ? "" : String.valueOf(rawSummary);
                if (summary.isBlank()) {
                    sendPrivateComponent(player, villager,
                            Component.translatable("mcaconversations.audience.chat.check_none"));
                } else {
                    sendPrivateLine(player, villager, summary);
                }
                return true;
            }
            if (("back".equals(norm) || "voltar".equals(norm)) && active.backHandle() != null) {
                return advanceTurn(player, villager, active, active.backHandle(), "", now);
            }
            if (isBareAffirmation(norm)) {
                // Explicitly refuse bare "yes"/"sim" on a governance turn so players never commit accidentally.
                sendPrivateComponent(player, villager,
                        Component.translatable("mcaconversations.audience.chat.confirm_number_required"));
                return true;
            }
            OptionalInt explicit = parseExplicitNumber(message, active.listedOptions().size());
            if (explicit.isPresent()) {
                KingdomAudienceBridge.OptionView chosen = active.listedOptions().get(explicit.getAsInt() - 1);
                if (!chosen.enabled()) {
                    if (chosen.disabledReason().isBlank()) {
                        sendPrivateComponent(player, villager,
                                Component.translatable("mcaconversations.audience.chat.option_unavailable"));
                    } else {
                        sendPrivateLine(player, villager, chosen.disabledReason());
                    }
                    return true;
                }
                return advanceTurn(player, villager, active, chosen.choiceHandle(), "", now);
            }
            Optional<Map.Entry<Integer, String>> withInput = parseNumberWithInput(message, active.listedOptions().size());
            if (withInput.isPresent()) {
                KingdomAudienceBridge.OptionView chosen = active.listedOptions().get(withInput.get().getKey() - 1);
                if (chosen.acceptsInput() && chosen.enabled()) {
                    return advanceTurn(player, villager, active, chosen.choiceHandle(), withInput.get().getValue(), now);
                }
            }
        }

        // 2. Otherwise check if this natural EN/PT utterance asks about a Kingdom governance area.
        Optional<String> categoryOpt = classifyIntent(message);
        if (categoryOpt.isEmpty()) {
            return false;
        }
        String dim = player.level().dimension().location().toString();
        Optional<ConversationHandle> handleOpt = ConversationLifecycle.begin(
                player.getUUID(), villager.getUUID(), dim, ConversationSession.Frontend.CHAT, now);
        if (handleOpt.isEmpty()) {
            return false;
        }
        UUID sessionId = handleOpt.get().sessionId();
        Optional<KingdomAudienceBridge.PageView> pageOpt = DynamicAudienceService.openForChat(player, villager, sessionId);
        if (pageOpt.isEmpty()) {
            ConversationLifecycle.terminate(handleOpt.get(), CloseReason.COMPLETED);
            return false;
        }
        KingdomAudienceBridge.PageView page = pageOpt.get();
        String wantedCat = categoryOpt.get();
        if (!wantedCat.equals(page.activeCategoryId())) {
            for (var c : page.categories()) {
                if (wantedCat.equals(c.id()) && c.switchHandle() != null) {
                    var switched = DynamicAudienceService.selectForChat(
                            player, villager, sessionId, page.pageRevision(), c.switchHandle(), "");
                    if (switched.isPresent() && switched.get().ok()) {
                        page = switched.get();
                    }
                    break;
                }
            }
        }
        presentCategoryPrivately(player, villager, sessionId, page, wantedCat, now);
        return true;
    }

    private static void closeTurn(ServerPlayer player, ChatAudienceTurn turn, CloseReason reason) {
        if (player == null || turn == null) {
            return;
        }
        ACTIVE_TURNS.remove(player.getUUID(), turn);
        KingdomAudienceBridge.close(player, turn.sessionId());
        ConversationLifecycle.terminateIfCurrent(player.getUUID(), turn.sessionId(), turn.villagerId(), reason);
    }

    private static boolean advanceTurn(ServerPlayer player, Entity villager, ChatAudienceTurn active,
                                       UUID choiceHandle, String optionalInput, long now) {
        Optional<KingdomAudienceBridge.PageView> nextOpt = DynamicAudienceService.selectForChat(
                player, villager, active.sessionId(), active.pageRevision(), choiceHandle, optionalInput);
        if (nextOpt.isEmpty()) {
            closeTurn(player, active, CloseReason.TIMED_OUT);
            sendPrivateComponent(player, villager,
                    Component.translatable("mcaconversations.audience.chat.expired"));
            return true;
        }
        KingdomAudienceBridge.PageView next = nextOpt.get();
        if (!next.ok()) {
            closeTurn(player, active, CloseReason.COMPLETED);
            if (next.speakerLine().isBlank()) {
                sendPrivateComponent(player, villager,
                        Component.translatable("mcaconversations.audience.chat.refused"));
            } else {
                sendPrivateLine(player, villager, next.speakerLine());
            }
            return true;
        }
        String targetCat = !next.activeCategoryId().isBlank() ? next.activeCategoryId() : active.categoryId();
        presentCategoryPrivately(player, villager, active.sessionId(), next, targetCat, now);
        return true;
    }

    private static void presentCategoryPrivately(ServerPlayer player, Entity villager, UUID sessionId,
                                                 KingdomAudienceBridge.PageView page, String preferredCategory, long now) {
        KingdomAudienceBridge.CategoryView chosen = null;
        for (KingdomAudienceBridge.CategoryView c : page.categories()) {
            if (c.id().equals(preferredCategory)) {
                chosen = c;
                break;
            }
        }
        if (chosen == null && !page.categories().isEmpty()) {
            chosen = page.categories().get(0);
        }
        if (chosen == null) {
            ACTIVE_TURNS.remove(player.getUUID());
            KingdomAudienceBridge.close(player, sessionId);
            ConversationLifecycle.terminateIfCurrent(player.getUUID(), sessionId, villager.getUUID(), CloseReason.COMPLETED);
            sendPrivateComponent(player, villager,
                    Component.translatable("mcaconversations.audience.chat.none_available"));
            return;
        }
        String line = page.speakerLine();
        String scope = page.handoffPrefill().getOrDefault("_scope", "").trim();
        if (!page.statusLine().isBlank() && !page.statusLine().trim().equals(scope)) {
            line = line.isBlank() ? page.statusLine() : line + " (" + page.statusLine() + ")";
        }
        if (!line.isBlank()) {
            sendPrivateLine(player, villager, line);
        }
        List<KingdomAudienceBridge.OptionView> opts = chosen.options();
        for (int i = 0; i < opts.size(); i++) {
            KingdomAudienceBridge.OptionView o = opts.get(i);
            MutableComponent row = Component.literal("  [" + (i + 1) + "] ")
                    .withStyle(o.requiresConfirmation() ? ChatFormatting.GOLD : ChatFormatting.AQUA)
                    .append(dev.otectus.mcaconversations.compat.AudienceTextSanitizer.toServerComponent(o.label())
                            .copy()
                            .withStyle(o.enabled() ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY));
            if (!o.subtitle().isBlank()) {
                row.append(Component.literal(" — ").withStyle(ChatFormatting.GRAY))
                        .append(dev.otectus.mcaconversations.compat.AudienceTextSanitizer.toServerComponent(o.subtitle())
                                .copy().withStyle(ChatFormatting.GRAY));
            }
            if (!o.enabled() && !o.disabledReason().isBlank()) {
                row.append(Component.literal(" (").withStyle(ChatFormatting.RED))
                        .append(dev.otectus.mcaconversations.compat.AudienceTextSanitizer.toServerComponent(o.disabledReason())
                                .copy().withStyle(ChatFormatting.RED))
                        .append(Component.literal(")").withStyle(ChatFormatting.RED));
            }
            player.sendSystemMessage(row);
        }
        StringBuilder hints = new StringBuilder();
        if (page.canBack() && page.backChoiceHandle() != null) {
            hints.append("back / ");
        }
        if (page.checkOperationId() != null) {
            hints.append("check / ");
        }
        hints.append("cancel");
        player.sendSystemMessage(Component.literal("  [" + hints + "]").withStyle(ChatFormatting.DARK_GRAY));
        ACTIVE_TURNS.put(player.getUUID(), new ChatAudienceTurn(
                sessionId, villager.getUUID(), page.pageRevision(), chosen.id(),
                opts, page.backChoiceHandle(), page.checkOperationId(), now));
    }

    private static void sendPrivateLine(ServerPlayer player, Entity villager, String text) {
        sendPrivateComponent(player, villager,
                dev.otectus.mcaconversations.compat.AudienceTextSanitizer.toServerComponent(text));
    }

    private static void sendPrivateComponent(ServerPlayer player, Entity villager, Component content) {
        Component msg = Component.literal("<").withStyle(ChatFormatting.GOLD)
                .append(villager.getDisplayName().copy().withStyle(ChatFormatting.GOLD))
                .append(Component.literal("> ").withStyle(ChatFormatting.GOLD))
                .append(content.copy().withStyle(ChatFormatting.WHITE));
        player.sendSystemMessage(msg);
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    static String normalize(String raw) {
        if (raw == null) return "";
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        return decomposed.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9\\s-]", " ").replaceAll("\\s+", " ").strip();
    }
}
