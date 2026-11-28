package com.vaani.config;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicReference;

public class MutableClock extends Clock {

    private final Clock baseClock;
    private final AtomicReference<Duration> offset = new AtomicReference<>(Duration.ZERO);

    public MutableClock(ZoneId zone) {
        this.baseClock = Clock.system(zone);
    }

    public MutableClock(Clock baseClock, Duration initialOffset) {
        this.baseClock = baseClock;
        this.offset.set(initialOffset);
    }

    @Override
    public ZoneId getZone() {
        return baseClock.getZone();
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(baseClock.withZone(zone), offset.get());
    }

    @Override
    public Instant instant() {
        return baseClock.instant().plus(offset.get());
    }

    public void advance(Duration duration) {
        offset.updateAndGet(d -> d.plus(duration));
    }

    public void reset() {
        offset.set(Duration.ZERO);
    }

    public Duration getOffset() {
        return offset.get();
    }
}
