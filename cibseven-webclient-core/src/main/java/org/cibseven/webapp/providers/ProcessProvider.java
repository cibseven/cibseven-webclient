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
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.Comparator;
import java.util.function.Function;

import org.cibseven.webapp.Data;
import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.config.WebclientJsonMapper;
import org.cibseven.webapp.exception.ExpressionEvaluationException;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.exception.UnsupportedTypeException;
import org.cibseven.webapp.rest.model.EngineConfiguration;
import org.cibseven.webapp.rest.model.HistoryProcessInstance;
import org.cibseven.webapp.rest.model.HistoryStatistics;
import org.cibseven.webapp.rest.model.Incident;
import org.cibseven.webapp.rest.model.IncidentInfo;
import org.cibseven.webapp.rest.model.KeyTenant;
import org.cibseven.webapp.rest.model.Process;
import org.cibseven.webapp.rest.model.ProcessDefinitionInfo;
import org.cibseven.webapp.rest.model.ProcessDiagram;
import org.cibseven.webapp.rest.model.ProcessInstance;
import org.cibseven.webapp.rest.model.ProcessStart;
import org.cibseven.webapp.rest.model.ProcessStatistics;
import org.cibseven.webapp.rest.model.StartForm;
import org.cibseven.webapp.rest.model.TaskSorting;
import org.cibseven.webapp.rest.model.Variable;
import org.cibseven.webapp.providers.utils.URLUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
public class ProcessProvider extends SevenProviderBase implements IProcessProvider{

	 @Autowired private IIncidentProvider incidentProvider;
	 @Autowired private IEngineProvider engineProvider;

	/** engine-rest URLs known not to offer the filtered historic activity statistics query, keyed per engine. */
	private final Set<String> historicActivityStatisticsQueryUnsupported = ConcurrentHashMap.newKeySet();

	private String getHistoryLevel(CIBUser user) {
		EngineConfiguration engineConfig = IEngineProvider.isEngineUnspecified(user.getEngine())
				? engineProvider.getEffectiveDefaultEngineConfiguration()
				: engineProvider.getEngineConfiguration(user.getEngine());
		return engineConfig != null ? engineConfig.getHistoryLevel() : properties.getHistoryLevel();
	}

	@Override
	public Collection<Process> findProcesses(CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition?latestVersion=true&sortBy=name&sortOrder=desc";
		Collection<Process> processes = Arrays.asList(((ResponseEntity<Process[]>) doGet(url, Process[].class, user, false)).getBody());
		return processes;
	}

	@Override
	public Collection<Process> findProcessesWithInfo(CIBUser user) {

		// Get statistics for all process definitions in one call
		Map<String, Object> queryParams = new HashMap<>();
		queryParams.put("failedJobs", true);
		queryParams.put("incidents", true);
		Collection<ProcessStatistics> statisticsCollection = getProcessStatistics(queryParams, user);

		// Group by key and tenant ID to consolidate different versions
		List<ProcessStatistics> groupedStatistics = groupProcessStatisticsByKeyAndTenant(statisticsCollection);

		// Build Process objects directly from grouped ProcessStatistics
		return groupedStatistics.stream()
				.map(stats -> {
					Process process = new Process();
					ProcessDefinitionInfo definition = stats.getDefinition();

					// Copy fields from ProcessDefinitionInfo
					if (definition != null) {
						process.setId(definition.getId());
						process.setKey(definition.getKey());
						process.setCategory(definition.getCategory());
						process.setDescription(definition.getDescription());
						process.setName(definition.getName());
						process.setVersion(definition.getVersion() != null ? definition.getVersion().toString() : null);
						process.setResource(definition.getResource());
						process.setDeploymentId(definition.getDeploymentId());
						process.setDiagram(definition.getDiagram());
						process.setSuspended(definition.getSuspended() != null ? definition.getSuspended().toString() : null);
						process.setTenantId(definition.getTenantId());
						process.setVersionTag(definition.getVersionTag());
						process.setHistoryTimeToLive(definition.getHistoryTimeToLive());
						process.setStartableInTasklist(definition.getStartableInTasklist());
					}

					// Set aggregated statistics data
					process.setRunningInstances(stats.getInstances());
					// Calculate total incidents from all incident types
					long totalIncidents = stats.getIncidents() != null 
						? stats.getIncidents().stream().mapToLong(incident -> incident.getIncidentCount()).sum()
						: 0L;
					process.setIncidents(totalIncidents);

					// Set default values for fields not available in statistics
					process.setAllInstances(stats.getInstances()); // Same as running instances for now
					process.setCompletedInstances(0L); // Would need separate call to get completed instances

					return process;
				})
				.collect(Collectors.toList());
	}	

