package io.vanillabp.camunda7.it;

import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * The aggregates of the loop whose tasks call other systems.
 */
@Repository
@Profile("repeated-calls")
public interface RepeatedCallsRepository extends JpaRepository<RepeatedCallsAggregate, Long> {
}
