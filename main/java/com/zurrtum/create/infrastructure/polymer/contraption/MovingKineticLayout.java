package com.zurrtum.create.infrastructure.polymer.contraption;

import net.minecraft.core.Direction;

final class MovingKineticLayout {
    private MovingKineticLayout() {}

    // Gearboxes have four ports perpendicular to their axis. A motor has just one output.
    static boolean hasShaft(Direction.Axis axis, Direction motorOutput, Direction face) {
        return motorOutput == null ? face.getAxis() != axis : face == motorOutput;
    }
}
