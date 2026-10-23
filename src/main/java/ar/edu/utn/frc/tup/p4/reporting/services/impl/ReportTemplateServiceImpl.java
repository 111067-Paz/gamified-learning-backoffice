package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportConfigDto;
import ar.edu.utn.frc.tup.p4.reporting.dtos.dynamic.ReportTemplateDto;
import ar.edu.utn.frc.tup.p4.reporting.entities.ReportTemplate;
import ar.edu.utn.frc.tup.p4.reporting.mappers.ReportTemplateMapper;
import ar.edu.utn.frc.tup.p4.reporting.repositories.ReportTemplateRepository;
import ar.edu.utn.frc.tup.p4.reporting.services.ReportTemplateService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

// Deliberately not @Transactional: the course is authorized in the read-only
// transaction of the guard, before the write, and each repository call has
// its own. A template is configuration owned by one user, so changing it
// needs no wider unit of work. Whose template it is, is decided by the
// owner filter of every query: a template of someone else is not found.
/**
 * Implementation of {@link ReportTemplateService}: private templates, bound
 * to their owner, with the course authorized before it is stored.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class ReportTemplateServiceImpl implements ReportTemplateService {

    /** Saved templates. */
    private final ReportTemplateRepository reportTemplateRepository;

    /** Checks that the caller may use the course of a template. */
    private final ReportTemplateCourseGuard courseGuard;

    /** Maps the entity to its DTO and back. */
    private final ReportTemplateMapper reportTemplateMapper;

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ReportTemplateDto> list(String ownerId) {
        requireOwner(ownerId);
        return reportTemplateRepository.findByOwnerIdOrderByFavoriteDescNameAscIdAsc(ownerId).stream()
                .map(template -> readable(template))
                .flatMap(Optional::stream)
                .toList();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ReportTemplateDto create(String ownerId, ReportTemplateDto request) {
        requireOwner(ownerId);
        ReportTemplateDto template = normalize(request);
        courseGuard.authorize(template.getCourseId());
        ReportTemplate saved = reportTemplateRepository.save(reportTemplateMapper.toEntity(ownerId, template));
        return reportTemplateMapper.toDto(saved);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ReportTemplateDto update(String ownerId, Long id, ReportTemplateDto request) {
        requireOwner(ownerId);
        ReportTemplate existing = findOwned(ownerId, id);
        ReportTemplateDto template = normalize(request);
        courseGuard.authorize(template.getCourseId());
        reportTemplateMapper.apply(existing, template);
        return reportTemplateMapper.toDto(reportTemplateRepository.save(existing));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(String ownerId, Long id) {
        requireOwner(ownerId);
        reportTemplateRepository.delete(findOwned(ownerId, id));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ReportTemplateDto updateFavorite(String ownerId, Long id, boolean favorite) {
        requireOwner(ownerId);
        ReportTemplate existing = findOwned(ownerId, id);
        existing.setFavorite(favorite);
        return reportTemplateMapper.toDto(reportTemplateRepository.save(existing));
    }

    // A template that cannot be read, e.g. it names a metric that left the
    // allow-list, must not fail the whole list: it is left out and logged.
    // The mapper stays strict, so nothing ever runs a stale definition.
    /**
     * Maps a template for the list.
     *
     * @param template the saved template
     * @return its DTO, or nothing when its stored definition cannot be read
     */
    private Optional<ReportTemplateDto> readable(ReportTemplate template) {
        try {
            return Optional.of(reportTemplateMapper.toDto(template));
        } catch (IllegalStateException e) {
            log.warn("Template {} is left out of the list: {}", template.getId(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Requires an owner: a template is always someone's.
     *
     * @param ownerId the caller
     */
    private static void requireOwner(String ownerId) {
        if (ownerId == null || ownerId.isBlank()) {
            throw new IllegalArgumentException("The owner of the template must not be blank");
        }
    }

    /**
     * Finds a template of the owner. It answers 404 both when it does not
     * exist and when it is someone else's, so it never says which.
     *
     * @param ownerId the caller
     * @param id template identifier
     * @return the template
     */
    private ReportTemplate findOwned(String ownerId, Long id) {
        return reportTemplateRepository.findByIdAndOwnerId(id, ownerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Template not found"));
    }

    // The course lives in the template and in its configuration; both must
    // name the same one, and the stored copies end up equal. The platform is
    // null, never an empty text. Throws IllegalArgumentException when the
    // request, the name or the configuration is missing, a course is blank,
    // or the two courses differ.
    /**
     * Cleans the request: trims the name and reconciles the course.
     *
     * @param request the template as received
     * @return the template ready to authorize and store
     */
    private static ReportTemplateDto normalize(ReportTemplateDto request) {
        if (request == null) {
            throw new IllegalArgumentException("The template is required");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("The template name must not be blank");
        }
        ReportConfigDto config = request.getConfig();
        if (config == null) {
            throw new IllegalArgumentException("The template configuration is required");
        }
        String templateCourse = cleanCourse(request.getCourseId());
        String configCourse = cleanCourse(config.getCourseId());
        if (templateCourse != null && configCourse != null && !templateCourse.equals(configCourse)) {
            throw new IllegalArgumentException("The template and its configuration name different courses");
        }
        String course = templateCourse != null ? templateCourse : configCourse;
        ReportConfigDto copy = ReportConfigDto.builder()
                .courseId(course)
                .metrics(orEmpty(config.getMetrics()))
                .groupBy(orEmpty(config.getGroupBy()))
                .riskLevels(orEmpty(config.getRiskLevels()))
                .from(config.getFrom())
                .to(config.getTo())
                .build();
        return ReportTemplateDto.builder()
                .name(request.getName().trim())
                .courseId(course)
                .config(copy)
                .favorite(request.isFavorite())
                .build();
    }

    /**
     * Trims a course identifier. Null stays null (the platform).
     *
     * @param courseId the course as received
     * @return the course, or null for the platform
     */
    private static String cleanCourse(String courseId) {
        if (courseId == null) {
            return null;
        }
        if (courseId.isBlank()) {
            throw new IllegalArgumentException("The course must not be blank: use null for the platform");
        }
        return courseId.trim();
    }

    /**
     * Turns a missing list into an empty one.
     *
     * @param values the list as received
     * @param <T> the type of its elements
     * @return the same list, or an empty one
     */
    private static <T> List<T> orEmpty(List<T> values) {
        return values == null ? List.of() : values;
    }
}
