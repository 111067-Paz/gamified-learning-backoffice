package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link PostgresEvaluatorDeployLock} on a real PostgreSQL: two locks over
 * separate connections, as two replicas would hold them, never run their
 * actions at the same time, and a failed action releases the lock.
 */
@Tag("integration")
@Testcontainers(disabledWithoutDocker = true)
class PostgresEvaluatorDeployLockIntegrationTest {

    /** Real PostgreSQL, same image as the project compose. */
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    /** How long the second deploy is given to (wrongly) enter while the first holds the lock. */
    private static final long BLOCKED_WINDOW_MS = 500;

    private PostgresEvaluatorDeployLock replicaA;
    private PostgresEvaluatorDeployLock replicaB;

    @BeforeEach
    void setUp() {
        replicaA = newLock();
        replicaB = newLock();
    }

    @Test
    @DisplayName("A second replica waits until the first one ends its deploy")
    void runExclusively_twoReplicas_actionsDoNotOverlap() throws Exception {
        // GIVEN replica A is inside its deploy
        CountDownLatch aEntered = new CountDownLatch(1);
        CountDownLatch releaseA = new CountDownLatch(1);
        AtomicBoolean bEntered = new AtomicBoolean(false);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        Future<String> first = pool.submit(() -> replicaA.runExclusively(() -> {
            aEntered.countDown();
            awaitQuietly(releaseA);
            return "A";
        }));
        assertTrue(aEntered.await(10, TimeUnit.SECONDS));

        // WHEN replica B starts its deploy meanwhile
        Future<String> second = pool.submit(() -> replicaB.runExclusively(() -> {
            bEntered.set(true);
            return "B";
        }));
        Thread.sleep(BLOCKED_WINDOW_MS);
        boolean enteredWhileHeld = bEntered.get();
        releaseA.countDown();

        // THEN B entered only after A ended
        assertFalse(enteredWhileHeld);
        assertEquals("A", first.get(10, TimeUnit.SECONDS));
        assertEquals("B", second.get(10, TimeUnit.SECONDS));
        pool.shutdownNow();
    }

    @Test
    @DisplayName("A failed deploy releases the lock for the next one")
    void runExclusively_actionFails_lockIsReleased() throws Exception {
        // GIVEN replica A fails inside its deploy
        assertThrows(IllegalStateException.class, () -> replicaA.runExclusively(() -> {
            throw new IllegalStateException("T07 rejected the deploy");
        }));
        ExecutorService pool = Executors.newSingleThreadExecutor();

        // WHEN replica B deploys
        Future<String> next = pool.submit(() -> replicaB.runExclusively(() -> "B"));

        // THEN it is not blocked
        assertEquals("B", next.get(5, TimeUnit.SECONDS));
        pool.shutdownNow();
    }

    private static PostgresEvaluatorDeployLock newLock() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(POSTGRES.getJdbcUrl(),
                POSTGRES.getUsername(), POSTGRES.getPassword());
        return new PostgresEvaluatorDeployLock(new JdbcTemplate(dataSource),
                new DataSourceTransactionManager(dataSource));
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
