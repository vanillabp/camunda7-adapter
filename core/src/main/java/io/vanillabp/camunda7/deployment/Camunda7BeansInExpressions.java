package io.vanillabp.camunda7.deployment;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.camunda.bpm.impl.juel.Builder;
import org.camunda.bpm.impl.juel.Builder.Feature;
import org.camunda.bpm.impl.juel.jakarta.el.ELException;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.impl.BpmnModelConstants;
import org.camunda.bpm.model.bpmn.instance.FlowElement;
import org.camunda.bpm.model.bpmn.instance.Process;
import org.camunda.bpm.model.dmn.Dmn;
import org.camunda.bpm.model.xml.instance.DomElement;

import io.vanillabp.camunda7.wiring.Camunda7ExtensionElements;

/**
 * Finds the beans which the expressions of a model name, and says what follows from them.
 * <p>
 * The engine only resolves beans where the application asked for it with
 * <code>vanillabp.adapters.&lt;id&gt;.beans-in-expressions</code>. Without the key, an expression
 * which names a bean fails when a workflow reaches it. So the deployment reads every place where
 * the engine evaluates an expression, and ends there instead.
 * <p>
 * A name is taken for a bean only where nothing else is known to answer it. These answer a name
 * as well, and the engine asks them all without the beans:
 * <ul>
 *   <li>a <code>&#64;WorkflowTask</code> method, where the name is the task definition of the task
 *       or listener the expression belongs to</li>
 *   <li>an attribute of the workflow aggregate which is shared with the engine</li>
 *   <li>a variable the model itself writes, such as an element variable or an output mapping</li>
 *   <li>a name the engine gives a meaning, such as <code>execution</code></li>
 * </ul>
 * Some variables are not known here: one which the application or a script sets by hand, and one
 * which a caller in another workflow module hands over. If such a variable has the name of a bean,
 * the model is refused although it works. The message says what to do then.
 * <p>
 * JUEL itself reads the expressions, so a string literal, a function or the name of a method is
 * never mistaken for a bean.
 */
final class Camunda7BeansInExpressions {

  /** The key as it stands below <code>vanillabp.adapters.&lt;id&gt;</code>. */
  static final String KEY = "beans-in-expressions";

  /**
   * The names the engine answers itself, whatever the model says.
   */
  private static final Set<String> NAMES_OF_THE_ENGINE = Set
      .of(
          "execution", "caseExecution", "task", "externalTask", "authenticatedUserId", "variableContext",
          "loopCounter", "nrOfInstances", "nrOfActiveInstances", "nrOfCompletedInstances", "cellInput");

  /**
   * The attributes in Camunda's namespace which the engine evaluates, at an element of BPMN. The
   * form key is missing on purpose. VanillaBP reads it as the name of the task.
   */
  private static final List<String> ATTRIBUTES_OF_BPMN_ELEMENTS = List
      .of(
          "expression", "delegateExpression", "variableMappingDelegateExpression", "collection", "topic",
          "assignee", "candidateUsers", "candidateGroups", "candidateStarterUsers", "candidateStarterGroups",
          "dueDate", "followUpDate", "priority", "jobPriority", "taskPriority", "decisionRef",
          "decisionRefVersion", "decisionRefVersionTag", "decisionRefTenantId", "caseRef", "caseVersion",
          "caseTenantId", "calledElementVersion", "calledElementVersionTag", "calledElementTenantId", "formRef",
          "formRefVersion", "resource", "errorMessage");

  /** The attributes which the engine evaluates at an extension element of Camunda. */
  private static final List<String> ATTRIBUTES_OF_EXTENSION_ELEMENTS = List
      .of(
          "expression", "delegateExpression", "sourceExpression", "businessKey", "defaultValue", "label", "config",
          "key", "resource");

  /** The elements of BPMN whose text the engine evaluates. */
  private static final Set<String> TEXTS_OF_BPMN = Set
      .of(
          "completionCondition", "loopCardinality", "loopDataInputRef", "timeDuration", "timeDate", "timeCycle",
          "formalExpression");

  /** The extension elements of Camunda whose text the engine evaluates. */
  private static final Set<String> TEXTS_OF_EXTENSION_ELEMENTS = Set
      .of("inputParameter", "outputParameter", "entry", "value", "expression", "failedJobRetryTimeCycle");

