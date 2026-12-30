package com.zurrtum.create.infrastructure.polymer.contraption;

import net.minecraft.core.Direction;

public final class MovingKineticLayoutTest {
    public static void main(String[] args) {
        for (Direction output : Direction.values()) {
            int ports = 0;
            for (Direction face : Direction.values()) {
                check(MovingKineticLayout.hasShaft(output.getAxis(), output, face) == (face == output));
                if (MovingKineticLayout.hasShaft(output.getAxis(), null, face)) {
                    check(face != output && face != output.getOpposite());
                    ports++;
                }
            }
            check(ports == 4);
        }
    }

    private static void check(boolean result) {
        if (!result) throw new AssertionError("Moving kinetic layout mismatch");
    }
}
