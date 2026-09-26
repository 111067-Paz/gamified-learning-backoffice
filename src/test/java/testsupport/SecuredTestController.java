package testsupport;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoints used to exercise the real security filter chain
 * (US-03 T5). No production controller with role-based {@code @PreAuthorize}
 * exists yet, so this stands in for one.
 *
 * <p>Deliberately placed outside {@code ar.edu.utn.frc.tup.p4} (the package
 * {@code @SpringBootTest} component-scans by default) so it never leaks
 * into other tests' contexts; it is only ever wired in via
 * {@code @Import(SecuredTestController.class)}.</p>
 */
@RestController
public class SecuredTestController {

    /** Path reachable only by {@code ADMIN}. */
    public static final String ADMIN_ONLY_PATH = "/test/admin-only";

    /** Path reachable by {@code ADMIN} or {@code PROFESOR}. */
    public static final String ADMIN_OR_PROFESOR_PATH = "/test/admin-or-profesor";

    /** Path reachable by a service principal carrying the {@code READ_PARAMS} scope. */
    public static final String SERVICE_SCOPE_PATH = "/test/service-scope";

    @GetMapping(ADMIN_ONLY_PATH)
    @PreAuthorize("hasRole('ADMIN')")
    public String adminOnly() {
        return "ok-admin";
    }

    @GetMapping(ADMIN_OR_PROFESOR_PATH)
    @PreAuthorize("hasAnyRole('ADMIN', 'PROFESOR')")
    public String adminOrProfesor() {
        return "ok-admin-or-profesor";
    }

    @GetMapping(SERVICE_SCOPE_PATH)
    @PreAuthorize("hasAuthority('SCOPE_READ_PARAMS')")
    public String serviceScope() {
        return "ok-service-scope";
    }
}
