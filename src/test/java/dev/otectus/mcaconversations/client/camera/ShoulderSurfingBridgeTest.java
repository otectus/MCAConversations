package dev.otectus.mcaconversations.client.camera;

import dev.otectus.mcaconversations.support.TestPaths;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShoulderSurfingBridgeTest {

    @Test
    void bindsAndExercisesSyntheticV5Api() throws Exception {
        String apiInternal = "com/github/exopandora/shouldersurfing/api/client/IShoulderSurfing";
        String camInternal = "com/github/exopandora/shouldersurfing/api/client/IShoulderSurfingCamera";
        String perspInternal = "com/github/exopandora/shouldersurfing/api/client/Perspective";

        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put(perspInternal, emitPerspectiveEnum(perspInternal));
        classes.put(camInternal, emitCameraInterface(camInternal));
        classes.put(apiInternal, emitApiInterface(apiInternal, camInternal, perspInternal, true));

        MemClassLoader loader = new MemClassLoader(classes);
        Class<?> apiCls = Class.forName(apiInternal.replace('/', '.'), true, loader);
        Class<?> camCls = Class.forName(camInternal.replace('/', '.'), true, loader);

        FakeShoulderState state = new FakeShoulderState(true, false);
        Object camProxy = Proxy.newProxyInstance(loader, new Class<?>[]{camCls}, (p, m, args) -> {
            if ("setXRot".equals(m.getName())) state.xRot = (float) args[0];
            if ("setYRot".equals(m.getName())) state.yRot = (float) args[0];
            return null;
        });
        Object apiProxy = Proxy.newProxyInstance(loader, new Class<?>[]{apiCls}, (p, m, args) -> switch (m.getName()) {
            case "isShoulderSurfing" -> state.shoulderSurfing;
            case "isTemporaryFirstPerson" -> state.temporaryFirstPerson;
            case "changePerspective" -> {
                state.lastPerspective = ((Enum<?>) args[0]).name();
                state.shoulderSurfing = "SHOULDER_SURFING".equals(state.lastPerspective);
                yield null;
            }
            case "getCamera" -> camProxy;
            default -> null;
        });
        ((Object[]) apiCls.getField("TEST_INSTANCE_BOX").get(null))[0] = apiProxy;

        ShoulderSurfingBridge.Binding binding = ShoulderSurfingBridge.resolveFromClassLoader(loader);
        assertEquals(ShoulderSurfingBridge.Status.BOUND_V5, binding.status());
        assertTrue(binding.isAvailable());
        assertTrue(binding.isShoulderSurfing());
        assertFalse(binding.isTemporaryFirstPerson());

        assertTrue(binding.setFirstPerson());
        assertEquals("FIRST_PERSON", state.lastPerspective);
        assertFalse(binding.isShoulderSurfing());

        assertTrue(binding.restoreShoulderSurfing(12.5F, -45.0F));
        assertEquals("SHOULDER_SURFING", state.lastPerspective);
        assertTrue(binding.isShoulderSurfing());
        assertEquals(12.5F, state.xRot, 1.0E-6F);
        assertEquals(-45.0F, state.yRot, 1.0E-6F);
    }

    @Test
    void bindsAndExercisesSyntheticV4ApiWithImplTempFirstPersonMethod() throws Exception {
        String apiInternal = "com/github/exopandora/shouldersurfing/api/client/IShoulderSurfing";
        String holderInternal = "com/github/exopandora/shouldersurfing/api/client/ShoulderSurfing";
        String implInternal = "com/github/exopandora/shouldersurfing/client/ShoulderSurfingImpl";
        String camInternal = "com/github/exopandora/shouldersurfing/api/client/IShoulderSurfingCamera";
        String perspInternal = "com/github/exopandora/shouldersurfing/api/model/Perspective";

        Map<String, byte[]> classes = new LinkedHashMap<>();
        classes.put(perspInternal, emitPerspectiveEnum(perspInternal));
        classes.put(camInternal, emitCameraInterface(camInternal));
        classes.put(apiInternal, emitApiInterface(apiInternal, camInternal, perspInternal, false));
        classes.put(holderInternal, emitHolderClass(holderInternal, apiInternal));
        classes.put(implInternal, emitV4Impl(implInternal, apiInternal, camInternal, perspInternal));

        MemClassLoader loader = new MemClassLoader(classes);
        Class<?> holderCls = Class.forName(holderInternal.replace('/', '.'), true, loader);
        Class<?> implCls = Class.forName(implInternal.replace('/', '.'), true, loader);
        Class<?> camCls = Class.forName(camInternal.replace('/', '.'), true, loader);

        FakeShoulderState state = new FakeShoulderState(true, true);
        Object camProxy = Proxy.newProxyInstance(loader, new Class<?>[]{camCls}, (p, m, args) -> {
            if ("setXRot".equals(m.getName())) state.xRot = (float) args[0];
            if ("setYRot".equals(m.getName())) state.yRot = (float) args[0];
            return null;
        });
        Object impl = implCls.getConstructor().newInstance();
        implCls.getField("shoulder").setBoolean(impl, true);
        implCls.getField("tempFp").setBoolean(impl, true);
        implCls.getField("camera").set(impl, camProxy);
        holderCls.getField("TEST_INSTANCE").set(null, impl);

        ShoulderSurfingBridge.Binding binding = ShoulderSurfingBridge.resolveFromClassLoader(loader);
        assertEquals(ShoulderSurfingBridge.Status.BOUND_V4, binding.status());
        assertTrue(binding.isShoulderSurfing());
        assertTrue(binding.isTemporaryFirstPerson());

        assertTrue(binding.setFirstPerson());
        assertEquals("FIRST_PERSON", ((Enum<?>) implCls.getField("lastPerspective").get(impl)).name());
        assertFalse(binding.isShoulderSurfing());

        assertTrue(binding.restoreShoulderSurfing(-7.0F, 90.0F));
        assertEquals("SHOULDER_SURFING", ((Enum<?>) implCls.getField("lastPerspective").get(impl)).name());
        assertTrue(binding.isShoulderSurfing());
        assertEquals(-7.0F, state.xRot, 1.0E-6F);
        assertEquals(90.0F, state.yRot, 1.0E-6F);
    }

    @Test
    void degradesSafelyWhenShoulderSurfingClassesAreMissingOrBroken() {
        ClassLoader emptyLoader = new MemClassLoader(Map.of());
        ShoulderSurfingBridge.Binding binding = ShoulderSurfingBridge.resolveFromClassLoader(emptyLoader);
        assertEquals(ShoulderSurfingBridge.Status.DEGRADED, binding.status());
        assertFalse(binding.isAvailable());
        assertFalse(binding.isShoulderSurfing());
        assertFalse(binding.setFirstPerson());
        assertFalse(binding.restoreShoulderSurfing(0.0F, 0.0F));
    }

    @Test
    void noCompiledClassStaticallyLinksShoulderSurfingOrLeaksCameraToServerPackages() throws IOException {
        Path classesDir = TestPaths.of("build/classes/java/main");
        assertTrue(Files.isDirectory(classesDir), "build/classes/java/main must exist");

        byte[] ssNeedle = "com/github/exopandora/shouldersurfing".getBytes(StandardCharsets.UTF_8);
        byte[] cameraNeedle = "dev/otectus/mcaconversations/client/camera/".getBytes(StandardCharsets.UTF_8);
        List<String> ssOffenders = new ArrayList<>();
        List<String> serverCameraOffenders = new ArrayList<>();

        try (Stream<Path> paths = Files.walk(classesDir)) {
            paths.filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                String relative = classesDir.relativize(p).toString().replace('\\', '/');
                try {
                    byte[] bytes = Files.readAllBytes(p);
                    if (contains(bytes, ssNeedle)) {
                        ssOffenders.add(relative);
                    }
                    if (!relative.startsWith("dev/otectus/mcaconversations/client/")
                            && !relative.startsWith("dev/otectus/mcaconversations/mixin/client/")
                            && contains(bytes, cameraNeedle)) {
                        serverCameraOffenders.add(relative);
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        assertTrue(ssOffenders.isEmpty(), "Static Shoulder Surfing references found: " + ssOffenders);
        assertTrue(serverCameraOffenders.isEmpty(),
                "Non-client classes reference client/camera: " + serverCameraOffenders);
    }

    @Test
    void resolvesRealShoulderSurfingJarWhenSupplied() throws Exception {
        String jarProp = System.getProperty("mcaconversations.shouldersurfing.probe.jar", "");
        Assumptions.assumeFalse(jarProp.isBlank(), "No Shoulder Surfing jar supplied");
        Path jarPath = Path.of(jarProp.trim());
        assertTrue(Files.isRegularFile(jarPath), "Missing jar: " + jarPath);
        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{jarPath.toUri().toURL()}, getClass().getClassLoader())) {
            ShoulderSurfingBridge.Binding binding = ShoulderSurfingBridge.resolveFromClassLoader(loader);
            assertTrue(binding.isAvailable(), "Expected BOUND_V4 or BOUND_V5, got " + binding.status());
        }
    }

    private static final class FakeShoulderState {
        boolean shoulderSurfing;
        boolean temporaryFirstPerson;
        String lastPerspective;
        float xRot;
        float yRot;

        FakeShoulderState(boolean shoulderSurfing, boolean temporaryFirstPerson) {
            this.shoulderSurfing = shoulderSurfing;
            this.temporaryFirstPerson = temporaryFirstPerson;
        }
    }

    private static final class MemClassLoader extends ClassLoader {
        private final Map<String, byte[]> defs;

        MemClassLoader(Map<String, byte[]> defs) {
            super(ClassLoader.getPlatformClassLoader());
            this.defs = defs;
        }

        @Override
        protected Class<?> findClass(String name) throws ClassNotFoundException {
            byte[] bytes = defs.get(name.replace('.', '/'));
            if (bytes == null) {
                throw new ClassNotFoundException(name);
            }
            return defineClass(name, bytes, 0, bytes.length);
        }
    }

    private static byte[] emitPerspectiveEnum(String internalName) {
        String desc = "L" + internalName + ";";
        String arrDesc = "[" + desc;
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM,
                internalName, "Ljava/lang/Enum<" + desc + ">;", "java/lang/Enum", null);
        String[] names = {"FIRST_PERSON", "THIRD_PERSON_BACK", "THIRD_PERSON_FRONT", "SHOULDER_SURFING"};
        for (String n : names) {
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_ENUM,
                    n, desc, null, null).visitEnd();
        }
        cw.visitField(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                "$VALUES", arrDesc, null, null).visitEnd();

        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PRIVATE, "<init>", "(Ljava/lang/String;I)V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitVarInsn(Opcodes.ALOAD, 1);
        init.visitVarInsn(Opcodes.ILOAD, 2);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Enum", "<init>", "(Ljava/lang/String;I)V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        MethodVisitor values = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "values", "()" + arrDesc, null, null);
        values.visitCode();
        values.visitFieldInsn(Opcodes.GETSTATIC, internalName, "$VALUES", arrDesc);
        values.visitMethodInsn(Opcodes.INVOKEVIRTUAL, arrDesc, "clone", "()Ljava/lang/Object;", false);
        values.visitTypeInsn(Opcodes.CHECKCAST, arrDesc);
        values.visitInsn(Opcodes.ARETURN);
        values.visitMaxs(0, 0);
        values.visitEnd();

        MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
        clinit.visitCode();
        clinit.visitIntInsn(Opcodes.BIPUSH, names.length);
        clinit.visitTypeInsn(Opcodes.ANEWARRAY, internalName);
        for (int i = 0; i < names.length; i++) {
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitIntInsn(Opcodes.BIPUSH, i);
            clinit.visitTypeInsn(Opcodes.NEW, internalName);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitLdcInsn(names[i]);
            clinit.visitIntInsn(Opcodes.BIPUSH, i);
            clinit.visitMethodInsn(Opcodes.INVOKESPECIAL, internalName, "<init>", "(Ljava/lang/String;I)V", false);
            clinit.visitInsn(Opcodes.DUP);
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName, names[i], desc);
            clinit.visitInsn(Opcodes.AASTORE);
        }
        clinit.visitFieldInsn(Opcodes.PUTSTATIC, internalName, "$VALUES", arrDesc);
        clinit.visitInsn(Opcodes.RETURN);
        clinit.visitMaxs(0, 0);
        clinit.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] emitCameraInterface(String internalName) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
                internalName, null, "java/lang/Object", null);
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "setXRot", "(F)V", null, null).visitEnd();
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "setYRot", "(F)V", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] emitApiInterface(
            String apiInternal, String camInternal, String perspInternal, boolean v5) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC | Opcodes.ACC_INTERFACE | Opcodes.ACC_ABSTRACT,
                apiInternal, null, "java/lang/Object", null);
        if (v5) {
            cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                    "TEST_INSTANCE_BOX", "[Ljava/lang/Object;", null, null).visitEnd();
            MethodVisitor clinit = cw.visitMethod(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.visitCode();
            clinit.visitInsn(Opcodes.ICONST_1);
            clinit.visitTypeInsn(Opcodes.ANEWARRAY, "java/lang/Object");
            clinit.visitFieldInsn(Opcodes.PUTSTATIC, apiInternal, "TEST_INSTANCE_BOX", "[Ljava/lang/Object;");
            clinit.visitInsn(Opcodes.RETURN);
            clinit.visitMaxs(1, 0);
            clinit.visitEnd();

            MethodVisitor gi = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                    "getInstance", "()L" + apiInternal + ";", null, null);
            gi.visitCode();
            gi.visitFieldInsn(Opcodes.GETSTATIC, apiInternal, "TEST_INSTANCE_BOX", "[Ljava/lang/Object;");
            gi.visitInsn(Opcodes.ICONST_0);
            gi.visitInsn(Opcodes.AALOAD);
            gi.visitTypeInsn(Opcodes.CHECKCAST, apiInternal);
            gi.visitInsn(Opcodes.ARETURN);
            gi.visitMaxs(2, 0);
            gi.visitEnd();
            cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT,
                    "isTemporaryFirstPerson", "()Z", null, null).visitEnd();
        }
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "isShoulderSurfing", "()Z", null, null).visitEnd();
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "changePerspective",
                "(L" + perspInternal + ";)V", null, null).visitEnd();
        cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_ABSTRACT, "getCamera",
                "()L" + camInternal + ";", null, null).visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] emitHolderClass(String holderInternal, String apiInternal) {
        ClassWriter cw = new ClassWriter(0);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, holderInternal, null, "java/lang/Object", null);
        cw.visitField(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "TEST_INSTANCE",
                "L" + apiInternal + ";", null, null).visitEnd();
        MethodVisitor gi = cw.visitMethod(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
                "getInstance", "()L" + apiInternal + ";", null, null);
        gi.visitCode();
        gi.visitFieldInsn(Opcodes.GETSTATIC, holderInternal, "TEST_INSTANCE", "L" + apiInternal + ";");
        gi.visitInsn(Opcodes.ARETURN);
        gi.visitMaxs(1, 0);
        gi.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] emitV4Impl(
            String implInternal, String apiInternal, String camInternal, String perspInternal) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES);
        cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, implInternal, null, "java/lang/Object", new String[]{apiInternal});
        cw.visitField(Opcodes.ACC_PUBLIC, "shoulder", "Z", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "tempFp", "Z", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "camera", "L" + camInternal + ";", null, null).visitEnd();
        cw.visitField(Opcodes.ACC_PUBLIC, "lastPerspective", "L" + perspInternal + ";", null, null).visitEnd();

        MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(Opcodes.ALOAD, 0);
        init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(Opcodes.RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        MethodVisitor is = cw.visitMethod(Opcodes.ACC_PUBLIC, "isShoulderSurfing", "()Z", null, null);
        is.visitCode();
        is.visitVarInsn(Opcodes.ALOAD, 0);
        is.visitFieldInsn(Opcodes.GETFIELD, implInternal, "shoulder", "Z");
        is.visitInsn(Opcodes.IRETURN);
        is.visitMaxs(0, 0);
        is.visitEnd();

        MethodVisitor tf = cw.visitMethod(Opcodes.ACC_PUBLIC, "isTemporaryFirstPerson", "()Z", null, null);
        tf.visitCode();
        tf.visitVarInsn(Opcodes.ALOAD, 0);
        tf.visitFieldInsn(Opcodes.GETFIELD, implInternal, "tempFp", "Z");
        tf.visitInsn(Opcodes.IRETURN);
        tf.visitMaxs(0, 0);
        tf.visitEnd();

        MethodVisitor cp = cw.visitMethod(Opcodes.ACC_PUBLIC, "changePerspective",
                "(L" + perspInternal + ";)V", null, null);
        cp.visitCode();
        cp.visitVarInsn(Opcodes.ALOAD, 0);
        cp.visitVarInsn(Opcodes.ALOAD, 1);
        cp.visitFieldInsn(Opcodes.PUTFIELD, implInternal, "lastPerspective", "L" + perspInternal + ";");
        cp.visitVarInsn(Opcodes.ALOAD, 0);
        cp.visitVarInsn(Opcodes.ALOAD, 1);
        cp.visitFieldInsn(Opcodes.GETSTATIC, perspInternal, "SHOULDER_SURFING", "L" + perspInternal + ";");
        org.objectweb.asm.Label notShoulder = new org.objectweb.asm.Label();
        org.objectweb.asm.Label done = new org.objectweb.asm.Label();
        cp.visitJumpInsn(Opcodes.IF_ACMPNE, notShoulder);
        cp.visitInsn(Opcodes.ICONST_1);
        cp.visitJumpInsn(Opcodes.GOTO, done);
        cp.visitLabel(notShoulder);
        cp.visitInsn(Opcodes.ICONST_0);
        cp.visitLabel(done);
        cp.visitFieldInsn(Opcodes.PUTFIELD, implInternal, "shoulder", "Z");
        cp.visitInsn(Opcodes.RETURN);
        cp.visitMaxs(0, 0);
        cp.visitEnd();

        MethodVisitor gc = cw.visitMethod(Opcodes.ACC_PUBLIC, "getCamera",
                "()L" + camInternal + ";", null, null);
        gc.visitCode();
        gc.visitVarInsn(Opcodes.ALOAD, 0);
        gc.visitFieldInsn(Opcodes.GETFIELD, implInternal, "camera", "L" + camInternal + ";");
        gc.visitInsn(Opcodes.ARETURN);
        gc.visitMaxs(0, 0);
        gc.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }
}
