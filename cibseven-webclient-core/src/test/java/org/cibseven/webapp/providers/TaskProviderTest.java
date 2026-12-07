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

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.config.WebclientJsonMapper;
import org.cibseven.webapp.rest.model.Task;
import org.cibseven.webapp.rest.model.TaskFiltering;
import org.cibseven.webapp.rest.model.TaskHistory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import tools.jackson.databind.ObjectMapper;

public class TaskProviderTest {

	private static final ObjectMapper JSON = WebclientJsonMapper.plain();

	private MockEngineRest engine;
	private TaskProvider taskProvider;
	private CIBUser user;

	@BeforeEach
	void setUp() throws Exception {
		engine = new MockEngineRest();
		taskProvider = engine.wire(new TaskProvider());
		user = MockEngineRest.user();
	}

	@AfterEach
	void tearDown() throws Exception {
		engine.close();
	}

	// ---------- lookup ----------

	@Test
	void findTasks_sortsNewestFirstAndAppendsTheFilter() throws Exception {
		engine.enqueueJson("[{\"id\":\"task-1\",\"name\":\"Approve invoice\"}]");

		Collection<Task> tasks = taskProvider.findTasks("&assignee=demo", user);

		assertThat(tasks).hasSize(1);
		assertThat(tasks.iterator().next().getName()).isEqualTo("Approve invoice");
		assertThat(engine.takePath()).isEqualTo("/task?sortBy=created&sortOrder=desc&assignee=demo");
	}

	@Test
	void findTasks_toleratesAMissingFilter() throws Exception {
		engine.enqueueJson("[]");

		taskProvider.findTasks(null, user);

		assertThat(engine.takePath()).isEqualTo("/task?sortBy=created&sortOrder=desc");
	}

	@Test
	void findTaskById_asksForTheTask() throws Exception {
		engine.enqueueJson("{\"id\":\"task-1\",\"name\":\"Approve invoice\"}");

		Task task = taskProvider.findTaskById("task-1", user);

		assertThat(task.getId()).isEqualTo("task-1");
		assertThat(engine.takePath()).isEqualTo("/task/task-1");
	}

	@Test
	void findTasksByProcessInstance_filtersByInstance() throws Exception {
		engine.enqueueJson("[]");

		taskProvider.findTasksByProcessInstance("pi-1", user);

		assertThat(engine.takePath()).isEqualTo("/task?processInstanceId=pi-1");
	}

	@Test
	void findTasksCount_postsTheFilterAndReadsTheCount() throws Exception {
		engine.enqueueJson("{\"count\":5}");

		Integer count = taskProvider.findTasksCount(new HashMap<>(), user);

		assertThat(count).isEqualTo(5);
		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("POST");
		assertThat(request.getPath()).endsWith("/task/count");
	}

	@Test
	void findTasksByProcessInstanceAsignee_filtersByTheAuthenticatedUser() throws Exception {
		engine.enqueueJson("[]");

		taskProvider.findTasksByProcessInstanceAsignee(
			Optional.of("pi-1"), Optional.empty(), user);

		String path = engine.takePath();
		assertThat(path).startsWith("/task?");
		assertThat(path).contains("processInstanceId=pi-1");
	}

	// ---------- rendered form ----------

	@Test
	void getRenderedForm_decodesUtf8WhenTheEngineDeclaresNoCharset() throws Exception {
		// engine-rest answers application/xhtml+xml without a charset (CIB7-2204)
		String form = "<form>\n  <label for=\"reason\">Begründung 姓名</label>\n</form>\n";
		engine.enqueueBytes(form.getBytes(StandardCharsets.UTF_8), "application/xhtml+xml");

		ResponseEntity<String> response = taskProvider.getRenderedForm("task-1", new HashMap<>(), user);

		assertThat(response.getBody()).isEqualTo(form);
		assertThat(engine.takePath()).startsWith("/task/task-1/rendered-form");
	}

