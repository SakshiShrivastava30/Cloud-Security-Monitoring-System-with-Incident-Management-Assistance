package com.example.demo.service;

import com.example.demo.entity.MonitorEvent;
import com.example.demo.event.MonitorEventsSavedEvent;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Pushes newly saved monitoring events to open browser dashboards using
 * Server-Sent Events (SSE).
 *
 * - Events are sent only AFTER the database transaction commits, so the browser
 *   never shows an event that was rolled back.
 * - A heartbeat every 20 s keeps the connection open and lets the browser detect
 *   a dead connection. The browser reconnects and re-fetches on its own.
 * - Large batches (e.g. catching up after an outage) are trimmed to the newest
 *   MAX_EVENTS_PER_PUSH events; the message carries the full count.
 */
@Service
public class MonitorEventStreamService {

    private static final Logger log = LoggerFactory.getLogger(MonitorEventStreamService.class);

    private static final long EMITTER_TIMEOUT_MS = 30 * 60 * 1000L;   // browser reconnects after this
    private static final long HEARTBEAT_SECONDS = 20;
    private static final int MAX_EVENTS_PER_PUSH = 50;
    private static final int MAX_SUBSCRIBERS = 100;

    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();

    private final ScheduledExecutorService heartbeat =
            Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "sse-heartbeat");
                thread.setDaemon(true);
                return thread;
            });

    public MonitorEventStreamService() {
        heartbeat.scheduleAtFixedRate(
                this::sendHeartbeat, HEARTBEAT_SECONDS, HEARTBEAT_SECONDS, TimeUnit.SECONDS);
    }

    public SseEmitter subscribe() {
        if (emitters.size() >= MAX_SUBSCRIBERS) {
            throw new IllegalStateException("Too many live dashboard connections");
        }

        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            emitter.complete();
        });
        emitter.onError(error -> emitters.remove(emitter));
        emitters.add(emitter);

        // First message tells the browser the stream is live.
        send(emitter, "connected", Map.of("subscribers", emitters.size()));
        return emitter;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEventsSaved(MonitorEventsSavedEvent saved) {
        List<MonitorEvent> events = saved.events();
        if (events.isEmpty() || emitters.isEmpty()) {
            return;
        }

        List<MonitorEvent> newest = events.size() > MAX_EVENTS_PER_PUSH
                ? events.subList(events.size() - MAX_EVENTS_PER_PUSH, events.size())
                : events;

        Map<String, Object> payload = Map.of(
                "count", events.size(),
                "events", newest
        );

        for (SseEmitter emitter : emitters) {
            send(emitter, "monitor-events", payload);
        }
    }

    public int subscriberCount() {
        return emitters.size();
    }

    private void sendHeartbeat() {
        for (SseEmitter emitter : emitters) {
            send(emitter, "heartbeat", Map.of("ts", System.currentTimeMillis()));
        }
    }

    private void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException error) {
            // Browser closed the tab or lost the connection: forget this emitter.
            emitters.remove(emitter);
            log.debug("Dropped live dashboard connection: {}", error.getMessage());
        }
    }

    /**
     * Close browser streams as soon as the app starts shutting down, so Ctrl+C
     * doesn't wait ~30 s for open dashboards (graceful shutdown waits for active requests).
     */
    @EventListener(ContextClosedEvent.class)
    public void onShutdown() {
        shutdown();
    }

    @PreDestroy
    void shutdown() {
        heartbeat.shutdownNow();
        emitters.forEach(SseEmitter::complete);
        emitters.clear();
    }
}
