package com.axolotlpvp.training;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.GZIPOutputStream;

/**
 * Single background writer for all training CSV files.
 *
 * <p>The queue is bounded so a slow disk can never grow the heap. When it is full
 * {@link #offer} returns {@code false} and the caller drops the row.</p>
 */
final class CsvWriterPool {

    private static final int QUEUE_CAPACITY = 8192;
    private static final char SEPARATOR = '\u0001';
    private static final long FLUSH_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(5);

    private record Target(@NotNull Path path, @NotNull String header, boolean gzip) {
    }

    private final ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
    private final Map<Integer, Target> targets = new ConcurrentHashMap<>();
    private final Map<Integer, Writer> writers = new HashMap<>();
    private final AtomicLong dropped = new AtomicLong();

    private final Thread thread;
    private volatile boolean running = true;
    private long lastFlushNanos = System.nanoTime();

    CsvWriterPool(@NotNull String threadName) {
        this.thread = new Thread(this::run, threadName);
        this.thread.setDaemon(true);
    }

    void start() {
        thread.start();
    }

    void register(int fileId, @NotNull Path path, @NotNull String header, boolean gzip) {
        targets.put(fileId, new Target(path, header, gzip));
    }

    /**
     * Enqueues one CSV row. Returns {@code false} if the bounded queue is full.
     */
    boolean offer(int fileId, @NotNull CharSequence row) {
        StringBuilder entry = new StringBuilder(row.length() + 8);
        entry.append(fileId).append(SEPARATOR).append(row);
        return queue.offer(entry.toString());
    }

    long getDroppedCount() {
        return dropped.get();
    }

    int remainingCapacity() {
        return queue.remainingCapacity();
    }

    private void run() {
        while (running || !queue.isEmpty()) {
            String entry;
            try {
                entry = queue.poll(250, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            if (entry != null) {
                writeEntry(entry);
            }
            if (System.nanoTime() - lastFlushNanos >= FLUSH_INTERVAL_NANOS) {
                flushAll();
            }
        }
        flushAll();
        closeAll();
    }

    private void writeEntry(@NotNull String entry) {
        int separator = entry.indexOf(SEPARATOR);
        if (separator <= 0) {
            return;
        }
        int fileId;
        try {
            fileId = Integer.parseInt(entry.substring(0, separator));
        } catch (NumberFormatException e) {
            return;
        }
        Writer writer = writerFor(fileId);
        if (writer == null) {
            return;
        }
        try {
            writer.write(entry, separator + 1, entry.length() - separator - 1);
            writer.write('\n');
        } catch (IOException e) {
            dropped.incrementAndGet();
        }
    }

    @Nullable
    private Writer writerFor(int fileId) {
        Writer existing = writers.get(fileId);
        if (existing != null) {
            return existing;
        }
        Target target = targets.get(fileId);
        if (target == null) {
            return null;
        }
        try {
            Path path = target.path();
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            boolean fresh = !Files.exists(path) || Files.size(path) == 0L;
            OutputStream out = Files.newOutputStream(path,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND);
            if (target.gzip()) {
                out = new GZIPOutputStream(out, 8192);
            }
            Writer writer = new BufferedWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8), 8192);
            if (fresh) {
                writer.write(target.header());
                writer.write('\n');
            }
            writers.put(fileId, writer);
            return writer;
        } catch (IOException e) {
            dropped.incrementAndGet();
            return null;
        }
    }

    private void flushAll() {
        lastFlushNanos = System.nanoTime();
        for (Writer writer : writers.values()) {
            try {
                writer.flush();
            } catch (IOException ignored) {
                // Rows already in the buffer are best-effort; the file remains open.
            }
        }
    }

    private void closeAll() {
        for (Writer writer : writers.values()) {
            try {
                writer.flush();
                writer.close();
            } catch (IOException ignored) {
                // Best effort during shutdown.
            }
        }
        writers.clear();
    }

    /**
     * Drains the queue and closes every file. Must be called once during shutdown.
     */
    void shutdown() {
        running = false;
        try {
            thread.join(10_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        flushAll();
        closeAll();
    }
}
