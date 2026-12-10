package io.github.luisleznd.incident;

import io.camunda.zeebe.model.bpmn.Bpmn;
import org.junit.jupiter.api.Test;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ProcessModelTest {
    private static final String BPMN = "http://www.omg.org/spec/BPMN/20100524/MODEL";
    private static final String ZEEBE = "http://camunda.org/schema/zeebe/1.0";

    @Test void officialCamundaModelParserAcceptsTheSingleBpmnFile() throws Exception {
        try (var files = Files.list(Path.of("src/main/resources"))) {
            assertEquals(1, files.filter(p -> p.toString().endsWith(".bpmn")).count());
        }
        try (var input = getClass().getResourceAsStream("/incident-escalation.bpmn")) {
            var model = Bpmn.readModelFromStream(input);
            Bpmn.validateModel(model);
        }
    }

    @Test void deadlinesAreAttachedToParallelMessageWaitsAndOnlyThreeJobTypesExist() throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document = factory.newDocumentBuilder().parse(Path.of("src/main/resources/incident-escalation.bpmn").toFile());
        Element process = (Element) document.getElementsByTagNameNS(BPMN, "process").item(0);
        assertEquals("incident-escalation", process.getAttribute("id"));
        assertEquals("incident-escalation", process.getAttribute("name"));
        NodeList boundaries = document.getElementsByTagNameNS(BPMN, "boundaryEvent");
        assertEquals(2, boundaries.getLength());
        Set<String> attached = new HashSet<>();
        for (int i = 0; i < boundaries.getLength(); i++) {
            Element boundary = (Element) boundaries.item(i);
            attached.add(boundary.getAttribute("attachedToRef"));
            assertEquals("true", boundary.getAttribute("cancelActivity"));
            assertTrue(boundary.getElementsByTagNameNS(BPMN, "timeDate").item(0).getTextContent().contains("_deadline"));
        }
        assertEquals(Set.of("WaitAck", "WaitResolve"), attached);
        assertEquals(1, document.getElementsByTagNameNS(BPMN, "parallelGateway").getLength());
        Node termination = document.getElementsByTagNameNS(BPMN, "terminateEventDefinition").item(0);
        assertEquals("subProcess", termination.getParentNode().getParentNode().getLocalName());
        Set<String> types = new HashSet<>();
        NodeList definitions = document.getElementsByTagNameNS(ZEEBE, "taskDefinition");
        for (int i = 0; i < definitions.getLength(); i++) types.add(((Element) definitions.item(i)).getAttribute("type"));
        assertEquals(Set.of("classify", "on-call", "incident-actions"), types);
        NodeList subscriptions = document.getElementsByTagNameNS(ZEEBE, "subscription");
        for (int i = 0; i < subscriptions.getLength(); i++) assertEquals("=incident_id", ((Element) subscriptions.item(i)).getAttribute("correlationKey"));
    }
}