	@Override
	public Collection<Process> findProcessesWithFilters(String filters, CIBUser user) {
		try {
			String url = getEngineRestUrl(user) + "/process-definition?" + URLDecoder.decode(filters, StandardCharsets.UTF_8.toString());
			Collection<Process> processes = Arrays.asList(((ResponseEntity<Process[]>) doGet(url, Process[].class, user, false)).getBody());

			for(Process process : processes) {
				String urlInstances = getEngineRestUrl(user) + "/process-instance/count?processDefinitionId=" + process.getId();
				JsonNode body = ((ResponseEntity<JsonNode>) doGet(urlInstances, JsonNode.class, user, false)).getBody();
				if (body == null) {
					throw new NullPointerException();
				}
				process.setRunningInstances(body.get("count").asLong());
			}

			return processes;
		} catch (Exception e) {
			throw new SystemException(e);
		}

	}	

	@Override
	public Map<String, String> findProcessDefinitionNames(Collection<String> ids, CIBUser user) {
		// one query for all ids; not pre-encoded: doGet(..., false) quotes the query itself
		String url = getEngineRestUrl(user) + "/process-definition?processDefinitionIdIn=" + String.join(",", ids)
			+ "&firstResult=0&maxResults=" + ids.size();
		Process[] definitions = ((ResponseEntity<Process[]>) doGet(url, Process[].class, user, false)).getBody();
		Map<String, String> names = new HashMap<>();
		if (definitions != null) {
			for (Process definition : definitions) names.put(definition.getId(), definition.getName());
		}
		return names;
	}

	@Override
	public Process findProcessByDefinitionKey(String key, String tenantId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition/key/" + key;
		url += tenantId != null ? ("/tenant-id/" + tenantId) : "";
		return ((ResponseEntity<Process>) doGet(url, Process.class, user, false)).getBody();		
	}

	@Override
	public Collection<Process> findProcessVersionsByDefinitionKey(String key, String tenantId, Optional<Boolean> lazyLoad, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition?key=" + key + "&sortBy=version&sortOrder=desc";
		url += tenantId != null ? ("&tenantIdIn=" + tenantId) : "&withoutTenantId=true";
		Collection<Process> processes = Arrays.asList(((ResponseEntity<Process[]>) doGet(url, Process[].class, user, false)).getBody());		

		// A missing parameter means lazy, as the frontend defaults do. Enriching here costs three
		// history counts per version, so an unset parameter must not be the expensive case.
		if (lazyLoad.isPresent() && !lazyLoad.get()) {
			Map<String, Long> incidentsById = countIncidentsByDefinitionId(key, tenantId, user);
			for(Process process : processes) {
				process.setIncidents(incidentsById.getOrDefault(process.getId(), 0L));
				process.setDeploymentTime(findDeploymentTime(process.getDeploymentId(), user));

				String urlInstances = getEngineRestUrl(user) + "/history/process-instance/count?processDefinitionId=" + process.getId();

				JsonNode body = ((ResponseEntity<JsonNode>) doGet(urlInstances, JsonNode.class, user, false)).getBody();
				if (body == null)
					throw new NullPointerException();
				process.setAllInstances(body.get("count").asLong());

				urlInstances = getEngineRestUrl(user) + "/history/process-instance/count?unfinished=true&processDefinitionId=" + process.getId();

				body = ((ResponseEntity<JsonNode>) doGet(urlInstances, JsonNode.class, user, false)).getBody();
				if (body == null)
					throw new NullPointerException();
				process.setRunningInstances(body.get("count").asLong());

				urlInstances = getEngineRestUrl(user) + "/history/process-instance/count?completed=true&processDefinitionId=" + process.getId();
				body = ((ResponseEntity<JsonNode>) doGet(urlInstances, JsonNode.class, user, false)).getBody();
				if (body == null)
					throw new NullPointerException();
				process.setCompletedInstances(body.get("count").asLong());
			}
		}
		return processes;
	}

	/**
	 * Open incidents per version, from one incident query filtered by key. Asked directly, as the incident
	 * provider fetches the root cause of each incident. There is no withoutTenantId on incidents: the ones
	 * of other tenants are dropped when matched by definition id.
	 */
	private Map<String, Long> countIncidentsByDefinitionId(String key, String tenantId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/incident?processDefinitionKeyIn=" + key + (tenantId != null ? "&tenantIdIn=" + tenantId : "");
		JsonNode incidents = ((ResponseEntity<JsonNode>) doGet(url, JsonNode.class, user, false)).getBody();
		Map<String, Long> incidentsById = new HashMap<>();
		if (incidents != null)
			incidents.forEach(incident -> incidentsById.merge(incident.path("processDefinitionId").asString(), 1L, Long::sum));
		return incidentsById;
	}

