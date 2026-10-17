package ar.edu.utn.frc.tup.p4.reporting.services.ingestion;

import ar.edu.utn.frc.tup.p4.reporting.dtos.events.SurveySubmittedPayload;
import ar.edu.utn.frc.tup.p4.reporting.entities.SurveyDimension;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Parses the proposed {@code SURVEY_SUBMITTED} payload into a normalized answer.
 */
@Component
@RequiredArgsConstructor
public class SurveySubmittedParser {

    /** Maximum allowed star rating. */
    public static final int MAX_STARS = 5;

    /** JSON mapper used to convert payload node into DTO. */
    private final ObjectMapper objectMapper;

    /**
     * Reads a survey answer, or empty when the payload cannot be used.
     * @param payload raw payload of the event
     * @return the parsed answer, or empty when incomplete or invalid
     */
    public Optional<SurveyAnswered> parse(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            return Optional.empty();
        }
        SurveySubmittedPayload dto;
        try {
            dto = objectMapper.convertValue(payload, SurveySubmittedPayload.class);
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
        if (dto == null || dto.getCourseId() == null || dto.getCourseId().isBlank()
                || dto.getDimension() == null || dto.getDimension().isBlank()) {
            return Optional.empty();
        }
        SurveyDimension dimension = toDimension(dto.getDimension());
        if (dimension == null) {
            return Optional.empty();
        }

        Integer rawStars = dto.getStars();
        boolean abstention = Boolean.TRUE.equals(dto.getAbstention())
                || rawStars == null || rawStars <= 0;
        int stars = abstention ? 0 : Math.min(rawStars, MAX_STARS);
        return Optional.of(new SurveyAnswered(dto.getCourseId().trim(), dimension, stars, abstention));
    }

    private SurveyDimension toDimension(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        for (SurveyDimension value : SurveyDimension.values()) {
            if (value.name().equalsIgnoreCase(raw.trim())) {
                return value;
            }
        }
        return null;
    }

    /**
     * Normalized answer record.
     *
     * @param courseId course identifier
     * @param dimension survey dimension
     * @param stars clamped stars 1 to 5, or 0 if abstained
     * @param abstention whether the student abstained
     */
    public record SurveyAnswered(String courseId, SurveyDimension dimension, int stars, boolean abstention) { }
}
