package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.compat.MixinTargetPlugin;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TownsteadDialogueGuiOverrideTest {

    @Test
    void suppressesNonCostumeRpgDialogueScreenOnlyWhenOverrideIsEnabled() {
        assertTrue(TownsteadDialogueGuiOverride.shouldSuppress(true, true, false));
        assertFalse(TownsteadDialogueGuiOverride.shouldSuppress(false, true, false));
        assertFalse(TownsteadDialogueGuiOverride.shouldSuppress(true, false, false));
        assertFalse(TownsteadDialogueGuiOverride.shouldSuppress(true, true, true),
                "Costume NPCs bypass Townstead's RPG dialogue gate and keep their own screen");
        assertFalse(TownsteadDialogueGuiOverride.shouldSuppress(true, true, false, true, false, false),
                "Personas keep their own RPG dialogue flow even when Conversations is selected");
        assertFalse(TownsteadDialogueGuiOverride.shouldSuppress(true, true, false, false, true, false),
                "Active Townstead stories are never suppressed mid-story");
        assertFalse(TownsteadDialogueGuiOverride.shouldSuppress(true, true, false, false, false, true),
                "Conversations-launched special-action handoffs bypass override until closed");
        assertTrue(TownsteadDialogueGuiOverride.canCancelWithoutReplacement(true, null));
        assertFalse(TownsteadDialogueGuiOverride.canCancelWithoutReplacement(false, null),
                "Never cancel ScreenEvent.Opening unless an InteractScreen or replacement screen exists");
    }

    @Test
    void detectsStaticIsRpgDialogueEnabledGateForSelectiveMixinApplication() {
        byte[] modern = buildConfigClass(cw ->
                cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "isRpgDialogueEnabled", "()Z", null, null).visitEnd());
        assertTrue(MixinTargetPlugin.hasIsRpgDialogueEnabled(modern));

        byte[] legacy = buildConfigClass(cw ->
                cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                        "otherFlag", "()Z", null, null).visitEnd());
        assertFalse(MixinTargetPlugin.hasIsRpgDialogueEnabled(legacy));

        byte[] nonStaticOrWrongReturn = buildConfigClass(cw -> {
            cw.visitMethod(Opcodes.ACC_PUBLIC, "isRpgDialogueEnabled", "()Z", null, null).visitEnd();
            cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                    "isRpgDialogueEnabled", "(Z)Z", null, null).visitEnd();
        });
        assertFalse(MixinTargetPlugin.hasIsRpgDialogueEnabled(nonStaticOrWrongReturn));
        assertFalse(MixinTargetPlugin.hasIsRpgDialogueEnabled(null));

        byte[] withButtonPressed = buildConfigClass(cw ->
                cw.visitMethod(Opcodes.ACC_PUBLIC, "buttonPressed", "(Ljava/lang/Object;)V", null, null).visitEnd());
        assertTrue(MixinTargetPlugin.hasButtonPressedMethod(withButtonPressed));
        assertFalse(MixinTargetPlugin.hasButtonPressedMethod(legacy));
    }

    @Test
    void numberingPolicyLeavesNativeScreensAtTownsteadDefaultAndScopesGenericScreens() {
        // Non-RPG, native-owned (Persona/story/costume), or ungranted screens ALWAYS keep Townstead default (true).
        assertTrue(TownsteadClientV1.resolveNumberingForScreen(false, false, false, false));
        assertTrue(TownsteadClientV1.resolveNumberingForScreen(true, true, true, false),
                "C03: native Persona/story/costume screen must keep Townstead default numbering");
        assertTrue(TownsteadClientV1.resolveNumberingForScreen(true, false, false, false),
                "C03: ungranted screen must keep Townstead default numbering");
        // Permitted generic RPG screen obeys Conversations' preference.
        assertTrue(TownsteadClientV1.resolveNumberingForScreen(true, false, true, true));
        assertFalse(TownsteadClientV1.resolveNumberingForScreen(true, false, true, false));
    }

    @Test
    void parentRestorePolicyRejectsRuntimeIdReuseReplacementScreenAndInvalidStates() {
        assertTrue(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, false, false, true, true, true, true, false, false));
        // Entity runtime-id reuse with different UUID must be rejected (C05).
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, false, false, true, false, true, true, false, false));
        // Replacement screen open in the meantime must never be overwritten.
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, false, false, true, true, true, true, false, true));
        // Connection / dimension / retirement / session / range / canTalk / route checks.
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, false, true, false, false, true, true, true, true, false, false));
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, false, false, false, true, true, true, true, false, false));
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, true, false, true, true, true, true, false, false));
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, false, true, true, true, true, true, false, false));
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, false, false, true, true, false, true, false, false));
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, false, false, true, true, true, false, false, false));
        assertFalse(TownsteadDialogueGuiOverride.canRestoreParentPure(
                true, true, true, false, false, true, true, true, true, true, false));
    }

    private static byte[] buildConfigClass(java.util.function.Consumer<ClassWriter> body) {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "example/FakeTownsteadConfig", null, "java/lang/Object", null);
        body.accept(writer);
        writer.visitEnd();
        return writer.toByteArray();
    }
}