	/** The engine has no deployment time on the process definition; left out when the deployment cannot be read. */
	private String findDeploymentTime(String deploymentId, CIBUser user) {
		if (deploymentId == null)
			return null;
		try {
			JsonNode deployment = ((ResponseEntity<JsonNode>) doGet(getEngineRestUrl(user) + "/deployment/" + deploymentId, JsonNode.class, user, false)).getBody();
			return deployment != null && deployment.hasNonNull("deploymentTime") ? deployment.get("deploymentTime").asString() : null;
		} catch (RuntimeException e) {
			log.debug("Deployment time of {} not available: {}", deploymentId, e.getMessage());
			return null;
		}
	}

	@Override
	public Process findProcessById(String id, Optional<Boolean> extraInfo, CIBUser user) throws SystemException {
		String url = getEngineRestUrl(user) + "/process-definition/" + id;
		Process process = ((ResponseEntity<Process>) doGet(url, Process.class, user, false)).getBody();
		if (process == null)
			throw new NullPointerException();

		if (extraInfo.isPresent() && extraInfo.get()) {

			// all instances
			String urlInstances = getEngineRestUrl(user) + "/history/process-instance/count?processDefinitionId=" + id;
			JsonNode body = ((ResponseEntity<JsonNode>) doGet(urlInstances, JsonNode.class, user, false)).getBody();
			if (body == null)
				throw new NullPointerException();
			process.setAllInstances(body.get("count").asLong());

			// running instances
			// should be fetched from runtime api, due to:
			// - when historyLevel is none, no history is recorded
			// - it could be faster when a lot of instances are completed in the past
			urlInstances = getEngineRestUrl(user) + "/process-instance/count?processDefinitionId=" + process.getId();
			body = ((ResponseEntity<JsonNode>) doGet(urlInstances, JsonNode.class, user, false)).getBody();;
			if (body == null)
				throw new NullPointerException();
			process.setRunningInstances(body.get("count").asLong());

			// completed instances
			urlInstances = getEngineRestUrl(user) + "/history/process-instance/count?completed=true&processDefinitionId=" + process.getId();
			body = ((ResponseEntity<JsonNode>) doGet(urlInstances, JsonNode.class, user, false)).getBody();;
			if (body == null)
				throw new NullPointerException();
			process.setCompletedInstances(body.get("count").asLong());
		}

		return process;
	}

	@Override
	public Collection<ProcessInstance> findProcessesInstances(String key, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-instance?processDefinitionKey=" + key;
		Collection<ProcessInstance> result = Arrays.asList(((ResponseEntity<ProcessInstance[]>) doGet(url, ProcessInstance[].class, user, false)).getBody());	
		addWithIncidentsInfo(result, false, user);
		return result;
	}

	@Override
	public Collection<ProcessInstance> findCurrentProcessesInstances(Map<String, Object> data, Optional<Integer> firstResult, Optional<Integer> maxResults, CIBUser user) {
		// 1. Build Query Parameters safely
		Map<String, Object> queryParams = new HashMap<String, Object>();
		if (firstResult.isPresent()) queryParams.put("firstResult", firstResult.get());
		if (maxResults.isPresent()) queryParams.put("maxResults", maxResults.get());
		String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/process-instance", queryParams);

		// 2. Fetch initial results
		Collection<ProcessInstance> result = Arrays.asList(((ResponseEntity<ProcessInstance[]>) doPost(url, data, ProcessInstance[].class, user)).getBody());
		boolean alreadyAllWithIncident = Boolean.TRUE.equals(data.get("withIncident"));

		// 3. Update 'withIncident' flag for each instance in result
		addWithIncidentsInfo(result, alreadyAllWithIncident, user);
		return result;
	}

