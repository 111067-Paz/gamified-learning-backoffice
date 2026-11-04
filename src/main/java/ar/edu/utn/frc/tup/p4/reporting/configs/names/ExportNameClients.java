package ar.edu.utn.frc.tup.p4.reporting.configs.names;

import org.springframework.web.client.RestClient;

/**
 * The two HTTP clients the export names adapter uses, each with the service
 * token of its own audience and scope.
 *
 * @param users client of users-service, for the batch name lookup
 * @param courses client of course-service, for the read of a cohort
 */
public record ExportNameClients(RestClient users, RestClient courses) {
}
