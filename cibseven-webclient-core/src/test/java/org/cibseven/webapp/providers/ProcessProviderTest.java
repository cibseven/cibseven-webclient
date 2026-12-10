/*
 * Copyright CIB software GmbH and/or licensed to CIB software GmbH
 * under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright
 * ownership. CIB software licenses this file to you under the Apache License,
 * Version 2.0; you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.cibseven.webapp.providers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.cibseven.webapp.Data;
import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.config.WebclientJsonMapper;
import org.cibseven.webapp.rest.model.HistoryProcessInstance;
import org.cibseven.webapp.rest.model.Process;
import org.cibseven.webapp.rest.model.ProcessDiagram;
import org.cibseven.webapp.rest.model.ProcessInstance;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

public class ProcessProviderTest {

	private static final ObjectMapper JSON = WebclientJsonMapper.plain();

	private MockEngineRest engine;
	private ProcessProvider processProvider;
	private CIBUser user;

	@BeforeEach
	void setUp() throws Exception {
		engine = new MockEngineRest();
		processProvider = engine.wire(new ProcessProvider());
		user = MockEngineRest.user();
	}

	@AfterEach
	void tearDown() throws Exception {
		engine.close();
	}

	// ---------- definition names of the task list (CIB7-2246) ----------

	@Test
	void findProcessDefinitionNames_asksForAllIdsInOneQuery() throws Exception {
		// short key: key:version:uuid; long key: the engine falls back to a plain UUID
		engine.enqueueJson("[{\"id\":\"order:1:aaa\",\"key\":\"order\",\"name\":\"Order (v1)\"},"
			+ "{\"id\":\"4121d312-8699-11f1-8daa-467dad93c6d9\",\"key\":\"controlling-worklogs-pruefen\",\"name\":\"Worklogs prüfen\"}]");

		Map<String, String> names = processProvider.findProcessDefinitionNames(
			List.of("order:1:aaa", "4121d312-8699-11f1-8daa-467dad93c6d9"), user);

		assertThat(names).containsExactlyInAnyOrderEntriesOf(Map.of(
			"order:1:aaa", "Order (v1)", "4121d312-8699-11f1-8daa-467dad93c6d9", "Worklogs prüfen"));
		assertThat(engine.takePath()).isEqualTo("/process-definition?processDefinitionIdIn="
			+ "order:1:aaa,4121d312-8699-11f1-8daa-467dad93c6d9&firstResult=0&maxResults=2");
		assertThat(engine.requestCount()).isEqualTo(1);
	}

	@Test
	void findProcessDefinitionNames_keepsANamelessDefinitionWithANullName() throws Exception {
		engine.enqueueJson("[{\"id\":\"order:1:aaa\",\"key\":\"order\"}]");

		Map<String, String> names = processProvider.findProcessDefinitionNames(List.of("order:1:aaa", "gone:1:bbb"), user);

		// the unreadable or deleted definition is simply missing
		assertThat(names).containsOnlyKeys("order:1:aaa").containsEntry("order:1:aaa", null);
	}

	// ---------- definitions ----------

	@Test
	void findProcesses_asksForTheLatestVersionsSortedByName() throws Exception {
		engine.enqueueJson("[{\"id\":\"id-1\",\"key\":\"invoice\",\"name\":\"Invoice Receipt\",\"version\":3}]");

		Collection<Process> processes = processProvider.findProcesses(user);

		assertThat(processes).hasSize(1);
		assertThat(processes.iterator().next().getKey()).isEqualTo("invoice");
		assertThat(engine.takePath())
			.isEqualTo("/process-definition?latestVersion=true&sortBy=name&sortOrder=desc");
	}

	@Test
	void findProcessByDefinitionKey_withoutTenantAsksTheKeyEndpoint() throws Exception {
		engine.enqueueJson("{\"id\":\"id-1\",\"key\":\"invoice\"}");

		Process process = processProvider.findProcessByDefinitionKey("invoice", null, user);

		assertThat(process.getId()).isEqualTo("id-1");
		assertThat(engine.takePath()).isEqualTo("/process-definition/key/invoice");
	}

	@Test
	void findProcessByDefinitionKey_appendsTheTenantSegment() throws Exception {
		engine.enqueueJson("{\"id\":\"id-1\",\"key\":\"invoice\",\"tenantId\":\"acme\"}");

		processProvider.findProcessByDefinitionKey("invoice", "acme", user);

		assertThat(engine.takePath()).isEqualTo("/process-definition/key/invoice/tenant-id/acme");
	}

	@Test
	void findProcessVersionsByDefinitionKey_excludesTenantedVersionsWhenNoTenantIsGiven() throws Exception {
		engine.enqueueJson("[]");

		processProvider.findProcessVersionsByDefinitionKey("invoice", null, Optional.of(true), user);

		assertThat(engine.takePath()).isEqualTo(
			"/process-definition?key=invoice&sortBy=version&sortOrder=desc&withoutTenantId=true");
	}

	@Test
	void findProcessVersionsByDefinitionKey_filtersByTenantWhenGiven() throws Exception {
		engine.enqueueJson("[]");

		processProvider.findProcessVersionsByDefinitionKey("invoice", "acme", Optional.of(true), user);

		assertThat(engine.takePath()).isEqualTo(
			"/process-definition?key=invoice&sortBy=version&sortOrder=desc&tenantIdIn=acme");
	}

	@Test
	void findProcessVersionsByDefinitionKey_lazyLoadSkipsTheInstanceCounts() throws Exception {
		engine.enqueueJson("[{\"id\":\"id-1\",\"key\":\"invoice\",\"version\":1}]");

		processProvider.findProcessVersionsByDefinitionKey("invoice", null, Optional.of(true), user);

		// only the version list; no per-version history counts
		assertThat(engine.requestCount()).isEqualTo(1);
	}

	@Test
	void findProcessVersionsByDefinitionKey_withoutLazyLoadAddsIncidentsAndDeploymentTime() throws Exception {
		engine.enqueueJson("[{\"id\":\"id-2\",\"key\":\"invoice\",\"version\":2,\"deploymentId\":\"dep-2\"}]");
		// the incidents of the key, counted per version; those of a version not listed are left aside
		engine.enqueueJson("[{\"id\":\"i1\",\"processDefinitionId\":\"id-2\"},{\"id\":\"i2\",\"processDefinitionId\":\"id-2\"},"
			+ "{\"id\":\"i3\",\"processDefinitionId\":\"id-2\"},{\"id\":\"i4\",\"processDefinitionId\":\"other:1\"}]");
		engine.enqueueJson("{\"id\":\"dep-2\",\"deploymentTime\":\"2025-05-16T12:44:00.000+0200\"}");
		engine.enqueueJson("{\"count\":9}");
		engine.enqueueJson("{\"count\":2}");
		engine.enqueueJson("{\"count\":7}");

		Process version = processProvider.findProcessVersionsByDefinitionKey("invoice", null, Optional.of(false), user).iterator().next();

		assertThat(version.getIncidents()).isEqualTo(3L);
		assertThat(version.getDeploymentTime()).isEqualTo("2025-05-16T12:44:00.000+0200");
		assertThat(version.getAllInstances()).isEqualTo(9L);
		assertThat(version.getRunningInstances()).isEqualTo(2L);
		assertThat(version.getCompletedInstances()).isEqualTo(7L);
		engine.take();
		assertThat(engine.takePath()).isEqualTo("/incident?processDefinitionKeyIn=invoice");
		assertThat(engine.takePath()).isEqualTo("/deployment/dep-2");
	}

	@Test
	void findProcessVersionsByDefinitionKey_withoutLazyLoadAsksTheIncidentsOfTheGivenTenantOnly() throws Exception {
		engine.enqueueJson("[{\"id\":\"id-2\",\"key\":\"invoice\",\"version\":2,\"tenantId\":\"acme\"}]");
		engine.enqueueJson("[]");
		engine.enqueueJson("{\"count\":0}");
		engine.enqueueJson("{\"count\":0}");
		engine.enqueueJson("{\"count\":0}");

		processProvider.findProcessVersionsByDefinitionKey("invoice", "acme", Optional.of(false), user);

		engine.take();
		assertThat(engine.takePath()).isEqualTo("/incident?processDefinitionKeyIn=invoice&tenantIdIn=acme");
	}

	@Test
	void findProcessVersionsByDefinitionKey_withoutLazyLoadLeavesOutWhatTheEngineDoesNotGive() throws Exception {
		engine.enqueueJson("[{\"id\":\"id-2\",\"key\":\"invoice\",\"version\":2,\"deploymentId\":\"dep-2\"}]");
		engine.enqueueJson("[]");
		engine.enqueueStatus(404, "{\"message\":\"Deployment not found\"}");
		engine.enqueueJson("{\"count\":0}");
		engine.enqueueJson("{\"count\":0}");
		engine.enqueueJson("{\"count\":0}");

		Process version = processProvider.findProcessVersionsByDefinitionKey("invoice", null, Optional.of(false), user).iterator().next();

		assertThat(version.getIncidents()).isZero();
		assertThat(version.getDeploymentTime()).isNull();
		assertThat(engine.requestCount()).isEqualTo(6);
	}

	@Test
	void findProcessById_asksForTheDefinitionById() throws Exception {
		engine.enqueueJson("{\"id\":\"id-1\",\"key\":\"invoice\"}");

		Process process = processProvider.findProcessById("id-1", Optional.empty(), user);

		assertThat(process.getId()).isEqualTo("id-1");
		assertThat(engine.takePath()).isEqualTo("/process-definition/id-1");
	}

	@Test
	void findProcessesWithFilters_urlDecodesTheFilterString() throws Exception {
		engine.enqueueJson("[]");

		processProvider.findProcessesWithFilters("name=Invoice%20Receipt", user);

		assertThat(engine.take().getPath()).contains("name=Invoice");
	}

	// ---------- rendered form ----------

	@Test
	void getRenderedForm_decodesTheStartFormAsUtf8WhenTheEngineDeclaresNoCharset() throws Exception {
		// engine-rest answers application/xhtml+xml without a charset (CIB7-2204)
		String form = "<form>\n  <input name=\"reason\" value=\"Die Lieferung kam beschädigt an\" />\n</form>\n";
		engine.enqueueBytes(form.getBytes(StandardCharsets.UTF_8), "application/xhtml+xml");

		ResponseEntity<String> response = processProvider.getRenderedForm("id-1", new HashMap<>(), user);

		assertThat(response.getBody()).isEqualTo(form);
		assertThat(engine.takePath()).startsWith("/process-definition/id-1/rendered-form");
	}

	@Test
	void getRenderedForm_answersUtf8HtmlLikeTheDirectProvider() throws Exception {
		// CIB7-2206: the engine's media type and Content-Length are not forwarded
		String form = "<form><input value=\"beschädigt\" /></form>";
		engine.enqueueBytes(form.getBytes(StandardCharsets.UTF_8), "application/xhtml+xml");

		ResponseEntity<String> response = processProvider.getRenderedForm("id-1", new HashMap<>(), user);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.parseMediaType("text/html;charset=UTF-8"));
		// Spring computes the length of the bytes it writes when the header is absent
		assertThat(response.getHeaders().containsHeader(HttpHeaders.CONTENT_LENGTH)).isFalse();
	}

	@Test
	void getRenderedForm_honoursACharsetTheEngineDeclares() throws Exception {
		String form = "<form><input value=\"beschädigt\" /></form>";
		engine.enqueueBytes(form.getBytes(StandardCharsets.ISO_8859_1), "application/xhtml+xml;charset=ISO-8859-1");

		ResponseEntity<String> response = processProvider.getRenderedForm("id-1", new HashMap<>(), user);

		assertThat(response.getBody()).isEqualTo(form);
	}

	// ---------- diagrams ----------

	@Test
	void fetchDiagram_readsTheBpmnXml() throws Exception {
		engine.enqueueJson("{\"id\":\"id-1\",\"bpmn20Xml\":\"<definitions/>\"}");

		ProcessDiagram diagram = processProvider.fetchDiagram("id-1", user);

		assertThat(diagram.getBpmn20Xml()).isEqualTo("<definitions/>");
		assertThat(engine.takePath()).isEqualTo("/process-definition/id-1/xml");
	}

	@Test
	void downloadBpmn_wrapsTheDiagramAsANamedAttachment() throws Exception {
		engine.enqueueJson("{\"id\":\"id-1\",\"bpmn20Xml\":\"<definitions/>\"}");

		Data data = processProvider.downloadBpmn("id-1", "invoice.bpmn", user);

		assertThat(data.getName()).isEqualTo("invoice.bpmn");
		assertThat(data.getContentType()).isEqualTo("application/bpmn+xml");
		assertThat(data.getSize()).isEqualTo("<definitions/>".length());
	}

	@Test
	void downloadBpmn_encodesTheXmlAsUtf8() throws Exception {
		// the XML declaration promises UTF-8, so the bytes must not follow the JVM default charset (CIB7-2206)
		String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><definitions name=\"Prüfung 審査\"/>";
		engine.enqueueBytes(("{\"id\":\"id-1\",\"bpmn20Xml\":\"" + xml.replace("\"", "\\\"") + "\"}")
			.getBytes(StandardCharsets.UTF_8), "application/json");

		Data data = processProvider.downloadBpmn("id-1", "invoice.bpmn", user);

		byte[] expected = xml.getBytes(StandardCharsets.UTF_8);
		assertThat(data.getSize()).isEqualTo(expected.length);
		assertThat(data.getInputStream().readAllBytes()).isEqualTo(expected);
	}

	// ---------- instances ----------

	@Test
	void findProcessesInstances_filtersByDefinitionKeyAndFlagsIncidents() throws Exception {
		engine.enqueueJson("[{\"id\":\"pi-1\"},{\"id\":\"pi-2\"}]");
		// the follow-up query returns only the instances that do have an incident
		engine.enqueueJson("[{\"id\":\"pi-2\"}]");

		Collection<ProcessInstance> instances = processProvider.findProcessesInstances("invoice", user);

		assertThat(instances).hasSize(2);
		assertThat(instances).extracting(ProcessInstance::getId, ProcessInstance::getWithIncident)
			.containsExactly(tuple("pi-1", Boolean.FALSE), tuple("pi-2", Boolean.TRUE));
		assertThat(engine.takePath()).isEqualTo("/process-instance?processDefinitionKey=invoice");
		assertThat(engine.takePath()).isEqualTo("/process-instance");
	}

	@Test
	void findProcessesInstances_skipsTheIncidentQueryWhenThereAreNoInstances() throws Exception {
		engine.enqueueJson("[]");

		assertThat(processProvider.findProcessesInstances("invoice", user)).isEmpty();

		// no point asking which of zero instances have incidents
		assertThat(engine.requestCount()).isEqualTo(1);
	}

	@Test
	void findProcessInstance_asksForTheInstanceAndWhetherItHasAnIncident() throws Exception {
		engine.enqueueJson("{\"id\":\"pi-1\"}");
		engine.enqueueJson("[{\"id\":\"pi-1\"}]");

		ProcessInstance instance = processProvider.findProcessInstance("pi-1", user);

		assertThat(instance.getWithIncident()).isTrue();
		assertThat(engine.takePath()).isEqualTo("/process-instance/pi-1");
		assertThat(engine.takePath()).isEqualTo("/process-instance");
	}

	@Test
	void findProcessInstance_reportsNoIncidentWhenTheFollowUpFindsNone() throws Exception {
		engine.enqueueJson("{\"id\":\"pi-1\"}");
		engine.enqueueJson("[]");

		ProcessInstance instance = processProvider.findProcessInstance("pi-1", user);

		assertThat(instance.getWithIncident()).isFalse();
	}

	@Test
	void deleteProcessInstance_deletesTheInstance() throws Exception {
		engine.enqueueEmpty(204);

		processProvider.deleteProcessInstance("pi-1", user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("DELETE");
		assertThat(request.getPath()).endsWith("/process-instance/pi-1");
	}

	@Test
	void suspendProcessInstance_putsTheSuspendedFlag() throws Exception {
		engine.enqueueEmpty(204);

		processProvider.suspendProcessInstance("pi-1", Boolean.TRUE, user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("PUT");
		assertThat(request.getPath()).endsWith("/process-instance/pi-1/suspended");
		assertThat(request.getBody().readUtf8()).isEqualTo("{ \"suspended\": true }");
	}

	@Test
	void suspendProcessDefinition_sendsValidJsonWhenThereIsNoExecutionDate() throws Exception {
		engine.enqueueEmpty(204);

		processProvider.suspendProcessDefinition("id-1", Boolean.TRUE, Boolean.FALSE, null, user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("PUT");
		assertThat(request.getPath()).endsWith("/process-definition/id-1/suspended");
		JsonNode body = JSON.readTree(request.getBody().readUtf8());
		assertThat(body.get("suspended").asBoolean()).isTrue();
		assertThat(body.get("includeProcessInstances").asBoolean()).isFalse();
		// absent or JSON null: both mean "suspend now" to the engine
		assertThat(body.hasNonNull("executionDate")).isFalse();
	}

	@Test
	void suspendProcessDefinition_sendsTheExecutionDateAsAJsonString() throws Exception {
		engine.enqueueEmpty(204);

		processProvider.suspendProcessDefinition("id-1", Boolean.TRUE, Boolean.FALSE, "2026-01-01T10:00:00", user);

		JsonNode body = JSON.readTree(engine.take().getBody().readUtf8());
		assertThat(body.get("executionDate").isString()).isTrue();
		assertThat(body.get("executionDate").asString()).isEqualTo("2026-01-01T10:00:00");
	}

	/** A date with a quote cannot break out of its JSON string any more (CIB7-2806). */
	@Test
	void suspendProcessDefinition_escapesTheExecutionDate() throws Exception {
		engine.enqueueEmpty(204);

		processProvider.suspendProcessDefinition("id-1", Boolean.TRUE, Boolean.FALSE,
			"2026\",\"suspended\":false,\"x\":\"", user);

		JsonNode body = JSON.readTree(engine.take().getBody().readUtf8());
		assertThat(body.get("suspended").asBoolean()).isTrue();
		assertThat(body.get("executionDate").asString()).isEqualTo("2026\",\"suspended\":false,\"x\":\"");
		assertThat(body.has("x")).isFalse();
	}

	// ---------- counts and history ----------

	@Test
	void countProcessesInstancesHistory_postsTheFilterAndReadsTheCount() throws Exception {
		engine.enqueueJson("{\"count\":12}");

		Long count = processProvider.countProcessesInstancesHistory(new HashMap<>(), user);

		assertThat(count).isEqualTo(12L);
		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("POST");
		assertThat(request.getPath()).endsWith("/history/process-instance/count");
	}

	@Test
	void countProcessesInstancesRuntime_postsToTheRuntimeCountEndpoint() throws Exception {
		engine.enqueueJson("{\"count\":4}");

		assertThat(processProvider.countProcessesInstancesRuntime(new HashMap<>(), user)).isEqualTo(4L);
		assertThat(engine.takePath()).isEqualTo("/process-instance/count");
	}

	@Test
	void findHistoryProcessInstanceHistory_asksTheHistoryEndpoint() throws Exception {
		engine.enqueueJson("{\"id\":\"pi-1\",\"state\":\"COMPLETED\"}");

		HistoryProcessInstance instance = processProvider.findHistoryProcessInstanceHistory("pi-1", user);

		assertThat(instance.getState()).isEqualTo("COMPLETED");
		assertThat(engine.takePath()).isEqualTo("/history/process-instance/pi-1");
	}

	@Test
	void findProcessesInstancesHistoryById_searchesBusinessKeyAndInstanceIdForFreeText() throws Exception {
		engine.enqueueJson("[]");

		processProvider.findProcessesInstancesHistoryById(
			"id-1", Optional.empty(), Optional.empty(), 0, 50, "INV-42", user);

		String body = engine.take().getBody().readUtf8();
		assertThat(body).contains("\"orQueries\"")
			.contains("\"processInstanceBusinessKeyLike\":\"%INV-42%\"")
			.contains("\"processInstanceId\":\"INV-42\"");
	}

	@Test
	void findProcessesInstancesHistoryById_addsNoTextFilterForAnEmptySearch() throws Exception {
		engine.enqueueJson("[]");

		// a request parameter is a new String instance, not the interned "" literal (CIB7-2810)
		processProvider.findProcessesInstancesHistoryById(
			"id-1", Optional.empty(), Optional.empty(), 0, 50, new String(""), user);

		assertThat(engine.take().getBody().readUtf8()).doesNotContain("orQueries");
	}

	@Test
	void findProcessesInstancesHistoryById_addsNoTextFilterWithoutText() throws Exception {
		engine.enqueueJson("[]");

		processProvider.findProcessesInstancesHistoryById(
			"id-1", Optional.empty(), Optional.empty(), 0, 50, null, user);

		assertThat(engine.take().getBody().readUtf8()).doesNotContain("orQueries");
	}

	@Test
	void findProcessStatistics_asksForFailedJobsAndIncidents() throws Exception {
		engine.enqueueJson("[]");

		processProvider.findProcessStatistics("id-1", user);

		assertThat(engine.takePath())
			.isEqualTo("/process-definition/id-1/statistics?failedJobs=true&incidents=true");
	}

	@Test
	void findCalledProcessDefinitions_asksForTheStaticallyCalledDefinitions() throws Exception {
		engine.enqueueJson("[]");

		processProvider.findCalledProcessDefinitions("id-1", user);

		assertThat(engine.takePath())
			.isEqualTo("/process-definition/id-1/static-called-process-definitions");
	}

	@Test
	void fetchStartForm_asksForTheStartFormKey() throws Exception {
		engine.enqueueJson("{\"key\":\"embedded:app:forms/start.html\"}");

		processProvider.fetchStartForm("id-1", user);

		assertThat(engine.takePath()).isEqualTo("/process-definition/id-1/startForm");
	}
}