	private void addWithIncidentsInfo(Collection<ProcessInstance> result, boolean alreadyAllWithIncident, CIBUser user) {
		if (result.isEmpty()) {
			return;
		}

		if (!alreadyAllWithIncident) {
			result.forEach(i -> 
				i.setWithIncident(Boolean.FALSE)
			);

			// 1. Create an O(1) Lookup Map to eliminate the nested stream loop
			Map<String, ProcessInstance> resultMap = result.stream().collect(Collectors.toMap(ProcessInstance::getId, Function.identity()));

			// 2. Request only instances with incidents
			// fetch all instances once again by their ID but now with withIncident = true, let's check which have incidents
			Map<String, Object> dataWithIncident = new HashMap<String, Object>();
			dataWithIncident.put("withIncident", Boolean.TRUE);
			dataWithIncident.put("processInstanceIds", result.stream().map(i -> i.getId()).toList());

			String urlWithIncident = getEngineRestUrl(user) + "/process-instance";
			Collection<ProcessInstance> instancesWithIncident = Arrays.asList(((ResponseEntity<ProcessInstance[]>) doPost(urlWithIncident, dataWithIncident, ProcessInstance[].class, user)).getBody());

			// 3. Update 'withIncident' flag for each instance in result
			instancesWithIncident.forEach(incidentInstance -> {
				// 5. Instantly match using the Map
				ProcessInstance originalInstance = resultMap.get(incidentInstance.getId());
				if (originalInstance != null) {
					originalInstance.setWithIncident(Boolean.TRUE);
				}
			});
		}
		else {
			result.forEach(i -> 
				i.setWithIncident(Boolean.TRUE)
			);
		}
	}

	@Override
	public Collection<HistoryProcessInstance> findProcessesInstancesRuntime(Map<String, Object> data, Optional<Integer> firstResult, Optional<Integer> maxResults, CIBUser user) {
		// the two-call approach (runtime → history) is fundamentally the right design
		// since "/process-instance" has runtime-specific filters not available in the history API.

		// fetch runtime instances
		Map<String, Object> queryParams = new HashMap<String, Object>();
		if (firstResult.isPresent()) queryParams.put("firstResult", firstResult.get());
		if (maxResults.isPresent()) queryParams.put("maxResults", maxResults.get());
		String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/process-instance", queryParams);
		Collection<ProcessInstance> processes = Arrays.asList(((ResponseEntity<ProcessInstance[]>) doPost(url, data, ProcessInstance[].class, user)).getBody());

		String historyLevel = getHistoryLevel(user);
		boolean historyLevelNone = "none".equals(historyLevel);

		if (historyLevelNone) {
			Collection<HistoryProcessInstance> historicInstances = processes.stream().map(i -> {
				HistoryProcessInstance hi = new HistoryProcessInstance();
				hi.setId(i.getId());
				hi.setProcessDefinitionId(i.getDefinitionId());
				hi.setBusinessKey(i.getBusinessKey());
				hi.setCaseInstanceId(i.getCaseInstanceId());
				hi.setTenantId(i.getTenantId());

				if (Boolean.TRUE.equals(i.getEnded())) {
					hi.setState("COMPLETED");
				}
				else if (Boolean.TRUE.equals(i.getSuspended())) {
					hi.setState("SUSPENDED");
				}
				else {
					hi.setState("ACTIVE");
				}

				return hi;
			}).toList();

			// get definition ids of runtime instances
			List<String> processDefinitionIds = processes.stream().map(ProcessInstance::getDefinitionId).distinct().toList();
			if (!processDefinitionIds.isEmpty()) {
				// enrich with definition info
				Map<String, Object> definitionParams = new HashMap<>();
				definitionParams.put("processDefinitionIdIn", String.join(",", processDefinitionIds));
				String definitionsUrl = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/process-definition", definitionParams);
				Collection<Process> processDefinitions = Arrays.asList(
						((ResponseEntity<Process[]>) doGet(definitionsUrl, Process[].class, user, false)).getBody());

				processDefinitions.forEach(definition -> {
					historicInstances.forEach(i -> {
						if (i.getProcessDefinitionId().equals(definition.getId())) {
							i.setProcessDefinitionKey(definition.getKey());
							i.setProcessDefinitionName(definition.getName());
							i.setProcessDefinitionVersion(definition.getVersion());
						}
					});
				});
			}

			return historicInstances;
		}

		// get ids of runtime instances
		List<String> processInstanceIds = processes.stream().map(ProcessInstance::getId).collect(Collectors.toList());
		if (processInstanceIds.isEmpty()) {
			return Collections.emptyList();
		}

		// Note: Between the two calls, a runtime instance could complete.
		// The history call will still find it (history is permanent),
		// but state in the result may be COMPLETED instead of ACTIVE.
		// This is usually acceptable but worth being aware of.

		// fetch history for those ids to get full info
		Map<String, Object> dataHistory = new HashMap<>();
		dataHistory.put("processInstanceIds", processInstanceIds);
		dataHistory.put("fetchIncidents", Boolean.TRUE);

		Integer firstResult0 = 0;
		Collection<HistoryProcessInstance> historicInstances = findProcessesInstancesHistory(dataHistory, Optional.of(firstResult0), maxResults, user);

		// sort [historicInstances] like they are inside [processInstanceIds]
		historicInstances = historicInstances.stream()
				.sorted(Comparator.comparingInt(h -> processInstanceIds.indexOf(h.getId())))
				.collect(Collectors.toList());

		return historicInstances;
	}

