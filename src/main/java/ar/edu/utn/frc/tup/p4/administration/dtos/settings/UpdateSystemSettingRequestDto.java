package ar.edu.utn.frc.tup.p4.administration.dtos.settings;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Body of a system setting update (HU19): the new value only.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Schema(description = "New value of a system setting.")
public class UpdateSystemSettingRequestDto {

    /** New value; its shape depends on the key and is checked by SystemSettingRules. */
    @NotNull(message = "Value is mandatory")
    @Schema(description = "Text for SYS-01..04; object with min_days, default_days and max_days for SYS-05",
            example = "yyyy-MM-dd")
    private Object value;
}
