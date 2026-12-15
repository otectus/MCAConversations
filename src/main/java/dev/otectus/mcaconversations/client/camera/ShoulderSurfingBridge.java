package dev.otectus.mcaconversations.client.camera;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Reflection-only optional client bridge to Shoulder Surfing Reloaded across both its v5
 * ({@code 5.0.0+}, {@code api.client.Perspective}) and legacy v4 ({@code 4.x},
 * {@code api.model.Perspective}) APIs.
 *
 * <p>Zero Shoulder Surfing types appear anywhere in compiled bytecode (only dotted class name
 * literals), so clients without Shoulder Surfing and dedicated servers never resolve any optional
 * class.
 */
public final class ShoulderSurfingBridge {

    public enum Status {
        ABSENT,
        BOUND_V5,
        BOUND_V4,
        DEGRADED
    }

    private static final String MOD_ID = "shouldersurfing";
    private static final String API_INTERFACE = "com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing";
    private static final String API_CAMERA = "com.github.exopandora.shouldersurfing.api.client.IShoulderSurfingCamera";
    private static final String V5_PERSPECTIVE = "com.github.exopandora.shouldersurfing.api.client.Perspective";
    private static final String V4_HOLDER = "com.github.exopandora.shouldersurfing.api.client.ShoulderSurfing";
    private static final String V4_PERSPECTIVE = "com.github.exopandora.shouldersurfing.api.model.Perspective";

    static final class Binding {
        private final Status status;
        @Nullable private final MethodHandle getInstance;
        @Nullable private final MethodHandle isShoulderSurfing;
        @Nullable private final MethodHandle changePerspective;
        @Nullable private final Object firstPersonEnum;
        @Nullable private final Object shoulderSurfingEnum;
        @Nullable private final MethodHandle getCamera;
        @Nullable private final MethodHandle setCameraXRot;
        @Nullable private final MethodHandle setCameraYRot;
        @Nullable private volatile MethodHandle isTemporaryFirstPerson;
        private volatile boolean tempFpProbed;
        private volatile boolean runtimeFailedLogged;

        private Binding(
                Status status,
                @Nullable MethodHandle getInstance,
                @Nullable MethodHandle isShoulderSurfing,
                @Nullable MethodHandle isTemporaryFirstPerson,
                boolean tempFpProbed,
                @Nullable MethodHandle changePerspective,
                @Nullable Object firstPersonEnum,
                @Nullable Object shoulderSurfingEnum,
                @Nullable MethodHandle getCamera,
                @Nullable MethodHandle setCameraXRot,
                @Nullable MethodHandle setCameraYRot) {
            this.status = status;
            this.getInstance = getInstance;
            this.isShoulderSurfing = isShoulderSurfing;
            this.isTemporaryFirstPerson = isTemporaryFirstPerson;
            this.tempFpProbed = tempFpProbed;
            this.changePerspective = changePerspective;
            this.firstPersonEnum = firstPersonEnum;
            this.shoulderSurfingEnum = shoulderSurfingEnum;
            this.getCamera = getCamera;
            this.setCameraXRot = setCameraXRot;
            this.setCameraYRot = setCameraYRot;
        }

        static Binding absent() {
            return new Binding(Status.ABSENT, null, null, null, true, null, null, null, null, null, null);
        }

        static Binding degraded() {
            return new Binding(Status.DEGRADED, null, null, null, true, null, null, null, null, null, null);
        }

        Status status() {
            return status;
        }

        boolean isAvailable() {
            return status == Status.BOUND_V5 || status == Status.BOUND_V4;
        }

        @Nullable
        private Object instance() {
            if (!isAvailable() || getInstance == null) {
                return null;
            }
            try {
                return getInstance.invoke();
            } catch (Throwable t) {
                logOnce("Could not obtain Shoulder Surfing instance", t);
                return null;
            }
        }

        boolean isShoulderSurfing() {
            Object api = instance();
            if (api == null || isShoulderSurfing == null) {
                return false;
            }
            try {
                return (boolean) isShoulderSurfing.invoke(api);
            } catch (Throwable t) {
                logOnce("Shoulder Surfing isShoulderSurfing() invocation failed", t);
                return false;
            }
        }