  /**
   * The extension elements which hold plain values. A text there looks like an expression to a
   * reader, but the engine never evaluates it.
   */
  private static final Set<String> NEVER_EVALUATED = Set.of("properties", "string");

  /** The attributes which name an element beside the process whose own text is evaluated. */
  private static final List<String> REFERENCES = List.of("messageRef", "signalRef", "errorRef");

  /** The attributes in Camunda's namespace which name a variable the engine writes. */
  private static final List<String> ATTRIBUTES_NAMING_A_VARIABLE = List
      .of(
          "elementVariable", "resultVariable", "resultVariableName", "initiator", "errorCodeVariable",
          "errorMessageVariable", "escalationCodeVariable");

  /** The namespace of Camunda's attributes in a DMN file. A fork's engine reads it as well. */
  private static final String NAMESPACE_IN_DMN = "http://camunda.org/schema/1.0/dmn";

  /** The elements of DMN which hold an expression in a child element <code>text</code>. */
  private static final Set<String> EXPRESSIONS_OF_DMN = Set
      .of("inputExpression", "inputEntry", "outputEntry", "literalExpression");

  /** The parser of the engine, with the features the engine switches on. */
  private static final Builder JUEL = new Builder(Feature.METHOD_INVOCATIONS, Feature.VARARGS);

  private Camunda7BeansInExpressions() {
  }

  /**
   * An expression which names a bean.
   *
   * @param elementId The ID of the element a modeller has to look at
   * @param expression The expression as the model has it
   * @param name The name of the bean
   * @param beanClass The class of the bean
   */
  record NamedBean(
                   String elementId,
                   String expression,
                   String name,
                   Class<?> beanClass) {

    private String describe() {

      return "  - element '%s': the expression '%s' names the bean '%s' (class %s)"
          .formatted(elementId, expression, name, beanClass.getName());

    }

  }

  /**
   * Who an expression belongs to. This decides whether a <code>&#64;WorkflowTask</code> method may
   * answer it.
   */
  private enum Owner {

    /** What a service task, a send task, a business rule task or a message event calls. */
    TASK,

    /** What a <code>camunda:executionListener</code> calls. */
    LISTENER,

    /** Everything else, such as a condition or an input mapping. No method answers there. */
    NOBODY

  }

  /**
   * One text the engine evaluates.
   */
  private record Evaluated(
                           String elementId,
                           Owner owner,
                           String text) {
  }

  /**
   * The beans the expressions of one BPMN process name.
   *
   * @param model The model
   * @param scopedBpmnProcessId The BPMN process ID as the engine knows it
   * @param models Every model known, in any order. A process of any of them may hand a variable to
   *          this one, with a call activity or with a signal
   * @param classOfTheBeanNamed The class of the bean of a name, empty where there is none
   * @param aMethodServes Whether a <code>&#64;WorkflowTask</code> method serves the task
   *          definition (first argument) or the element ID (second one, <code>null</code> for a
   *          listener)
   * @param sharedAttributesAmong Which of the given names are attributes the workflow aggregate
   *          shares with the engine
   * @return One entry per expression and bean, in the order of the model
   */
  static List<NamedBean> in(
      final BpmnModelInstance model,
      final String scopedBpmnProcessId,
      final Collection<BpmnModelInstance> models,
      final Function<String, Optional<Class<?>>> classOfTheBeanNamed,
      final BiPredicate<String, String> aMethodServes,
      final Function<Collection<String>, Collection<String>> sharedAttributesAmong) {

    if (!(model.getModelElementById(scopedBpmnProcessId) instanceof Process process)) {
      return List.of();
    }
    final var evaluated = new ArrayList<Evaluated>();
    collectWhatIsEvaluated(model, process.getDomElement(), scopedBpmnProcessId, evaluated);
    final var answered = new LinkedHashSet<>(NAMES_OF_THE_ENGINE);
    // the whole files, because any process may hand a variable over to this one
    Stream
        .concat(Stream.of(model), models.stream())
        .forEach(file -> collectVariables(file.getDocument().getRootElement(), answered));
    return beansAmong(evaluated, answered, classOfTheBeanNamed, aMethodServes, sharedAttributesAmong);

  }

