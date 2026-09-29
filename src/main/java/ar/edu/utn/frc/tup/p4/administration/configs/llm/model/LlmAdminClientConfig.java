package ar.edu.utn.frc.tup.p4.administration.configs.llm.model;

import ar.edu.utn.frc.tup.p4.administration.services.llm.model.LlmAdminClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.model.impl.DefaultLlmAdminClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring configuration of the LLM admin outbound client.
 * Registers a default stub that backs off when an M2M client to T07 is provided.
 */
@Configuration
public class LlmAdminClientConfig {

    /**
     * Declares the default {@link LlmAdminClient} bean if no other candidate exists.
     *
     * @return the fallback implementation.
     */
    @Bean
    @ConditionalOnMissingBean(LlmAdminClient.class)
    public LlmAdminClient llmAdminClient() {
        return new DefaultLlmAdminClient();
    }
}