        boolean isTemporaryFirstPerson() {
            Object api = instance();
            if (api == null) {
                return false;
            }
            MethodHandle handle = isTemporaryFirstPerson;
            if (!tempFpProbed) {
                synchronized (this) {
                    if (!tempFpProbed) {
                        tempFpProbed = true;
                        try {
                            Method m = api.getClass().getMethod("isTemporaryFirstPerson");
                            handle = handle(MethodHandles.lookup(), m,
                                    MethodType.methodType(boolean.class, Object.class));
                            isTemporaryFirstPerson = handle;
                        } catch (Throwable ignored) {
                            isTemporaryFirstPerson = null;
                        }
                    } else {
                        handle = isTemporaryFirstPerson;
                    }
                }
            }
            if (handle == null) {
                return false;
            }
            try {
                return (boolean) handle.invoke(api);
            } catch (Throwable t) {
                logOnce("Shoulder Surfing isTemporaryFirstPerson() invocation failed", t);
                return false;
            }
        }

        boolean setFirstPerson() {
            Object api = instance();
            if (api == null || changePerspective == null || firstPersonEnum == null) {
                return false;
            }
            try {
                changePerspective.invoke(api, firstPersonEnum);
                return true;
            } catch (Throwable t) {
                logOnce("Shoulder Surfing changePerspective(FIRST_PERSON) failed", t);
                return false;
            }
        }

        boolean restoreShoulderSurfing(float liveXRot, float liveYRot) {
            Object api = instance();
            if (api == null || changePerspective == null || shoulderSurfingEnum == null) {
                return false;
            }
            try {
                changePerspective.invoke(api, shoulderSurfingEnum);
                if (Float.isFinite(liveXRot) && Float.isFinite(liveYRot)
                        && getCamera != null && setCameraXRot != null && setCameraYRot != null) {
                    Object camera = getCamera.invoke(api);
                    if (camera != null) {
                        setCameraXRot.invoke(camera, liveXRot);
                        setCameraYRot.invoke(camera, liveYRot);
                    }
                }
                return true;
            } catch (Throwable t) {
                logOnce("Shoulder Surfing changePerspective(SHOULDER_SURFING) failed", t);
                return false;
            }
        }

        private void logOnce(String msg, Throwable t) {
            if (!runtimeFailedLogged) {
                runtimeFailedLogged = true;
                McaConversations.LOGGER.warn(msg + "; dialogue camera safety fallback active", t);
            }
        }
    }

    private static volatile boolean resolved;
    private static volatile Binding binding = Binding.absent();
    private static volatile boolean bindWarningLogged;

    private ShoulderSurfingBridge() {
    }

    public static Status status() {
        return resolve().status();
    }

    public static boolean isAvailable() {
        return resolve().isAvailable();
    }

    public static boolean isDegraded() {
        return resolve().status() == Status.DEGRADED;
    }

    public static boolean isShoulderSurfing() {
        return resolve().isShoulderSurfing();
    }

    public static boolean isTemporaryFirstPerson() {
        return resolve().isTemporaryFirstPerson();
    }

    public static boolean setFirstPerson() {
        return resolve().setFirstPerson();
    }

    public static boolean restoreShoulderSurfing(float liveXRot, float liveYRot) {
        return resolve().restoreShoulderSurfing(liveXRot, liveYRot);
    }

    private static Binding resolve() {
        if (resolved) {
            return binding;
        }
        synchronized (ShoulderSurfingBridge.class) {
            if (resolved) {
                return binding;
            }
            try {
                if (ModList.get() == null || !ModList.get().isLoaded(MOD_ID)) {
                    binding = Binding.absent();
                    resolved = true;
                    return binding;
                }
            } catch (Throwable t) {
                binding = Binding.absent();
                resolved = true;
                return binding;
            }
            Binding candidate = resolveFromClassLoader(ShoulderSurfingBridge.class.getClassLoader());
            if (candidate.status() == Status.DEGRADED && !bindWarningLogged) {
                bindWarningLogged = true;
                McaConversations.LOGGER.warn(
                        "Shoulder Surfing Reloaded is installed, but its perspective API could not be bound; "
                                + "disabling Conversations cinematic camera in third-person back view to avoid clipping");
            }
            binding = candidate;
            resolved = true;
            return binding;
        }
    }