  /**
   * Whether a call activity or a signal of one of the models hands ALL variables over
   * (<code>camunda:in variables="all"</code>, or <code>camunda:out</code>). Then a variable of one
   * process arrives in another one without its name standing anywhere.
   *
   * @param models The models
   * @return Whether one of them does
   */
  static boolean everyVariableIsHandedOverIn(
      final Collection<BpmnModelInstance> models) {

    return models
        .stream()
        .anyMatch(model -> handsEveryVariableOver(model.getDocument().getRootElement()));

  }

  private static boolean handsEveryVariableOver(
      final DomElement element) {

    final var isAMapping = Camunda7ExtensionElements.NAMESPACES.contains(element.getNamespaceURI()) && Set
        .of("in", "out")
        .contains(element.getLocalName());
    return (isAMapping && (element.getAttribute("variables") != null)) || element
        .getChildElements()
        .stream()
        .anyMatch(Camunda7BeansInExpressions::handsEveryVariableOver);

  }

  /**
   * The beans the decisions of one DMN file name. Only an expression in JUEL can name one. FEEL
   * and the scripting languages do not ask the engine's expression manager.
   * <p>
   * An expression counts as JUEL where the file says so. With
   * <code>dmn-feel-legacy-behavior</code> the engine also reads some expressions as JUEL whose
   * language the file does not name. A bean in one of those is not found here, and the evaluation
   * of the decision says it.
   *
   * @param dmn The file
   * @param models The BPMN models deployed next to it. A variable they write may reach a decision
   * @param classOfTheBeanNamed The class of the bean of a name, empty where there is none
   * @param sharedAttributesAmong Which of the given names are attributes a workflow aggregate
   *          shares with the engine
   * @return One entry per expression and bean, in the order of the file
   */
  static List<NamedBean> inDecisions(
      final byte[] dmn,
      final Collection<BpmnModelInstance> models,
      final Function<String, Optional<Class<?>>> classOfTheBeanNamed,
      final Function<Collection<String>, Collection<String>> sharedAttributesAmong) {

    final var definitions = Dmn
        .readModelFromStream(new ByteArrayInputStream(dmn))
        .getDocument()
        .getRootElement();
    final var evaluated = new ArrayList<Evaluated>();
    collectWhatADecisionEvaluates(definitions, definitions.getAttribute("expressionLanguage"), "", evaluated);
    if (evaluated.isEmpty()) {
      return List.of();
    }
    final var answered = new LinkedHashSet<>(NAMES_OF_THE_ENGINE);
    collectVariables(definitions, answered);
    models.forEach(model -> collectVariables(model.getDocument().getRootElement(), answered));
    return beansAmong(
        evaluated,
        answered,
        classOfTheBeanNamed,
        (
            taskDefinition,
            elementId) -> false,
        sharedAttributesAmong);

  }

  private static List<NamedBean> beansAmong(
      final List<Evaluated> evaluated,
      final Set<String> answered,
      final Function<String, Optional<Class<?>>> classOfTheBeanNamed,
      final BiPredicate<String, String> aMethodServes,
      final Function<Collection<String>, Collection<String>> sharedAttributesAmong) {

    final var beans = evaluated
        .stream()
        .flatMap(expression -> namesIn(expression.text())
            .stream()
            .filter(name -> !answered.contains(name))
            .filter(name -> !isAnsweredByAMethod(expression, name, aMethodServes))
            .flatMap(name -> classOfTheBeanNamed
                .apply(name)
                .map(beanClass -> new NamedBean(
                    expression.elementId(), expression.text(), name, beanClass))
                .stream()))
        .distinct()
        .toList();
    if (beans.isEmpty()) {
      return beans;
    }
    final var sharedAttributes = sharedAttributesAmong
        .apply(beans.stream().map(NamedBean::name).distinct().toList());
    return beans
        .stream()
        .filter(bean -> !sharedAttributes.contains(bean.name()))
        .toList();

  }

  /**
   * Whether the expression is nothing but a task definition which a method serves. An expression
   * such as <code>${chargeCard.now()}</code> is none. The engine would call the method and then
   * ask its result for <code>now()</code>.
   */
  private static boolean isAnsweredByAMethod(
      final Evaluated expression,
      final String name,
      final BiPredicate<String, String> aMethodServes) {

    if (expression.owner() == Owner.NOBODY) {
      return false;
    }
    final var text = expression.text();
    if (!name.equals(text.substring(2, text.length() - 1).trim())) {
      return false;
    }
    return aMethodServes
        .test(
            name,
            expression.owner() == Owner.LISTENER
                ? null
                : expression.elementId());

  }

