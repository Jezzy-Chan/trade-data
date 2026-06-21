package com.example.tradedata.infrastructure.http;

import io.github.resilience4j.core.IntervalFunction;
import io.github.resilience4j.reactor.retry.RetryOperator;
import io.github.resilience4j.retry.Retry;
import io.github.resilience4j.retry.RetryConfig;
import io.netty.channel.ChannelOption;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import reactor.core.publisher.Mono;
import reactor.core.publisher.MonoSink;
import reactor.netty.http.client.HttpClient;

@Component
public class ResilientApiClient implements DisposableBean {

    private static final int TOKEN_REFILL_TICKS_PER_SECOND = 10;
    private static final double BACKOFF_MULTIPLIER = 2.0D;

    private final WebClient webClient;
    private final AsyncSemaphore concurrencyLimiter;
    private final SmoothTokenBucket tokenBucket;
    private final Retry retry;
    private final String authToken;

    public ResilientApiClient(
            WebClient.Builder webClientBuilder,
            @Value("${market.api.max-qps:50}") int maxQps,
            @Value("${market.api.max-concurrency:128}") int maxConcurrency,
            @Value("${market.api.connect-timeout-ms:3000}") int connectTimeoutMillis,
            @Value("${market.api.response-timeout-ms:10000}") long responseTimeoutMillis,
            @Value("${market.api.retry-max-attempts:5}") int retryMaxAttempts,
            @Value("${market.api.retry-initial-backoff-ms:200}") long retryInitialBackoffMillis,
            @Value("${market.api.retry-max-backoff-ms:5000}") long retryMaxBackoffMillis,
            @Value("${market.api.retry-jitter-factor:0.5}") double retryJitterFactor,
            @Value("${market.api.auth-token:}") String authToken
    ) {
        this.webClient = buildWebClient(webClientBuilder, connectTimeoutMillis, responseTimeoutMillis);
        this.concurrencyLimiter = new AsyncSemaphore(Math.max(1, maxConcurrency));
        this.tokenBucket = new SmoothTokenBucket(Math.max(1, maxQps));
        this.retry = buildRetry(
                Math.max(1, retryMaxAttempts),
                Math.max(1, retryInitialBackoffMillis),
                Math.max(1, retryMaxBackoffMillis),
                retryJitterFactor
        );
        this.authToken = authToken == null ? "" : authToken.trim();
    }

    public Mono<ApiResponse> get(URI uri) {
        return exchange(HttpMethod.GET, uri, Map.of(), null);
    }

    public Mono<ApiResponse> exchange(
            HttpMethod method,
            URI uri,
            Map<String, String> headers,
            String body
    ) {
        Objects.requireNonNull(method, "method must not be null");
        Objects.requireNonNull(uri, "uri must not be null");
        Map<String, String> safeHeaders = headers == null ? Map.of() : Map.copyOf(headers);

        return Mono.defer(() -> concurrencyLimiter.acquire()
                        .flatMap(permit -> tokenBucket.acquire()
                                .then(sendOnce(method, uri, safeHeaders, body))
                                .doFinally(signalType -> permit.release())))
                .transformDeferred(RetryOperator.of(retry));
    }

    public CompletableFuture<ApiResponse> exchangeAsync(
            HttpMethod method,
            URI uri,
            Map<String, String> headers,
            String body
    ) {
        return exchange(method, uri, headers, body).toFuture();
    }

    @Override
    public void destroy() {
        tokenBucket.close();
    }

