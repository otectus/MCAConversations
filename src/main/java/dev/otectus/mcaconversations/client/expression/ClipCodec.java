package dev.otectus.mcaconversations.client.expression;

import dev.otectus.mcaconversations.expression.ExpressionBone;
import dev.otectus.mcaconversations.lib.animcore.api.layered.KeyframeAnimationPlayer;
import dev.otectus.mcaconversations.lib.animcore.api.TransformType;
import dev.otectus.mcaconversations.lib.animcore.core.data.KeyframeAnimation;
import dev.otectus.mcaconversations.lib.animcore.core.data.gson.AnimationSerializing;
import dev.otectus.mcaconversations.lib.animcore.core.util.Vec3f;

import java.io.Reader;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The narrow, private facade over the embedded animation core (handoff §3.2): the only class in this
 * mod that names a type of the relocated {@code anim-core}. It parses Emotecraft-format clip JSON with
 * the core's own serializer — so authored easing, loop and blend semantics are kept exactly, never
 * re-implemented — and samples rotations from the core's own player.
 *
 * <p>Nothing that leaves this class is a core type. A {@link Clip} is opaque, immutable and shared
 * across every villager playing it; a {@link Playback} is one villager's cursor into it, advanced once
 * per client tick and sampled any number of times per frame without being advanced. No external
 * {@code KeyframeAnimation} object ever crosses in: an imported Emotecraft clip arrives here as bytes
 * and is parsed by this copy of the core, not handed over from another mod's.
 *
 * <p>Only rotations are sampled. Position tracks, bend tracks and the {@code body} root are reported
 * by {@link Clip#ignoredTracks()} and never applied: the rigid adapter owns none of them.
 */
public final class ClipCodec {

    private ClipCodec() {
    }

    /** One parsed clip: immutable and shareable. */
    public static final class Clip {
        private final KeyframeAnimation data;
        private final Set<ExpressionBone> keyed;
        private final List<String> ignored;
        private final int length;
        private final boolean looping;

        private Clip(KeyframeAnimation data, Set<ExpressionBone> keyed, List<String> ignored) {
            this.data = data;
            this.keyed = keyed;
            this.ignored = List.copyOf(ignored);
            this.length = Math.max(1, data.stopTick);
            this.looping = data.isInfinite;
        }

        /** The bones this clip actually keys a rotation for. */
        public Set<ExpressionBone> keyedBones() {
            return EnumSet.copyOf(keyed.isEmpty() ? EnumSet.noneOf(ExpressionBone.class) : keyed);
        }

        /** Tracks present but never applied (root, bends, positions, unknown parts), one line each. */
        public List<String> ignoredTracks() {
            return ignored;
        }

        /** Ticks to the clip's own stop, release included. */
        public int lengthTicks() {
            return length;
        }

        public boolean looping() {
            return looping;
        }
    }

    /** One villager's position in one clip. Client thread only. */
    public static final class Playback {
        private final KeyframeAnimationPlayer player;

        private Playback(Clip clip, int startTick) {
            this.player = new KeyframeAnimationPlayer(clip.data, Math.max(0, startTick));
        }

        /** The core creates every standard part; only an enabled (keyed) one is owned by the clip. */
        private boolean owns(String name) {
            KeyframeAnimationPlayer.BodyPart part = player.bodyParts.get(name);
            return part != null && part.part != null && part.part.isEnabled();
        }

        /** Advances one tick. Called from the client tick, never from rendering. */
        public void tick() {
            player.tick();
        }

        public boolean active() {
            return player.isActive();
        }

        /**
         * The clip's rotation of {@code bone} at the current tick plus {@code partial}, in radians, written
         * into {@code out} as x, y, z. Unkeyed axes return {@code base}'s component unchanged, so a bone
         * the clip does not own keeps whatever pose it had.
         *
         * @return false when the clip keys nothing for this bone
         */
        public boolean rotation(ExpressionBone bone, float partial, float baseX, float baseY, float baseZ,
                                float[] out) {
            String name = owns(bone.clipName()) ? bone.clipName() : owns(bone.key()) ? bone.key() : null;
            if (name == null) {
                return false;
            }
            player.setupAnim(partial);
            Vec3f value = player.get3DTransform(name, TransformType.ROTATION, partial, new Vec3f(baseX, baseY, baseZ));
            out[0] = value.getX();
            out[1] = value.getY();
            out[2] = value.getZ();
            return true;
        }
    }

    /**
     * Parses one clip. Throws {@link IllegalArgumentException} with the reason for anything malformed;
     * the caller reports it once and plays a fallback.
     */
    public static Clip parse(Reader reader) {
        List<KeyframeAnimation> parsed;
        try {
            parsed = AnimationSerializing.deserializeAnimation(reader);
        } catch (RuntimeException malformed) {
            throw new IllegalArgumentException("not a readable Emotecraft-format clip: " + malformed.getMessage());
        }
        if (parsed == null || parsed.isEmpty()) {
            throw new IllegalArgumentException("the file holds no animation");
        }
        KeyframeAnimation animation = parsed.get(0);
        Set<ExpressionBone> keyed = EnumSet.noneOf(ExpressionBone.class);
        List<String> ignored = new ArrayList<>();
        for (var entry : animation.getBodyParts().entrySet()) {
            String name = entry.getKey();
            KeyframeAnimation.StateCollection part = entry.getValue();
            if (part == null || !part.isEnabled()) {
                continue;
            }
            var bone = ExpressionBone.byName(name);
            boolean rotations = enabled(part.pitch) || enabled(part.yaw) || enabled(part.roll);
            if (bone.isEmpty()) {
                ignored.add(name + ("body".equals(name) ? " (the root is never moved)" : " (no such part on the rig)"));
                continue;
            }
            if (rotations) {
                keyed.add(bone.get());
            }
            if (enabled(part.x) || enabled(part.y) || enabled(part.z)) {
                ignored.add(name + " position (rotation-only adapter)");
            }
            if (part.isBendable && (enabled(part.bend) || enabled(part.bendDirection))) {
                ignored.add(name + " bend (no bend support)");
            }
        }
        return new Clip(animation, keyed, ignored);
    }

    public static Playback play(Clip clip, int startTick) {
        return new Playback(clip, startTick);
    }

    private static boolean enabled(KeyframeAnimation.StateCollection.State state) {
        return state != null && state.isEnabled() && state.length() > 0;
    }
}
