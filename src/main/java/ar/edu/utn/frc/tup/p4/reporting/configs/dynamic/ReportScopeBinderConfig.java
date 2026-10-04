package ar.edu.utn.frc.tup.p4.reporting.configs.dynamic;

import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.NoOpReportScopeBinder;
import ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine.ReportScopeBinder;
import lombok.NoArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring configuration of the scope binder of the dynamic report engine
 * (US-15): registers the no-op fallback when no real binder exists.
 */
@Configuration
@NoArgsConstructor
public class ReportScopeBinderConfig {

    /**
     * Declares the fallback binder if the context has no other candidate.
     *
     * @return the binder that leaves the scope to the explicit filters
     */
    @Bean
    @ConditionalOnMissingBean(ReportScopeBinder.class)
    public ReportScopeBinder noOpReportScopeBinder() {
        return new NoOpReportScopeBinder();
    }
}
