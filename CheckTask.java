package mars.venus.live;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingWorker;

/** Owns the lifetime of a single check, including blocked pipes and slow inputs. */
abstract class CheckTask extends SwingWorker<List<Diagnostic>, Void> {
    private static final ScheduledThreadPoolExecutor WATCHDOG = new ScheduledThreadPoolExecutor(1, r -> {
        Thread thread = new Thread(r, "MARS live check timeout");
        thread.setDaemon(true);
        return thread;
    });
    static {
        WATCHDOG.setRemoveOnCancelPolicy(true);
    }

    private final ProcessBuilder command;
    private final String source;
    private volatile Process child;
    private volatile boolean timedOut;

    CheckTask(ProcessBuilder command, String source) {
        this.command = command;
        this.source = source;
    }

    void stopCheck() {
        cancel(true);
        Process running = child;
        if (running != null) running.destroyForcibly();
    }

    @Override protected List<Diagnostic> doInBackground() throws Exception {
        Process running = command.start();
        child = running;
        ScheduledFuture<?> timeout = WATCHDOG.schedule(() -> {
            if (running.isAlive()) {
                timedOut = true;
                running.destroyForcibly();
            }
        }, 15, TimeUnit.SECONDS);
        try {
            // Cancellation may have arrived while ProcessBuilder.start() was returning.
            if (isCancelled()) throw new CancellationException();
            try (Writer in = new BufferedWriter(new OutputStreamWriter(running.getOutputStream(), StandardCharsets.UTF_8))) {
                in.write(source);
            }
            List<Diagnostic> result = new ArrayList<>();
            try (DataInputStream out = new DataInputStream(new BufferedInputStream(running.getInputStream()))) {
                readHeader(out);
                int count = out.readInt();
                if (count < 0) throw new IOException("Incomplete checker response");
                for (int i = 0; i < count; i++) result.add(Diagnostic.read(out));
            }
            if (running.waitFor() != 0) throw new IOException("The checker stopped before finishing");
            return result;
        } catch (IOException e) {
            if (timedOut) throw new IOException("Assembly check exceeded 15 seconds", e);
            if (e instanceof EOFException) throw new IOException("The checker stopped before sending its results", e);
            throw e;
        } finally {
            timeout.cancel(false);
            if (running.isAlive()) running.destroyForcibly();
            child = null;
        }
    }

    // Some JVMs print startup warnings to stdout before main() can redirect it.
    private static void readHeader(DataInputStream out) throws IOException {
        int window = out.readInt();
        for (int skipped = 0; window != LiveAssembler.RESPONSE_MAGIC; skipped++) {
            if (skipped >= 65536) throw new IOException("Unrecognized checker response");
            window = (window << 8) | out.readUnsignedByte();
        }
    }
}
