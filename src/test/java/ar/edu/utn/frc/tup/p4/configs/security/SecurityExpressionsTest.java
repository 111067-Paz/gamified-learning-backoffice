package ar.edu.utn.frc.tup.p4.configs.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.Expression;
import org.springframework.security.access.expression.ExpressionUtils;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.util.SimpleMethodInvocation;

import java.lang.reflect.Method;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Evaluates the shared {@code @PreAuthorize} expressions with the real Spring Security SpEL
 * engine, using the authorities that the Gateway authentication filter produces
 * (ROLE_ADMIN, ROLE_PROFESOR, ROLE_ALUMNO, ROLE_MS plus SCOPE_READ_PARAMS).
 */
@DisplayName("Unit tests for the shared SecurityExpressions")
class SecurityExpressionsTest {

    /** Same expression handler that method security uses at runtime. */
    private final DefaultMethodSecurityExpressionHandler expressionHandler =
            new DefaultMethodSecurityExpressionHandler();

    /**
     * Authorization matrix: expression, granted authorities and expected decision.
     *
     * @return the cases of the matrix
     */
    static Stream<Arguments> authorizationMatrix() {
        return Stream.of(
                Arguments.of(SecurityExpressions.ADMIN, new String[] {"ROLE_ADMIN"}, true),
                Arguments.of(SecurityExpressions.ADMIN, new String[] {"ROLE_PROFESOR"}, false),
                Arguments.of(SecurityExpressions.ADMIN, new String[] {"ROLE_MS", "SCOPE_READ_PARAMS"}, false),
                Arguments.of(SecurityExpressions.ADMIN_OR_PROFESOR, new String[] {"ROLE_ADMIN"}, true),
                Arguments.of(SecurityExpressions.ADMIN_OR_PROFESOR, new String[] {"ROLE_PROFESOR"}, true),
                Arguments.of(SecurityExpressions.ADMIN_OR_PROFESOR, new String[] {"ROLE_ALUMNO"}, false),
                Arguments.of(SecurityExpressions.PARAMETER_READERS, new String[] {"ROLE_ADMIN"}, true),
                Arguments.of(SecurityExpressions.PARAMETER_READERS, new String[] {"ROLE_PROFESOR"}, true),
                Arguments.of(SecurityExpressions.PARAMETER_READERS, new String[] {"ROLE_MS", "SCOPE_READ_PARAMS"}, true),
                Arguments.of(SecurityExpressions.PARAMETER_READERS, new String[] {"ROLE_MS"}, false),
                Arguments.of(SecurityExpressions.PARAMETER_READERS, new String[] {"ROLE_ALUMNO"}, false),
                Arguments.of(SecurityExpressions.LLM_CONFIG_READERS, new String[] {"ROLE_ADMIN"}, true),
                Arguments.of(SecurityExpressions.LLM_CONFIG_READERS, new String[] {"ROLE_MS", "SCOPE_READ_PARAMS"}, true),
                Arguments.of(SecurityExpressions.LLM_CONFIG_READERS, new String[] {"ROLE_PROFESOR"}, false),
                Arguments.of(SecurityExpressions.LLM_CONFIG_READERS, new String[] {"ROLE_MS"}, false));
    }

    @ParameterizedTest(name = "{0} with {1} -> {2}")
    @MethodSource("authorizationMatrix")
    @DisplayName("Each expression grants exactly the roles and scopes of the plan matrix")
    void evaluate_withGatewayAuthorities_matchesAuthorizationMatrix(
            String expressionText, String[] authorities, boolean expected) throws NoSuchMethodException {
        // GIVEN
        Authentication authentication = UsernamePasswordAuthenticationToken.authenticated(
                "caller", null, AuthorityUtils.createAuthorityList(authorities));
        Method anyMethod = Object.class.getMethod("toString");
        EvaluationContext context = expressionHandler.createEvaluationContext(
                () -> authentication, new SimpleMethodInvocation(new Object(), anyMethod));
        Expression expression = expressionHandler.getExpressionParser().parseExpression(expressionText);

        // WHEN
        boolean granted = ExpressionUtils.evaluateAsBoolean(expression, context);

        // THEN
        assertEquals(expected, granted);
    }
}
