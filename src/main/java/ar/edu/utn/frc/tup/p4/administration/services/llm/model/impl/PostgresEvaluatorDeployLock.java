package ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl;

import ar.edu.utn.frc.tup.p4.administration.services.llm.model.EvaluatorDeployLock;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * {@link EvaluatorDeployLock} over a PostgreSQL transaction-level advisory
 * lock: every replica shares the database, so the lock holds across
 * instances and is released when the transaction ends, even on failure.
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.integration.t07.enabled", havingValue = "true")
public class PostgresEvaluatorDeployLock implements EvaluatorDeployLock {

    /** Fixed advisory lock key of "deploy evaluator model" (Tema 12, T07). */
    static final long DEPLOY_LOCK_KEY = 12_007_001L;

    /** Waits for the lock until the transaction that holds it ends. */
    private static final String LOCK_SQL = "select pg_advisory_xact_lock(?)";

    /** Runs the lock statement. */
    private final JdbcTemplate jdbcTemplate;

    /** Opens the transaction that scopes the lock. */
    private final PlatformTransactionManager transactionManager;

    /**
     * {@inheritDoc}
     */
    @Override
    public <T> T runExclusively(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            jdbcTemplate.queryForList(LOCK_SQL, DEPLOY_LOCK_KEY);
            return action.get();
        });
    }
}
