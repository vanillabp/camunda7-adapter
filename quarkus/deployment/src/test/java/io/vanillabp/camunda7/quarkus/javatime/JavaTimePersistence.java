package io.vanillabp.camunda7.quarkus.javatime;

import io.vanillabp.integration.spi.AggregatePersistenceAware;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;

/**
 * JPA persistence of {@link JavaTimeAggregate}.
 */
@ApplicationScoped
public class JavaTimePersistence implements AggregatePersistenceAware<JavaTimeAggregate> {

  @Inject
  EntityManager entityManager;

  @Override
  public Class<JavaTimeAggregate> getAggregateClass() {

    return JavaTimeAggregate.class;

  }

  @Override
  public JavaTimeAggregate save(
      final JavaTimeAggregate aggregate) {

    if (aggregate.getId() == null) {
      entityManager.persist(aggregate);
      entityManager.flush();
      return aggregate;
    }
    return entityManager.merge(aggregate);

  }

  @Override
  public Object getAggregateId(
      final JavaTimeAggregate aggregate) {

    return aggregate.getId();

  }

  @Override
  public JavaTimeAggregate loadById(
      final Object aggregateId) {

    return entityManager.find(JavaTimeAggregate.class, aggregateId);

  }

}
