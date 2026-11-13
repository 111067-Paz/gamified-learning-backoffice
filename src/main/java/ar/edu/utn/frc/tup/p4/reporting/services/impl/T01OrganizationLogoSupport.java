package ar.edu.utn.frc.tup.p4.reporting.services.impl;

import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenException;
import ar.edu.utn.frc.tup.p4.common.integration.ServiceTokenProvider;
import ar.edu.utn.frc.tup.p4.configs.T01ClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01OrganizationClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.configs.t01.T01UsersClientProperties;
import ar.edu.utn.frc.tup.p4.reporting.dtos.organization.T01OrganizationDto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Locale;
import java.util.UUID;

/** Downloads and converts Tema 01 organization logos into PNG data URLs. */
@Slf4j
@RequiredArgsConstructor
final class T01OrganizationLogoSupport {

    /** Route used when the private payload omits {@code logo_url}. */
    private static final String PUBLIC_ORGANIZATION_PATH = "/public/organizations/{slug}";

    /** Prefix identifying public routes under {@code /api/users}. */
    private static final String PUBLIC_PATH_PREFIX = "/public/";

    /** Prefix identifying inline data URLs. */
    private static final String DATA_IMAGE_PREFIX = "data:image/";

    /** Maximum raw download budget for a logo (512 KB). */
    private static final int MAX_LOGO_BYTES = 512 * 1024;

    /** RestClient configured with {@code /api/users} base path. */
    private final RestClient client;

    /** Service token source for authenticated logo endpoints. */
    private final ServiceTokenProvider tokenProvider;

    /** Client properties carrying T01 scope and paths. */
    private final T01OrganizationClientProperties properties;

    /** Users-service client properties. */
    private final T01UsersClientProperties users;

    /** Gateway properties for origin validation. */
    private final T01ClientProperties gateway;

    // Resolves an organization logo via raw URL, public slug, or data URL.
    String resolveLogoDataUrl(
            final UUID organizationId, final String slug, final String rawLogoUrl) {
        String candidate = rawLogoUrl;
        if (isBlank(candidate) && !isBlank(slug)) {
            candidate = fetchPublicLogoUrl(slug, organizationId);
        }
        if (isBlank(candidate)) {
            return null;
        }
        final String trimmed = candidate.trim();
        if (trimmed.toLowerCase(Locale.ROOT).startsWith(DATA_IMAGE_PREFIX)) {
            return ReportLogoPng.toPngDataUrl(trimmed, organizationId);
        }
        final String relativeUri = T01LogoUriValidator.toValidatedRelativeUri(
                trimmed, users.getBasePath(), gateway, organizationId);
        return relativeUri == null ? null : downloadAndConvert(relativeUri, organizationId);
    }

    private String fetchPublicLogoUrl(final String slug, final UUID organizationId) {
        try {
            final T01OrganizationDto dto = client.get()
                    .uri(PUBLIC_ORGANIZATION_PATH, slug)
                    .retrieve()
                    .body(T01OrganizationDto.class);
            return dto == null || isBlank(dto.getLogoUrl()) ? null : dto.getLogoUrl().trim();
        } catch (RestClientException unavailable) {
            log.warn("T01 public org lookup failed for {} ({}): {}",
                    organizationId, slug, unavailable.getMessage());
            return null;
        }
    }

    private String downloadAndConvert(final String relativeUri, final UUID organizationId) {
        try {
            final ResponseEntity<byte[]> response = fetchBytes(relativeUri, organizationId);
            final byte[] body = response == null ? null : response.getBody();
            if (body == null || body.length == 0 || body.length > MAX_LOGO_BYTES) {
                return null;
            }
            final MediaType mediaType = response.getHeaders().getContentType();
            final String contentType = mediaType != null
                    ? mediaType.getType() + "/" + mediaType.getSubtype() : null;
            return ReportLogoPng.bytesToPngDataUrl(body, contentType, organizationId);
        } catch (RestClientException | ServiceTokenException unavailable) {
            log.warn("T01 logo download failed for org {}: {}",
                    organizationId, unavailable.getMessage());
            return null;
        }
    }

    private ResponseEntity<byte[]> fetchBytes(
            final String relativeUri, final UUID organizationId) {
        if (relativeUri.startsWith(PUBLIC_PATH_PREFIX)) {
            return client.get().uri(relativeUri).retrieve().toEntity(byte[].class);
        }
        final String token = tokenProvider.tokenForOrganization(
                users.getAudience(), properties.getScope(), organizationId);
        return client.get()
                .uri(relativeUri)
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .toEntity(byte[].class);
    }

    private static boolean isBlank(final String value) {
        return value == null || value.isBlank();
    }
}
