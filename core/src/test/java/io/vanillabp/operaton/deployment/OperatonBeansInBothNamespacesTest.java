package io.vanillabp.operaton.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.operaton.bpm.model.bpmn.Bpmn;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The check for beans in expressions reads a model drawn for Operaton and one drawn for Camunda 7
 * alike. Operaton reads both namespaces, so a bean or a variable may stand in either.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonBeansInBothNamespacesTest {

  @ParameterizedTest
  @CsvSource({
      "operaton, http://operaton.org/schema/1.0/bpmn", "camunda, http://camunda.org/schema/1.0/bpmn"
  })
  @DisplayName("A bean and a variable of a BPMN model are found in both namespaces")
  public void aModelInEitherNamespace(
      final String prefix,
      final String namespace) {

    final var model = Bpmn
        .readModelFromStream(
            new ByteArrayInputStream(
                """
                    <?xml version="1.0" encoding="UTF-8"?>
                    <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:%1$s="%2$s" id="defs" targetNamespace="http://bpmn.io/schema/bpmn">
                      <bpmn:process id="Process" isExecutable="true">
                        <bpmn:userTask id="Names_a_bean" %1$s:assignee="${office.clerk}" />
                        <bpmn:callActivity id="Call" calledElement="Other">
                          <bpmn:extensionElements><%1$s:out source="a" target="shop" /></bpmn:extensionElements>
                        </bpmn:callActivity>
                        <bpmn:userTask id="Names_a_variable" %1$s:assignee="${shop.clerk}" />
                      </bpmn:process>
                    </bpmn:definitions>
                    """
                    .formatted(prefix, namespace)
                    .getBytes(StandardCharsets.UTF_8)));

    final var beans = OperatonBeansInExpressions
        .in(model, "Process", List.of(), name -> Optional.of(String.class), (
            taskDefinition,
            elementId) -> false, names -> List.of());

    assertEquals(
        List.of("Names_a_bean"),
        beans.stream().map(OperatonBeansInExpressions.NamedBean::elementId).toList());

  }

  @ParameterizedTest
  @CsvSource({
      "operaton, http://operaton.org/schema/1.0/dmn", "camunda, http://camunda.org/schema/1.0/dmn"
  })
  @DisplayName("The input variable of a decision is no bean, in whichever namespace it is named")
  public void aDecisionInEitherNamespace(
      final String prefix,
      final String namespace) {

    final var dmn = """
        <?xml version="1.0" encoding="UTF-8"?>
        <definitions xmlns="https://www.omg.org/spec/DMN/20191111/MODEL/" xmlns:%1$s="%2$s" id="defs" name="d" namespace="http://vanillabp.io/test" expressionLanguage="juel">
          <decision id="rating" name="Rating">
            <decisionTable id="table">
              <input id="input" %1$s:inputVariable="office">
                <inputExpression id="read" typeRef="string"><text>shop</text></inputExpression>
              </input>
              <output id="output" name="result" typeRef="string" />
              <rule id="rule">
                <inputEntry id="entry"><text>${office == 'A'}</text></inputEntry>
                <outputEntry id="written"><text>${'found'}</text></outputEntry>
              </rule>
            </decisionTable>
          </decision>
        </definitions>
        """
        .formatted(prefix, namespace)
        .getBytes(StandardCharsets.UTF_8);

    final var beans = OperatonBeansInExpressions
        .inDecisions(dmn, List.of(), name -> Optional.of(String.class), names -> List.of());

    assertEquals(List.of("shop"), beans.stream().map(OperatonBeansInExpressions.NamedBean::name).toList());

  }

}
