package dev.otectus.mcaconversations.client.attention;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.attention.AttentionCategory;
import dev.otectus.mcaconversations.client.ClientUiResourceGeneration;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionClientSettings;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionLineLayout;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionProfile;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionSourceResolver;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionTextRenderer;
import dev.otectus.mcaconversations.network.AttentionEntry;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Draws attention bubbles in the world (handoff §6.2–§6.3): a small pixel-art speech balloon with the
 * category's icon, above the villager's actual head, facing the camera.
 *
 * <p>Ordinary depth testing, always: a wall hides a bubble exactly as it hides the villager, and nothing
 * here draws through terrain, off screen or on a minimap. Hidden for the conversation partner while a
 * dialogue screen is open (the menu shows the matching entry instead), for anything the viewer cannot
 * see, for sleeping or dead villagers, with the HUD hidden, and for categories this client muted.
 *
 * <p>At most {@code maxVisibleBubbles}, chosen stably: the looked-at villager first, then a villager
 * speaking, then urgency, then what was already showing, then distance in two-block steps, then the
 * uuid, so recomputing the same scene never shuffles which bubbles are drawn. One restrained entrance:
 * under FULL motion a four-tick fade and scale settle, under REDUCED a four-tick fade, under OFF nothing.
 * No pulsing, no particles.
 *
 * <h2>Spoken lines</h2>
 *
 * <p>With {@code [signals] spokenLineBubbles} on, a villager who just said something to this player (or
 * within their hearing) shows it here for a while ({@link SpokenLines}): the same balloon, widened to
 * hold at most {@value #MAX_ROWS} short wrapped lines, in the same anchor — one bubble per villager,
 * never two stacked — and the attention icon comes back, with its entrance, when the line is gone. The
 * line is laid out with the client's own font splitter and bidirectional ordering, so its translation,
 * styles, right-to-left scripts and unspaced CJK text wrap as chat would wrap them, and a glyph the
 * font lacks falls back exactly as it does in chat. Laid out once per line and language, never per
 * frame. Typing a reply in the chat screen keeps the partner's line visible; any other screen hides it.
 */
public final class AttentionRenderer {

    static final String NAMESPACE = McaConversations.MOD_ID;
    /** World size of one bubble pixel at the base scale. */
    static final float PIXEL = 0.02F;
    static final int FRAME_W = 24;
    static final int FRAME_H = 24;
    static final int ICON = 16;
    /** Distance over which a bubble fades at the edge of the visible range. */
    static final double FADE = 2.0D;
    static final int ENTRANCE_TICKS = 4;
    /** Font pixels one wrapped spoken line may take; with {@link #TEXT_SCALE} about two blocks at most. */
    static final int TEXT_WIDTH = 120;
    static final int MAX_ROWS = 3;
    /** A spoken-line balloon is drawn a little smaller than one icon pixel per font pixel. */
    static final float TEXT_SCALE = 0.8F;
    static final int PAD_X = 4;
    static final int PAD_Y = 3;
    static final int TAIL = 3;
    private static final FormattedText ELLIPSIS = FormattedText.of("…");

    // The balloon palette of tools/expressions/signal_icons.py, so text and icon balloons are one style.
    private static final int INK = 0x2B2B33;
    private static final int INTERIOR = 0xF2EFE6;
    private static final int SHADE = 0xD6D0C2;
    private static final int CONTRAST_OUTLINE = 0x000000;
    private static final int CONTRAST_INTERIOR = 0xFFFFFF;

    private static final Map<String, ResourceLocation> ICONS = new HashMap<>();
    private static final ResourceLocation FRAME = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "textures/gui/conversation_signals/frame.png");
    private static final ResourceLocation FRAME_CONTRAST =
            ResourceLocation.fromNamespaceAndPath(NAMESPACE, "textures/gui/conversation_signals/frame_contrast.png");
    private static final Set<UUID> LAST_VISIBLE = new HashSet<>();
    private static final Map<UUID, Layout> LAYOUTS = new HashMap<>();

    /** One balloon to draw: an icon entry, or a spoken line, never both. */
    private record Visible(Entity entity, AttentionEntry entry, SpokenLines.Line line, long appeared, double distance,
                           boolean looked) {
        UUID actor() {
            return line != null ? line.speaker() : entry.actor();
        }

        int urgency() {
            return entry == null ? 0 : entry.urgency();
        }
    }

    /** A spoken line wrapped for one language and emotion setting: its pre-laid-out rows and widths. */
    private record Layout(SpokenLines.Line line, Language language, int emotionStamp, int resGen,
                          EmotionLineLayout emotionLayout, List<FormattedCharSequence> rows, int[] widths,
                          int width) {
    }

    private AttentionRenderer() {
    }

    public static void render(PoseStack pose, Camera camera, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        boolean icons = McaConversationsConfig.attentionBubbles();
        boolean spoken = McaConversationsConfig.spokenLineBubbles();
        if (level == null || player == null || minecraft.options.hideGui || (!icons && !spoken)) {
            LAST_VISIBLE.clear();
            return;
        }
        int cap = McaConversationsConfig.maxVisibleBubbles();
        if (cap <= 0) {
            return;
        }
        double range = McaConversationsConfig.bubbleDistance();
        Set<String> muted = McaConversationsConfig.mutedSignalCategories();
        boolean townsteadDialogue = dev.otectus.mcaconversations.client.townstead.TownsteadClientV1
                .isDialogueScreen(minecraft.screen);
        boolean dialogueScreen = (minecraft.screen != null && !(minecraft.screen instanceof ChatScreen))
                || townsteadDialogue;
        UUID partner = minecraft.screen == null ? null
                : dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages.currentRef().villagerId();
        if (partner == null && dialogueScreen && minecraft.crosshairPickEntity != null) {
            partner = minecraft.crosshairPickEntity.getUUID();
        }
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 look = player.getViewVector(partialTick);
        long now = ClientAttentionState.clientTick();
        Map<UUID, Visible> byActor = new LinkedHashMap<>();
        if (spoken) {
            for (SpokenLines.Line line : SpokenLines.all()) {
                Entity entity = level.getEntity(line.entityId());
                if (!drawable(entity, line.speaker(), player) || dialogueScreen && line.speaker().equals(partner)) {
                    continue;
                }
                double distance = entity.getPosition(partialTick).distanceTo(eye);
                if (distance <= range) {
                    byActor.put(line.speaker(), new Visible(entity, null, line, line.receivedTick(), distance,
                            looked(entity, eye, look, partialTick)));
                }
            }
        }
        if (icons) {
            for (ClientAttentionState.Shown shown : ClientAttentionState.all()) {
                AttentionEntry entry = shown.entry();
                if (byActor.containsKey(entry.actor()) || muted.contains(entry.category())) {
                    continue;
                }
                Entity entity = level.getEntity(entry.entityId());
                if (!drawable(entity, entry.actor(), player) || entity.getUUID().equals(partner)) {
                    continue;
                }
                double distance = entity.getPosition(partialTick).distanceTo(eye);
                if (distance > range) {
                    continue;
                }
                // Back from a spoken line: the icon makes its entrance again rather than popping in.
                long appeared = Math.max(shown.appearedTick(), SpokenLines.endedAt(entry.actor()));
                byActor.put(entry.actor(), new Visible(entity, entry, null, appeared, distance,
                        looked(entity, eye, look, partialTick)));
            }
        }
        List<Visible> candidates = new ArrayList<>(byActor.values());
        candidates.sort(Comparator.<Visible>comparingInt(v -> v.looked() ? 0 : 1)
                .thenComparingInt(v -> v.line() != null ? 0 : 1)
                .thenComparingInt(v -> -v.urgency())
                .thenComparingInt(v -> LAST_VISIBLE.contains(v.actor()) ? 0 : 1)
                .thenComparingInt(v -> (int) (v.distance() / 2.0D))
                .thenComparing(Visible::actor));
        List<Visible> drawn = candidates.subList(0, Math.min(cap, candidates.size()));
        LAST_VISIBLE.clear();
        if (drawn.isEmpty()) {
            return;
        }
        MotionMode motion = McaConversationsConfig.motionMode();
        float opacity = (float) McaConversationsConfig.bubbleOpacity();
        float scale = (float) McaConversationsConfig.bubbleScale();
        boolean contrast = McaConversationsConfig.highContrastBubbles();
        ResourceLocation frame = contrast ? FRAME_CONTRAST : FRAME;
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Font font = minecraft.font;
        Vec3 cameraPosition = camera.getPosition();
        // Frames first, icons and text after: equal depth, and the second pass's polygon offset keeps it in front.
        for (int pass = 0; pass < 2; pass++) {
            for (Visible visible : drawn) {
                if (pass == 0) {
                    LAST_VISIBLE.add(visible.actor());
                }
                Layout layout = visible.line() == null ? null : layout(font, visible.line());
                if (visible.line() != null && layout == null) {
                    continue;
                }
                float entrance = motion == MotionMode.OFF ? 1.0F
                        : Math.min(1.0F, (now - visible.appeared() + partialTick) / ENTRANCE_TICKS);
                float alpha = opacity * entrance * (float) Math.max(0.0D, Math.min(1.0D, (range - visible.distance()) / FADE));
                if (visible.line() != null && motion != MotionMode.OFF) {
                    float left = visible.line().expiresTick() - now - partialTick;
                    alpha *= Math.max(0.0F, Math.min(1.0F, left / SpokenLines.FADE_OUT_TICKS));
                }
                if (alpha <= 0.02F) {
                    continue;
                }
                float size = scale * (motion == MotionMode.FULL ? 0.85F + 0.15F * entrance : 1.0F);
                if (visible.distance() < 2.0D) {
                    // Never fill the screen with a bubble from a villager standing right in front of you.
                    size *= (float) Math.max(0.5D, visible.distance() / 2.0D);
                }
                Entity entity = visible.entity();
                Vec3 base = entity.getPosition(partialTick);
                double lift = entity.getBbHeight() + 0.3D
                        + (entity.hasCustomName() ? 0.25D : 0.0D)
                        + (townsteadLoaded() ? 0.28D : 0.0D);
                pose.pushPose();
                pose.translate(base.x - cameraPosition.x, base.y + lift - cameraPosition.y, base.z - cameraPosition.z);
                pose.mulPose(camera.rotation());
                float unit = PIXEL * size * (layout == null ? 1.0F : TEXT_SCALE);
                // 1.21's camera quaternion carries a half turn about Y that 1.20.1's did not, so the
                // nameplate convention is scale(+s, -s, +s) here (EntityRenderer.renderNameTag); for
                // these flat quads it projects exactly as 1.20.1's scale(-s, -s, +s) did.
                pose.scale(unit, -unit, unit);
                Matrix4f matrix = pose.last().pose();
                int a = Math.round(alpha * 255.0F);
                if (layout != null) {
                    if (pass == 0) {
                        balloon(buffers.getBuffer(RenderType.textBackground()), matrix, layout, font.lineHeight, a,
                                contrast);
                    } else {
                        text(font, buffers, matrix, layout, a, contrast, now, partialTick);
                    }
                } else if (pass == 0) {
                    VertexConsumer consumer = buffers.getBuffer(RenderType.text(frame));
                    quad(consumer, matrix, -FRAME_W / 2.0F, -FRAME_H, FRAME_W / 2.0F, 0.0F, a);
                } else {
                    VertexConsumer consumer = buffers.getBuffer(RenderType.textPolygonOffset(icon(visible.entry().category())));
                    float top = -FRAME_H + 2.0F;
                    quad(consumer, matrix, -ICON / 2.0F, top, ICON / 2.0F, top + ICON, a);
                }
                pose.popPose();
            }
            buffers.endBatch();
        }
    }

    private static boolean townsteadLoaded() {
        net.neoforged.fml.ModList list = net.neoforged.fml.ModList.get();
        return list != null && list.isLoaded("townstead");
    }

    private static boolean drawable(Entity entity, UUID actor, LocalPlayer player) {
        return entity != null && entity.getUUID().equals(actor) && entity.isAlive() && !entity.isRemoved()
                && !entity.isInvisibleTo(player) && !(entity instanceof LivingEntity living && living.isSleeping());
    }

    private static boolean looked(Entity entity, Vec3 eye, Vec3 look, float partialTick) {
        Vec3 to = entity.getEyePosition(partialTick).subtract(eye);
        return to.lengthSqr() > 1.0E-6 && look.dot(to.normalize()) > 0.97D;
    }

    /**
     * The wrapped rows of a spoken line, cached until the line or the language changes. A line wider than
     * {@value #MAX_ROWS} rows keeps its first rows and ends the last with an ellipsis; the full line is in
     * chat. Null for a line with nothing visible to draw.
     */
    private static Layout layout(Font font, SpokenLines.Line line) {
        Language language = Language.getInstance();
        int emotionStamp = EmotionClientSettings.cacheStamp();
        int resGen = ClientUiResourceGeneration.current();
        Layout cached = LAYOUTS.get(line.speaker());
        if (cached != null && cached.line() == line && cached.language() == language
                && cached.emotionStamp() == emotionStamp && cached.resGen() == resGen) {
            return cached;
        }
        EmotionMarkupParser.ParsedDialogue parsed = EmotionSourceResolver.resolve(line.text(), null, false);
        EmotionLineLayout emotionLayout = EmotionLineLayout.build(
                        parsed,
                        font,
                        TEXT_WIDTH,
                        EmotionProfile.SurfaceTone.LIGHT,
                        EmotionClientSettings.formattingEnabled(),
                        McaConversationsConfig.QuestionReveal.OFF,
                        1.0D,
                        false,
                        line.receivedTick())
                .truncateWithEllipsis(MAX_ROWS, TEXT_WIDTH, font, ELLIPSIS.getString());
        List<EmotionLineLayout.Line> eLines = emotionLayout.lines();
        List<FormattedCharSequence> rows = new ArrayList<>(eLines.size());
        int[] widths = new int[eLines.size()];
        int width = 0;
        for (int i = 0; i < eLines.size(); i++) {
            EmotionLineLayout.Line eLine = eLines.get(i);
            FormattedCharSequence row = eLine.staticSequence();
            rows.add(row);
            widths[i] = Math.max(eLine.width(), font.width(row));
            width = Math.max(width, widths[i]);
        }
        Layout built = width <= 0
                ? null
                : new Layout(line, language, emotionStamp, resGen, emotionLayout, List.copyOf(rows), widths, width);
        if (LAYOUTS.size() >= SpokenLines.MAX_SPEAKERS * 2) {
            Set<UUID> live = new HashSet<>();
            SpokenLines.all().forEach(shown -> live.add(shown.speaker()));
            LAYOUTS.keySet().retainAll(live);
        }
        if (built != null) {
            LAYOUTS.put(line.speaker(), built);
        }
        return built;
    }

    /** The balloon behind a spoken line: outline, interior, the lower-edge shade, and a short tail. */
    private static void balloon(VertexConsumer consumer, Matrix4f matrix, Layout layout, int lineHeight, int alpha,
                                boolean contrast) {
        int outline = contrast ? CONTRAST_OUTLINE : INK;
        int interior = contrast ? CONTRAST_INTERIOR : INTERIOR;
        float textH = layout.rows().size() * lineHeight - 1;
        float left = -layout.width() / 2.0F - PAD_X;
        float right = layout.width() / 2.0F + PAD_X;
        float bottom = -TAIL;
        float top = bottom - textH - 2 * PAD_Y;
        rect(consumer, matrix, left - 1, top - 1, right + 1, bottom + 1, outline, alpha);
        rect(consumer, matrix, left, top, right, bottom, interior, alpha);
        if (!contrast) {
            rect(consumer, matrix, left, bottom - 1, right, bottom, SHADE, alpha);
        }
        // The tail: three stepped rows down to the anchor, opening into the balloon's interior.
        rect(consumer, matrix, -2, bottom, 2, bottom + 1, interior, alpha);
        rect(consumer, matrix, -2, bottom + 1, 2, bottom + 2, outline, alpha);
        rect(consumer, matrix, -1, bottom + 1, 1, bottom + 2, interior, alpha);
        rect(consumer, matrix, -1, bottom + 2, 1, bottom + 3, outline, alpha);
    }

    private static void text(Font font, MultiBufferSource buffers, Matrix4f matrix, Layout layout, int alpha,
                             boolean contrast, long now, float partialTick) {
        int baseRgb = contrast ? 0x000000 : INK;
        float textH = layout.rows().size() * font.lineHeight - 1;
        float top = -TAIL - textH - PAD_Y;
        MotionMode motion = ClientChoiceController.motionMode();
        float lineElapsedSeconds = Math.max(0.0F, (now - layout.line().receivedTick() + partialTick) / 20.0F);
        float timeSeconds = (now + partialTick) / 20.0F;
        List<EmotionLineLayout.Line> eLines = layout.emotionLayout().lines();
        for (int i = 0; i < eLines.size(); i++) {
            EmotionTextRenderer.drawLineInWorld(
                    font, buffers, matrix, eLines.get(i),
                    -layout.widths()[i] / 2.0F, top + i * font.lineHeight,
                    baseRgb, alpha, lineElapsedSeconds, timeSeconds, motion);
        }
    }

    private static void rect(VertexConsumer consumer, Matrix4f matrix, float x0, float y0, float x1, float y1, int rgb,
                             int alpha) {
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        consumer.addVertex(matrix, x0, y1, 0.0F).setColor(r, g, b, alpha).setLight(light);
        consumer.addVertex(matrix, x1, y1, 0.0F).setColor(r, g, b, alpha).setLight(light);
        consumer.addVertex(matrix, x1, y0, 0.0F).setColor(r, g, b, alpha).setLight(light);
        consumer.addVertex(matrix, x0, y0, 0.0F).setColor(r, g, b, alpha).setLight(light);
    }

    private static void quad(VertexConsumer consumer, Matrix4f matrix, float x0, float y0, float x1, float y1, int alpha) {
        int light = LightTexture.FULL_BRIGHT;
        consumer.addVertex(matrix, x0, y1, 0.0F).setColor(255, 255, 255, alpha).setUv(0.0F, 1.0F).setLight(light);
        consumer.addVertex(matrix, x1, y1, 0.0F).setColor(255, 255, 255, alpha).setUv(1.0F, 1.0F).setLight(light);
        consumer.addVertex(matrix, x1, y0, 0.0F).setColor(255, 255, 255, alpha).setUv(1.0F, 0.0F).setLight(light);
        consumer.addVertex(matrix, x0, y0, 0.0F).setColor(255, 255, 255, alpha).setUv(0.0F, 0.0F).setLight(light);
    }

    /** The icon texture for a category key; an unknown key draws the general icon. */
    static ResourceLocation icon(String category) {
        String key = AttentionCategory.byId(category).map(AttentionCategory::key).orElse(AttentionCategory.GENERAL.key());
        return ICONS.computeIfAbsent(key, k -> ResourceLocation.fromNamespaceAndPath(NAMESPACE, "textures/gui/conversation_signals/" + k + ".png"));
    }

    public static void forget() {
        LAST_VISIBLE.clear();
        LAYOUTS.clear();
    }
}
