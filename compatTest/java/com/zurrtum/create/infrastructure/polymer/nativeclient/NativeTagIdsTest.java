package com.zurrtum.create.infrastructure.polymer.nativeclient;

import java.util.List;

public final class NativeTagIdsTest {
    private static final String TAG = "c:gears";

    public static void main(String[] args) {
        var server = List.of("example:gear", "create:cogwheel", "minecraft:iron_ingot");
        int[] client = {-1, 0, 1};
        var projected = new NativeTagIds("minecraft:item", client, server.size(), server::get, v -> v,
                v -> !v.equals("example:gear"));
        expect(-1, projected.translate(TAG, 0));
        expect(0, projected.translate(TAG, 1));
        expect(1, projected.translate(TAG, 2));
        var raw = new NativeTagIds("minecraft:item", client, server.size(), server::get, v -> v, v -> true);
        reject(raw, 0, "example:gear");
        reject(projected, -1, "Invalid server ID -1");
        reject(projected, 3, "Invalid server ID 3");
        var passthrough = new NativeTagIds("minecraft:item", null, server.size(), server::get, v -> v,
                v -> !v.equals("example:gear"));
        expect(-1, passthrough.translate(TAG, 0));
        expect(2, passthrough.translate(TAG, 2));
    }

    private static void expect(int expected, int actual) {
        if (expected != actual) throw new AssertionError("Expected " + expected + ", got " + actual);
    }

    private static void reject(NativeTagIds resolver, int id, String reason) {
        try {
            resolver.translate(TAG, id);
            throw new AssertionError("Accepted ID " + id);
        } catch (IllegalArgumentException e) {
            String message = e.getMessage();
            if (!message.contains(TAG) || !message.contains("minecraft:item") || !message.contains(reason))
                throw new AssertionError(e);
        }
    }
}
