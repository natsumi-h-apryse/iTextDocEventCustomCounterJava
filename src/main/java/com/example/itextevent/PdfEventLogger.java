package com.example.itextevent;

import com.itextpdf.commons.actions.AbstractProductProcessITextEvent;
import com.itextpdf.commons.actions.IEvent;
import com.itextpdf.commons.actions.IEventHandler;
import com.itextpdf.kernel.actions.events.ITextCoreProductEvent;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Standard iText event handler (com.itextpdf.commons.actions.IEventHandler) that writes one JSON line per event.
 *
 * Thread-safety: sequence numbers come from an AtomicLong; file writes are serialized on a lock.
 * Failure policy: any exception raised while handling an event is caught, written to java.util.logging
 * and to the JSONL file as an "handlerError" record, and never re-thrown. (EventManager#onEvent re-throws
 * RuntimeExceptions coming from handlers, which would abort the user's PDF operation.)
 */
public final class PdfEventLogger implements IEventHandler, Closeable {
    private static final Logger LOG = Logger.getLogger(PdfEventLogger.class.getName());

    private final AtomicLong seq = new AtomicLong();
    private final AtomicReference<String> currentScenario = new AtomicReference<>("(none)");
    private final ThreadLocal<String> threadScenario = new ThreadLocal<>();
    private final Object lock = new Object();
    private final BufferedWriter out;

    /** Fault injection for the "handler exception" scenario: fail while processing the next N events. */
    private final AtomicLong injectFailures = new AtomicLong();

    /** In-memory copy of event / handlerError records, for the end-of-run summary. */
    private final java.util.concurrent.ConcurrentLinkedQueue<Map<String, Object>> eventRecords =
            new java.util.concurrent.ConcurrentLinkedQueue<>();

    public java.util.List<Map<String, Object>> eventRecords() {
        return new java.util.ArrayList<>(eventRecords);
    }

    public PdfEventLogger(Path jsonl) throws IOException {
        Files.createDirectories(jsonl.toAbsolutePath().getParent());
        this.out = Files.newBufferedWriter(jsonl, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
    }

    @Override
    public void onEvent(IEvent event) {
        long n = seq.incrementAndGet();
        try {
            if (injectFailures.get() > 0 && injectFailures.getAndDecrement() > 0) {
                throw new IllegalStateException("injected failure inside handler (test)");
            }
            Map<String, Object> rec = base(n, "event");
            rec.put("eventClass", event == null ? null : event.getClass().getName());
            boolean isCore = event instanceof ITextCoreProductEvent;
            boolean isProcess = event instanceof AbstractProductProcessITextEvent;
            rec.put("isITextCoreProductEvent", isCore);
            rec.put("isAbstractProductProcessITextEvent", isProcess);
            // getEventType() exists only on AbstractProductProcessITextEvent (incl. ITextCoreProductEvent)
            rec.put("eventType", isProcess ? ((AbstractProductProcessITextEvent) event).getEventType() : null);
            rec.put("otherInfo", event == null ? null : EventIntrospector.publicGetters(event, 1));
            write(rec);
            eventRecords.add(rec);
        } catch (Exception e) {
            LOG.log(Level.WARNING, "PdfEventLogger failed while handling event #" + n, e);
            try {
                Map<String, Object> err = base(n, "handlerError");
                err.put("eventClass", event == null ? null : event.getClass().getName());
                err.put("error", e.getClass().getName() + ": " + e.getMessage());
                write(err);
                eventRecords.add(err);
            } catch (Exception e2) {
                LOG.log(Level.SEVERE, "PdfEventLogger could not record its own error", e2);
            }
            // never rethrow: business processing must continue
        }
    }

    /** Scenario marker written in the same JSONL stream. */
    public void marker(String phase, String scenario, Map<String, Object> extra) {
        if ("START".equals(phase)) {
            currentScenario.set(scenario);
            threadScenario.set(scenario);
        }
        Map<String, Object> rec = base(seq.incrementAndGet(), "marker");
        rec.put("phase", phase);
        rec.put("markerScenario", scenario);
        if (extra != null) {
            rec.putAll(extra);
        }
        write(rec);
        if ("END".equals(phase)) {
            threadScenario.remove();
        }
    }

    public void info(String scenario, Map<String, Object> data) {
        Map<String, Object> rec = base(seq.incrementAndGet(), "info");
        rec.put("infoScenario", scenario);
        rec.putAll(data);
        write(rec);
    }

    /** Bind the calling (worker) thread to a scenario name, for multi-thread scenarios. */
    public void bindThread(String scenario) {
        threadScenario.set(scenario);
    }

    public void unbindThread() {
        threadScenario.remove();
    }

    public void injectFailures(long count) {
        injectFailures.set(count);
    }

    private Map<String, Object> base(long n, String kind) {
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("seq", n);
        rec.put("timestamp", OffsetDateTime.now().toString());
        rec.put("thread", Thread.currentThread().getName());
        rec.put("kind", kind);
        String ts = threadScenario.get();
        rec.put("scenario", ts != null ? ts : currentScenario.get());
        return rec;
    }

    private void write(Map<String, Object> rec) {
        String line = Json.write(rec);
        synchronized (lock) {
            try {
                out.write(line);
                out.newLine();
                out.flush();
            } catch (IOException e) {
                LOG.log(Level.WARNING, "Cannot write JSONL record", e);
            }
        }
    }

    @Override
    public void close() throws IOException {
        synchronized (lock) {
            out.close();
        }
    }
}
