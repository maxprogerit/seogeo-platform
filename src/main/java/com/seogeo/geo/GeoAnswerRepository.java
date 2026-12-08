package com.seogeo.geo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GeoAnswerRepository extends JpaRepository<GeoAnswer, UUID> {

    List<GeoAnswer> findAllByRunIdOrderByPromptTextAscEngineAscSampleNoAsc(UUID runId);

    List<GeoAnswer> findAllByRunIdAndTenantIdOrderByPromptTextAscEngineAscSampleNoAsc(UUID runId, UUID tenantId);
}