    static Binding resolveFromClassLoader(ClassLoader loader) {
        if (loader == null) {
            return Binding.degraded();
        }
        Binding v5 = tryBindV5(loader);
        if (v5 != null) {
            return v5;
        }
        Binding v4 = tryBindV4(loader);
        if (v4 != null) {
            return v4;
        }
        return Binding.degraded();
    }

    @Nullable
    private static Binding tryBindV5(ClassLoader loader) {
        try {
            Class<?> apiIface = Class.forName(API_INTERFACE, false, loader);
            Class<?> perspectiveCls = Class.forName(V5_PERSPECTIVE, false, loader);
            Method getInstanceMethod = apiIface.getMethod("getInstance");
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            MethodHandle getInstance = handle(lookup, getInstanceMethod, MethodType.methodType(Object.class));
            return buildBinding(Status.BOUND_V5, apiIface, perspectiveCls, getInstance, loader, lookup);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Binding tryBindV4(ClassLoader loader) {
        try {
            Class<?> holderCls = Class.forName(V4_HOLDER, false, loader);
            Class<?> apiIface = Class.forName(API_INTERFACE, false, loader);
            Class<?> perspectiveCls = Class.forName(V4_PERSPECTIVE, false, loader);
            Method getInstanceMethod = holderCls.getMethod("getInstance");
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            MethodHandle getInstance = handle(lookup, getInstanceMethod, MethodType.methodType(Object.class));
            return buildBinding(Status.BOUND_V4, apiIface, perspectiveCls, getInstance, loader, lookup);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Binding buildBinding(
            Status status,
            Class<?> apiIface,
            Class<?> perspectiveCls,
            MethodHandle getInstance,
            ClassLoader loader,
            MethodHandles.Lookup lookup) {
        try {
            Object firstPerson = findEnumConstant(perspectiveCls, "FIRST_PERSON");
            Object shoulderSurfing = findEnumConstant(perspectiveCls, "SHOULDER_SURFING");
            if (firstPerson == null || shoulderSurfing == null) {
                return null;
            }
            MethodHandle isShoulder = handle(lookup, apiIface.getMethod("isShoulderSurfing"),
                    MethodType.methodType(boolean.class, Object.class));
            MethodHandle changePersp = handle(lookup, apiIface.getMethod("changePerspective", perspectiveCls),
                    MethodType.methodType(void.class, Object.class, Object.class));

            MethodHandle tempFp = null;
            boolean tempFpProbed = false;
            try {
                tempFp = handle(lookup, apiIface.getMethod("isTemporaryFirstPerson"),
                        MethodType.methodType(boolean.class, Object.class));
                tempFpProbed = true;
            } catch (NoSuchMethodException ignored) {
                // v4 exposes isTemporaryFirstPerson on ShoulderSurfingImpl rather than IShoulderSurfing.
            }

            MethodHandle getCamera = null;
            MethodHandle setXRot = null;
            MethodHandle setYRot = null;
            try {
                Class<?> camIface = Class.forName(API_CAMERA, false, loader);
                getCamera = handle(lookup, apiIface.getMethod("getCamera"),
                        MethodType.methodType(Object.class, Object.class));
                setXRot = handle(lookup, camIface.getMethod("setXRot", float.class),
                        MethodType.methodType(void.class, Object.class, float.class));
                setYRot = handle(lookup, camIface.getMethod("setYRot", float.class),
                        MethodType.methodType(void.class, Object.class, float.class));
            } catch (Throwable ignored) {
                getCamera = null;
                setXRot = null;
                setYRot = null;
            }

            return new Binding(
                    status,
                    getInstance,
                    isShoulder,
                    tempFp,
                    tempFpProbed,
                    changePersp,
                    firstPerson,
                    shoulderSurfing,
                    getCamera,
                    setXRot,
                    setYRot);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Object findEnumConstant(Class<?> enumCls, String name) {
        Object[] constants = enumCls.getEnumConstants();
        if (constants == null) {
            return null;
        }
        for (Object constant : constants) {
            if (constant instanceof Enum<?> e && name.equals(e.name())) {
                return constant;
            }
        }
        return null;
    }

    private static MethodHandle handle(MethodHandles.Lookup lookup, Method method, MethodType erased)
            throws IllegalAccessException {
        try {
            method.setAccessible(true);
        } catch (Throwable ignored) {
            // Public anyway.
        }
        return lookup.unreflect(method).asFixedArity().asType(erased);
    }
}
