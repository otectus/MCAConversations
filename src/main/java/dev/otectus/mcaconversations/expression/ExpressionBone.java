package dev.otectus.mcaconversations.expression;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * The parts of an MCA villager a conversational expression may move (handoff §6.1).
 *
 * <p>Two of anim-core's part names are easy to confuse and must never be: {@code torso} is the
 * humanoid body part, and {@code body} is the whole model's root transform. This vocabulary has no
 * {@code body} entry at all, because a conversational gesture never moves the villager's root: a
 * visual root offset could only ever disagree with where the server keeps the entity and its hitbox.
 * A clip that keys {@code body} has that track ignored and reported, never mapped onto the torso.
 *
 * <p>Pure and shared by both sides: the server writes a profile's allowed parts into the start packet
 * as a bit mask, and the client masks every sampled track with it.
 */
public enum ExpressionBone {

    HEAD("head", "head"),
    TORSO("torso", "torso"),
    RIGHT_ARM("right_arm", "rightArm"),
    LEFT_ARM("left_arm", "leftArm"),
    RIGHT_LEG("right_leg", "rightLeg"),
    LEFT_LEG("left_leg", "leftLeg");

    private final String key;
    private final String clipName;

    ExpressionBone(String key, String clipName) {
        this.key = key;
        this.clipName = clipName;
    }

    /** The snake-case name used in this mod's own data files. */
    public String key() {
        return key;
    }

    /** The camel-case part name an Emotecraft-format clip keys this bone under. */
    public String clipName() {
        return clipName;
    }

    public int bit() {
        return 1 << ordinal();
    }

    /** True for the two leg tracks, which a villager that is walking never gives up. */
    public boolean isLeg() {
        return this == RIGHT_LEG || this == LEFT_LEG;
    }

    /** Accepts either spelling ({@code right_arm} or {@code rightArm}). */
    public static Optional<ExpressionBone> byName(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        for (ExpressionBone bone : values()) {
            if (bone.key.equals(trimmed.toLowerCase(Locale.ROOT)) || bone.clipName.equals(trimmed)) {
                return Optional.of(bone);
            }
        }
        return Optional.empty();
    }

    public static int mask(Set<ExpressionBone> bones) {
        int mask = 0;
        if (bones != null) {
            for (ExpressionBone bone : bones) {
                mask |= bone.bit();
            }
        }
        return mask;
    }

    public static Set<ExpressionBone> fromMask(int mask) {
        Set<ExpressionBone> out = EnumSet.noneOf(ExpressionBone.class);
        for (ExpressionBone bone : values()) {
            if ((mask & bone.bit()) != 0) {
                out.add(bone);
            }
        }
        return out;
    }

    /** Every bone bit this build knows; a wire mask with any other bit set is malformed. */
    public static int knownMask() {
        return (1 << values().length) - 1;
    }
}
