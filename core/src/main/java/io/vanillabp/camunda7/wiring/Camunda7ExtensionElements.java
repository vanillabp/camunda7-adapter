package io.vanillabp.camunda7.wiring;

import java.util.List;
import java.util.stream.Stream;

import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.impl.BpmnModelConstants;
import org.camunda.bpm.model.xml.impl.ModelInstanceImpl;
import org.camunda.bpm.model.xml.impl.util.ModelUtil;
import org.camunda.bpm.model.xml.instance.ModelElementInstance;

/**
 * Reads and writes the engine's BPMN extension attributes and elements the way the engine
 * reads them.
 * <p>
 * An engine has a namespace for its extensions. An engine which was forked from another one may
 * have a namespace of its own and still read the one of the engine it comes from, so a model
 * written for that engine keeps working. The adapters of such engines share this code. So this
 * class never names one namespace alone. It reads and writes through {@link #NAMESPACES}: the
 * engine's own namespace first, then <code>http://camunda.org/schema/1.0/bpmn</code>, which all
 * of them read. Where both are the same, there is only one.
 * <ul>
 * <li><b>Reading an attribute.</b> {@link #attributeOf(ModelElementInstance, String)} reads
 * the engine's namespace first and the Camunda one after it. A typed getter of the model API
 * does the same, so use it where the element type has one.</li>
 * <li><b>Writing an element.</b> An engine with two namespaces reads a Camunda child element
 * only where no child of its own namespace with the same name is under the same parent. So
 * {@link #newChildOf(BpmnModelInstance, ModelElementInstance, Class)} writes a new element in
 * the namespace its siblings already use. Otherwise one element added by this adapter would
 * hide every element the modeller wrote.</li>
 * </ul>
 */
public final class Camunda7ExtensionElements {

  /**
   * The namespaces of the extensions, in the order the engine reads them. The first entry is
   * the engine's own, taken from the model API, so it follows the engine. The second is
   * written as text on purpose: it stays the namespace of a model written for Camunda 7.
   */
  public static final List<String> NAMESPACES = Stream
      .of(BpmnModelConstants.CAMUNDA_NS, "http://camunda.org/schema/1.0/bpmn")
      .distinct()
      .toList();

  private Camunda7ExtensionElements() {
  }

  /**
   * An extension attribute as the engine reads it: from the first namespace in
   * {@link #NAMESPACES} which has a value.
   *
   * @param element The BPMN element, or <code>null</code>
   * @param attributeName The local name of the attribute, e.g. <code>delegateExpression</code>
   * @return The value, or <code>null</code> where no namespace has one
   */
  public static String attributeOf(
      final ModelElementInstance element,
      final String attributeName) {

    if (element == null) {
      return null;
    }
    return NAMESPACES
        .stream()
        .map(namespace -> element.getAttributeValueNs(namespace, attributeName))
        .filter(value -> value != null)
        .findFirst()
        .orElse(null);

  }

  /**
   * The namespace a new extension element under the given parent belongs in. It is the
   * parent's namespace where the parent is an extension element itself. It is the namespace
   * of the first sibling which is an extension element. Otherwise it is the engine's own.
   *
   * @param parent The element the new one is added to
   * @return One of {@link #NAMESPACES}
   */
  public static String namespaceOfTheSiblings(
      final ModelElementInstance parent) {

    final var parentElement = parent.getDomElement();
    if (NAMESPACES.contains(parentElement.getNamespaceURI())) {
      return parentElement.getNamespaceURI();
    }
    return parentElement
        .getChildElements()
        .stream()
        .map(child -> child.getNamespaceURI())
        .filter(NAMESPACES::contains)
        .findFirst()
        .orElse(NAMESPACES.getFirst());

  }

  /**
   * Creates an extension element in the namespace its siblings use, see
   * {@link #namespaceOfTheSiblings(ModelElementInstance)}, and adds it to the parent. Set its
   * attributes with {@link #setAttribute(ModelElementInstance, String, String)}. A typed
   * setter writes the engine's own namespace, and an engine with two namespaces does not read
   * that one on an element of the other.
   *
   * @param <T> The type of the new element
   * @param model The model the parent belongs to
   * @param parent The element the new one is added to
   * @param type The model API type of the new element, e.g. <code>CamundaIn.class</code>
   * @return The new element, already added to the parent
   */
  public static <T extends ModelElementInstance> T newChildOf(
      final BpmnModelInstance model,
      final ModelElementInstance parent,
      final Class<T> type) {

    final var typeName = model
        .getModel()
        .getType(type)
        .getTypeName();
    final var domElement = model
        .getDocument()
        .createElement(namespaceOfTheSiblings(parent), typeName);
    final var element = type.cast(ModelUtil.getModelElement(domElement, (ModelInstanceImpl) model));
    parent.addChildElement(element);
    return element;

  }

  /**
   * Sets an attribute of an extension element in the element's own namespace. Written that
   * way, the attribute has no prefix, which is how the engine reads the attributes of
   * <code>in</code>, <code>out</code> and <code>property</code>.
   *
   * @param element The extension element
   * @param attributeName The local name of the attribute
   * @param value The value
   */
  public static void setAttribute(
      final ModelElementInstance element,
      final String attributeName,
      final String value) {

    element.setAttributeValueNs(
        element
            .getDomElement()
            .getNamespaceURI(),
        attributeName,
        value);

  }

}