	@Test
	void getRenderedForm_answersUtf8HtmlLikeTheDirectProvider() throws Exception {
		// CIB7-2206: the engine's media type and Content-Length are not forwarded
		String form = "<form><label>Begründung</label></form>";
		engine.enqueueBytes(form.getBytes(StandardCharsets.UTF_8), "application/xhtml+xml");

		ResponseEntity<String> response = taskProvider.getRenderedForm("task-1", new HashMap<>(), user);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.parseMediaType("text/html;charset=UTF-8"));
		// Spring computes the length of the bytes it writes when the header is absent
		assertThat(response.getHeaders().containsHeader(HttpHeaders.CONTENT_LENGTH)).isFalse();
	}

	@Test
	void getRenderedForm_honoursACharsetTheEngineDeclares() throws Exception {
		String form = "<form><label>Begründung</label></form>";
		engine.enqueueBytes(form.getBytes(StandardCharsets.ISO_8859_1), "application/xhtml+xml;charset=ISO-8859-1");

		ResponseEntity<String> response = taskProvider.getRenderedForm("task-1", new HashMap<>(), user);

		assertThat(response.getBody()).isEqualTo(form);
	}

	// ---------- assignment ----------

	@Test
	void setAssignee_claimsTheTaskForAUser() throws Exception {
		engine.enqueueJson("");

		taskProvider.setAssignee("task-1", "demo", user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("POST");
		assertThat(request.getPath()).endsWith("/task/task-1/assignee");
		assertThat(JSON.readTree(request.getBody().readUtf8())).isEqualTo(JSON.valueToTree(Map.of("userId", "demo")));
	}

	/** A user id with a quote cannot break out of its JSON string any more (CIB7-2806). */
	@Test
	void setAssignee_escapesTheUserId() throws Exception {
		engine.enqueueJson("");
		String userId = "demo\",\"other\":\"x";

		taskProvider.setAssignee("task-1", userId, user);

		assertThat(JSON.readTree(engine.take().getBody().readUtf8())).isEqualTo(JSON.valueToTree(Map.of("userId", userId)));
	}

	@Test
	void setAssignee_unclaimsOnTheLiteralStringNull() throws Exception {
		engine.enqueueJson("");

		// the webclient signals "no assignee" with the four characters n-u-l-l, not a null reference
		taskProvider.setAssignee("task-1", "null", user);

		var request = engine.take();
		assertThat(request.getPath()).endsWith("/task/task-1/unclaim");
		assertThat(request.getBody().readUtf8()).isEqualTo("{}");
	}

	@Test
	void claim_postsTheUserToTheEngine() throws Exception {
		engine.enqueueJson("");

		taskProvider.claim("task-1", "demo", user);

		var request = engine.take();
		assertThat(request.getPath()).endsWith("/task/task-1/claim");
		assertThat(request.getBody().readUtf8()).contains("\"userId\":\"demo\"");
	}

	@Test
	void claim_passesAMissingUserOnInsteadOfFailing() throws Exception {
		engine.enqueueJson("");

		// engine-rest accepts a null userId; failing here would turn a form's call into a 500
		taskProvider.claim("task-1", null, user);

		assertThat(engine.take().getBody().readUtf8()).contains("\"userId\":null");
	}

	@Test
	void delegate_passesAMissingUserOnInsteadOfFailing() throws Exception {
		engine.enqueueJson("");

		taskProvider.delegate("task-1", null, user);

		var request = engine.take();
		assertThat(request.getPath()).endsWith("/task/task-1/delegate");
		assertThat(request.getBody().readUtf8()).contains("\"userId\":null");
	}

	// ---------- task-local variable writes of embedded forms (CIB7-2757) ----------

	@Test
	void modifyLocalVariables_postsTheSdkBodyUnchanged() throws Exception {
		engine.enqueueEmpty(204);
		Map<String, Object> patch = new LinkedHashMap<>();
		patch.put("id", "task-1");
		patch.put("modifications", Map.of("payload", Map.of(
			"value", "{\"a\":1}", "type", "Object",
			"valueInfo", Map.of("objectTypeName", "java.util.HashMap", "serializationDataFormat", "application/json"))));
		patch.put("deletions", List.of("outdated"));

		taskProvider.modifyLocalVariables("task-1", patch, user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("POST");
		assertThat(request.getPath()).isEqualTo("/engine-rest/task/task-1/localVariables");
		// the serialized value and its valueInfo reach the engine as the form sent them
		assertThat(JSON.readTree(request.getBody().readUtf8())).isEqualTo(JSON.valueToTree(patch));
	}

	@Test
	void putLocalVariable_putsTheValueUnderTheEncodedName() throws Exception {
		engine.enqueueEmpty(204);
		Map<String, Object> variable = Map.of("value", "accept", "type", "String", "varId", "my decision");

		taskProvider.putLocalVariable("task-1", "my decision", variable, user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("PUT");
		assertThat(request.getPath()).isEqualTo("/engine-rest/task/task-1/localVariables/my%20decision");
		assertThat(JSON.readTree(request.getBody().readUtf8())).isEqualTo(JSON.valueToTree(variable));
	}

	@Test
	void deleteLocalVariable_deletesTheName() throws Exception {
		engine.enqueueEmpty(204);

		taskProvider.deleteLocalVariable("task-1", "my decision", user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("DELETE");
		assertThat(request.getPath()).isEqualTo("/engine-rest/task/task-1/localVariables/my%20decision");
	}

	/** A null reference unclaims like the literal "null" does. */
	@Test
	void setAssignee_unclaimsOnANullAssigneeReference() throws Exception {
		engine.enqueueJson("");

		taskProvider.setAssignee("task-1", null, user);

		var request = engine.take();
		assertThat(request.getPath()).endsWith("/task/task-1/unclaim");
		assertThat(request.getBody().readUtf8()).isEqualTo("{}");
	}

	@Test
	void update_sendsOnlyTheFieldsThatWereSet() throws Exception {
		engine.enqueueEmpty(204);
		Task task = new Task();
		task.setId("task-1");
		task.setName("new name");
		task.setAssignee("demo");

		taskProvider.update(task, user);

		var request = engine.take();
		assertThat(request.getMethod()).isEqualTo("PUT");
		assertThat(request.getPath()).endsWith("/task/task-1");
		String body = request.getBody().readUtf8();
		// unset fields are omitted so the engine does not clear them
		assertThat(body).contains("\"name\":\"new name\"").contains("\"assignee\":\"demo\"");
		assertThat(body).doesNotContain("description").doesNotContain("owner");
	}

	@Test
	void update_keepsThePriorityWhenSettingADueDate() throws Exception {
		engine.enqueueEmpty(204);
		Task task = new Task();
		task.setId("task-1");
		task.setPriority(73);
		task.setDue("2026-11-06T23:59:00.000+0100");

		taskProvider.update(task, user);

		// the engine replaces the whole task, so a priority left out of the body is stored as 0
		String body = engine.take().getBody().readUtf8();
		assertThat(body).contains("\"priority\":73").contains("\"due\":\"2026-11-06T23:59:00.000+0100\"");
	}

	// ---------- submitting ----------

	@Test
	void submit_postsAnEmptyVariableMap() throws Exception {
		engine.enqueueJson("");

		taskProvider.submit("task-1", user);

		var request = engine.take();
		assertThat(request.getPath()).endsWith("/task/task-1/submit-form");
		assertThat(request.getBody().readUtf8()).isEqualTo("{ \"variables\": {} }");
	}

	@Test
	void submit_postsTheGivenFormResultVerbatim() throws Exception {
		engine.enqueueJson("");

		taskProvider.submit("task-1", "{ \"variables\": { \"amount\": { \"value\": 42 } } }", user);

		assertThat(engine.take().getBody().readUtf8())
			.isEqualTo("{ \"variables\": { \"amount\": { \"value\": 42 } } }");
	}

	// ---------- forms ----------

	@Test
	void form_returnsTheTaskFormWhenItHasAKey() throws Exception {
		engine.enqueueJson("{\"key\":\"embedded:app:forms/approve.html\"}");

		Object form = taskProvider.form("task-1", user);

		assertThat(form).isNotInstanceOf(String.class);
		assertThat(engine.takePath()).isEqualTo("/task/task-1/form");
	}

	@Test
	void form_reportsAnEmptyTaskWhenTheFormHasNoKey() throws Exception {
		engine.enqueueJson("{}");

		assertThat(taskProvider.form("task-1", user)).isEqualTo("empty-task");
	}

	@Test
	void formReference_reportsAnEmptyTaskWhenThereIsNoFormReferenceVariable() throws Exception {
		engine.enqueueJson("{}");

		assertThat(taskProvider.formReference("task-1", user)).isEqualTo("empty-task");
		assertThat(engine.takePath()).isEqualTo("/task/task-1/form-variables?variableNames=formReference");
	}

	@Test
	void formReference_returnsTheVariableValue() throws Exception {
		engine.enqueueJson("{\"formReference\":{\"value\":\"my-form\",\"type\":\"String\"}}");

		assertThat(taskProvider.formReference("task-1", user)).isEqualTo("my-form");
	}

	// ---------- history ----------

	@Test
	void findTasksByProcessInstanceHistory_sortsByStartTimeDescending() throws Exception {
		engine.enqueueJson("[{\"id\":\"task-1\"}]");

		Collection<TaskHistory> tasks = taskProvider.findTasksByProcessInstanceHistory("pi-1", user);

		assertThat(tasks).hasSize(1);
		assertThat(engine.takePath())
			.isEqualTo("/history/task?processInstanceId=pi-1&sortBy=startTime&sortOrder=desc");
	}

	@Test
	void findTasksByDefinitionKeyHistory_filtersByBothInstanceAndDefinitionKey() throws Exception {
		engine.enqueueJson("[]");

		taskProvider.findTasksByDefinitionKeyHistory("approve", "pi-1", user);

		assertThat(engine.takePath())
			.isEqualTo("/history/task?processInstanceId=pi-1&taskDefinitionKey=approve");
	}

	@Test
	void findHistoryTasksCount_postsToTheHistoryCountEndpoint() throws Exception {
		engine.enqueueJson("{\"count\":8}");

		assertThat(taskProvider.findHistoryTasksCount(new HashMap<>(), user)).isEqualTo(8);
		assertThat(engine.takePath()).isEqualTo("/history/task/count");
	}

	@Test
	void getTaskCountByCandidateGroup_asksTheReportEndpoint() throws Exception {
		engine.enqueueJson("[{\"groupName\":\"sales\",\"taskCount\":3}]");

		taskProvider.getTaskCountByCandidateGroup(user);

		assertThat(engine.takePath()).isEqualTo("/task/report/candidate-group-count");
	}

	// ---------- filters ----------

	@Test
	void findTasksCountByFilter_postsTheFilteringToTheFilterCountEndpoint() throws Exception {
		engine.enqueueJson("{\"count\":2}");
		TaskFiltering filtering = new TaskFiltering();
		filtering.setActive(Boolean.TRUE);

		assertThat(taskProvider.findTasksCountByFilter("filter-1", user, filtering)).isEqualTo(2);

		var request = engine.take();
		assertThat(request.getPath()).endsWith("/filter/filter-1/count");
		assertThat(request.getBody().readUtf8()).contains("\"active\":true");
	}

	@Test
	void findTasksByFilter_pagesThroughTheFilterList() throws Exception {
		engine.enqueueJson("[{\"id\":\"task-1\"}]");
		engine.enqueueJson("[]");
		TaskFiltering filtering = new TaskFiltering();
		filtering.setActive(Boolean.TRUE);

		Collection<Task> tasks = taskProvider.findTasksByFilter(filtering, "filter-1", user, 0, 50);

		assertThat(tasks).hasSize(1);
		assertThat(engine.takePath()).isEqualTo("/filter/filter-1/list?firstResult=0&maxResults=50");
	}

	// ---------- process definition names (CIB7-2246) ----------

	@Test
	void findTasksByFilter_namesEachTaskAfterItsOwnDefinitionVersion() throws Exception {
		// short key: key:version:uuid; long key: the engine falls back to a plain UUID
		engine.enqueueJson("[{\"id\":\"t-v1\",\"processDefinitionId\":\"order:1:aaa\"},"
			+ "{\"id\":\"t-v2\",\"processDefinitionId\":\"order:2:bbb\"},"
			+ "{\"id\":\"t-v2b\",\"processDefinitionId\":\"order:2:bbb\"},"
			+ "{\"id\":\"t-long\",\"processDefinitionId\":\"4121d312-8699-11f1-8daa-467dad93c6d9\"},"
			+ "{\"id\":\"t-standalone\"}]");
		engine.enqueueJson("[{\"id\":\"order:1:aaa\",\"key\":\"order\",\"name\":\"Order (v1)\"},"
			+ "{\"id\":\"order:2:bbb\",\"key\":\"order\",\"name\":\"Order (v2)\"},"
			+ "{\"id\":\"4121d312-8699-11f1-8daa-467dad93c6d9\",\"key\":\"controlling-worklogs-pruefen\",\"name\":\"Worklogs prüfen\"}]");

		List<Task> tasks = List.copyOf(taskProvider.findTasksByFilter(new TaskFiltering(), "filter-1", user, 0, 50));

		assertThat(tasks).extracting(Task::getProcessDefinitionName)
			.containsExactly("Order (v1)", "Order (v2)", "Order (v2)", "Worklogs prüfen", null);
		engine.takePath();
		String lookup = engine.takePath();
		// one batched query for the distinct ids
		assertThat(lookup).startsWith("/process-definition?processDefinitionIdIn=")
			.contains("order:1:aaa").contains("order:2:bbb").contains("4121d312-8699-11f1-8daa-467dad93c6d9")
			.endsWith("&firstResult=0&maxResults=3");
		assertThat(engine.requestCount()).isEqualTo(2);
	}

	@Test
	void findTasksByFilter_asksForEachDefinitionOnlyOnce() throws Exception {
		engine.enqueueJson("[{\"id\":\"t-1\",\"processDefinitionId\":\"order:1:aaa\"}]");
		engine.enqueueJson("[{\"id\":\"order:1:aaa\",\"name\":\"Order (v1)\"}]");
		taskProvider.findTasksByFilter(new TaskFiltering(), "filter-1", user, 0, 50);

		engine.enqueueJson("[{\"id\":\"t-1\",\"processDefinitionId\":\"order:1:aaa\"},"
			+ "{\"id\":\"t-2\",\"processDefinitionId\":\"order:2:bbb\"}]");
		engine.enqueueJson("[{\"id\":\"order:2:bbb\",\"name\":\"Order (v2)\"}]");
		List<Task> tasks = List.copyOf(taskProvider.findTasksByFilter(new TaskFiltering(), "filter-1", user, 0, 50));

		assertThat(tasks).extracting(Task::getProcessDefinitionName).containsExactly("Order (v1)", "Order (v2)");
		engine.takePath();
		engine.takePath();
		engine.takePath();
		// the cached definition is not asked for again
		assertThat(engine.takePath()).contains("processDefinitionIdIn=order:2:bbb&");
		assertThat(engine.requestCount()).isEqualTo(4);
	}

	@Test
	void findTasksByFilter_stillAnswersWhenTheNamesCannotBeLoaded() throws Exception {
		engine.enqueueJson("[{\"id\":\"t-1\",\"processDefinitionId\":\"order:1:aaa\"}]");
		engine.enqueueEmpty(500);

		Collection<Task> tasks = taskProvider.findTasksByFilter(new TaskFiltering(), "filter-1", user, 0, 50);

		assertThat(tasks).hasSize(1);
		assertThat(tasks.iterator().next().getProcessDefinitionName()).isNull();
	}
}