	@Override
	public ProcessDiagram fetchDiagram(String id, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition/" + id + "/xml";
		return ((ResponseEntity<ProcessDiagram>) doGet(url, ProcessDiagram.class, user, false)).getBody();
	}

	@Override
	public StartForm fetchStartForm(String processDefinitionId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition/" + processDefinitionId + "/startForm";
		return ((ResponseEntity<StartForm>) doGet(url, StartForm.class, user, false)).getBody();
	}

	@Override
	public Data downloadBpmn(String id, String fileName, CIBUser user) {
		ProcessDiagram diagram = fetchDiagram(id, user);
			ByteArrayResource resource = new ByteArrayResource(diagram.getBpmn20Xml().getBytes(StandardCharsets.UTF_8));
			return new Data(fileName, "application/bpmn+xml", resource, resource.contentLength());
	}

	@Override
	public void suspendProcessInstance(String processInstanceId, Boolean suspend, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-instance/" + processInstanceId + "/suspended";
		doPut(url, "{ \"suspended\": " + suspend + " }", user);
	}

	@Override
	public void deleteProcessInstance(String processInstanceId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-instance/" + processInstanceId;
		doDelete(url, user);
	}

	@Override
	public void suspendProcessDefinition(String processDefinitionId, Boolean suspend, Boolean includeProcessInstances, String executionDate, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition/" + processDefinitionId + "/suspended";
		// A map, so the execution date is quoted and escaped by the serializer; null means "now"
		Map<String, Object> body = new HashMap<>();
		body.put("suspended", suspend);
		body.put("includeProcessInstances", includeProcessInstances);
		body.put("executionDate", executionDate);
		doPut(url, body, user);
	}	

	@Override
	public ProcessStart startProcess(String processDefinitionKey, String tenantId, Map<String, Object> data, CIBUser user) throws SystemException, UnsupportedTypeException, ExpressionEvaluationException {
		String url = getEngineRestUrl(user) + "/process-definition/key/" + processDefinitionKey;
		url += (tenantId != null ? ("/tenant-id/" + tenantId) : "") + "/start";
		return ((ResponseEntity<ProcessStart>) doPost(url, data, ProcessStart.class, user)).getBody();
	}

	@Override
	public ProcessStart submitForm(String processDefinitionKey, String tenantId, Map<String, Object> data, CIBUser user) throws SystemException, UnsupportedTypeException, ExpressionEvaluationException {
		// Used by Webdesk
		String url = getEngineRestUrl(user) + "/process-definition/key/" + processDefinitionKey;
		url += (tenantId != null ? ("/tenant-id/" + tenantId) : "") + "/submit-form";
		return ((ResponseEntity<ProcessStart>) doPost(url, data, ProcessStart.class, user)).getBody();
	}

	@Override
	public ProcessStart submitForm(String processDefinitionId, String formResult, CIBUser user) throws SystemException, UnsupportedTypeException, ExpressionEvaluationException {
		String url = getEngineRestUrl(user) + "/process-definition/" + processDefinitionId + "/submit-form";
		return doPost(url, formResult, ProcessStart.class, user).getBody();
	}

	@Override
	public Collection<ProcessStatistics> findProcessStatistics(String processId, CIBUser user) throws SystemException, UnsupportedTypeException, ExpressionEvaluationException {
		String url = getEngineRestUrl(user) + "/process-definition/" + processId + "/statistics?failedJobs=true&incidents=true";
		return Arrays.asList(((ResponseEntity<ProcessStatistics[]>) doGet(url, ProcessStatistics[].class, user, false)).getBody());
	}

  @Override
  public Collection<ProcessStatistics> getProcessStatistics(Map<String, Object> queryParams, CIBUser user) {
    String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/process-definition/statistics", queryParams);
    return Arrays.asList(((ResponseEntity<ProcessStatistics[]>) doGet(url, ProcessStatistics[].class, user, true)).getBody());
  }

	@Override
	public HistoryProcessInstance findHistoryProcessInstanceHistory(String processInstanceId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/process-instance/" + processInstanceId;
		return ((ResponseEntity<HistoryProcessInstance>) doGet(url, HistoryProcessInstance.class, user, false)).getBody();
	}

