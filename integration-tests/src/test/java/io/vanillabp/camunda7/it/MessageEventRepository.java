package io.vanillabp.camunda7.it;

import org.springframework.context.annotation.Profile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * The aggregates of the scenarios with events which throw a message.
 */
@Repository
@Profile({
    "message-event", "message-event-bean"
})
public interface MessageEventRepository extends JpaRepository<MessageEventAggregate, Long> {
}
