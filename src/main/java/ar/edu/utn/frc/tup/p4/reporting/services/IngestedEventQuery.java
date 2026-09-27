package ar.edu.utn.frc.tup.p4.reporting.services;

import ar.edu.utn.frc.tup.p4.reporting.dtos.ingestion.IngestedEventDto;

import java.util.List;

/**
 * Latest events accepted from other teams (S7, HU08).
 */
public interface IngestedEventQuery {

    /**
     * Latest accepted events, newest first.
     *
     * @param sourceTeam team to filter by; null or blank returns every team
     * @param limit maximum number of events, between 1 and 200
     * @return the events, empty when none matches
     * @throws IllegalArgumentException when the limit is out of range
     */
    List<IngestedEventDto> findLatestEvents(String sourceTeam, int limit);
}
