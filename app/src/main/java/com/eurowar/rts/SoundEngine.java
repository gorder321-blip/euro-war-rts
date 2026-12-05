package com.eurowar.rts;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight procedural sound synthesizer for tank cannons, BMP autocannons, explosions, and UI clicks.
 */
public class SoundEngine {
    private static final int SAMPLE_RATE = 22050;
    private final short[] tankShotPcm;
    private final short[] bmpShotPcm;
    private final short[] explosionPcm;
    private final short[] clickPcm;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile boolean muted = false;
    private long lastShotMs = 0L;
    private long lastExplosionMs = 0L;

    public SoundEngine() {
        tankShotPcm = generateTankShot();
        bmpShotPcm = generateBmpShot();
        explosionPcm = generateExplosion();
        clickPcm = generateClick();
    }

    public boolean isMuted() {
        return muted;
    }

    public void toggleMute() {
        muted = !muted;
    }

    public void playTankShot() {
        long now = System.currentTimeMillis();
        if (muted || now - lastShotMs < 70) return;
        lastShotMs = now;
        playPcm(tankShotPcm);
    }

    public void playBmpShot() {
        long now = System.currentTimeMillis();
        if (muted || now - lastShotMs < 55) return;
        lastShotMs = now;
        playPcm(bmpShotPcm);
    }

    public void playExplosion() {
        long now = System.currentTimeMillis();
        if (muted || now - lastExplosionMs < 90) return;
        lastExplosionMs = now;
        playPcm(explosionPcm);
    }

    public void playClick() {
        if (muted) return;
        playPcm(clickPcm);
    }

    private void playPcm(final short[] pcm) {
        executor.execute(() -> {
            AudioTrack track = null;
            try {
                int byteLen = pcm.length * 2;
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_GAME)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setSampleRate(SAMPLE_RATE)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(byteLen)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .build();
                track.write(pcm, 0, pcm.length);
                track.play();
                Thread.sleep((pcm.length * 1000L) / SAMPLE_RATE + 25L);
            } catch (Throwable ignored) {
            } finally {
                if (track != null) {
                    try {
                        track.stop();
                        track.release();
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    public void release() {
        executor.shutdownNow();
    }

    private short[] generateTankShot() {
        int len = (int) (SAMPLE_RATE * 0.28f);
        short[] out = new short[len];
        Random r = new Random(1);
        for (int i = 0; i < len; i++) {
            float t = (float) i / SAMPLE_RATE;
            float env = (float) Math.exp(-t * 14f);
            float thump = (float) Math.sin(2.0 * Math.PI * (120.0 - t * 240.0) * t);
            float noise = (r.nextFloat() * 2f - 1f);
            float s = (thump * 0.65f + noise * 0.45f) * env;
            out[i] = (short) Math.max(-32767, Math.min(32767, s * 16000));
        }
        return out;
    }

    private short[] generateBmpShot() {
        int len = (int) (SAMPLE_RATE * 0.14f);
        short[] out = new short[len];
        Random r = new Random(2);
        for (int i = 0; i < len; i++) {
            float t = (float) i / SAMPLE_RATE;
            float env = (float) Math.exp(-t * 26f);
            float punch = (float) Math.sin(2.0 * Math.PI * 210.0 * t);
            float noise = (r.nextFloat() * 2f - 1f);
            float s = (punch * 0.45f + noise * 0.55f) * env;
            out[i] = (short) Math.max(-32767, Math.min(32767, s * 13000));
        }
        return out;
    }

    private short[] generateExplosion() {
        int len = (int) (SAMPLE_RATE * 0.48f);
        short[] out = new short[len];
        Random r = new Random(3);
        float lp = 0f;
        for (int i = 0; i < len; i++) {
            float t = (float) i / SAMPLE_RATE;
            float env = (float) Math.exp(-t * 6.5f);
            float noise = (r.nextFloat() * 2f - 1f);
            lp = lp * 0.82f + noise * 0.18f;
            float sub = (float) Math.sin(2.0 * Math.PI * 62.0 * t) * 0.5f;
            float s = (lp * 1.4f + sub) * env;
            out[i] = (short) Math.max(-32767, Math.min(32767, s * 19000));
        }
        return out;
    }

    private short[] generateClick() {
        int len = (int) (SAMPLE_RATE * 0.045f);
        short[] out = new short[len];
        for (int i = 0; i < len; i++) {
            float t = (float) i / SAMPLE_RATE;
            float env = (float) Math.exp(-t * 65f);
            float tone = (float) Math.sin(2.0 * Math.PI * 820.0 * t);
            out[i] = (short) (tone * env * 9000);
        }
        return out;
    }
}


