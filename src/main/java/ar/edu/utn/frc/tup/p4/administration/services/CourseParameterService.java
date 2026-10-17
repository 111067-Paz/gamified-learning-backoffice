package ar.edu.utn.frc.tup.p4.administration.services;

import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ParameterResponseDto;
import ar.edu.utn.frc.tup.p4.administration.dtos.parameters.ValidationResult;
import ar.edu.utn.frc.tup.p4.administration.exceptions.ParameterNotFoundException;

import java.util.List;

/**
 * Read and validation use cases of the course parameters (COURSE) that Courses (T02) consumes (S3-05).
 * System parameters (SYSTEM) are never exposed here.
 */
public interface CourseParameterService {

    /**
     * Lists every course parameter with its current global value.
     *
     * @return course parameters, never containing SYSTEM ones
     */
    List<ParameterResponseDto> getCourseDefaults();

    /**
     * Gets one course parameter with its current global value.
     *
     * @param paramKey parameter identifier
     * @return the course parameter
     * @throws ParameterNotFoundException if the key does not exist or is a SYSTEM parameter
     */
    ParameterResponseDto getCourseDefault(String paramKey);

    /**
     * Validates a candidate override value without persisting anything.
     *
     * @param paramKey parameter identifier
     * @param value candidate value
     * @return validation outcome carrying the current global version
     * @throws ParameterNotFoundException if the key does not exist or is a SYSTEM parameter
     */
    ValidationResult validateCourseOverride(String paramKey, Object value);
}