	@Override
	public Collection<HistoryProcessInstance> findProcessesInstancesHistory(Map<String, Object> data,
			Optional<Integer> firstResult, Optional<Integer> maxResults, CIBUser user) {
		Map<String, Object> queryParams = new HashMap<String, Object>();
		if (firstResult.isPresent()) queryParams.put("firstResult", firstResult.get());
		if (maxResults.isPresent()) queryParams.put("maxResults", maxResults.get());
		String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/history/process-instance", queryParams);
		Collection<HistoryProcessInstance> processes = Arrays.asList(((ResponseEntity<HistoryProcessInstance[]>) doPost(url, data, HistoryProcessInstance[].class, user)).getBody());

		// Check if caller wants incident handling
		Boolean fetchIncidents = (Boolean) data.get("fetchIncidents");
		if (fetchIncidents != null && fetchIncidents) {
			String processDefinitionId = (String) data.get("processDefinitionId");
			if (processDefinitionId == null && processes != null) {
				// No processDefinitionId — fetch incidents per instance (e.g. called from findProcessesInstancesRuntime)
				processes.forEach(p -> {
					p.setIncidents(incidentProvider.findIncidentByInstanceId(p.getId(), user));
				});
			} else if (processDefinitionId != null) {
				@SuppressWarnings("unchecked")
				List<String> activityIdIn = (List<String>) data.get("activeActivityIdIn");

				// Handle case where no processes found with activity filter - fallback to incident-based search
				if ((processes == null || processes.isEmpty()) && activityIdIn != null && !activityIdIn.isEmpty()) {
					String activityId = activityIdIn.get(0);
					Collection<Incident> incidents = incidentProvider.fetchIncidentsByInstanceAndActivityId(processDefinitionId, activityId, user);

					if (incidents != null && !incidents.isEmpty()) {
						Map<String, List<Incident>> incidentsByProcessInstance = incidents.stream()
							.collect(Collectors.groupingBy(Incident::getProcessInstanceId));

						Set<String> processInstanceIds = incidentsByProcessInstance.keySet();

						// Create new query for process instances with incidents
						Map<String, Object> dataIdIn = new HashMap<>(data);
						dataIdIn.put("processInstanceIdIn", processInstanceIds);
						dataIdIn.remove("activeActivityIdIn"); // Remove activity filter for fallback search

						processes = Arrays.asList(
							((ResponseEntity<HistoryProcessInstance[]>) doPost(url, dataIdIn, HistoryProcessInstance[].class, user)).getBody()
						);

						// Associate incidents with process instances
						processes.forEach(p -> p.setIncidents(incidentsByProcessInstance.getOrDefault(p.getId(), Collections.emptyList())));
					}
				} else if (processes != null) {
					// For regular queries, fetch incidents for all returned processes
					processes.forEach(p -> {
						p.setIncidents(incidentProvider.findIncidentByInstanceId(p.getId(), user));
					});
				}
			}
		}

		return processes;
	}

	@Override
	public Collection<HistoryProcessInstance> findProcessesInstancesHistory(String key, Optional<Boolean> active, 
			Integer firstResult, Integer maxResults, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/process-instance?processDefinitionKey=" + key;
		if (active.isPresent()) {
			url += (active.get()) ? "&unfinished=true" : "&finished=true";
		}
		url += "&firstResult=" + firstResult + "&maxResults=" + maxResults;
		return Arrays.asList(((ResponseEntity<HistoryProcessInstance[]>) doGet(url, HistoryProcessInstance[].class, user, false)).getBody());	
	}

