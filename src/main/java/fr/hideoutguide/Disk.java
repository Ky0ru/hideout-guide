package fr.hideoutguide;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Écritures lourdes, l'une après l'autre et hors du fil d'affichage : compresser la carte figeait l'image. */
public final class Disk {
    private static final Logger LOG = LoggerFactory.getLogger("hideoutguide");
    private static final ExecutorService QUEUE = Executors.newSingleThreadExecutor(r -> Thread.ofPlatform().daemon().name("hideoutguide-disque").priority(Thread.MIN_PRIORITY).unstarted(r));

    static {
        // En quittant le jeu, la dernière carte finit de s'écrire.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            QUEUE.shutdown();
            try {
                if (!QUEUE.awaitTermination(10, TimeUnit.SECONDS)) LOG.error("Carte non enregistrée en quittant");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
    }

    interface Work {
        void run() throws IOException;
    }

    private Disk() {}

    static void later(Work work) {
        QUEUE.execute(() -> {
            try {
                work.run();
            } catch (IOException | RuntimeException e) {
                LOG.error("Enregistrement impossible", e);
            }
        });
    }

    /** Avant de relire un fichier : attend la fin des écritures en cours. */
    public static void flush() {
        try {
            QUEUE.submit(() -> { }).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IllegalStateException(e);
        }
    }
}
