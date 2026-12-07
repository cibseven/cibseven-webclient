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

import java.io.UnsupportedEncodingException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.config.WebclientJsonMapper;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.rest.model.CandidateGroupTaskCount;
import org.cibseven.webapp.rest.model.IdentityLink;
import org.cibseven.webapp.rest.model.Process;
import org.cibseven.webapp.rest.model.ProcessVariables;
import org.cibseven.webapp.rest.model.Task;
import org.cibseven.webapp.rest.model.TaskFiltering;
import org.cibseven.webapp.rest.model.TaskForm;
import org.cibseven.webapp.rest.model.TaskHistory;
import org.cibseven.webapp.rest.model.Variable;
import org.cibseven.webapp.rest.model.VariableInstance;
import org.cibseven.webapp.providers.utils.ProcessDefinitionNameCache;
import org.cibseven.webapp.providers.utils.URLUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class TaskProvider extends SevenProviderBase implements ITaskProvider {

	@Autowired private IVariableProvider variableProvider;

	private final ObjectMapper objectMapper = WebclientJsonMapper.plain();

	private final ProcessDefinitionNameCache processDefinitionNames = new ProcessDefinitionNameCache();

	@Override
	public Collection<Task> findTasks(String filter, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task?sortBy=created&sortOrder=desc" + (filter!=null ? filter : "");
		return Arrays.asList(((ResponseEntity<Task[]>) doGet(url, Task[].class, user, false)).getBody());
	}

	@Override
	public Integer findTasksCount(Map<String, Object> filters, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/count";
		JsonNode body =  ((ResponseEntity<JsonNode>) doPost(url, filters, JsonNode.class, user)).getBody();
		if (body == null) {
			throw new NullPointerException();
		}
		return body.get("count").asInt();
	}

	@Override
	public Collection<Task> findTasksByProcessInstance(String processInstanceId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task?processInstanceId=" + processInstanceId;
		return Arrays.asList(((ResponseEntity<Task[]>) doGet(url, Task[].class, user, false)).getBody());		
	}

	@Override
	public Collection<Task> findTasksByProcessInstanceAsignee(Optional<String> processInstanceId, Optional<String> createdAfter, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task";
		try {
			url += "?assignee=" + URLEncoder.encode(user.getId(), StandardCharsets.UTF_8.toString());
			url += processInstanceId.isPresent() ? "&processInstanceId=" + processInstanceId.get() : "";
			if (createdAfter.isPresent()) {
				url += "&createdAfter=" + URLEncoder.encode(createdAfter.get(), StandardCharsets.UTF_8.toString());
			}
		} catch (UnsupportedEncodingException e) {
			throw new SystemException(e);
		}
		return Arrays.asList(((ResponseEntity<Task[]>) doGet(url, Task[].class, user, true)).getBody());
	}

	@Override
	public Task findTaskById(String id, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + id;
		return ((ResponseEntity<Task>) doGet(url, Task.class, user, false)).getBody();
	}

	@Override
	public void update(Task task, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + task.getId();

		ObjectNode taskUpdate = objectMapper.createObjectNode();

		if(task.getName() != null) taskUpdate.put("name", task.getName());
		if(task.getDescription() != null) taskUpdate.put("description", task.getDescription());
		taskUpdate.put("priority", task.getPriority());
		if(task.getAssignee() != null) taskUpdate.put("assignee", task.getAssignee());
		if(task.getOwner() != null) taskUpdate.put("owner", task.getOwner());
		if(task.getDelegationState() != null) taskUpdate.put("delegationState", task.getDelegationState());
		if(task.getDue() != null) taskUpdate.put("due", task.getDue().toString());
		if(task.getFollowUp() != null) taskUpdate.put("followUp", task.getFollowUp().toString());
		if(task.getParentTaskId() != null) taskUpdate.put("parentTaskId", task.getParentTaskId());
		if(task.getCaseInstanceId() != null) taskUpdate.put("caseInstanceId", task.getCaseInstanceId());
		if(task.getTenantId() != null) taskUpdate.put("tenantId", task.getTenantId());

		try {
			String filteredTask = objectMapper.writeValueAsString(taskUpdate);
			doPut(url, filteredTask, user);
		} catch (JacksonException e) {
			throw new SystemException(e);
		}
	}

	@Override
	public void claim(String taskId, String userId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/claim";
		// singletonMap, not Map.of: engine-rest accepts a null userId, Map.of throws on it
		doPost(url, Collections.singletonMap("userId", userId), String.class, user);
	}

	@Override
	public void delegate(String taskId, String userId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/delegate";
		doPost(url, Collections.singletonMap("userId", userId), String.class, user);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Override
	public Map<String, Object> findLocalVariables(String taskId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/localVariables";
		return ((ResponseEntity<Map>) doGet(url, Map.class, user, false)).getBody();
	}

	@Override
	public void modifyLocalVariables(String taskId, Map<String, Object> patch, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/localVariables";
		doPost(url, patch, String.class, user);
	}

	@Override
	public void putLocalVariable(String taskId, String variableName, Map<String, Object> variable, CIBUser user) {
		doPut(engineRestUri(user, "task", taskId, "localVariables", variableName), variable, user);
	}

	@Override
	public void deleteLocalVariable(String taskId, String variableName, CIBUser user) {
		doDelete(engineRestUri(user, "task", taskId, "localVariables", variableName), user);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Override
	public Collection<Map<String, Object>> findComments(String taskId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/comment";
		return Arrays.asList(((ResponseEntity<Map[]>) doGet(url, Map[].class, user, false)).getBody());
	}

	public void setAssignee(String taskId, String assignee, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId;

		// the webclient signals "no assignee" with the string "null"; a null reference means the same
		if (assignee == null || assignee.equals("null")) {
			doPost(url + "/unclaim", "{}", String.class, user);
			return;
		}
		// A map, so the user id is escaped by the serializer
		Map<String, Object> body = Map.of("userId", assignee);
		doPost(url + "/assignee", body, String.class, user);
	}

	@Override
	public void submit(String taskId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/submit-form";
		doPost(url, "{ \"variables\": {} }", String.class, user);
	}

	@Override
	public void submit(Task task, List<Variable> formResult, CIBUser user) {
		if (!formResult.isEmpty()) {
			variableProvider.submitVariables(task.getProcessInstanceId(), formResult, user, task.getProcessDefinitionId());
		}
		submit(task.getId(), user);
	}

	@Override
	public void submit(String taskId, String formResult, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/submit-form";	
		doPost(url, formResult, String.class, user);
	}

	@Override
	public Object formReference(String taskId, CIBUser user) {
		URI uri = engineRestUri(user, Map.of("variableNames", "formReference"), "task", taskId, "form-variables");
		ProcessVariables body = doGet(uri, ProcessVariables.class, user).getBody();
		if (body == null) {
			throw new NullPointerException();
		}
		Variable formReference = body.getFormReference();
		if (formReference == null) return new String("empty-task"); 
		else return formReference.getValue();
	}
	
	@Override
	public Object form(String taskId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/form";
		TaskForm taskForm = ((ResponseEntity<TaskForm>) doGet(url, TaskForm.class, user, false)).getBody();
		if (taskForm == null || taskForm.getKey() == null) {
			return "empty-task";
		}
		return taskForm;
	}

	@Override
	public Collection<Task> findTasksByFilter(TaskFiltering filters, String filterId, CIBUser user, Integer firstResult, Integer maxResults) {
		String url = getEngineRestUrl(user) + "/filter/" + filterId + "/list?firstResult=" + firstResult + "&maxResults=" + maxResults;
		try {
			List<Task> tasks = new ArrayList<>(Arrays.asList(((ResponseEntity<Task[]>) doPost(url, filters.json(), Task[].class, user)).getBody()));
			List<String> variableNames = filters.getVariableNames();
			if (variableNames != null && !variableNames.isEmpty()) {
				enrichTasksWithVariables(tasks, variableNames, user);
			}
			String engineRestUrl = getEngineRestUrl(user);
			processDefinitionNames.enrich(tasks, engineRestUrl, ids -> findProcessDefinitionNames(engineRestUrl, ids, user));
			return tasks;
		} catch (JacksonException e) {
			SystemException se = new SystemException(e);
			log.info("Exception in getTasksFiltered(...):", se);
			throw se;
		}
	}

	private Map<String, String> findProcessDefinitionNames(String engineRestUrl, Collection<String> ids, CIBUser user) {
		// not pre-encoded: doGet(..., false) quotes the query itself
		String url = engineRestUrl + "/process-definition?processDefinitionIdIn=" + String.join(",", ids)
			+ "&firstResult=0&maxResults=" + ids.size();
		Process[] definitions = ((ResponseEntity<Process[]>) doGet(url, Process[].class, user, false)).getBody();
		Map<String, String> names = new HashMap<>();
		if (definitions != null) {
			for (Process definition : definitions) names.put(definition.getId(), definition.getName());
		}
		return names;
	}

	private void enrichTasksWithVariables(List<Task> tasks, List<String> variableNames, CIBUser user) {
		List<String> processInstanceIds = tasks.stream()
			.map(Task::getProcessInstanceId)
			.filter(id -> id != null && !id.isEmpty())
			.distinct()
			.collect(Collectors.toList());

		if (processInstanceIds.isEmpty()) return;

		String url = getEngineRestUrl(user) + "/variable-instance?deserializeValues=false";
		Map<String, Object> body = new HashMap<>();
		body.put("processInstanceIdIn", processInstanceIds);
		body.put("orQueries", variableNames.stream()
			.map(name -> Map.<String, Object>of("variableName", name))
			.collect(Collectors.toList()));
		try {
			VariableInstance[] instances = doPost(url, body, VariableInstance[].class, user).getBody();
			if (instances == null) return;

			Map<String, Map<String, Object>> varsByInstance = new HashMap<>();
			Map<String, Map<String, String>> typesByInstance = new HashMap<>();
			for (VariableInstance vi : instances) {
				if (vi.getProcessInstanceId() != null) {
					Object displayValue = vi.getValue();
					if ("Object".equals(vi.getType()) && vi.getValueInfo() != null) {
						Object typeName = vi.getValueInfo().get("objectTypeName");
						if (typeName != null) displayValue = typeName;
					}
					varsByInstance
						.computeIfAbsent(vi.getProcessInstanceId(), k -> new HashMap<>())
						.put(vi.getName(), displayValue);
					typesByInstance
						.computeIfAbsent(vi.getProcessInstanceId(), k -> new HashMap<>())
						.put(vi.getName(), vi.getType());
				}
			}

			for (Task task : tasks) {
				if (task.getProcessInstanceId() != null) {
					task.setVariables(varsByInstance.getOrDefault(task.getProcessInstanceId(), new HashMap<>()));
					task.setVariableTypes(typesByInstance.getOrDefault(task.getProcessInstanceId(), new HashMap<>()));
				}
			}
		} catch (Exception e) {
			log.warn("Could not enrich tasks with variables: {}", e.getMessage());
		}
	}

	@Override
	public Integer findTasksCountByFilter(String filterId, CIBUser user, TaskFiltering filters) {
		String url = getEngineRestUrl(user) + "/filter/" + filterId + "/count";		
		try {
			JsonNode body =  ((ResponseEntity<JsonNode>) doPost(url, filters.json(), JsonNode.class, user)).getBody();
			if (body == null) {
				throw new NullPointerException();
			}
			return body.get("count").asInt();
		} catch (JacksonException e) {
			SystemException se = new SystemException(e);
			log.info("Exception in findTasksCountByFilter(...):", se);
			throw se;
		}
	}

	@Override
	public Collection<TaskHistory> findTasksByProcessInstanceHistory(String processInstanceId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/task?processInstanceId=" + processInstanceId + "&sortBy=startTime&sortOrder=desc";
		return Arrays.asList(((ResponseEntity<TaskHistory[]>) doGet(url, TaskHistory[].class, user, false)).getBody());
	}

	@Override
	public Collection<TaskHistory> findTasksByDefinitionKeyHistory(String taskDefinitionKey, String processInstanceId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/task?processInstanceId=" + processInstanceId + "&taskDefinitionKey=" + taskDefinitionKey;
		return Arrays.asList(((ResponseEntity<TaskHistory[]>) doGet(url, TaskHistory[].class, user, false)).getBody());				
	}

	@Override
	public Collection<Task> findTasksPost(Map<String, Object> data, CIBUser user) throws SystemException {
		String url = getEngineRestUrl(user) + "/task";
		return Arrays.asList(((ResponseEntity<Task[]>) doPost(url, data, Task[].class, user)).getBody());
	}

	@Override
	public Collection<IdentityLink> findIdentityLink(String taskId, Optional<String> type, CIBUser user) 
	{
		String url = getEngineRestUrl(user) + "/task/" + taskId	+ "/identity-links";

		String param = "";
		param += addQueryParameter(param, "type", type, true);

		url += param;

		return Arrays.asList(((ResponseEntity<IdentityLink[]>) doGet(url, IdentityLink[].class, user, false)).getBody());
	}

	@Override
	public void createIdentityLink(String taskId, Map<String, Object> data, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId	+ "/identity-links";
		doPost(url, data, null, user);
	}

	@Override
	public void deleteIdentityLink(String taskId, Map<String, Object> data, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId	+ "/identity-links/delete";
		doPost(url, data, null, user);
	}

	@Override
	public void handleBpmnError(String taskId, Map<String, Object> data, CIBUser user) throws SystemException {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/bpmnError";
		doPost(url, data, null, user);
	}

	@Override
	public void handleBpmnEscalation(String taskId, Map<String, Object> data, CIBUser user) throws SystemException {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/bpmnEscalation";
		doPost(url, data, null, user);
	}

	@Override
	public Collection<TaskHistory> findTasksByTaskIdHistory(String taskId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/task?taskId=" + taskId;
		return Arrays.asList(((ResponseEntity<TaskHistory[]>) doGet(url, TaskHistory[].class, user, false)).getBody());
	}

	@Override
	public ResponseEntity<byte[]> getDeployedForm(String taskId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/" + taskId + "/deployed-form";
		return doGetWithHeader(url, byte[].class, user, true, MediaType.APPLICATION_OCTET_STREAM);
	}

	@Override
	public ResponseEntity<String> getRenderedForm(String taskId, Map<String, Object> params, CIBUser user) {
		String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/task/" + taskId + "/rendered-form", params);
		return renderedFormResponse(doGetWithHeader(url, String.class, user, true, MediaType.ALL));
	}

	@Override
	public Integer findHistoryTasksCount(Map<String, Object> filters, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/task/count";
		JsonNode body = ((ResponseEntity<JsonNode>) doPost(url, filters, JsonNode.class, user)).getBody();
		if (body == null) {
			throw new NullPointerException();
		}
		return body.get("count").asInt();
	}

	@Override
	public Collection<TaskHistory> findHistoryTasks(Map<String, Object> filters,
			Optional<Integer> firstResult, Optional<Integer> maxResults, CIBUser user) {
		Map<String, Object> pagination = new HashMap<>();
		firstResult.ifPresent(value -> pagination.put("firstResult", value));
		maxResults.ifPresent(value -> pagination.put("maxResults", value));
		String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/history/task", pagination);
		return Arrays.asList(((ResponseEntity<TaskHistory[]>) doPost(url, filters, TaskHistory[].class, user)).getBody());
	}

	@Override
	public Collection<CandidateGroupTaskCount> getTaskCountByCandidateGroup(CIBUser user) {
		String url = getEngineRestUrl(user) + "/task/report/candidate-group-count";
		return Arrays.asList(((ResponseEntity<CandidateGroupTaskCount[]>) doGet(url, CandidateGroupTaskCount[].class, user, false)).getBody());
	}
}
