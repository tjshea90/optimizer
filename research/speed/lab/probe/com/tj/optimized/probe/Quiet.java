package com.tj.optimized.probe;

/** On and bound as well, but it gives no feedback, so Android does not list it when an app asks which services are on. */
public final class Quiet extends Loud {
    @Override
    int feedback() {
        return 0;
    }
}
