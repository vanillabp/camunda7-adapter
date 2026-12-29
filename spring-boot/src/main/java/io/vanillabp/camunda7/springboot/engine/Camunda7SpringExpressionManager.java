package io.vanillabp.camunda7.springboot.engine;

import java.util.Map;

import org.camunda.bpm.engine.spring.SpringExpressionManager;
import org.camunda.bpm.impl.juel.jakarta.el.CompositeELResolver;
import org.camunda.bpm.impl.juel.jakarta.el.ELResolver;
import org.springframework.context.ApplicationContext;

import io.vanillabp.camunda7.wiring.Camunda7TaskELResolver;
import io.vanillabp.camunda7.wiring.Camunda7TaskRegistry;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskInvoker;

/**
 * Camunda's Spring-bean-aware expression manager extended by VanillaBP's
 * {@link Camunda7TaskELResolver}. The engine asks its process variables first and VanillaBP
 * last. A top-level EL name which nothing before answers reaches a wired
 * <code>&#64;WorkflowTask</code> method.
 * <p>
 * The Spring beans are asked in between, but only where the application consented with
 * <code>vanillabp.adapters.&lt;id&gt;.beans-in-expressions</code>. A model which names a bean
 * runs on this engine only, so nobody gets there without saying so. Version 1 always asked the
 * beans, in the same place.
 */
public class Camunda7SpringExpressionManager extends SpringExpressionManager {

  private final Camunda7TaskRegistry taskRegistry;

  private final WorkflowTaskInvoker workflowTaskInvoker;

  private final boolean beansInExpressions;

  /**
   * Adds this adapter's resolver behind the ones of the engine. With the beans in reach, a bean
   * answers a name before a task does, and the start refuses a task definition which a bean
   * would hide (see decision 46 in the repository's {@code DECISIONS.md}). Without them, the
   * name of a bean is refused where nothing else answers it.
   *
   * @param applicationContext The application's context, which holds the beans
   * @param beansInExpressions Whether an expression reaches the beans of the application
   * @param taskRegistry What the resolver built here looks a task up in
   * @param workflowTaskInvoker Where the application's method is called
   */
  public Camunda7SpringExpressionManager(
      final ApplicationContext applicationContext,
      final boolean beansInExpressions,
      final Camunda7TaskRegistry taskRegistry,
      final WorkflowTaskInvoker workflowTaskInvoker) {

    // null means every bean of the context, and a map means the beans in it and no other
    super(applicationContext, beansInExpressions
        ? null
        : Map.of());
    this.beansInExpressions = beansInExpressions;
    this.taskRegistry = taskRegistry;
    this.workflowTaskInvoker = workflowTaskInvoker;

  }

  @Override
  protected ELResolver createElResolver() {

    final var compositeResolver = (CompositeELResolver) super.createElResolver();
    compositeResolver.add(new Camunda7TaskELResolver(
        taskRegistry, workflowTaskInvoker, name -> !beansInExpressions && applicationContext.containsBean(name)));
    return compositeResolver;

  }

}
