package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link PostgresEvaluatorDeployLock}: the advisory lock is
 * taken inside the transaction before the action runs, and the transaction
 * ends, releasing the lock, whether the action succeeds or fails.
 */
@Tag("unit")
@ExtendWith(MockitoExtension.class)
class PostgresEvaluatorDeployLockTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private PlatformTransactionManager transactionManager;

    @InjectMocks
    private PostgresEvaluatorDeployLock lock;

    @Test
    @DisplayName("The advisory lock is taken before the action and the transaction commits after it")
    void runExclusively_actionSucceeds_locksRunsAndCommits() {
        // GIVEN
        TransactionStatus status = new SimpleTransactionStatus();
        when(transactionManager.getTransaction(any())).thenReturn(status);
        List<String> steps = new ArrayList<>();
        when(jdbcTemplate.queryForList("select pg_advisory_xact_lock(?)",
                PostgresEvaluatorDeployLock.DEPLOY_LOCK_KEY)).thenAnswer(invocation -> {
                    steps.add("lock");
                    return List.of();
                });

        // WHEN
        String result = lock.runExclusively(() -> {
            steps.add("action");
            return "deployed";
        });

        // THEN
        assertEquals("deployed", result);
        assertEquals(List.of("lock", "action"), steps);
        InOrder order = inOrder(transactionManager, jdbcTemplate);
        order.verify(transactionManager).getTransaction(any());
        order.verify(jdbcTemplate).queryForList("select pg_advisory_xact_lock(?)",
                PostgresEvaluatorDeployLock.DEPLOY_LOCK_KEY);
        order.verify(transactionManager).commit(status);
    }

    @Test
    @DisplayName("A failing action rolls the transaction back, which releases the lock")
    void runExclusively_actionFails_rollsBackAndRethrows() {
        // GIVEN
        TransactionStatus status = new SimpleTransactionStatus();
        when(transactionManager.getTransaction(any())).thenReturn(status);
        IllegalStateException failure = new IllegalStateException("T07 rejected the deploy");

        // WHEN
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> lock.runExclusively(() -> {
                    throw failure;
                }));

        // THEN
        assertEquals(failure, thrown);
        verify(transactionManager).rollback(eq(status));
    }
}
