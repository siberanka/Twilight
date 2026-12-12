package com.siberanka.twilight.compiler;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class BoundedDownload {
    private BoundedDownload() {}

    static HttpResponse<byte[]> read(HttpClient client, HttpRequest request, int maximumBytes, Duration timeout)
            throws IOException, InterruptedException {
        var pending = client.sendAsync(request, response -> new Body(maximumBytes));
        try {
            return pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IOException("Asset download failed", failure);
        } finally {
            if (!pending.isDone()) pending.cancel(true);
        }
    }

    static final class Body implements HttpResponse.BodySubscriber<byte[]> {
        private final HttpResponse.BodySubscriber<byte[]> delegate = HttpResponse.BodySubscribers.ofByteArray();
        private final int maximumBytes;
        private Flow.Subscription subscription;
        private long received;

        Body(int maximumBytes) {
            this.maximumBytes = maximumBytes;
        }

        @Override public CompletionStage<byte[]> getBody() { return delegate.getBody(); }

        @Override public void onSubscribe(Flow.Subscription next) {
            subscription = next;
            delegate.onSubscribe(next);
        }

        @Override public void onNext(List<ByteBuffer> buffers) {
            for (ByteBuffer buffer : buffers) received += buffer.remaining();
            if (received > maximumBytes) {
                subscription.cancel();
                delegate.onError(new IOException("Asset exceeds download size limit"));
                return;
            }
            delegate.onNext(buffers);
        }

        @Override public void onError(Throwable failure) { delegate.onError(failure); }

        @Override public void onComplete() { delegate.onComplete(); }
    }
}