	@Override
	public Collection<HistoryProcessInstance> findProcessesInstancesHistoryById(String id, Optional<String> activityId, Optional<Boolean> active, 
			Integer firstResult, Integer maxResults, String text, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/process-instance?processDefinitionId=" + id;
		Map<String, Object> data = new HashMap<String, Object>();
		List<TaskSorting> sorting = Arrays.asList(new TaskSorting("startTime", "desc"));
		data.put("sorting", sorting);
		if (text != null && !text.isEmpty()) {
			Map<String, Object> orQueries = new HashMap<String, Object>();
			orQueries.put("processInstanceBusinessKeyLike", "%" + text + "%");
			orQueries.put("processInstanceId", text);
			data.put("orQueries", Arrays.asList(orQueries));
		}
		if (active.isPresent()) {
			url += (active.get()) ? data.put("unfinished", true) : data.put("finished", true);
		}
		if (activityId.isPresent() && !activityId.get().isEmpty()) {
			data.put("activeActivityIdIn", Arrays.asList(activityId.get()));
		}
		url += "&firstResult=" + firstResult + "&maxResults=" + maxResults;
		data.put("processDefinitionId", id);
		ObjectMapper objectMapper = WebclientJsonMapper.plain();
		String body = "";
		try {
			body = objectMapper.writeValueAsString(data);
		} catch (JacksonException e) {
			throw new SystemException(e);
		}
		//findIncident
		Collection<HistoryProcessInstance> processes = Arrays.asList(((ResponseEntity<HistoryProcessInstance[]>) doPost(url, body, HistoryProcessInstance[].class, user)).getBody());

		if ((processes == null || processes.isEmpty()) && activityId.isPresent() && !activityId.get().isEmpty()) {
			Collection<Incident> incidents = incidentProvider.fetchIncidentsByInstanceAndActivityId(id, activityId.get(), user);
		    if (incidents != null && !incidents.isEmpty()) {
		        Map<String, List<Incident>> incidentsByProcessInstance = incidents.stream()
		            .collect(Collectors.groupingBy(Incident::getProcessInstanceId));

		        Set<String> processInstanceIds = incidentsByProcessInstance.keySet();

		        Map<String, Object> dataIdIn = new HashMap<>();
		        dataIdIn.put("processInstanceIdIn", processInstanceIds);
		        dataIdIn.put("processDefinitionId", id);
		        dataIdIn.put("firstResult", firstResult);
		        dataIdIn.put("maxResults", maxResults);
		        dataIdIn.put("sorting", sorting);

		        String bodyIdIn = "";
		        try {
		        	bodyIdIn = objectMapper.writeValueAsString(dataIdIn);
		        } catch (JacksonException e) {
		            throw new SystemException(e);
		        }

		        processes = Arrays.asList(
		            ((ResponseEntity<HistoryProcessInstance[]>) doPost(url, bodyIdIn, HistoryProcessInstance[].class, user)).getBody()
		        );
		        processes.forEach(p -> p.setIncidents(incidentsByProcessInstance.getOrDefault(p.getId(), Collections.emptyList())));
		    }
		} else if (processes != null) {
			processes.forEach(p -> {
				p.setIncidents(incidentProvider.findIncidentByInstanceId(p.getId(), user));
			});
		}

		return processes;
	}

	@Override
	public Long countProcessesInstancesHistory(Map<String, Object> filters, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/process-instance/count";
		JsonNode body = ((ResponseEntity<JsonNode>) doPost(url, filters, JsonNode.class, user)).getBody();
		if (body == null) {
			throw new NullPointerException();
		}
		return body.get("count").asLong();
	}

	@Override
	public Long countProcessesInstancesRuntime(Map<String, Object> filters, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-instance/count";
		JsonNode body = ((ResponseEntity<JsonNode>) doPost(url, filters, JsonNode.class, user)).getBody();
		if (body == null) {
			throw new NullPointerException();
		}
		return body.get("count").asLong();
	}

	@Override
	public ProcessInstance findProcessInstance(String processInstanceId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-instance/" + processInstanceId;
		ProcessInstance instance = ((ResponseEntity<ProcessInstance>) doGet(url, ProcessInstance.class, user, false)).getBody();

		if (instance != null) {
			Collection<ProcessInstance> asList = List.of(instance);
			addWithIncidentsInfo(asList, false, user);
		}

		return instance;
	}

	private Variable fetchProcessInstanceVariableImpl(String processInstanceId, String variableName, boolean deserializeValue, CIBUser user) throws SystemException  {
		URI uri = engineRestUri(user, Map.of("deserializeValue", deserializeValue), "process-instance", processInstanceId, "variables", variableName);
		return doGet(uri, Variable.class, user).getBody();
	}

	@Override
	public Variable fetchProcessInstanceVariable(String processInstanceId, String variableName, boolean deserializeValue, CIBUser user) throws SystemException  {
		Variable variableSerialized = fetchProcessInstanceVariableImpl(processInstanceId, variableName, false, user);
		Variable variableDeserialized = fetchProcessInstanceVariableImpl(processInstanceId, variableName, true, user);

		if (deserializeValue) {
			variableDeserialized.setValueSerialized(variableSerialized.getValue());
			variableDeserialized.setValueDeserialized(variableDeserialized.getValue());
			return variableDeserialized;
		}
		else {
			variableSerialized.setValueSerialized(variableSerialized.getValue());
			variableSerialized.setValueDeserialized(variableDeserialized.getValue());
			return variableSerialized;
		}
	}
	
