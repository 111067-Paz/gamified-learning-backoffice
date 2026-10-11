package ar.edu.utn.frc.tup.p4.reporting.services.dynamic.engine;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

// The engine publishes camelCase since 2026-10-04 (userId, courseId,
// challengeId, result.status, result.resolutionTime). Stored events keep the
// older names, so each list below reads the current name first.
/**
 * Reads a stored T03 challenge event into an {@link AttemptFact}, in the
 * contract format or a legacy one. It never throws: unreadable values become
 * null and an event without course or student is skipped. Every place the
 * parser looks at is one of the JSON pointers below.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttemptFactParser {

    /** Event type of an attempt closed with a verdict. */
    public static final String CHALLENGE_COMPLETED = "CHALLENGE_COMPLETED";

    /** Event type of an attempt closed without a verdict. */
    public static final String CHALLENGE_ABORTED = "CHALLENGE_ABORTED";

    /** Event types that close an attempt: the only ones the engine reads. */
    public static final List<String> EVENT_TYPES = List.of(CHALLENGE_COMPLETED, CHALLENGE_ABORTED);

    /** Course id: contract name, then the one used until 2026-10-04. */
    private static final List<String> COURSE_PATHS = List.of("/course_id", "/courseId", "/id_course");

    /** Student id: contract name, then legacy names. */
    private static final List<String> STUDENT_PATHS = List.of("/student_id", "/userId", "/id_user", "/studentId");

    /** Challenge id: contract name, then legacy names. */
    private static final List<String> CHALLENGE_PATHS =
            List.of("/challengeId", "/challenge_id", "/id_challenge", "/desafioId");

    /** Challenge type (NORMAL, LIVES or LLM): contract name, then the legacy one. */
    private static final List<String> CHALLENGE_TYPE_PATHS = List.of("/challengeType", "/challenge_type");

    /** Flag of the last allowed attempt: contract name, then the legacy one. */
    private static final List<String> LAST_ATTEMPT_PATHS = List.of("/result/lastAttempt", "/result/last_attempt");

    /** Text spelling of true, compared ignoring case. */
    private static final String TRUE_TEXT = "true";

    /** Text spelling of false, compared ignoring case. */
    private static final String FALSE_TEXT = "false";

    /** Number of the attempt for its challenge, read when lastAttempt is missing. */
    private static final List<String> ATTEMPT_NUMBER_PATHS =
            List.of("/result/attemptNumber", "/result/attempt_number");

    /** Attempts the challenge allows, read when lastAttempt is missing. */
    private static final List<String> MAX_ATTEMPTS_PATHS = List.of("/result/maxAttempts", "/result/max_attempts");

    /** Status: contract name, legacy name, then result as a plain text. */
    private static final List<String> STATUS_PATHS = List.of("/result/status", "/resultado", "/result");

    /** Resolution time in seconds: contract name, then legacy names. */
    private static final List<String> RESOLUTION_PATHS = List.of("/result/resolutionTime",
            "/result/resolution_time", "/resolution_time", "/resolutionTimeSeconds", "/tiempoResolucionSegundos");

    /** XP awarded: resources is a sibling of result; then legacy names. */
    private static final List<String> XP_PATHS = List.of("/resources/xp", "/xpEarned", "/xpGanada");

    /** Statuses that count as a pass, contract value first. */
    private static final Set<String> APPROVED_STATUSES = Set.of("APPROVED", "APROBADO");

    /** Statuses that count as a failure; T03 spells it DISAPPROVE. */
    private static final Set<String> DISAPPROVED_STATUSES =
            Set.of("DISAPPROVE", "DISAPPROVED", "DESAPROBADO", "REPROBADO");

    /** JSON mapper used to read the stored payload. */
    private final ObjectMapper objectMapper;

    /**
     * Normalizes a stored T03 event, dated with its envelope timestamp.
     * @param eventId id of the event, only used to report a skipped one
     * @param eventType type of the event, one of {@link #EVENT_TYPES}
     * @param occurredAt timestamp of the envelope, what periods compare to
     * @param payload payload of the event, as JSON text
     * @return the fact, or empty when the event cannot be attributed
     */
    public Optional<AttemptFact> parse(String eventId, String eventType, Instant occurredAt, String payload) {
        if (occurredAt == null || eventType == null || !EVENT_TYPES.contains(eventType)) {
            return Optional.empty();
        }
        JsonNode root = read(payload);
        String courseId = first(root, COURSE_PATHS, AttemptFactParser::text);
        String studentId = first(root, STUDENT_PATHS, AttemptFactParser::text);
        if (courseId == null || studentId == null) {
            log.warn("Skipping {} eventId={}: no readable course or student", eventType, eventId);
            return Optional.empty();
        }
        return Optional.of(AttemptFact.builder()
                .courseId(courseId)
                .studentId(studentId)
                .challengeId(first(root, CHALLENGE_PATHS, AttemptFactParser::text))
                .challengeType(upperCase(first(root, CHALLENGE_TYPE_PATHS, AttemptFactParser::text)))
                .occurredAt(occurredAt)
                .verdict(verdictOf(eventType, first(root, STATUS_PATHS, AttemptFactParser::text)))
                .lastAttempt(lastAttemptOf(root))
                .resolutionSeconds(first(root, RESOLUTION_PATHS, AttemptFactParser::number))
                .xp(first(root, XP_PATHS, AttemptFactParser::number))
                .build());
    }

    // Anything unreadable becomes a missing node. A payload stored as a JSON
    // string (encoded twice) is parsed once more before giving up.
    private JsonNode read(String payload) {
        if (payload == null) {
            return MissingNode.getInstance();
        }
        try {
            JsonNode root = objectMapper.readTree(payload);
            return root.isTextual() ? objectMapper.readTree(root.asText()) : root;
        } catch (JsonProcessingException e) {
            return MissingNode.getInstance();
        }
    }

    // First candidate pointer that holds a usable value, or null.
    private static <T> T first(JsonNode root, List<String> paths, Function<JsonNode, T> reader) {
        for (String path : paths) {
            T value = reader.apply(root.at(path));
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    // Trimmed text of a scalar; null when missing, blank or not a scalar.
    private static String text(JsonNode node) {
        if (!node.isValueNode() || node.isNull()) {
            return null;
        }
        String text = node.asText().strip();
        return text.isEmpty() ? null : text;
    }

    // A JSON number or a text holding one; null when negative, not a number
    // or too large to be one (1e999 is read as infinity).
    private static BigDecimal number(JsonNode node) {
        if (!node.isNumber() && !node.isTextual()) {
            return null;
        }
        try {
            BigDecimal value = node.isNumber() ? node.decimalValue() : new BigDecimal(node.asText().strip());
            return value.signum() < 0 ? null : value;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // A JSON boolean or a text spelling one; null otherwise.
    private static Boolean bool(JsonNode node) {
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        String text = text(node);
        if (TRUE_TEXT.equalsIgnoreCase(text)) {
            return Boolean.TRUE;
        }
        return FALSE_TEXT.equalsIgnoreCase(text) ? Boolean.FALSE : null;
    }

    private static String upperCase(String text) {
        return text == null ? null : text.toUpperCase(Locale.ROOT);
    }

    // The flag decides when the engine sends it. Without it, the attempt is
    // the last one when its number reaches the allowed ones; with neither,
    // the challenge is still open.
    private static boolean lastAttemptOf(JsonNode root) {
        Boolean flag = first(root, LAST_ATTEMPT_PATHS, AttemptFactParser::bool);
        if (flag != null) {
            return flag;
        }
        BigDecimal attemptNumber = first(root, ATTEMPT_NUMBER_PATHS, AttemptFactParser::number);
        BigDecimal maxAttempts = first(root, MAX_ATTEMPTS_PATHS, AttemptFactParser::number);
        return attemptNumber != null && maxAttempts != null && maxAttempts.signum() > 0
                && attemptNumber.compareTo(maxAttempts) >= 0;
    }

    // An aborted attempt or an unknown status is activity without verdict.
    private static AttemptFact.Verdict verdictOf(String eventType, String status) {
        if (CHALLENGE_ABORTED.equals(eventType) || status == null) {
            return AttemptFact.Verdict.NONE;
        }
        String normalized = status.toUpperCase(Locale.ROOT);
        if (APPROVED_STATUSES.contains(normalized)) {
            return AttemptFact.Verdict.APPROVED;
        }
        if (DISAPPROVED_STATUSES.contains(normalized)) {
            return AttemptFact.Verdict.DISAPPROVED;
        }
        return AttemptFact.Verdict.NONE;
    }
}
