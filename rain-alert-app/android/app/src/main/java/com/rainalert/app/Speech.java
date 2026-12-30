package com.rainalert.app;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Reads text aloud and waits until it is finished. Never call on the main thread. */
final class Speech {
    private static volatile TextToSpeech current;

    static void stop() {
        TextToSpeech t = current;
        if (t != null) t.stop();
    }

    static void say(Context c, String text) {
        CountDownLatch ready = new CountDownLatch(1), done = new CountDownLatch(1);
        int[] status = {TextToSpeech.ERROR};
        TextToSpeech t = new TextToSpeech(c, s -> { status[0] = s; ready.countDown(); });
        try {
            if (!ready.await(6, TimeUnit.SECONDS) || status[0] != TextToSpeech.SUCCESS) return;
            boolean tamil = text.codePoints().anyMatch(p -> p >= 0x0B80 && p <= 0x0BFF);
            if (t.setLanguage(tamil ? new Locale("ta", "IN") : new Locale("en", "IN")) < 0) {
                if (tamil) return; // an English voice cannot read Tamil
                t.setLanguage(Locale.ENGLISH);
            }
            t.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String id) { }
                @Override public void onDone(String id) { done.countDown(); }
                @Override public void onError(String id) { done.countDown(); }
                @Override public void onStop(String id, boolean interrupted) { done.countDown(); }
            });
            current = t;
            String plain = text.replaceAll("[\\p{So}\\p{Cn}\\uFE0F]", "");
            if (t.speak(plain, TextToSpeech.QUEUE_FLUSH, null, "rain") == TextToSpeech.SUCCESS) done.await(40, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            current = null;
            t.shutdown();
        }
    }
}