	@Override
	public Collection<Process> findCalledProcessDefinitions(String processDefinitionId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition/" + processDefinitionId + "/static-called-process-definitions";

		return Arrays.asList(((ResponseEntity<Process[]>) doGet(url, Process[].class, user, false)).getBody());
	}

	@Override
	public ResponseEntity<byte[]> getDeployedStartForm(String processDefinitionId, CIBUser user) {
		String url = getEngineRestUrl(user) + "/process-definition/" + processDefinitionId + "/deployed-start-form";
		return doGetWithHeader(url, byte[].class, user, true, MediaType.APPLICATION_OCTET_STREAM);
	}

	@Override
	public ResponseEntity<String> getRenderedForm(String processDefinitionId, Map<String, Object> params, CIBUser user) {
		String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/process-definition/" + processDefinitionId + "/rendered-form", params);
		return renderedFormResponse(doGetWithHeader(url, String.class, user, true, MediaType.ALL));
	}

	@Override
	public void updateHistoryTimeToLive(String id, Map<String, Object> data, CIBUser user) {
		try {
			String url = getEngineRestUrl(user) + "/process-definition/" + id + "/history-time-to-live";
			doPut(url, data, user);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		}
	}

	@Override
	public void deleteProcessInstanceFromHistory(String id, CIBUser user) {
		String url = getEngineRestUrl(user) + "/history/process-instance/" + id;
		doDelete(url, user);
	}

	@Override
	public void deleteProcessDefinition(String id, Optional<Boolean> cascade, CIBUser user) {
		boolean cascadeVal = cascade.orElse(true);
		String url = getEngineRestUrl(user) + "/process-definition/" + id + "?cascade=" + cascadeVal;
		doDelete(url, user);
	}

	/**
	 * Groups ProcessStatistics by key and tenant ID, consolidating different versions
	 * of the same process definition into a single aggregated statistic.
	 * 
	 * @param processStatistics Collection of ProcessStatistics to group
	 * @return List of grouped ProcessStatistics with aggregated values
	 */
	public List<ProcessStatistics> groupProcessStatisticsByKeyAndTenant(Collection<ProcessStatistics> processStatistics) {
		return groupProcessStatisticsByKeyAndTenantImpl(processStatistics);
	}
	
	@Override
	public Collection<HistoryStatistics> fetchHistoricActivityStatistics(String id, Map<String, Object> params, CIBUser user) {
	    String url = URLUtils.buildUrlWithParams(getEngineRestUrl(user) + "/history/process-definition/" + id + "/statistics", params);
	    ResponseEntity<HistoryStatistics[]> response = doGet(url, HistoryStatistics[].class, user, true);
	    return Arrays.asList(response.getBody());
	}

    @Override
    public Collection<HistoryStatistics> findHistoricActivityStatistics(String processDefinitionId, Map<String, Object> filters, CIBUser user){
    	if (processDefinitionId == null || processDefinitionId.isEmpty()) {
        	throw new SystemException("processDefinitionId is required");
		}
		String engineRestUrl = getEngineRestUrl(user);
		if (historicActivityStatisticsQueryUnsupported.contains(engineRestUrl)) {
			return fetchLegacyHistoricActivityStatistics(processDefinitionId, user);
		}

		String url = engineRestUrl + "/history/process-definition/" + processDefinitionId + "/statistics";
		try {
			return Arrays.asList(((ResponseEntity<HistoryStatistics[]>) doPost(url, filters, HistoryStatistics[].class, user)).getBody());
		} catch (SystemException e) {
			// Backwards compatibility: this call is only supported for Engine version 2.2.0 and over.
			// Whether the engine offers it cannot change while it is running, so remember the answer and
			// spare every later call the rejected request and the error SevenProviderBase logs for it.
			if (e.getCause() instanceof HttpClientErrorException.MethodNotAllowed) {
				if (historicActivityStatisticsQueryUnsupported.add(engineRestUrl)) {
					log.info("Engine {} does not support the historic activity statistics query (POST), "
							+ "falling back to the unfiltered GET variant", engineRestUrl);
				}
				return fetchLegacyHistoricActivityStatistics(processDefinitionId, user);
			}
			throw e;
		}
    }

	/**
	 * The variant offered by engines before 2.2.0, which cannot filter: it always reports the statistics
	 * of every instance of the process definition.
	 */
	private Collection<HistoryStatistics> fetchLegacyHistoricActivityStatistics(String processDefinitionId, CIBUser user) {
		return fetchHistoricActivityStatistics(processDefinitionId,
				Map.of("canceled", true, "completedScoped", true, "finished", true, "incidents", true), user);
	}
	
}
