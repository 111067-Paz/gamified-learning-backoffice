package ar.edu.utn.frc.tup.p4.administration.dtos.catalog;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Kafka envelope declaring an owner's parameter catalog. */
@Getter
@Setter
@NoArgsConstructor
public class ParameterCatalogEventDto {
    /** Stores or describes @JsonProperty("event_id"). */
    @JsonProperty("event_id")
    @JsonAlias("eventId")
    private String eventId;
    /** Stores or describes @JsonProperty("event_type"). */
    @JsonProperty("event_type")
    @JsonAlias("eventType")
    private String eventType;
    /** Stores or describes @JsonProperty("event_version"). */
    @JsonProperty("event_version")
    @JsonAlias("eventVersion")
    private Integer eventVersion;
    /** Stores or describes producer. */
    private String producer;
    /** Stores or describes payload. */
    private Payload payload;

    /** Catalog metadata and parameter declarations. */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Payload {
    /** Stores or describes @JsonProperty("owner_microservice"). */
        @JsonProperty("owner_microservice")
        @JsonAlias("ownerMicroservice")
        private String ownerMicroservice;
    /** Stores or describes @JsonProperty("catalog_version"). */
        @JsonProperty("catalog_version")
        @JsonAlias("catalogVersion")
        private Long catalogVersion;
    /** Stores or describes parameters. */
        private List<Entry> parameters;
    }

    /** One parameter entry included in a catalog declaration. */
    @Getter
    @Setter
    @NoArgsConstructor
    public static class Entry {
    /** Stores or describes @JsonProperty("param_key"). */
        @JsonProperty("param_key")
        @JsonAlias("paramKey")
        private String paramKey;
    /** Stores or describes name. */
        private String name;
    /** Stores or describes description. */
        private String description;
    /** Stores or describes @JsonProperty("parameter_type"). */
        @JsonProperty("parameter_type")
        @JsonAlias("parameterType")
        private String parameterType;
    /** Stores or describes @JsonProperty("value_type"). */
        @JsonProperty("value_type")
        @JsonAlias("valueType")
        private String valueType;
    /** Stores or describes @JsonProperty("default_value"). */
        @JsonProperty("default_value")
        @JsonAlias("defaultValue")
        private Object defaultValue;
    /** Stores or describes @JsonProperty("validation_rules"). */
        @JsonProperty("validation_rules")
        @JsonAlias("validationRules")
        private Object validationRules;
    /** Stores or describes readiness. */
        private String readiness;
    }
}
