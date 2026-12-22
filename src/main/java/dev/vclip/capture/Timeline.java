package dev.vclip.capture;

/** Shared monotonic timeline for video presentation and audio sample placement. */
public final class Timeline {
    private long pausedAt, excluded;
    public synchronized void pause(boolean value, long now) {
        if (value && pausedAt == 0) pausedAt=now;
        else if (!value && pausedAt!=0) {
            excluded+=now-pausedAt;
            pausedAt=0;
        }
    }
    public synchronized boolean paused() { return pausedAt!=0; }
    public synchronized long time(long now) { return (pausedAt==0 ? now : pausedAt)-excluded; }
}
