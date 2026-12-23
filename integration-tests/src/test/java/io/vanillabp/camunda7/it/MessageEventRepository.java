package io.vanillabp.camunda7.it;

import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * The aggregates of the scenario with a message throw event.
 */
@Repository
@Profile("message-event")
public interface MessageEventRepository extends JpaRepository<MessageEventAggregate, Long> {
}
