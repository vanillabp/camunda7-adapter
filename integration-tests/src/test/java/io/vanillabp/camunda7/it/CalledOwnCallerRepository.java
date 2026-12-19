package io.vanillabp.camunda7.it;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CalledOwnCallerRepository extends JpaRepository<CalledOwnCallerAggregate, Long> {

}