  /**
   * The top-level names one text asks the engine for.
   *
   * @param text The text, possibly without any expression
   * @return The names, empty also where JUEL cannot read the text. The engine refuses such a
   *         model itself
   */
  private static Set<String> namesIn(
      final String text) {

    if (!text.contains("${") && !text.contains("#{")) {
      return Set.of();
    }
    final var names = new LinkedHashSet<String>();
    try {
      JUEL.build(text).getIdentifierNodes().forEach(identifier -> names.add(identifier.getName()));
    } catch (final ELException e) {
      return Set.of();
    }
    return names;

  }

  /**
   * Walks one element and everything below it, and collects each text the engine evaluates.
   *
   * @param elementId The ID of the closest flow element, or of the process
   */
  private static void collectWhatIsEvaluated(
      final BpmnModelInstance model,
      final DomElement element,
      final String elementId,
      final List<Evaluated> evaluated) {

    final var ownElementId = isAFlowElement(model, element)
        ? element.getAttribute("id")
        : elementId;
    if (Camunda7ExtensionElements.NAMESPACES.contains(element.getNamespaceURI())) {
      if (NEVER_EVALUATED.contains(element.getLocalName())) {
        return;
      }
      final var owner = "executionListener".equals(element.getLocalName())
          ? Owner.LISTENER
          : Owner.NOBODY;
      ATTRIBUTES_OF_EXTENSION_ELEMENTS
          .forEach(attribute -> add(evaluated, ownElementId, owner, element.getAttribute(attribute)));
      if (TEXTS_OF_EXTENSION_ELEMENTS.contains(element.getLocalName())) {
        addText(evaluated, ownElementId, element);
      }
      if ("script".equals(element.getLocalName())) {
        addScript(evaluated, ownElementId, element, element.getAttribute("scriptFormat"));
      }
    } else {
      ATTRIBUTES_OF_BPMN_ELEMENTS
          .forEach(attribute -> add(
              evaluated,
              ownElementId,
              ownerOfTheAttribute(element, attribute),
              inTheNamespaceOfCamunda(element, attribute)));
      collectWhatBpmnItselfEvaluates(model, element, ownElementId, evaluated);
    }
    element
        .getChildElements()
        .forEach(child -> collectWhatIsEvaluated(model, child, ownElementId, evaluated));

  }

  /**
   * What the engine evaluates of the attributes and texts BPMN defines.
   */
  private static void collectWhatBpmnItselfEvaluates(
      final BpmnModelInstance model,
      final DomElement element,
      final String elementId,
      final List<Evaluated> evaluated) {

    final var name = element.getLocalName();
    if (TEXTS_OF_BPMN.contains(name)) {
      addText(evaluated, elementId, element);
    }
    switch (name) {
      case "conditionExpression", "condition" -> {
        final var language = element.getAttribute("language");
        if (language == null) {
          addText(evaluated, elementId, element);
        } else {
          addScript(evaluated, elementId, element, language);
        }
      }
      case "script" -> addScript(
          evaluated, elementId, element, element.getParentElement().getAttribute("scriptFormat"));
      case "callActivity" -> add(evaluated, elementId, Owner.NOBODY, element.getAttribute("calledElement"));
      // the engine evaluates the name of a user task, and its documentation as the description
      case "userTask" -> {
        add(evaluated, elementId, Owner.NOBODY, element.getAttribute("name"));
        element
            .getChildElements()
            .stream()
            .filter(child -> "documentation".equals(child.getLocalName()))
            .forEach(documentation -> addText(evaluated, elementId, documentation));
      }
      default -> {
        // nothing the engine evaluates
      }
    }
    // the name of a message or a signal, and the message of an error, stand beside the process
    REFERENCES
        .stream()
        .map(element::getAttribute)
        .filter(reference -> reference != null)
        .map(reference -> model.getDocument().getElementById(reference))
        .filter(referenced -> referenced != null)
        .forEach(referenced -> {
          add(evaluated, elementId, Owner.NOBODY, referenced.getAttribute("name"));
          add(evaluated, elementId, Owner.NOBODY, inTheNamespaceOfCamunda(referenced, "errorMessage"));
        });

  }

