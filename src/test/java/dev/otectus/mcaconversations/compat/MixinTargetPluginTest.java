package dev.otectus.mcaconversations.compat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The plugin may only ever remove a target it knows is absent. Everything it cannot decide must be
 * applied exactly as the configuration applied it before the plugin existed, because a skipped
 * target is a hook that silently never runs.
 */
class MixinTargetPluginTest {

    @Test
    @DisplayName("MCA and Townstead targets are checked against their own mod; anything else is not checked")
    void ownersFollowTheTargetPackage() {
        assertEquals("mca", MixinTargetPlugin.ownerOf("forge.net.mca.resources.Dialogues"));
        assertEquals("mca", MixinTargetPlugin.ownerOf("forge.net.conczin.mca.resources.Dialogues"));
        assertEquals("mca", MixinTargetPlugin.ownerOf("net.conczin.mca.network.Network"), "the NeoForge root");
        assertEquals("mca", MixinTargetPlugin.ownerOf("net.mca.resources.Dialogues"));
        assertEquals("townstead", MixinTargetPlugin.ownerOf(
                "com.aetherianartificer.townstead.client.gui.dialogue.ChoicePanel"));
        assertNull(MixinTargetPlugin.ownerOf("net.minecraft.client.gui.screens.ChatScreen"));
        assertNull(MixinTargetPlugin.ownerOf(null));
    }

    @Test
    @DisplayName("only a definite absence skips a target")
    void onlyDefiniteAbsenceSkips() {
        assertTrue(MixinTargetPlugin.applies(Boolean.TRUE));
        assertTrue(MixinTargetPlugin.applies(null), "cannot tell: apply, as without the plugin");
        assertFalse(MixinTargetPlugin.applies(Boolean.FALSE));
    }

    @Test
    @DisplayName("a class nothing ships is never reported present")
    void anUnshippedClassIsNeverPresent() {
        // Forge's unit JVM has no loading mod list (null: cannot tell); NeoForge's loads MCA (false: a
        // definite no). Either way the plugin must never claim a target that does not exist.
        assertNotEquals(Boolean.TRUE, MixinTargetPlugin.present("mca", "net.conczin.mca.NoSuchClassAnywhere"));
        assertNotEquals(Boolean.TRUE, MixinTargetPlugin.present("no_such_mod", "net.conczin.mca.resources.Dialogues"));
    }

    @Test
    @DisplayName("a target no owner claims is always applied")
    void unownedTargetsAlwaysApply() {
        assertTrue(new MixinTargetPlugin().shouldApplyMixin("net.minecraft.client.gui.screens.ChatScreen",
                "dev.otectus.mcaconversations.mixin.client.ChatScreenChoiceMixin"));
    }