    private WebClient buildWebClient(
            WebClient.Builder webClientBuilder,
            int connectTimeoutMillis,
            long responseTimeoutMillis
    ) {
        HttpClient httpClient = HttpClient.create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectTimeoutMillis)
                .responseTimeout(Duration.ofMillis(responseTimeoutMillis));
        return webClientBuilder
                .clientConnector(new ReactorClientHttpConnector(httpClient))
                .build();
    }

    private Retry buildRetry(
            int maxAttempts,
            long initialBackoffMillis,
            long maxBackoffMillis,
            double jitterFactor
    ) {
        double safeJitterFactor = Math.max(0.0D, Math.min(1.0D, jitterFactor));
        IntervalFunction randomBackoff = IntervalFunction.ofExponentialRandomBackoff(
                initialBackoffMillis,
                BACKOFF_MULTIPLIER,
                safeJitterFactor
        );
        IntervalFunction cappedBackoff = attempt -> Math.min(maxBackoffMillis, randomBackoff.apply(attempt));

        RetryConfig config = RetryConfig.custom()
                .maxAttempts(maxAttempts)
                .intervalFunction(cappedBackoff)
                .retryOnException(this::isRetryableFailure)
                .build();
        return Retry.of("market-data-api", config);
    }

    private Mono<ApiResponse> sendOnce(
            HttpMethod method,
            URI uri,
            Map<String, String> headers,
            String body
    ) {
        WebClient.RequestBodySpec request = webClient
                .method(method)
                .uri(uri)
                .headers(httpHeaders -> applyHeaders(httpHeaders, headers));

        Mono<String> bodyMono = body == null ? Mono.empty() : Mono.just(body);
        return request
                .body(bodyMono, String.class)
                .exchangeToMono(response -> response.bodyToMono(String.class)
                        .defaultIfEmpty("")
                        .flatMap(responseBody -> toApiResponse(response.statusCode(), responseBody)));
    }

    private void applyHeaders(HttpHeaders httpHeaders, Map<String, String> headers) {
        headers.forEach(httpHeaders::set);
        if (!authToken.isBlank() && !httpHeaders.containsKey(HttpHeaders.AUTHORIZATION)) {
            httpHeaders.setBearerAuth(authToken);
        }
    }

    private Mono<ApiResponse> toApiResponse(HttpStatusCode statusCode, String responseBody) {
        ApiResponse response = new ApiResponse(statusCode.value(), responseBody);
        if (isRetryableStatus(statusCode.value())) {
            return Mono.error(new RetryableApiException(response));
        }
        if (statusCode.isError()) {
            return Mono.error(new NonRetryableApiException(response));
        }
        return Mono.just(response);
    }

    private boolean isRetryableFailure(Throwable throwable) {
        return throwable instanceof RetryableApiException
                || throwable instanceof WebClientRequestException;
    }

    private boolean isRetryableStatus(int statusCode) {
        return statusCode == 429 || statusCode == 504;
    }

    public record ApiResponse(
            int statusCode,
            String body
    ) {
    }

    public static class RetryableApiException extends RuntimeException {

        private final ApiResponse response;

        public RetryableApiException(ApiResponse response) {
            super("Retryable API response status: " + response.statusCode());
            this.response = response;
        }

        public ApiResponse response() {
            return response;
        }
    }

    public static class NonRetryableApiException extends RuntimeException {

        private final ApiResponse response;

        public NonRetryableApiException(ApiResponse response) {
            super("Non-retryable API response status: " + response.statusCode());
            this.response = response;
        }

        public ApiResponse response() {
            return response;
        }
    }

    private static final class AsyncSemaphore {

        private final Object monitor = new Object();
        private final Queue<MonoSink<Permit>> waiters = new ConcurrentLinkedQueue<>();
        private final int maxPermits;
        private int availablePermits;

        private AsyncSemaphore(int maxPermits) {
            this.maxPermits = maxPermits;
            this.availablePermits = maxPermits;
        }

        private Mono<Permit> acquire() {
            return Mono.create(sink -> {
                boolean acquired;
                synchronized (monitor) {
                    acquired = availablePermits > 0;
                    if (acquired) {
                        availablePermits--;
                    } else {
                        waiters.add(sink);
                    }
                }

                if (acquired) {
                    sink.success(new Permit(this));
                } else {
                    sink.onCancel(() -> waiters.remove(sink));
                }
            });
        }

        private void release() {
            MonoSink<Permit> waiter;
            synchronized (monitor) {
                waiter = waiters.poll();
                if (waiter == null) {
                    availablePermits = Math.min(maxPermits, availablePermits + 1);
                    return;
                }
            }
            waiter.success(new Permit(this));
        }
    }

    private record Permit(AsyncSemaphore semaphore) {

        private void release() {
            semaphore.release();
        }
    }

    private static final class SmoothTokenBucket implements AutoCloseable {

        private final Object monitor = new Object();
        private final Queue<MonoSink<Void>> waiters = new ConcurrentLinkedQueue<>();
        private final ScheduledExecutorService refillExecutor;
        private final int maxTokens;
        private final int tokensPerTick;
        private int availableTokens;

        private SmoothTokenBucket(int maxQps) {
            this.maxTokens = maxQps;
            this.availableTokens = maxQps;
            this.tokensPerTick = Math.max(1, maxQps / TOKEN_REFILL_TICKS_PER_SECOND);
            this.refillExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "market-api-token-refill");
                thread.setDaemon(true);
                return thread;
            });
            this.refillExecutor.scheduleAtFixedRate(
                    this::refill,
                    1000L / TOKEN_REFILL_TICKS_PER_SECOND,
                    1000L / TOKEN_REFILL_TICKS_PER_SECOND,
                    TimeUnit.MILLISECONDS
            );
        }

        private Mono<Void> acquire() {
            return Mono.create(sink -> {
                boolean acquired;
                synchronized (monitor) {
                    acquired = availableTokens > 0;
                    if (acquired) {
                        availableTokens--;
                    } else {
                        waiters.add(sink);
                    }
                }

                if (acquired) {
                    sink.success();
                } else {
                    sink.onCancel(() -> waiters.remove(sink));
                }
            });
        }

        private void refill() {
            ListDrainResult drainResult;
            synchronized (monitor) {
                availableTokens = Math.min(maxTokens, availableTokens + tokensPerTick);
                drainResult = drainWaiters();
            }
            drainResult.complete();
        }

        private ListDrainResult drainWaiters() {
            ListDrainResult drainResult = new ListDrainResult();
            while (availableTokens > 0) {
                MonoSink<Void> waiter = waiters.poll();
                if (waiter == null) {
                    break;
                }
                availableTokens--;
                drainResult.add(waiter);
            }
            return drainResult;
        }

        @Override
        public void close() {
            refillExecutor.shutdownNow();
        }
    }

    private static final class ListDrainResult {

        private final Queue<MonoSink<Void>> waitersToComplete = new ConcurrentLinkedQueue<>();

        private void add(MonoSink<Void> waiter) {
            waitersToComplete.add(waiter);
        }

        private void complete() {
            MonoSink<Void> waiter;
            while ((waiter = waitersToComplete.poll()) != null) {
                waiter.success();
            }
        }
    }
}
