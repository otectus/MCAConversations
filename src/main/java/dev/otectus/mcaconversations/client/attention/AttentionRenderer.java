package dev.otectus.mcaconversations.client.attention;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.McaConversationsConfig.MotionMode;
import dev.otectus.mcaconversations.attention.AttentionCategory;
import dev.otectus.mcaconversations.client.ClientUiResourceGeneration;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionClientSettings;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionLineLayout;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionProfile;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionSourceResolver;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionTextRenderer;
import dev.otectus.mcaconversations.client.speech.MobCompatClientBridge;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import dev.otectus.mcaconversations.network.AttentionEntry;
import net.minecraft.ChatFormatting;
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
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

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
 * <p>With {@code [signals] spokenLineBubbles} on (the default), MCA villager messages from
 * Conversations, MCA Reborn, Townstead, and other add-ons are intercepted out of chat and shown in
 * this world balloon ({@link SpokenLines}): widened to hold up to {@value #MAX_ROWS} wrapped lines,
 * in the same anchor — one bubble per villager, never two stacked — and the attention icon comes back,
 * with its entrance, when the line is gone. The line is laid out with the client's own font splitter
 * and bidirectional ordering, so its translation, styles, right-to-left scripts and unspaced CJK text
 * wrap cleanly, and a glyph the font lacks falls back naturally. Laid out once per line and language,
 * never per frame. Typing a reply in the chat screen keeps the partner's line visible; any dialogue
 * screen hides it for the active partner.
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
    /** Font pixels one wrapped spoken line may take; wider than icon mode so full lines remain readable. */
    static final int TEXT_WIDTH = 150;
    static final int MAX_ROWS = 8;
    /** Minimum visible range for spoken-line bubbles when chat suppression is active. */
    static final double MIN_SPOKEN_RANGE = 24.0D;
    /** A spoken-line balloon is drawn a little smaller than one icon pixel per font pixel. */
    static final float TEXT_SCALE = 0.8F;
    static final int PAD_X = 4;
    static final int PAD_Y = 3;
    static final int ICON_SIDE_PAD_X = 3;
    static final int ICON_SIDE_PAD_Y = 2;
    static final int TAIL = 3;
    private static final FormattedText ELLIPSIS = FormattedText.of("…");

    // The balloon palette of tools/expressions/signal_icons.py, so text and icon balloons are one style.
    private static final int INK = 0x2B2B33;
    private static final int INTERIOR = 0xF2EFE6;
    private static final int SHADE = 0xD6D0C2;
    private static final int CONTRAST_OUTLINE = 0x000000;
    private static final int CONTRAST_INTERIOR = 0xFFFFFF;

    private static final Map<String, ResourceLocation> ICONS = new HashMap<>();
    private static final ResourceLocation PIXEL_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(NAMESPACE, "textures/gui/conversation_signals/pixel.png");
    private static final ResourceLocation FRAME = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "textures/gui/conversation_signals/frame.png");
    private static final ResourceLocation FRAME_CONTRAST =
            ResourceLocation.fromNamespaceAndPath(NAMESPACE, "textures/gui/conversation_signals/frame_contrast.png");
    private static final Set<UUID> LAST_VISIBLE = new HashSet<>();
    private static final Map<UUID, Layout> LAYOUTS = new HashMap<>();
    private static final Map<UUID, CachedPlacement> PLACEMENT_CACHE = new HashMap<>();
    private static final Map<Integer, long[]> NAMEPLATE_CACHE = new HashMap<>();
    private static final Comparator<Visible> CANDIDATE_ORDER = Comparator
            .<Visible>comparingInt(v -> v.line() != null ? 0 : 1)
            .thenComparingInt(v -> v.looked() ? 0 : 1)
            .thenComparingInt(v -> -v.urgency())
            .thenComparingInt(v -> LAST_VISIBLE.contains(v.actor()) ? 0 : 1)
            .thenComparingInt(v -> (int) (v.distance() / 2.0D))
            .thenComparing(Visible::actor);
    private static final Comparator<Prepared> DEPTH_ORDER = Comparator
            .comparingDouble(Prepared::cameraDistance).reversed()
            .thenComparing(p -> p.visible().actor());

    private record CachedPlacement(long tick, Vec3 entityBase, Vec3 camPos, float unit,
                                   float topOuterW, float topOuterH, boolean avoidCeiling,
                                   BubblePlacement.Resolved resolved) {
    }

    /** One axis-aligned balloon quad in local bubble pixel coordinates. */
    record BalloonQuad(float x0, float y0, float x1, float y1, int rgb) {
    }

    /** One balloon to draw: an icon entry, or a spoken line, never both. */
    private record Visible(Entity entity, Vec3 base, double lift, AttentionEntry entry, SpokenLines.Line line,
                           long appeared, double distance, double cameraDistance, boolean looked, double maxRange) {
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

    /** A bubble with its layout, fade, world scale, and occlusion-resolved anchor computed once per frame. */
    private record Prepared(Visible visible, Layout layout, float alpha, float unit,
                            BubblePlacement.Resolved placement, double cameraDistance) {
    }

    private AttentionRenderer() {
    }

    public static void render(PoseStack pose, Camera camera, float partialTick) {
        if (ShaderRenderGuard.isRenderingShadowPass()
                || dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge.isAerialCameraActive()) {
            LAST_VISIBLE.clear();
            BubblePlacement.forget();
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        boolean icons = McaConversationsConfig.attentionBubbles();
        boolean spoken = McaConversationsConfig.spokenLineBubbles();
        if (level == null || player == null || minecraft.options.hideGui || (!icons && !spoken)) {
            LAST_VISIBLE.clear();
            BubblePlacement.forget();
            PLACEMENT_CACHE.clear();
            if (level == null) {
                NAMEPLATE_CACHE.clear();
            }
            return;
        }
        int cap = McaConversationsConfig.maxVisibleBubbles();
        if (cap <= 0) {
            LAST_VISIBLE.clear();
            BubblePlacement.forget();
            return;
        }
        double range = McaConversationsConfig.bubbleDistance();
        double spokenRange = Math.max(range, MIN_SPOKEN_RANGE);
        Set<String> muted = McaConversationsConfig.mutedSignalCategories();
        boolean townsteadDialogue = TownsteadClientV1.isRpgDialogueScreen(minecraft.screen);
        boolean dialogueScreen = (minecraft.screen != null && !(minecraft.screen instanceof ChatScreen))
                || townsteadDialogue;
        if (townsteadDialogue) {
            LAST_VISIBLE.clear();
            BubblePlacement.forget();
            return;
        }
        UUID partner = null;
        if (minecraft.screen != null) {
            partner = ClientChoiceMessages.screenVillagerId();
            if (partner == null) {
                partner = ClientChoiceMessages.currentRef().villagerId();
            }
            if (partner == null && dialogueScreen && minecraft.crosshairPickEntity != null) {
                partner = minecraft.crosshairPickEntity.getUUID();
            }
        }
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 look = player.getViewVector(partialTick);
        Vec3 cameraPosition = camera.getPosition();
        boolean townstead = townsteadLoaded();
        long now = ClientAttentionState.clientTick();
        Map<UUID, Visible> byActor = new LinkedHashMap<>();
        if (spoken) {
            for (SpokenLines.Line line : SpokenLines.all()) {
                Entity entity = level.getEntity(line.entityId());
                if (dialogueScreen && line.speaker().equals(partner)) {
                    continue;
                }
                Entity visibleBody = MobCompatClientBridge.visibleBodyOf(entity);
                Entity anchor = visibleBody != null && visibleBody.isAlive() && !visibleBody.isRemoved()
                        ? visibleBody : entity;
                if (!drawableSpoken(entity, anchor, line.speaker(), player)) {
                    continue;
                }
                McaConversationsConfig.HeartsteadSpeechBubbleOwner hsBubbleOwner =
                        McaConversationsConfig.heartsteadSpeechBubbleOwner();
                boolean hsShowing = dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                        .isBubbleShowing(anchor.getId());
                if (McaConversationsConfig.heartsteadEnabled() && hsShowing
                        && hsBubbleOwner == McaConversationsConfig.HeartsteadSpeechBubbleOwner.HEARTSTEAD) {
                    continue;
                }
                Vec3 base = anchor.getPosition(partialTick);
                double distance = base.distanceTo(eye);
                if (distance <= spokenRange) {
                    double lift = bubbleLift(anchor, townstead)
                            + (McaConversationsConfig.heartsteadEnabled() && hsShowing
                            && hsBubbleOwner == McaConversationsConfig.HeartsteadSpeechBubbleOwner.COEXIST_STACKED
                            ? 0.30D : 0.0D);
                    double cameraDistance = cameraPosition.distanceTo(base.add(0.0D, lift, 0.0D));
                    byActor.put(line.speaker(), new Visible(anchor, base, lift, null, line, line.receivedTick(),
                            distance, cameraDistance, looked(anchor, eye, look, partialTick), spokenRange));
                }
            }
        }
        if (icons) {
            for (ClientAttentionState.Shown shown : ClientAttentionState.all()) {
                AttentionEntry entry = shown.entry();
                if (byActor.containsKey(entry.actor()) || muted.contains(entry.category())
                        || entry.actor().equals(partner)) {
                    continue;
                }
                Entity entity = level.getEntity(entry.entityId());
                Entity visibleBody = MobCompatClientBridge.visibleBodyOf(entity);
                Entity anchor = visibleBody != null && visibleBody.isAlive() && !visibleBody.isRemoved()
                        ? visibleBody : entity;
                if (!drawableIcon(entity, anchor, entry.actor(), player)) {
                    continue;
                }
                McaConversationsConfig.HeartsteadSpeechBubbleOwner hsBubbleOwner =
                        McaConversationsConfig.heartsteadSpeechBubbleOwner();
                boolean hsShowing = dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge
                        .isBubbleShowing(anchor.getId());
                if (McaConversationsConfig.heartsteadEnabled() && hsShowing
                        && hsBubbleOwner == McaConversationsConfig.HeartsteadSpeechBubbleOwner.HEARTSTEAD) {
                    continue;
                }
                Vec3 base = anchor.getPosition(partialTick);
                double distance = base.distanceTo(eye);
                if (distance > range) {
                    continue;
                }
                // Back from a spoken line: the icon makes its entrance again rather than popping in.
                long appeared = Math.max(shown.appearedTick(), SpokenLines.endedAt(entry.actor()));
                double lift = bubbleLift(anchor, townstead)
                        + (McaConversationsConfig.heartsteadEnabled() && hsShowing
                        && hsBubbleOwner == McaConversationsConfig.HeartsteadSpeechBubbleOwner.COEXIST_STACKED
                        ? 0.30D : 0.0D);
                double cameraDistance = cameraPosition.distanceTo(base.add(0.0D, lift, 0.0D));
                byActor.put(entry.actor(), new Visible(anchor, base, lift, entry, null, appeared,
                        distance, cameraDistance, looked(anchor, eye, look, partialTick), range));
            }
        }
        List<Visible> candidates = new ArrayList<>(byActor.values());
        candidates.sort(CANDIDATE_ORDER);
        List<Visible> drawn = candidates.subList(0, Math.min(cap, candidates.size()));
        LAST_VISIBLE.clear();
        if (drawn.isEmpty()) {
            BubblePlacement.forget();
            PLACEMENT_CACHE.clear();
            return;
        }
        for (Visible visible : drawn) {
            LAST_VISIBLE.add(visible.actor());
        }
        BubblePlacement.retainOnly(LAST_VISIBLE);
        PLACEMENT_CACHE.keySet().retainAll(LAST_VISIBLE);
        MotionMode motion = McaConversationsConfig.motionMode();
        float opacity = (float) McaConversationsConfig.bubbleOpacity();
        float scale = (float) McaConversationsConfig.bubbleScale();
        boolean contrast = McaConversationsConfig.highContrastBubbles();
        boolean avoidCeiling = McaConversationsConfig.bubbleAvoidCeiling();
        ResourceLocation frame = contrast ? FRAME_CONTRAST : FRAME;
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        Font font = minecraft.font;
        Vector3f camLeft = camera.getLeftVector();
        Vector3f camUp = camera.getUpVector();
        Vec3 right = new Vec3(-camLeft.x(), -camLeft.y(), -camLeft.z());
        Vec3 up = new Vec3(camUp.x(), camUp.y(), camUp.z());
        double rx = -camLeft.x();
        double rz = -camLeft.z();
        double rLen = Math.hypot(rx, rz);
        Vec3 horizRight = rLen > 1.0E-5D ? new Vec3(rx / rLen, 0.0D, rz / rLen) : new Vec3(1.0D, 0.0D, 0.0D);
        BubblePlacement.SpaceProbe spaceProbe = avoidCeiling ? new BubblePlacement.SpaceProbe() {
            @Override
            public boolean isClear(Vec3 from, Vec3 to) {
                return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player))
                        .getType() == HitResult.Type.MISS;
            }

            @Override
            public double ceilingY(double x, double startY, double z, double maxY) {
                if (maxY <= startY) {
                    return startY;
                }
                BlockHitResult hit = level.clip(new ClipContext(
                        new Vec3(x, startY, z), new Vec3(x, maxY, z),
                        ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
                return hit.getType() == HitResult.Type.MISS ? maxY : hit.getLocation().y;
            }
        } : null;

        List<Prepared> prepared = new ArrayList<>(drawn.size());
        for (Visible visible : drawn) {
            Layout layout = visible.line() == null ? null : layout(font, visible.line());
            if (visible.line() != null && layout == null) {
                continue;
            }
            float entrance = motion == MotionMode.OFF ? 1.0F
                    : Math.max(0.0F, Math.min(1.0F, (now - visible.appeared() + partialTick) / ENTRANCE_TICKS));
            float alpha = opacity * entrance * (float) Math.max(0.0D, Math.min(1.0D,
                    (visible.maxRange() - visible.distance()) / FADE));
            if (visible.line() != null && motion != MotionMode.OFF) {
                float left = visible.line().expiresTick() - now - partialTick;
                alpha *= Math.max(0.0F, Math.min(1.0F, left / SpokenLines.FADE_OUT_TICKS));
            }
            if (alpha <= 0.02F) {
                continue;
            }
            float size = scale * (motion == MotionMode.FULL ? 0.85F + 0.15F * entrance : 1.0F);
            if (visible.cameraDistance() < 2.0D) {
                // Never fill the screen with a bubble from a villager standing right in front of the camera.
                size *= (float) Math.max(0.5D, visible.cameraDistance() / 2.0D);
            }
            float unit = PIXEL * size * (layout == null ? 1.0F : TEXT_SCALE);
            float topOuterW;
            float topOuterH;
            float sideOuterW;
            float sideOuterH;
            float sideInnerH;
            if (layout != null) {
                int textH = Math.max(1, layout.rows().size() * font.lineHeight - 1);
                float innerW = layout.width() + 2 * PAD_X;
                float innerH = textH + 2 * PAD_Y;
                topOuterW = innerW + 2.0F;
                topOuterH = innerH + TAIL + 1.0F;
                sideOuterW = innerW + TAIL + 1.0F;
                sideOuterH = innerH + 2.0F;
                sideInnerH = innerH;
            } else {
                topOuterW = FRAME_W;
                topOuterH = FRAME_H;
                float innerW = ICON + 2 * ICON_SIDE_PAD_X;
                float innerH = ICON + 2 * ICON_SIDE_PAD_Y;
                sideOuterW = innerW + TAIL + 1.0F;
                sideOuterH = innerH + 2.0F;
                sideInnerH = innerH;
            }
            Entity anchorEntity = visible.entity();
            BubblePlacement.Resolved placement = resolveCachedPlacement(
                    visible.actor(), visible.base(), anchorEntity.getBbHeight(), anchorEntity.getBbWidth(),
                    visible.lift(), unit, topOuterW, topOuterH, sideOuterW, sideOuterH, sideInnerH,
                    cameraPosition, right, up, horizRight, now, avoidCeiling, spaceProbe);
            double finalCameraDistance = cameraPosition.distanceTo(placement.anchor());
            prepared.add(new Prepared(visible, layout, alpha, unit, placement, finalCameraDistance));
        }
        if (prepared.isEmpty()) {
            return;
        }
        // Draw back-to-front so overlapping bubbles depth-cull and alpha-blend cleanly without sorting flip.
        prepared.sort(DEPTH_ORDER);
        // Frames first (pushed slightly away from camera), then icons and text cleanly in front at z = 0.
        boolean usedPixelBg = false;
        boolean usedFrameBg = false;
        for (int pass = 0; pass < 2; pass++) {
            for (Prepared item : prepared) {
                Vec3 anchorPos = item.placement().anchor();
                BubblePlacement.Side side = item.placement().side();
                float shiftDownPx = item.placement().shiftDownPx();
                pose.pushPose();
                try {
                    pose.translate(anchorPos.x - cameraPosition.x, anchorPos.y - cameraPosition.y,
                            anchorPos.z - cameraPosition.z);
                    pose.mulPose(camera.rotation());
                    if (pass == 0) {
                        // 1.21.1 Camera.FORWARDS is (0, 0, -1), so negative Z moves pass-0 away from the camera.
                        pose.translate(0.0F, 0.0F, -backgroundDepthOffset(item.cameraDistance()));
                    }
                    // 1.21's camera quaternion carries a half turn about Y that 1.20.1's did not, so the
                    // nameplate convention is scale(+s, -s, +s) here (EntityRenderer.renderNameTag); for
                    // these flat quads it projects exactly as 1.20.1's scale(-s, -s, +s) did.
                    pose.scale(item.unit(), -item.unit(), item.unit());
                    Matrix4f matrix = pose.last().pose();
                    int a = Math.round(item.alpha() * 255.0F);
                    if (item.layout() != null) {
                        if (pass == 0) {
                            usedPixelBg = true;
                            balloon(buffers.getBuffer(RenderType.text(PIXEL_TEXTURE)), matrix, item.layout(),
                                    font.lineHeight, a, contrast, side, shiftDownPx);
                        } else {
                            text(font, buffers, matrix, item.layout(), a, contrast, now, partialTick, motion,
                                    side, shiftDownPx);
                        }
                    } else if (side == BubblePlacement.Side.TOP) {
                        if (pass == 0) {
                            usedFrameBg = true;
                            VertexConsumer consumer = buffers.getBuffer(RenderType.text(frame));
                            quad(consumer, matrix, -FRAME_W / 2.0F, -FRAME_H, FRAME_W / 2.0F, 0.0F, a);
                        } else {
                            VertexConsumer consumer = buffers.getBuffer(
                                    RenderType.textPolygonOffset(icon(item.visible().entry().category())));
                            float top = -FRAME_H + 2.0F;
                            quad(consumer, matrix, -ICON / 2.0F, top, ICON / 2.0F, top + ICON, a);
                        }
                    } else {
                        if (pass == 0) {
                            usedPixelBg = true;
                            VertexConsumer consumer = buffers.getBuffer(RenderType.text(PIXEL_TEXTURE));
                            for (BalloonQuad q : iconSideBalloonQuads(contrast, side, shiftDownPx)) {
                                rect(consumer, matrix, q.x0(), q.y0(), q.x1(), q.y1(), q.rgb(), a);
                            }
                        } else {
                            VertexConsumer consumer = buffers.getBuffer(
                                    RenderType.textPolygonOffset(icon(item.visible().entry().category())));
                            float boxW = ICON + 2 * ICON_SIDE_PAD_X;
                            float boxH = ICON + 2 * ICON_SIDE_PAD_Y;
                            float boxLeft = side == BubblePlacement.Side.SIDE_RIGHT ? TAIL : -TAIL - boxW;
                            float clampedShift = BubblePlacement.clampSideShift(shiftDownPx, boxH);
                            float boxTop = clampedShift - boxH * 0.5F;
                            float iconLeft = boxLeft + ICON_SIDE_PAD_X;
                            float iconTop = boxTop + ICON_SIDE_PAD_Y;
                            quad(consumer, matrix, iconLeft, iconTop, iconLeft + ICON, iconTop + ICON, a);
                        }
                    }
                } finally {
                    pose.popPose();
                }
            }
            if (pass == 0) {
                if (usedPixelBg) {
                    buffers.endBatch(RenderType.text(PIXEL_TEXTURE));
                }
                if (usedFrameBg) {
                    buffers.endBatch(RenderType.text(frame));
                }
            } else {
                buffers.endBatch();
            }
        }
    }

    private static BubblePlacement.Resolved resolveCachedPlacement(
            UUID actor, Vec3 entityBase, double entityHeight, double entityWidth,
            double topLift, float unit, float topOuterW, float topOuterH,
            float sideOuterW, float sideOuterH, float sideInnerH,
            Vec3 cameraPosition, Vec3 right, Vec3 up, Vec3 horizRight,
            long nowTick, boolean avoidCeiling, BubblePlacement.SpaceProbe spaceProbe) {
        if (!avoidCeiling || spaceProbe == null) {
            PLACEMENT_CACHE.remove(actor);
            return new BubblePlacement.Resolved(BubblePlacement.Side.TOP, entityBase.add(0.0D, topLift, 0.0D), 0.0F);
        }
        CachedPlacement cached = PLACEMENT_CACHE.get(actor);
        if (cached != null && cached.tick() == nowTick
                && cached.avoidCeiling() == avoidCeiling
                && Math.abs(cached.unit() - unit) < 1.0E-4F
                && Math.abs(cached.topOuterW() - topOuterW) < 0.5F
                && Math.abs(cached.topOuterH() - topOuterH) < 0.5F
                && cached.camPos().distanceToSqr(cameraPosition) < 0.0225D
                && cached.entityBase().distanceToSqr(entityBase) < 0.0225D) {
            Vec3 delta = entityBase.subtract(cached.entityBase());
            BubblePlacement.Resolved r = cached.resolved();
            return new BubblePlacement.Resolved(r.side(), r.anchor().add(delta), r.shiftDownPx());
        }
        BubblePlacement.Resolved resolved = BubblePlacement.resolve(
                actor, entityBase, entityHeight, entityWidth, topLift, unit,
                topOuterW, topOuterH, sideOuterW, sideOuterH, sideInnerH,
                cameraPosition, right, up, horizRight, nowTick, true, spaceProbe);
        PLACEMENT_CACHE.put(actor, new CachedPlacement(
                nowTick, entityBase, cameraPosition, unit, topOuterW, topOuterH, true, resolved));
        return resolved;
    }

    private static double bubbleLift(Entity entity, boolean townstead) {
        boolean hasNamePlate = entity.hasCustomName();
        if (!hasNamePlate) {
            long tick = ClientAttentionState.clientTick();
            int id = entity.getId();
            long[] cached = NAMEPLATE_CACHE.get(id);
            if (cached != null && Math.abs(tick - cached[0]) < 20L) {
                hasNamePlate = cached[1] != 0L;
            } else {
                hasNamePlate = dev.otectus.mcaconversations.compat.McaCompat.getVillagerName(entity)
                        .filter(n -> !n.isBlank()).isPresent();
                if (NAMEPLATE_CACHE.size() > 256) {
                    NAMEPLATE_CACHE.clear();
                }
                NAMEPLATE_CACHE.put(id, new long[]{tick, hasNamePlate ? 1L : 0L});
            }
        }
        return entity.getBbHeight() + 0.3D
                + (hasNamePlate ? 0.25D : 0.0D)
                + (townstead ? 0.28D : 0.0D);
    }

    /**
     * World-space Z separation away from the camera between the pass-0 background frame/balloon
     * and pass-1 text/icon so they never Z-fight under shader depth buffers.
     */
    static float backgroundDepthOffset(double cameraDistance) {
        return (float) Math.max(0.008D, Math.min(0.045D, Math.max(0.0D, cameraDistance) * 0.0025D));
    }

    private static boolean townsteadLoaded() {
        net.neoforged.fml.ModList list = net.neoforged.fml.ModList.get();
        return list != null && list.isLoaded("townstead");
    }

    private static boolean drawableIcon(Entity speakerEntity, Entity anchor, UUID actor, LocalPlayer player) {
        return speakerEntity != null && anchor != null
                && speakerEntity.getUUID().equals(actor)
                && speakerEntity.isAlive() && !speakerEntity.isRemoved()
                && anchor.isAlive() && !anchor.isRemoved()
                && !anchor.isInvisibleTo(player)
                && !(speakerEntity instanceof LivingEntity living && living.isSleeping())
                && !(anchor instanceof LivingEntity livingAnchor && livingAnchor.isSleeping());
    }

    private static boolean drawableSpoken(Entity speakerEntity, Entity anchor, UUID actor, LocalPlayer player) {
        return speakerEntity != null && anchor != null
                && speakerEntity.getUUID().equals(actor)
                && speakerEntity.isAlive() && !speakerEntity.isRemoved()
                && anchor.isAlive() && !anchor.isRemoved()
                && !anchor.isInvisibleTo(player);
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
        EmotionMarkupParser.ParsedDialogue parsed = EmotionSourceResolver.resolve(
                normalizeForLightBubble(line.text()), null, false);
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

    /** Builds the disjoint pixel-art balloon quads for overhead ({@link BubblePlacement.Side#TOP}) mode. */
    static List<BalloonQuad> balloonQuads(int textWidth, int rowCount, int lineHeight, boolean contrast) {
        return balloonQuads(textWidth, rowCount, lineHeight, contrast, BubblePlacement.Side.TOP, 0.0F);
    }

    /** Builds the disjoint pixel-art balloon quads so coplanar quads never Z-fight or double-blend. */
    static List<BalloonQuad> balloonQuads(int textWidth, int rowCount, int lineHeight, boolean contrast,
                                          BubblePlacement.Side side, float shiftDownPx) {
        int rows = Math.max(1, rowCount);
        int textH = Math.max(1, rows * lineHeight - 1);
        return buildBalloonQuads(textWidth, textH, PAD_X, PAD_Y, contrast, side, shiftDownPx);
    }

    /** Builds the disjoint pixel-art side balloon quads behind an attention icon when offset beside a villager. */
    static List<BalloonQuad> iconSideBalloonQuads(boolean contrast, BubblePlacement.Side side, float shiftDownPx) {
        return buildBalloonQuads(ICON, ICON, ICON_SIDE_PAD_X, ICON_SIDE_PAD_Y, contrast, side, shiftDownPx);
    }

    private static List<BalloonQuad> buildBalloonQuads(int contentW, int contentH, int padX, int padY,
                                                       boolean contrast, BubblePlacement.Side side, float shiftDownPx) {
        int outline = contrast ? CONTRAST_OUTLINE : INK;
        int interior = contrast ? CONTRAST_INTERIOR : INTERIOR;
        BubblePlacement.Side resolvedSide = side == null ? BubblePlacement.Side.TOP : side;

        if (resolvedSide == BubblePlacement.Side.TOP) {
            float left = -contentW / 2.0F - padX;
            float right = contentW / 2.0F + padX;
            float bottom = -TAIL;
            float top = bottom - contentH - 2 * padY;
            float tailLeft = Math.max(left, -2.0F);
            float tailRight = Math.min(right, 2.0F);

            List<BalloonQuad> quads = new ArrayList<>(12);
            // Outer top, left, and right borders
            quads.add(new BalloonQuad(left - 1.0F, top - 1.0F, right + 1.0F, top, outline));
            quads.add(new BalloonQuad(left - 1.0F, top, left, bottom, outline));
            quads.add(new BalloonQuad(right, top, right + 1.0F, bottom, outline));
            // Interior fill and optional bottom parchment shade strip
            if (contrast) {
                quads.add(new BalloonQuad(left, top, right, bottom, interior));
            } else {
                quads.add(new BalloonQuad(left, top, right, bottom - 1.0F, interior));
                quads.add(new BalloonQuad(left, bottom - 1.0F, right, bottom, SHADE));
            }
            // Bottom border split around the tail opening [-2, 2]
            if (tailLeft > left - 1.0F) {
                quads.add(new BalloonQuad(left - 1.0F, bottom, tailLeft, bottom + 1.0F, outline));
            }
            if (tailRight > tailLeft) {
                quads.add(new BalloonQuad(tailLeft, bottom, tailRight, bottom + 1.0F, interior));
            }
            if (right + 1.0F > tailRight) {
                quads.add(new BalloonQuad(tailRight, bottom, right + 1.0F, bottom + 1.0F, outline));
            }
            // Stepped tail rows below bottom + 1
            quads.add(new BalloonQuad(-2.0F, bottom + 1.0F, -1.0F, bottom + 2.0F, outline));
            quads.add(new BalloonQuad(-1.0F, bottom + 1.0F, 1.0F, bottom + 2.0F, interior));
            quads.add(new BalloonQuad(1.0F, bottom + 1.0F, 2.0F, bottom + 2.0F, outline));
            quads.add(new BalloonQuad(-1.0F, bottom + 2.0F, 1.0F, bottom + 3.0F, outline));
            return quads;
        }

        float boxW = contentW + 2 * padX;
        float boxH = contentH + 2 * padY;
        float left = resolvedSide == BubblePlacement.Side.SIDE_RIGHT ? TAIL : -TAIL - boxW;
        float right = left + boxW;
        float clampedShift = BubblePlacement.clampSideShift(shiftDownPx, boxH);
        float top = clampedShift - boxH * 0.5F;
        float bottom = clampedShift + boxH * 0.5F;
        float tailTop = Math.max(top, -2.0F);
        float tailBottom = Math.min(bottom, 2.0F);

        List<BalloonQuad> quads = new ArrayList<>(12);
        // Outer top and bottom borders
        quads.add(new BalloonQuad(left - 1.0F, top - 1.0F, right + 1.0F, top, outline));
        quads.add(new BalloonQuad(left - 1.0F, bottom, right + 1.0F, bottom + 1.0F, outline));
        // Interior fill and optional bottom parchment shade strip (always horizontal at bottom)
        if (contrast) {
            quads.add(new BalloonQuad(left, top, right, bottom, interior));
        } else {
            quads.add(new BalloonQuad(left, top, right, bottom - 1.0F, interior));
            quads.add(new BalloonQuad(left, bottom - 1.0F, right, bottom, SHADE));
        }
        if (resolvedSide == BubblePlacement.Side.SIDE_RIGHT) {
            // Solid outer right border
            quads.add(new BalloonQuad(right, top, right + 1.0F, bottom, outline));
            // Left border split around the tail opening [-2, 2]
            if (tailTop > top) {
                quads.add(new BalloonQuad(left - 1.0F, top, left, tailTop, outline));
            }
            if (tailBottom > tailTop) {
                quads.add(new BalloonQuad(left - 1.0F, tailTop, left, tailBottom, interior));
            }
            if (bottom > tailBottom) {
                quads.add(new BalloonQuad(left - 1.0F, tailBottom, left, bottom, outline));
            }
            // Stepped left-pointing tail toward x = 0
            quads.add(new BalloonQuad(left - 2.0F, -2.0F, left - 1.0F, -1.0F, outline));
            quads.add(new BalloonQuad(left - 2.0F, -1.0F, left - 1.0F, 1.0F, interior));
            quads.add(new BalloonQuad(left - 2.0F, 1.0F, left - 1.0F, 2.0F, outline));
            quads.add(new BalloonQuad(left - 3.0F, -1.0F, left - 2.0F, 1.0F, outline));
        } else {
            // Solid outer left border
            quads.add(new BalloonQuad(left - 1.0F, top, left, bottom, outline));
            // Right border split around the tail opening [-2, 2]
            if (tailTop > top) {
                quads.add(new BalloonQuad(right, top, right + 1.0F, tailTop, outline));
            }
            if (tailBottom > tailTop) {
                quads.add(new BalloonQuad(right, tailTop, right + 1.0F, tailBottom, interior));
            }
            if (bottom > tailBottom) {
                quads.add(new BalloonQuad(right, tailBottom, right + 1.0F, bottom, outline));
            }
            // Stepped right-pointing tail toward x = 0
            quads.add(new BalloonQuad(right + 1.0F, -2.0F, right + 2.0F, -1.0F, outline));
            quads.add(new BalloonQuad(right + 1.0F, -1.0F, right + 2.0F, 1.0F, interior));
            quads.add(new BalloonQuad(right + 1.0F, 1.0F, right + 2.0F, 2.0F, outline));
            quads.add(new BalloonQuad(right + 2.0F, -1.0F, right + 3.0F, 1.0F, outline));
        }
        return quads;
    }

    /** The balloon behind a spoken line: disjoint outline, interior, lower-edge shade, and tail quads. */
    private static void balloon(VertexConsumer consumer, Matrix4f matrix, Layout layout, int lineHeight, int alpha,
                                boolean contrast, BubblePlacement.Side side, float shiftDownPx) {
        for (BalloonQuad q : balloonQuads(layout.width(), layout.rows().size(), lineHeight, contrast, side, shiftDownPx)) {
            rect(consumer, matrix, q.x0(), q.y0(), q.x1(), q.y1(), q.rgb(), alpha);
        }
    }

    private static void text(Font font, MultiBufferSource buffers, Matrix4f matrix, Layout layout, int alpha,
                             boolean contrast, long now, float partialTick, MotionMode motion,
                             BubblePlacement.Side side, float shiftDownPx) {
        int baseRgb = contrast ? 0x000000 : INK;
        float textH = Math.max(1, layout.rows().size() * font.lineHeight - 1);
        float centerX;
        float top;
        if (side == BubblePlacement.Side.TOP || side == null) {
            centerX = 0.0F;
            top = -TAIL - textH - PAD_Y;
        } else {
            float boxW = layout.width() + 2 * PAD_X;
            float boxH = textH + 2 * PAD_Y;
            float boxLeft = side == BubblePlacement.Side.SIDE_RIGHT ? TAIL : -TAIL - boxW;
            centerX = boxLeft + boxW * 0.5F;
            float clampedShift = BubblePlacement.clampSideShift(shiftDownPx, boxH);
            top = clampedShift - boxH * 0.5F + PAD_Y;
        }
        float lineElapsedSeconds = Math.max(0.0F, (now - layout.line().receivedTick() + partialTick) / 20.0F);
        float timeSeconds = (now + partialTick) / 20.0F;
        List<EmotionLineLayout.Line> eLines = layout.emotionLayout().lines();
        for (int i = 0; i < eLines.size(); i++) {
            EmotionTextRenderer.drawLineInWorld(
                    font, buffers, matrix, eLines.get(i),
                    centerX - layout.widths()[i] / 2.0F, top + i * font.lineHeight,
                    baseRgb, alpha, lineElapsedSeconds, timeSeconds, motion);
        }
    }

    private static void rect(VertexConsumer consumer, Matrix4f matrix, float x0, float y0, float x1, float y1, int rgb,
                             int alpha) {
        int r = rgb >> 16 & 0xFF;
        int g = rgb >> 8 & 0xFF;
        int b = rgb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        consumer.addVertex(matrix, x0, y1, 0.0F).setColor(r, g, b, alpha).setUv(0.0F, 1.0F).setLight(light);
        consumer.addVertex(matrix, x1, y1, 0.0F).setColor(r, g, b, alpha).setUv(1.0F, 1.0F).setLight(light);
        consumer.addVertex(matrix, x1, y0, 0.0F).setColor(r, g, b, alpha).setUv(1.0F, 0.0F).setLight(light);
        consumer.addVertex(matrix, x0, y0, 0.0F).setColor(r, g, b, alpha).setUv(0.0F, 0.0F).setLight(light);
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

    /**
     * Normalizes dark-chat component colors for crisp readability on the light parchment bubble
     * ({@code INTERIOR = 0xF2EFE6}): expands legacy {@code §} formatting into {@link Style}s, clears
     * dark-chat default {@code WHITE}/{@code GRAY} colors so ink defaults and emotion colors apply,
     * and adapts any remaining low-contrast custom colors to {@code >= 4.5:1} contrast while keeping
     * {@link TranslatableContents} keys and siblings intact.
     */
    static Component normalizeForLightBubble(Component source) {
        if (source == null) {
            return Component.empty();
        }
        return normalizeNode(source);
    }

    private static Component normalizeNode(Component node) {
        Style origStyle = node.getStyle();
        Style cleanStyle = normalizeStyle(origStyle);

        if (node.getContents() instanceof PlainTextContents lc && lc.text().indexOf('\u00A7') >= 0) {
            MutableComponent expanded = expandLegacyLiteral(lc.text(), cleanStyle);
            for (Component sib : node.getSiblings()) {
                expanded.append(normalizeNode(sib));
            }
            return expanded;
        }

        boolean argsChanged = false;
        Object[] mappedArgs = null;
        if (node.getContents() instanceof TranslatableContents tc) {
            Object[] origArgs = tc.getArgs();
            for (int i = 0; i < origArgs.length; i++) {
                if (origArgs[i] instanceof Component argComp) {
                    Component mapped = normalizeNode(argComp);
                    if (mapped != argComp) {
                        if (!argsChanged) {
                            mappedArgs = origArgs.clone();
                            argsChanged = true;
                        }
                        mappedArgs[i] = mapped;
                    }
                }
            }
        }

        List<Component> siblings = node.getSiblings();
        boolean siblingsChanged = false;
        List<Component> mappedSiblings = siblings.isEmpty() ? List.of() : new ArrayList<>(siblings.size());
        for (Component child : siblings) {
            Component mapped = normalizeNode(child);
            if (mapped != child) {
                siblingsChanged = true;
            }
            mappedSiblings.add(mapped);
        }

        if (cleanStyle.equals(origStyle) && !argsChanged && !siblingsChanged) {
            return node;
        }

        MutableComponent copy;
        if (argsChanged && node.getContents() instanceof TranslatableContents tc) {
            copy = tc.getFallback() == null
                    ? Component.translatable(tc.getKey(), mappedArgs)
                    : Component.translatableWithFallback(tc.getKey(), tc.getFallback(), mappedArgs);
            copy.setStyle(cleanStyle);
        } else {
            copy = node.plainCopy().setStyle(cleanStyle);
        }
        for (Component child : mappedSiblings) {
            copy.append(child);
        }
        return copy;
    }

    private static MutableComponent expandLegacyLiteral(String text, Style baseStyle) {
        MutableComponent out = Component.empty();
        Style current = baseStyle;
        StringBuilder buf = new StringBuilder();
        int len = text.length();
        for (int i = 0; i < len; i++) {
            char ch = text.charAt(i);
            if (ch == '\u00A7' && i + 1 < len) {
                ChatFormatting fmt = ChatFormatting.getByCode(text.charAt(i + 1));
                if (buf.length() > 0) {
                    out.append(Component.literal(buf.toString()).setStyle(normalizeStyle(current)));
                    buf.setLength(0);
                }
                if (fmt != null) {
                    current = current.applyLegacyFormat(fmt);
                }
                i++;
                continue;
            }
            buf.append(ch);
        }
        if (buf.length() > 0) {
            out.append(Component.literal(buf.toString()).setStyle(normalizeStyle(current)));
        }
        return out;
    }

    private static Style normalizeStyle(Style style) {
        if (style == null) {
            return Style.EMPTY;
        }
        TextColor color = style.getColor();
        if (color == null) {
            return style;
        }
        int rgb = color.getValue() & 0xFFFFFF;
        if (rgb == 0xFFFFFF || rgb == 0xAAAAAA) {
            return style.withColor((TextColor) null);
        }
        if (EmotionProfile.contrastRatio(rgb, INTERIOR) < 4.5D) {
            return style.withColor(TextColor.fromRgb(
                    EmotionProfile.adaptForSurface(rgb, EmotionProfile.SurfaceTone.LIGHT)));
        }
        return style;
    }

    public static void forget() {
        LAST_VISIBLE.clear();
        LAYOUTS.clear();
        BubblePlacement.forget();
    }
}
