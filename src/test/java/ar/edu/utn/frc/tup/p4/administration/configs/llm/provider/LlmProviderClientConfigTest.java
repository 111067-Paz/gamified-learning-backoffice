package ar.edu.utn.frc.tup.p4.administration.configs.llm.provider;

import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.LlmProviderClient;
import ar.edu.utn.frc.tup.p4.administration.services.llm.provider.impl.DefaultLlmProviderClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LlmProviderClientConfigTest {

    @Test
    @DisplayName("llmProviderClient bean declaration produces DefaultLlmProviderClient instance")
    void llmProviderClient_factoryMethod_returnsDefaultInstance() {
        // GIVEN
        LlmProviderClientConfig config = new LlmProviderClientConfig();

        // WHEN
        LlmProviderClient client = config.llmProviderClient();

        // THEN
        assertThat(client).isNotNull();
        assertThat(client).isInstanceOf(DefaultLlmProviderClient.class);
    }
}
