package com.zurrtum.create.infrastructure.polymer.nativeclient;

import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/** Resolves one built-in registry for one packet recipient. A negative result omits only that member. */
record NativeTagIds(
        Object registry,
        int[] clientIds,
        int size,
        IntFunction<Object> serverValue,
        Function<Object, ?> key,
        Predicate<Object> canSyncRaw) {
    int translate(Object tag, int id) {
        if (id >= 0 && id < size) {
            if (clientIds != null && clientIds[id] >= 0) return clientIds[id];
            Object value = serverValue.apply(id);
            if (value != null) {
                if (!canSyncRaw.test(value)) return -1;
                if (clientIds == null) return id;
                throw new IllegalArgumentException("No native client ID for " + key.apply(value) + " in registry "
                        + registry + ", tag " + tag + " (server ID " + id + ")");
            }
        }
        throw new IllegalArgumentException("Invalid server ID " + id + " in registry " + registry + ", tag " + tag);
    }
}
