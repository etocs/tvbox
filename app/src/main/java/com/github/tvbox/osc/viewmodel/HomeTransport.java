package com.github.tvbox.osc.viewmodel;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Dedicated startup limits; do not lower normal video playback or search timeouts. */
final class HomeTransport {
    private static final long MAX_RESPONSE_BYTES = 8L * 1024 * 1024;
    static String fetch(OkHttpClient base, Request request, long budgetMillis) throws IOException {
        OkHttpClient client = base.newBuilder()
                .connectTimeout(Math.min(budgetMillis, 4000),TimeUnit.MILLISECONDS)
                .readTimeout(Math.min(budgetMillis, 5000),TimeUnit.MILLISECONDS)
                .writeTimeout(Math.min(budgetMillis, 5000),TimeUnit.MILLISECONDS)
                .callTimeout(budgetMillis,TimeUnit.MILLISECONDS).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) return "";
            okio.BufferedSource stream = response.body().source();
            if (response.body().contentLength() > MAX_RESPONSE_BYTES || stream.request(MAX_RESPONSE_BYTES+1))
                throw new IOException("Homepage response is too large");
            return stream.readUtf8();
        }
    }

    private HomeTransport() {}
}
