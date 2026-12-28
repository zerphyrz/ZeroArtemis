package com.limelight.binding.audio;

import com.limelight.LimeLog;

/**
 * Keeps just enough audio queued to ride out Wi-Fi hiccups.
 * <p>
 * Packets arrive in bursts, but the speaker needs them at a steady rate. A buffer that is too small runs dry and
 * crackles, one that is too large makes the sound lag behind the picture. This starts small, grows when the buffer
 * runs dry and shrinks again when the network calms down. Audio is only ever shortened by blending two packets into
 * one, never by cutting, so catching up is not audible as clicks.
 */
class AudioPacer {
    interface Output {
        /** Frames that were written but not played yet */
        int bufferedFrames();

        /** How often the output ran dry so far */
        int underruns();

        /** The next writes refill an empty output. Playback should start once this many frames are there. */
        void refill(int frames);

        void write(short[] samples, int count);
    }

    static final int MIN_TARGET_MS = 20;
    static final int MAX_TARGET_MS = 90;
    private static final int GROW_MS = 15;
    private static final int SHRINK_MS = 5;

    // More than this above the target means a stalled network just delivered everything at once
    private static final int BACKLOG_MS = 30;

    // The emptiest the buffer should get in normal operation
    private static final int RESERVE_MS = 10;
    private static final int CALM_PERIOD_MS = 8000;

    // The PC sends nothing while it is silent. That is not a network problem.
    private static final int SILENCE_MS = 400;

    private final Output output;
    private final int channels;
    private final int framesPerMs;

    private int targetMs = MIN_TARGET_MS;
    private boolean started;
    private boolean fadeIn;
    private int lastUnderruns;
    private long lastPacketMs;
    private long calmSinceMs;
    private int lowestLevel = Integer.MAX_VALUE;
    private int framesToTrim;
    private short[] held;
    private boolean holding;
    private short[] silence = new short[0];

    AudioPacer(Output output, int sampleRate, int channels) {
        this.output = output;
        this.channels = channels;
        this.framesPerMs = sampleRate / 1000;
    }

    int getTargetMs() {
        return targetMs;
    }

    /**
     * @param packet Interleaved samples. May be modified.
     * @param pendingMs Audio that arrived already but is still waiting behind this packet
     */
    void play(short[] packet, int pendingMs, long nowMs) {
        final int frames = packet.length / channels;
        final int underruns = output.underruns();
        final int level = output.bufferedFrames();

        if (!started || level <= 0 || underruns != lastUnderruns) {
            final boolean wasSilent = !started || nowMs - lastPacketMs > SILENCE_MS;
            if (!wasSilent) {
                targetMs = Math.min(targetMs + GROW_MS, MAX_TARGET_MS);
                LimeLog.info("Audio ran dry, now buffering " + targetMs + " ms");
            }
            started = true;
            holding = false;
            framesToTrim = 0;
            lastUnderruns = underruns;
            restartCalmPeriod(nowMs);

            // What is waiting already fills the buffer, only add silence for the rest
            final int missing = targetMs * framesPerMs - Math.max(level, 0) - pendingMs * framesPerMs - frames;
            output.refill(Math.max(level, 0) + Math.max(missing, 0) + frames);
            if (missing > 0) {
                if (silence.length < missing * channels) {
                    silence = new short[missing * channels];
                }
                output.write(silence, missing * channels);
            }
            fadeIn = true;
        }
        lastPacketMs = nowMs;

        final int total = level + pendingMs * framesPerMs;
        lowestLevel = Math.min(lowestLevel, total);
        if (total > (targetMs + BACKLOG_MS) * framesPerMs) {
            framesToTrim = Math.max(framesToTrim, total - targetMs * framesPerMs);
        } else if (nowMs - calmSinceMs >= CALM_PERIOD_MS) {
            if (lowestLevel > (RESERVE_MS + SHRINK_MS) * framesPerMs) {
                targetMs = Math.max(targetMs - SHRINK_MS, MIN_TARGET_MS);
                framesToTrim = Math.max(framesToTrim, SHRINK_MS * framesPerMs);
            }
            restartCalmPeriod(nowMs);
        }

        if (fadeIn) {
            fadeIn = false;
            for (int i = 0; i < packet.length; i++) {
                packet[i] = (short) (packet[i] * (i / channels) / frames);
            }
        }

        if (holding) {
            holding = false;
            if (held.length == packet.length) {
                // Go from the held packet to this one within the time of a single packet
                for (int i = 0; i < packet.length; i++) {
                    final int position = i / channels;
                    packet[i] = (short) ((held[i] * (frames - position) + packet[i] * position) / frames);
                }
                framesToTrim -= frames;
            } else {
                output.write(held, held.length);
            }
        } else if (framesToTrim >= frames) {
            if (held == null || held.length != packet.length) {
                held = new short[packet.length];
            }
            System.arraycopy(packet, 0, held, 0, packet.length);
            holding = true;
            return;
        }

        output.write(packet, packet.length);
    }

    private void restartCalmPeriod(long nowMs) {
        calmSinceMs = nowMs;
        lowestLevel = Integer.MAX_VALUE;
    }
}