  private static Owner ownerOfTheAttribute(
      final DomElement element,
      final String attribute) {

    final var callsATask = "expression".equals(attribute) || "delegateExpression".equals(attribute);
    return callsATask && Set
        .of("serviceTask", "sendTask", "businessRuleTask", "messageEventDefinition")
        .contains(element.getLocalName())
            ? Owner.TASK
            : Owner.NOBODY;

  }

  private static boolean isAFlowElement(
      final BpmnModelInstance model,
      final DomElement element) {

    if (!BpmnModelConstants.BPMN20_NS.equals(element.getNamespaceURI())) {
      return false;
    }
    final var id = element.getAttribute("id");
    return (id != null) && (model.getModelElementById(id) instanceof FlowElement);

  }

  private static void collectWhatADecisionEvaluates(
      final DomElement element,
      final String languageOfTheFile,
      final String closestId,
      final List<Evaluated> evaluated) {

    final var ownId = element.getAttribute("id");
    final var elementId = ownId != null
        ? ownId
        : closestId;
    if (EXPRESSIONS_OF_DMN.contains(element.getLocalName())) {
      final var ownLanguage = element.getAttribute("expressionLanguage");
      final var language = ownLanguage != null
          ? ownLanguage
          : languageOfTheFile;
      if (isJuel(language)) {
        element
            .getChildElements()
            .stream()
            .filter(child -> "text".equals(child.getLocalName()))
            .map(text -> text.getTextContent().trim())
            // the engine puts the braces around an expression which comes without them
            .map(text -> isAnExpression(text)
                ? text
                : "${%s}".formatted(text))
            .forEach(text -> evaluated.add(new Evaluated(elementId, Owner.NOBODY, text)));
      }
    }
    element
        .getChildElements()
        .forEach(child -> collectWhatADecisionEvaluates(child, languageOfTheFile, elementId, evaluated));

  }

  /**
   * Collects the names of the variables which the model makes the engine write.
   */
  private static void collectVariables(
      final DomElement element,
      final Set<String> variables) {

    final var names = Camunda7ExtensionElements.NAMESPACES.contains(element.getNamespaceURI())
        ? switch (element.getLocalName()) {
          case "inputParameter", "outputParameter" -> Stream.ofNullable(element.getAttribute("name"));
          case "in", "out" -> Stream.ofNullable(element.getAttribute("target"));
          case "formField" -> Stream.ofNullable(element.getAttribute("id"));
          case "formProperty" -> Stream.of(element.getAttribute("id"), element.getAttribute("variable"));
          default -> Stream.<String>empty();
        }
        : switch (element.getLocalName()) {
          // the element variable of a multi-instance element as BPMN writes it, and the results
          // and variables of a decision
          case "input" -> Stream.ofNullable(element.getAttribute(NAMESPACE_IN_DMN, "inputVariable"));
          case "inputDataItem", "output", "variable" -> Stream.ofNullable(element.getAttribute("name"));
          default -> ATTRIBUTES_NAMING_A_VARIABLE
              .stream()
              .map(attribute -> inTheNamespaceOfCamunda(element, attribute));
        };
    names
        .filter(name -> name != null)
        .forEach(variables::add);
    element
        .getChildElements()
        .forEach(child -> collectVariables(child, variables));

  }

  private static String inTheNamespaceOfCamunda(
      final DomElement element,
      final String attribute) {

    return Camunda7ExtensionElements.NAMESPACES
        .stream()
        .map(namespace -> element.getAttribute(namespace, attribute))
        .filter(value -> value != null)
        .findFirst()
        .orElse(null);

  }

  private static void add(
      final List<Evaluated> evaluated,
      final String elementId,
      final Owner owner,
      final String text) {

    if ((text != null) && !text.isBlank()) {
      evaluated.add(new Evaluated(elementId, owner, text.trim()));
    }

  }

  /** An element with children holds a list, a map or a script, and those are read on their own. */
  private static void addText(
      final List<Evaluated> evaluated,
      final String elementId,
      final DomElement element) {

    if (element.getChildElements().isEmpty()) {
      add(evaluated, elementId, Owner.NOBODY, element.getTextContent());
    }

  }

  /**
   * A script is no expression, with one exception. Where its whole text is one, the engine
   * evaluates it to get the script. A script in JUEL is left out, because the engine runs it as a
   * script and gives it the names a script has.
   */
  private static void addScript(
      final List<Evaluated> evaluated,
      final String elementId,
      final DomElement element,
      final String language) {

    if (!isJuel(language) && isAnExpression(element.getTextContent().trim())) {
      addText(evaluated, elementId, element);
    }

  }

