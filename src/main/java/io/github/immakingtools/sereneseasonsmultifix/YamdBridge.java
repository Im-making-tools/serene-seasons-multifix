package io.github.immakingtools.sereneseasonsmultifix;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;

/**
 * Optional integration with yamd (debug/automation mod): forwards notable SSM events
 * to its HTTP event stream when yamd is loaded. No hard dependency - resolved reflectively.
 */
final class YamdBridge {
    private static final MethodHandle LOG = find();

    private YamdBridge() {}

    private static MethodHandle find() {
        try {
            Class<?> api = Class.forName("dev.guster.yamd.RemoteApi");
            return MethodHandles.lookup().findStatic(
                    api, "log", MethodType.methodType(void.class, String.class, Map.class));
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    static void log(String type, Map<String, Object> data) {
        if (LOG == null) return;
        try {
            LOG.invoke(type, data);
        } catch (Throwable ignored) {
            // Debug plumbing must never break gameplay.
        }
    }
}