    @Test
    @DisplayName("followShape ignores static and non-void followPlayer methods and accepts instance void signatures")
    void followShapeChecksModifiersAndReturnType() {
        byte[] staticOrNonVoidOnly = buildClassBytes(writer -> {
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;)V", null, null).visitEnd();
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;)Z", null, null).visitEnd();
        });
        assertNull(MixinTargetPlugin.followShape(staticOrNonVoidOnly));

        byte[] instanceVoidWithIgnoredStatic = buildClassBytes(writer -> {
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;J)V", null, null).visitEnd();
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;)V", null, null).visitEnd();
        });
        assertEquals(MixinTargetPlugin.FollowShape.VILLAGER, MixinTargetPlugin.followShape(instanceVoidWithIgnoredStatic));

        byte[] timedVoid = buildClassBytes(writer ->
                writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC,
                        "followPlayer", "(Lnet/minecraft/world/entity/player/Player;J)V", null, null).visitEnd());
        assertEquals(MixinTargetPlugin.FollowShape.VILLAGER_AND_TIME, MixinTargetPlugin.followShape(timedVoid));

        byte[] overloaded = buildClassBytes(writer -> {
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PRIVATE,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;)V", null, null).visitEnd();
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PRIVATE,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;J)V", null, null).visitEnd();
        });
        assertNull(MixinTargetPlugin.followShape(overloaded));

        byte[] nonVoidInstanceOverload = buildClassBytes(writer -> {
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PRIVATE,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;)V", null, null).visitEnd();
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PRIVATE,
                    "followPlayer", "(Lnet/minecraft/world/entity/player/Player;)Z", null, null).visitEnd();
        });
        assertNull(MixinTargetPlugin.followShape(nonVoidInstanceOverload));
        assertNull(MixinTargetPlugin.followShape(null));
    }

    @Test
    @DisplayName("hasButtonPressedMethod requires a unique non-static void 1-object-arg method")
    void hasButtonPressedMethodValidatesSignatureAndUniqueness() {
        byte[] valid = buildClassBytes(writer ->
                writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PROTECTED,
                        "buttonPressed", "(Ljava/lang/Object;)V", null, null).visitEnd());
        assertTrue(MixinTargetPlugin.hasButtonPressedMethod(valid));

        byte[] primitiveArg = buildClassBytes(writer ->
                writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PROTECTED,
                        "buttonPressed", "(I)V", null, null).visitEnd());
        assertFalse(MixinTargetPlugin.hasButtonPressedMethod(primitiveArg));

        byte[] nonVoid = buildClassBytes(writer ->
                writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PROTECTED,
                        "buttonPressed", "(Ljava/lang/Object;)Z", null, null).visitEnd());
        assertFalse(MixinTargetPlugin.hasButtonPressedMethod(nonVoid));

        byte[] overloaded = buildClassBytes(writer -> {
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PROTECTED,
                    "buttonPressed", "(Ljava/lang/Object;)V", null, null).visitEnd();
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PROTECTED,
                    "buttonPressed", "(Ljava/lang/Object;I)V", null, null).visitEnd();
        });
        assertFalse(MixinTargetPlugin.hasButtonPressedMethod(overloaded));
        assertFalse(MixinTargetPlugin.hasButtonPressedMethod(null));
    }

    @Test
    @DisplayName("applyFallbackShape distinguishes key-only, BooleanSupplier-gated, and invalid signatures")
    void applyFallbackShapeChecksModifiersAndParameters() {
        byte[] nonStaticOrWrongReturn = buildClassBytes(writer -> {
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC,
                    "applyFallback", "(Ljava/lang/String;)Ljava/lang/String;", null, null).visitEnd();
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                    "applyFallback", "(Ljava/lang/String;)V", null, null).visitEnd();
        });
        assertNull(MixinTargetPlugin.applyFallbackShape(nonStaticOrWrongReturn));

        byte[] keyOnly = buildClassBytes(writer ->
                writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                        "applyFallback", "(Ljava/lang/String;)Ljava/lang/String;", null, null).visitEnd());
        assertEquals(MixinTargetPlugin.ApplyFallbackShape.KEY_ONLY, MixinTargetPlugin.applyFallbackShape(keyOnly));

        byte[] gated = buildClassBytes(writer ->
                writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                        "applyFallback", "(Ljava/lang/String;Ljava/util/function/BooleanSupplier;)Ljava/lang/String;",
                        null, null).visitEnd());
        assertEquals(MixinTargetPlugin.ApplyFallbackShape.KEY_AND_GATE, MixinTargetPlugin.applyFallbackShape(gated));

        byte[] overloaded = buildClassBytes(writer -> {
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                    "applyFallback", "(Ljava/lang/String;)Ljava/lang/String;", null, null).visitEnd();
            writer.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC | org.objectweb.asm.Opcodes.ACC_STATIC,
                    "applyFallback", "(Ljava/lang/String;Ljava/util/function/BooleanSupplier;)Ljava/lang/String;",
                    null, null).visitEnd();
        });
        assertNull(MixinTargetPlugin.applyFallbackShape(overloaded));
    }

    private static byte[] buildClassBytes(java.util.function.Consumer<org.objectweb.asm.ClassWriter> body) {
        org.objectweb.asm.ClassWriter writer = new org.objectweb.asm.ClassWriter(0);
        writer.visit(org.objectweb.asm.Opcodes.V17, org.objectweb.asm.Opcodes.ACC_PUBLIC,
                "example/FakeInteractTask", null, "java/lang/Object", null);
        body.accept(writer);
        writer.visitEnd();
        return writer.toByteArray();
    }
}
