package com.fongmi.android.tv.reading;

import android.app.Activity;

import io.legado.app.LegadoReaderRuntime;

/** Explicit in-process entry point for the bundled Legado reading module. */
public final class ReaderModule {

    private ReaderModule() {
    }

    public static void open(Activity activity) {
        LegadoReaderRuntime.openReader(activity);
    }
}