  private static boolean isAnExpression(
      final String text) {

    return text.startsWith("${") || text.startsWith("#{");

  }

  private static boolean isJuel(
      final String language) {

    return (language != null) && language.toLowerCase(java.util.Locale.ROOT).contains("juel");

  }

  /**
   * Why the models of a workflow module do not deploy.
   *
   * @param beansByPlace What {@link #in} and {@link #inDecisions} found, by the process or file it
   *          was found in. Not empty, and with no empty list in it
   * @param workflowModuleId The workflow module ID
   * @param adapterId The adapter ID
   * @return The message
   */
  static String refusal(
      final Map<String, List<NamedBean>> beansByPlace,
      final String workflowModuleId,
      final String adapterId) {

    return """
        Workflow module '%s' has expressions which name Spring beans:
        %s
        The adapter keeps the beans of the application out of the expressions of a model, because \
        such a model runs on this engine only. There are two ways out. Move what the bean does into \
        a @WorkflowTask method. Or write '%s: true', and every expression reaches every bean, as \
        before version 2.1. If the name means a process variable or an attribute of the workflow \
        aggregate, it only happens to be the name of a bean as well: share the attribute with the \
        engine, or rename one of the two."""
        .formatted(
            workflowModuleId,
            beansByPlace
                .entrySet()
                .stream()
                .map(place -> "%s:\n%s".formatted(place.getKey(), listOf(place.getValue())))
                .collect(Collectors.joining("\n")),
            keyOf(adapterId));

  }

  /**
   * What the start says about a version the engine already holds. Nobody can change that model
   * any more, so this is a warning.
   *
   * @param beans What {@link #in} found, not empty
   * @param version The version the engine assigned
   * @param bpmnProcessId The PLAIN BPMN process ID
   * @param workflowModuleId The workflow module ID
   * @param adapterId The adapter ID
   * @param running How many workflows run on that version, <code>null</code> where it is not known
   * @return The warning
   */
  static String warningAboutAHeldVersion(
      final List<NamedBean> beans,
      final String version,
      final String bpmnProcessId,
      final String workflowModuleId,
      final String adapterId,
      final Long running) {

    return """
        Version '%s' of BPMN process '%s' (workflow module '%s') names Spring beans in its \
        expressions, and %s on it:
        %s
        The beans are not reachable from an expression. A workflow which reaches one of these \
        expressions fails there. If a job of the engine brings it there, the job ends in an \
        incident. If a message or a completed task does, the workflow stays where it is, and the \
        outbox repeats the call until its attempts are used up. Nobody can change this model any \
        more. So write '%s: true' until these workflows have ended. A job which failed already \
        goes on once its retries are set again."""
        .formatted(
            version,
            bpmnProcessId,
            workflowModuleId,
            running == null
                ? "workflows may still run"
                : running == 1L
                    ? "1 workflow still runs"
                    : "%d workflows still run".formatted(running),
            listOf(beans),
            keyOf(adapterId));

  }

  /**
   * What the start says about a process of this application which no <code>&#64;WorkflowService</code>
   * claims. It is somebody else's model, so it is deployed as it is.
   *
   * @param beans What {@link #in} found, not empty
   * @param bpmnProcessId The PLAIN BPMN process ID
   * @param workflowModuleId The workflow module ID
   * @param adapterId The adapter ID
   * @return The warning
   */
  static String warningAboutAnUnclaimedProcess(
      final List<NamedBean> beans,
      final String bpmnProcessId,
      final String workflowModuleId,
      final String adapterId) {

    return """
        BPMN process '%s' (workflow module '%s') is claimed by no @WorkflowService and is deployed \
        as it was modelled, but its expressions name Spring beans:
        %s
        The beans are not reachable from an expression. A workflow which reaches one of these \
        expressions fails there, unless a process variable has that name. Write '%s: true' if the \
        beans are meant."""
        .formatted(bpmnProcessId, workflowModuleId, listOf(beans), keyOf(adapterId));

  }

  private static String keyOf(
      final String adapterId) {

    return "vanillabp.adapters.%s.%s".formatted(adapterId, KEY);

  }

  private static String listOf(
      final List<NamedBean> beans) {

    return beans
        .stream()
        .map(NamedBean::describe)
        .collect(Collectors.joining("\n"));

  }

}
