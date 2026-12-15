package dev.otectus.mcaconversations.client.attention;

import dev.otectus.mcaconversations.McaConversations;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Reflection-only Iris/Oculus shadow-pass check with zero static mod links.
 *
 * <p>Oculus/Iris invokes shadow terrain and entity passes while {@code IrisApi.isRenderingShadowPass()}
 * is true; world-space overhead bubbles must only render in the main camera pass.
 */
public final class ShaderRenderGuard {

    private static final String[] IRIS_API_CLASSES = {
            "net.irisshaders.iris.api.v0.IrisApi",
            "net.coderbot.iris.api.v0.IrisApi"
    };

    private static volatile boolean resolved;
    @Nullable
    private static volatile MethodHandle boundShadowCheck;

    private ShaderRenderGuard() {
    }

    /** Returns true only when Iris or Oculus is loaded and currently rendering a shadow pass. */
    public static boolean isRenderingShadowPass() {
        MethodHandle handle = resolve();
        if (handle == null) {
            return false;
        }
        try {
            return (boolean) handle.invokeExact();
        } catch (Throwable t) {
            return false;
        }
    }

    @Nullable
    private static MethodHandle resolve() {
        if (resolved) {
            return boundShadowCheck;
        }
        synchronized (ShaderRenderGuard.class) {
            if (resolved) {
                return boundShadowCheck;
            }
            resolved = true;
            ClassLoader loader = ShaderRenderGuard.class.getClassLoader();
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            for (String className : IRIS_API_CLASSES) {
                try {
                    Class<?> apiClass = Class.forName(className, false, loader);
                    Method getInstance = apiClass.getMethod("getInstance");
                    Object instance = getInstance.invoke(null);
                    if (instance == null) {
                        continue;
                    }
                    Method isShadowPass = apiClass.getMethod("isRenderingShadowPass");
                    boundShadowCheck = lookup.unreflect(isShadowPass)
                            .bindTo(instance)
                            .asType(MethodType.methodType(boolean.class));
                    return boundShadowCheck;
                } catch (ClassNotFoundException absent) {
                    // Try next Iris API package name.
                } catch (Throwable t) {
                    McaConversations.LOGGER.debug("Iris/Oculus shadow-pass check unavailable for {}", className, t);
                }
            }
            boundShadowCheck = null;
            return null;
        }
    }
}
