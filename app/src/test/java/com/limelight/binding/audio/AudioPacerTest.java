package com.limelight.binding.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.Random;

/** Plays a tone over a simulated network and speaker */
public class AudioPacerTest {
    private static final int CHANNELS = 2;
    private static final int FRAMES_PER_MS = 48;
    private static final int PACKET_MS = 5;
    private static final int PACKET_FRAMES = PACKET_MS * FRAMES_PER_MS;

    // The steepest step within the tone. Anything clearly above is a click.
    private static final double AMPLITUDE = 20000;
    private static final double TONE = 2 * Math.PI * 440 / 48000;
    private static final double STEEPEST = AMPLITUDE * TONE;

    private static class Speaker implements AudioPacer.Output {
        final ArrayDeque<Short> queue = new ArrayDeque<>();
        int startAt = 1;
        boolean playing;
        int underruns;
        short last;
        int biggestStep;
        long framesOverTime;
        int ms;

        void playMs() {
            ms++;
            framesOverTime += queue.size();
            for (int i = 0; i < FRAMES_PER_MS; i++) {
                if (!playing && queue.size() < startAt) {
                    return;
                }
                playing = true;
                if (queue.isEmpty()) {
                    playing = false;
                    underruns++;
                    last = 0;
                    return;
                }
                short sample = queue.poll();
                biggestStep = Math.max(biggestStep, Math.abs(sample - last));
                last = sample;
            }
        }

        double averageMs() {
            return (double) framesOverTime / ms / FRAMES_PER_MS;
        }

        void resetStatistics() {
            underruns = 0;
            biggestStep = 0;
            framesOverTime = 0;
            ms = 0;
        }

        @Override
        public int bufferedFrames() {
            return queue.size();
        }

        @Override
        public int underruns() {
            return underrunsTotal();
        }

        private int underrunsBefore;

        private int underrunsTotal() {
            return underrunsBefore + underruns;
        }

        @Override
        public void refill(int frames) {
            startAt = frames;
        }

        @Override
        public void write(short[] samples, int count) {
            for (int i = 0; i < count; i += CHANNELS) {
                assertEquals(samples[i], samples[i + 1]);
                queue.add(samples[i]);
            }
        }
    }

    private interface Network {
        /** Extra delay of a packet in milliseconds */
        int delay(int packet);
    }

    private final Speaker speaker = new Speaker();
    private final AudioPacer pacer = new AudioPacer(speaker, 48000, CHANNELS);

    private int packet;
    private long arrivedUntil;

    private short[] tone(int number) {
        short[] samples = new short[PACKET_FRAMES * CHANNELS];
        for (int i = 0; i < PACKET_FRAMES; i++) {
            short value = (short) (Math.sin(((long) number * PACKET_FRAMES + i) * TONE) * AMPLITUDE);
            samples[i * 2] = value;
            samples[i * 2 + 1] = value;
        }
        return samples;
    }

    private void run(int fromMs, int toMs, Network network) {
        for (int now = fromMs; now < toMs; now++) {
            speaker.playMs();
            // Packets are always delivered in order, so a late one delays those behind it
            int arrived = packet;
            while (arrivalOf(arrived, network) <= now) {
                arrived++;
            }
            while (packet < arrived) {
                pacer.play(tone(packet), (arrived - packet - 1) * PACKET_MS, now);
                packet++;
            }
        }
    }

    private long arrivalOf(int number, Network network) {
        long arrival = (long) number * PACKET_MS + network.delay(number);
        if (number == packet) {
            arrivedUntil = Math.max(arrivedUntil, arrival);
            return arrivedUntil;
        }
        return Math.max(arrivedUntil, arrival);
    }

    @Test
    public void steadyNetworkStaysFastAndClean() {
        run(0, 2000, n -> 0);
        speaker.underrunsBefore += speaker.underruns;
        speaker.resetStatistics();
        run(2000, 20000, n -> 0);
        assertEquals(0, speaker.underruns);
        assertTrue("step " + speaker.biggestStep, speaker.biggestStep <= STEEPEST * 1.1);
        assertTrue("delay " + speaker.averageMs(), speaker.averageMs() < 25);
    }

    @Test
    public void lossRecoveryOnWifiIsNotAudible() {
        // Every lost packet is only restored once the rest of its group arrived
        Random random = new Random(1);
        int[] delays = new int[20000];
        for (int i = 0; i < delays.length; i++) {
            delays[i] = random.nextInt(6) + (random.nextInt(60) == 0 ? 28 : 0);
        }
        run(0, 20000, n -> delays[n]);
        speaker.underrunsBefore += speaker.underruns;
        speaker.resetStatistics();
        run(20000, 60000, n -> delays[n]);
        assertTrue("underruns " + speaker.underruns, speaker.underruns <= 2);
        assertTrue("delay " + speaker.averageMs(), speaker.averageMs() < 75);
    }

    @Test
    public void catchesUpWithoutClicks() {
        run(0, 3000, n -> 0);
        // 200 ms without anything, then everything at once
        Network stall = n -> n >= 600 && n < 640 ? 200 - (n - 600) * PACKET_MS : 0;
        run(3000, 3210, stall);
        speaker.underrunsBefore += speaker.underruns;
        speaker.resetStatistics();
        run(3210, 4500, stall);
        assertEquals(0, speaker.underruns);
        assertTrue("step " + speaker.biggestStep, speaker.biggestStep <= STEEPEST * 2.5);
        assertTrue("still " + speaker.queue.size() / FRAMES_PER_MS, speaker.queue.size() / FRAMES_PER_MS <= pacer.getTargetMs() + 35);
    }

    @Test
    public void silenceOnThePcDoesNotAddDelay() {
        run(0, 2000, n -> 0);
        int target = pacer.getTargetMs();
        for (int i = 0; i < 1000; i++) {
            speaker.playMs();
        }
        pacer.play(tone(packet), 0, 3000);
        assertEquals(target, pacer.getTargetMs());
    }

    @Test
    public void bufferShrinksAgainWhenTheNetworkCalmsDown() {
        Random random = new Random(2);
        int[] delays = new int[30000];
        for (int i = 0; i < 2000; i++) {
            delays[i] = random.nextInt(20) == 0 ? 60 : 0;
        }
        run(0, 10000, n -> delays[n]);
        assertTrue("target " + pacer.getTargetMs(), pacer.getTargetMs() > 40);
        run(10000, 140000, n -> 0);
        assertTrue("target " + pacer.getTargetMs(), pacer.getTargetMs() <= 25);
    }
}
