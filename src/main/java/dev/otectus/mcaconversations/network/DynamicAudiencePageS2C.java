package dev.otectus.mcaconversations.network;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.KingdomAudienceBridge;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

/**
 * Protocol 11 (ID 27, S2C): bounded dynamic conversational governance page for one active viewer+villager
 * discussion. Enforces strict per-field limits and a hard {@value #MAX_ENCODED_BYTES} byte budget.
 */
public record DynamicAudiencePageS2C(
        ConversationRef ref,
        long pageRevision,
        String activeCategoryId,
        String activeSubjectKey,
        String speakerLine,
        String statusLine,
        boolean canBack,
        UUID backChoiceHandle,
        boolean acceptsInput,
        String inputHint,
        List<CategoryPayload> categories,
        String outcomeKind,
        UUID checkOperationId,
        String handoffTarget,
        String handoffTaskId,
        Map<String, String> handoffPrefill) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<DynamicAudiencePageS2C> TYPE = new CustomPacketPayload.Type<>(
            ResourceLocation.fromNamespaceAndPath(McaConversations.MOD_ID, "dynamic_audience_page"));
    public static final StreamCodec<FriendlyByteBuf, DynamicAudiencePageS2C> STREAM_CODEC =
            StreamCodec.of((buf, msg) -> encode(msg, buf), DynamicAudiencePageS2C::decode);

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static final int MAX_ENCODED_BYTES = 16_384;
    public static final int MAX_CATEGORIES = 8;
    public static final int MAX_OPTIONS = 8;
    public static final int MAX_PREFILL = 8;

    public record OptionPayload(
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

        public OptionPayload {
            Objects.requireNonNull(choiceHandle, "choiceHandle");
            label = clamp(label, 160);
            subtitle = clamp(subtitle, 192);
            disabledReason = clamp(disabledReason, 192);
            badgeText = clamp(badgeText, 32);
            handoffTarget = clamp(handoffTarget, 32);
            handoffTaskId = clamp(handoffTaskId, 64);
            handoffPrefill = clampMap(handoffPrefill);
        }
    }

    public record CategoryPayload(
            String id,
            String titleKey,
            String badgeText,
            int sortOrder,
            List<OptionPayload> options) {

        public CategoryPayload {
            id = clamp(id, 64);
            titleKey = clamp(titleKey, 128);
            badgeText = clamp(badgeText, 32);
            options = options == null ? List.of() : List.copyOf(options.subList(0, Math.min(options.size(), MAX_OPTIONS)));
        }
    }

    public DynamicAudiencePageS2C {
        ref = ref == null ? ConversationRef.NONE : ref;
        activeCategoryId = clamp(activeCategoryId, 64);
        activeSubjectKey = clamp(activeSubjectKey, 64);
        speakerLine = clamp(speakerLine, 512);
        statusLine = clamp(statusLine, 256);
        inputHint = clamp(inputHint, 128);
        categories = categories == null ? List.of() : List.copyOf(categories.subList(0, Math.min(categories.size(), MAX_CATEGORIES)));
        outcomeKind = clamp(outcomeKind, 32);
        handoffTarget = clamp(handoffTarget, 32);
        handoffTaskId = clamp(handoffTaskId, 64);
        handoffPrefill = clampMap(handoffPrefill);
    }

    public static DynamicAudiencePageS2C fromBridge(ConversationRef ref, KingdomAudienceBridge.PageView page) {
        List<CategoryPayload> cats = new ArrayList<>();
        for (KingdomAudienceBridge.CategoryView c : page.categories()) {
            if (cats.size() >= MAX_CATEGORIES) break;
            List<OptionPayload> opts = new ArrayList<>();
            for (KingdomAudienceBridge.OptionView o : c.options()) {
                if (opts.size() >= MAX_OPTIONS) break;
                opts.add(new OptionPayload(
                        o.choiceHandle(), o.label(), o.subtitle(), o.disabledReason(), o.badgeText(),
                        o.enabled(), o.highlighted(), o.requiresConfirmation(), o.acceptsInput(),
                        o.handoffTarget(), o.handoffTaskId(), o.handoffPrefill()));
            }
            cats.add(new CategoryPayload(c.id(), c.titleKey(), c.badgeText(), c.sortOrder(), opts));
        }
        return fitBudget(new DynamicAudiencePageS2C(
                ref, page.pageRevision(), page.activeCategoryId(), page.activeSubjectKey(),
                page.speakerLine(), page.statusLine(), page.canBack(), page.backChoiceHandle(),
                page.acceptsInput(), page.inputHint(), cats, page.outcomeKind(),
                page.checkOperationId(), page.handoffTarget(), page.handoffTaskId(), page.handoffPrefill()));
    }

    /** Guarantees encoded wire size never exceeds {@value #MAX_ENCODED_BYTES} bytes. */
    public static DynamicAudiencePageS2C fitBudget(DynamicAudiencePageS2C packet) {
        if (encodedSize(packet) <= MAX_ENCODED_BYTES) {
            return packet;
        }
        // Pass 1: trim secondary copy and drop per-option prefill maps.
        DynamicAudiencePageS2C candidate = trimCopy(packet, 256, 128, 64, 80, 64, 64, false);
        if (encodedSize(candidate) <= MAX_ENCODED_BYTES) {
            return candidate;
        }
        // Pass 2: trim tighter and keep subtitles/disabledReasons short.
        candidate = trimCopy(candidate, 192, 96, 48, 64, 32, 48, false);
        if (encodedSize(candidate) <= MAX_ENCODED_BYTES) {
            return candidate;
        }
        // Pass 3: keep full options on the active category and strip secondary descriptions on inactive tabs.
        candidate = trimCopy(candidate, 160, 80, 32, 56, 0, 32, true);
        if (encodedSize(candidate) <= MAX_ENCODED_BYTES) {
            return candidate;
        }
        // Pass 4: iteratively drop options from inactive categories, then tail options from active category.
        List<CategoryPayload> cats = new ArrayList<>(candidate.categories());
        for (int i = cats.size() - 1; i >= 0 && encodedSize(withCategories(candidate, cats)) > MAX_ENCODED_BYTES; i--) {
            CategoryPayload c = cats.get(i);
            if (!c.id().equals(candidate.activeCategoryId()) && !c.options().isEmpty()) {
                cats.set(i, new CategoryPayload(c.id(), c.titleKey(), c.badgeText(), c.sortOrder(), List.of()));
            }
        }
        candidate = withCategories(candidate, cats);
        for (int i = cats.size() - 1; i >= 0 && encodedSize(candidate) > MAX_ENCODED_BYTES; i--) {
            CategoryPayload c = cats.get(i);
            List<OptionPayload> opts = new ArrayList<>(c.options());
            while (!opts.isEmpty() && encodedSize(candidate) > MAX_ENCODED_BYTES) {
                opts.remove(opts.size() - 1);
                cats.set(i, new CategoryPayload(c.id(), c.titleKey(), c.badgeText(), c.sortOrder(), opts));
                candidate = withCategories(candidate, cats);
            }
        }
        return candidate;
    }

    private static DynamicAudiencePageS2C trimCopy(
            DynamicAudiencePageS2C packet, int speakerMax, int statusMax, int hintMax,
            int labelMax, int subtitleMax, int reasonMax, boolean dropInactiveDetails) {
        List<CategoryPayload> trimmedCats = new ArrayList<>();
        for (CategoryPayload c : packet.categories()) {
            boolean active = c.id().equals(packet.activeCategoryId());
            List<OptionPayload> opts = new ArrayList<>();
            for (OptionPayload o : c.options()) {
                String sub = (!active && dropInactiveDetails) ? "" : clamp(o.subtitle(), subtitleMax);
                String reason = (!active && dropInactiveDetails) ? "" : clamp(o.disabledReason(), reasonMax);
                opts.add(new OptionPayload(o.choiceHandle(), clamp(o.label(), labelMax), sub,
                        reason, o.badgeText(), o.enabled(), o.highlighted(),
                        o.requiresConfirmation(), o.acceptsInput(), o.handoffTarget(), o.handoffTaskId(), Map.of()));
            }
            trimmedCats.add(new CategoryPayload(c.id(), c.titleKey(), c.badgeText(), c.sortOrder(), opts));
        }
        return new DynamicAudiencePageS2C(
                packet.ref(), packet.pageRevision(), packet.activeCategoryId(), packet.activeSubjectKey(),
                clamp(packet.speakerLine(), speakerMax), clamp(packet.statusLine(), statusMax),
                packet.canBack(), packet.backChoiceHandle(), packet.acceptsInput(), clamp(packet.inputHint(), hintMax),
                trimmedCats, packet.outcomeKind(), packet.checkOperationId(),
                packet.handoffTarget(), packet.handoffTaskId(), packet.handoffPrefill());
    }

    private static DynamicAudiencePageS2C withCategories(DynamicAudiencePageS2C packet, List<CategoryPayload> cats) {
        return new DynamicAudiencePageS2C(
                packet.ref(), packet.pageRevision(), packet.activeCategoryId(), packet.activeSubjectKey(),
                packet.speakerLine(), packet.statusLine(), packet.canBack(), packet.backChoiceHandle(),
                packet.acceptsInput(), packet.inputHint(), cats, packet.outcomeKind(), packet.checkOperationId(),
                packet.handoffTarget(), packet.handoffTaskId(), packet.handoffPrefill());
    }

    private static int encodedSize(DynamicAudiencePageS2C packet) {
        FriendlyByteBuf probe = new FriendlyByteBuf(Unpooled.buffer(1024));
        try {
            writeUnchecked(packet, probe);
            return probe.writerIndex();
        } finally {
            probe.release();
        }
    }

    public static void encode(DynamicAudiencePageS2C msg, FriendlyByteBuf buf) {
        DynamicAudiencePageS2C safe = fitBudget(msg);
        writeUnchecked(safe, buf);
    }

    private static void writeUnchecked(DynamicAudiencePageS2C msg, FriendlyByteBuf buf) {
        ConversationRef.write(buf, msg.ref());
        buf.writeVarLong(msg.pageRevision());
        buf.writeUtf(msg.activeCategoryId(), 64);
        buf.writeUtf(msg.activeSubjectKey(), 64);
        buf.writeUtf(msg.speakerLine(), 512);
        buf.writeUtf(msg.statusLine(), 256);
        buf.writeBoolean(msg.canBack());
        ConversationRef.writeOptionalUuid(buf, msg.backChoiceHandle());
        buf.writeBoolean(msg.acceptsInput());
        buf.writeUtf(msg.inputHint(), 128);
        buf.writeVarInt(msg.categories().size());
        for (CategoryPayload c : msg.categories()) {
            buf.writeUtf(c.id(), 64);
            buf.writeUtf(c.titleKey(), 128);
            buf.writeUtf(c.badgeText(), 32);
            buf.writeVarInt(c.sortOrder());
            buf.writeVarInt(c.options().size());
            for (OptionPayload o : c.options()) {
                buf.writeUUID(o.choiceHandle());
                buf.writeUtf(o.label(), 160);
                buf.writeUtf(o.subtitle(), 192);
                buf.writeUtf(o.disabledReason(), 192);
                buf.writeUtf(o.badgeText(), 32);
                buf.writeBoolean(o.enabled());
                buf.writeBoolean(o.highlighted());
                buf.writeBoolean(o.requiresConfirmation());
                buf.writeBoolean(o.acceptsInput());
                buf.writeUtf(o.handoffTarget(), 32);
                buf.writeUtf(o.handoffTaskId(), 64);
                writeMap(buf, o.handoffPrefill());
            }
        }
        buf.writeUtf(msg.outcomeKind(), 32);
        ConversationRef.writeOptionalUuid(buf, msg.checkOperationId());
        buf.writeUtf(msg.handoffTarget(), 32);
        buf.writeUtf(msg.handoffTaskId(), 64);
        writeMap(buf, msg.handoffPrefill());
    }

    public static DynamicAudiencePageS2C decode(FriendlyByteBuf buf) {
        ConversationRef ref = ConversationRef.read(buf);
        long rev = buf.readVarLong();
        String activeCat = buf.readUtf(64);
        String activeSubject = buf.readUtf(64);
        String speakerLine = buf.readUtf(512);
        String statusLine = buf.readUtf(256);
        boolean canBack = buf.readBoolean();
        UUID backHandle = ConversationRef.readOptionalUuid(buf);
        boolean acceptsInput = buf.readBoolean();
        String inputHint = buf.readUtf(128);
        int catCount = readBoundedCount(buf, MAX_CATEGORIES, "categories");
        List<CategoryPayload> cats = new ArrayList<>(catCount);
        for (int i = 0; i < catCount; i++) {
            String cid = buf.readUtf(64);
            String titleKey = buf.readUtf(128);
            String badge = buf.readUtf(32);
            int sort = buf.readVarInt();
            int optCount = readBoundedCount(buf, MAX_OPTIONS, "options");
            List<OptionPayload> opts = new ArrayList<>(optCount);
            for (int j = 0; j < optCount; j++) {
                UUID ch = buf.readUUID();
                String label = buf.readUtf(160);
                String sub = buf.readUtf(192);
                String dis = buf.readUtf(192);
                String obadge = buf.readUtf(32);
                boolean en = buf.readBoolean();
                boolean hi = buf.readBoolean();
                boolean confirm = buf.readBoolean();
                boolean inp = buf.readBoolean();
                String ht = buf.readUtf(32);
                String htask = buf.readUtf(64);
                Map<String, String> pre = readMap(buf);
                opts.add(new OptionPayload(ch, label, sub, dis, obadge, en, hi, confirm, inp, ht, htask, pre));
            }
            cats.add(new CategoryPayload(cid, titleKey, badge, sort, opts));
        }
        String outcomeKind = buf.readUtf(32);
        UUID checkOp = ConversationRef.readOptionalUuid(buf);
        String ht = buf.readUtf(32);
        String htask = buf.readUtf(64);
        Map<String, String> pre = readMap(buf);
        return new DynamicAudiencePageS2C(ref, rev, activeCat, activeSubject, speakerLine, statusLine,
                canBack, backHandle, acceptsInput, inputHint, cats, outcomeKind, checkOp, ht, htask, pre);
    }

    private static void writeMap(FriendlyByteBuf buf, Map<String, String> map) {
        buf.writeVarInt(map.size());
        for (Map.Entry<String, String> e : map.entrySet()) {
            buf.writeUtf(clamp(e.getKey(), 64), 64);
            buf.writeUtf(clamp(e.getValue(), 160), 160);
        }
    }

    private static int readBoundedCount(FriendlyByteBuf buf, int max, String label) {
        int count = buf.readVarInt();
        if (count < 0 || count > max) {
            throw new io.netty.handler.codec.DecoderException(
                    "Invalid DynamicAudiencePageS2C " + label + " count: " + count);
        }
        return count;
    }

    private static Map<String, String> readMap(FriendlyByteBuf buf) {
        int n = readBoundedCount(buf, MAX_PREFILL, "prefill");
        if (n == 0) return Map.of();
        Map<String, String> out = new LinkedHashMap<>(n);
        for (int i = 0; i < n; i++) {
            String k = buf.readUtf(64);
            String v = buf.readUtf(160);
            if (!k.isBlank()) out.put(k, v);
        }
        return Map.copyOf(out);
    }

    private static Map<String, String> clampMap(Map<String, String> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : raw.entrySet()) {
            if (out.size() >= MAX_PREFILL) break;
            if (e.getKey() != null && e.getValue() != null) {
                out.put(clamp(e.getKey(), 64), clamp(e.getValue(), 160));
            }
        }
        return Map.copyOf(out);
    }

    private static String clamp(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
