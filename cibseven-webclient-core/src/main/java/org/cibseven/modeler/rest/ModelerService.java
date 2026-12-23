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
package org.cibseven.modeler.rest;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.config.SevenWebclientProperties;
import org.cibseven.webapp.rest.model.Deployment;
import org.cibseven.webapp.rest.model.ProcessStart;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import org.cibseven.webapp.exception.AccessDeniedException;
import org.cibseven.webapp.exception.InvalidPathValueException;
import org.cibseven.webapp.exception.NoObjectFoundException;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.modeler.model.DiagramUsageEntity;
import org.cibseven.modeler.model.FormEntity;
import org.cibseven.modeler.model.FormUsageEntity;
import org.cibseven.modeler.model.UnifiedDiagram;
import org.cibseven.modeler.model.ProcessDiagramEntity;
import org.cibseven.modeler.model.ProcessDiagramReduce;
import org.cibseven.modeler.model.UserSessionEntity;
import org.cibseven.modeler.provider.DBProcessDiagramProvider;
import org.cibseven.modeler.provider.DiagramUsageProvider;
import org.cibseven.modeler.provider.FormProvider;
import org.cibseven.modeler.provider.FolderProvider;
import org.cibseven.modeler.provider.FormUsageProvider;
import org.cibseven.modeler.provider.ProjectAccess.Action;
import org.cibseven.modeler.provider.ProjectGuard;
import org.cibseven.modeler.provider.UnifiedDiagramProvider;
import org.cibseven.modeler.provider.UserSessionProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

import org.cibseven.modeler.util.ByteArrayMultipartFile;
import org.cibseven.modeler.util.ModelKeys;
import org.cibseven.persistence.CibsevenJpa;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayInputStream;

@ApiResponses({
	@ApiResponse(responseCode = "500", description = "An unexpected system error occured"),
	@ApiResponse(responseCode = "401", description = "Unauthorized")
})
@RestController @RequestMapping(SevenWebclientProperties.SERVICES_BASE_PATH + "/modeler")
public class ModelerService extends ModelerBaseService {

	@Autowired DBProcessDiagramProvider dbProcessDiagramProvider;
	@Autowired DiagramUsageProvider diagramUsageProvider;
	@Autowired FormUsageProvider formUsageProvider;
	@Autowired UserSessionProvider userSessionProvider;
	@Autowired FormProvider formProvider;
	@Autowired UnifiedDiagramProvider unifiedDiagramProvider;
	@Autowired FolderProvider folderProvider;
	// Replaced by the bean; open until then, so a service built by hand works as before
	@Autowired ProjectGuard projectGuard = ProjectGuard.OPEN;

	/** The folder a new model goes into. A model lives in one, so the request has to name it. */
	private String folderFor(String folderId) {
		return folderProvider.requireModelFolder(folderId).getId();
	}

	/** The folder a new model goes into, once the user may add to its project. */
	private String folderFor(CIBUser user, String folderId) {
		String folder = folderFor(folderId);
		projectGuard.require(user, folder, Action.EDIT);
		return folder;
	}

	/** The diagram, once the user may do this in its project; none stays none, for a 404. */
	private ProcessDiagramEntity checked(CIBUser user, ProcessDiagramEntity diagram, Action action) {
		if (diagram != null) {
			projectGuard.require(user, diagram.getFolderId(), action);
		}
		return diagram;
	}

	private FormEntity checked(CIBUser user, FormEntity form, Action action) {
		if (form != null) {
			projectGuard.require(user, form.getFolderId(), action);
		}
		return form;
	}

	/**
	 * The diagram with this key in the folder named, or else the latest among those the user may
	 * see: a key is unique only within a folder, and a hidden one must neither be picked nor shown.
	 */
	private ProcessDiagramEntity diagramByKey(CIBUser user, String key, String folderId) {
		if (folderId != null && !folderId.isBlank()) {
			projectGuard.require(user, folderId, Action.VIEW);
			return dbProcessDiagramProvider.findByProcessKeyInFolder(key, folderId);
		}
		return dbProcessDiagramProvider.findByProcessKey(key, projectGuard.hiddenProjects(user)).stream()
			.findFirst().orElse(null);
	}

	/**
	 * As {@link #diagramByKey}, but for a change: the latest diagram the user may edit, so a later
	 * one they may only look at does not hide it. With none, the latest they may see, to be refused.
	 */
	private ProcessDiagramEntity editableDiagramByKey(CIBUser user, String key, String folderId) {
		if (folderId != null && !folderId.isBlank()) {
			return diagramByKey(user, key, folderId);
		}
		List<ProcessDiagramEntity> visible = dbProcessDiagramProvider.findByProcessKey(key, projectGuard.hiddenProjects(user));
		return visible.stream().filter(diagram -> mayEdit(user, diagram.getFolderId())).findFirst()
			.orElse(visible.isEmpty() ? null : visible.get(0));
	}

	private boolean mayEdit(CIBUser user, String folderId) {
		try {
			projectGuard.require(user, folderId, Action.EDIT);
			return true;
		} catch (AccessDeniedException e) {
			return false;
		}
	}

	private FormEntity formByFormId(CIBUser user, String formId, String folderId) {
		if (folderId != null && !folderId.isBlank()) {
			projectGuard.require(user, folderId, Action.VIEW);
			return formProvider.findByFormIdInFolder(formId, folderId);
		}
		return formProvider.findByFormId(formId, projectGuard.hiddenProjects(user)).stream()
			.findFirst().orElse(null);
	}

	@RequestMapping(value = "/processes", method = RequestMethod.GET)
	public List<ProcessDiagramReduce> getDiagrams(
		HttpServletRequest rq,
		@RequestParam int firstResult, 
		@RequestParam int maxResults,
		@RequestParam(required = false) String diagramType,
		@RequestParam(required = false) String keyword
	) {
		CIBUser user = checkModelerAccess(rq);
		return dbProcessDiagramProvider.getDiagrams(keyword, diagramType, projectGuard.hiddenProjects(user), firstResult, maxResults);
	}
	
	@RequestMapping(value = "/unified-diagrams", method = RequestMethod.GET)
	public List<UnifiedDiagram> getUnifiedDiagrams(
		HttpServletRequest rq,
		@RequestParam int firstResult,
		@RequestParam int maxResults,
		@RequestParam(required = false) String keyword,
		@RequestParam(required = false) String type,
		@Parameter(description = "Only the models in this folder; every folder when absent")
		@RequestParam(required = false) String folderId) {
		CIBUser user = checkModelerAccess(rq);
		if (folderId != null && !folderId.isBlank()) {
			projectGuard.require(user, folderId, Action.VIEW);
		}
		return unifiedDiagramProvider.getDiagrams(keyword, type, folderId, projectGuard.hiddenProjects(user),
			firstResult, maxResults);
	}

	@RequestMapping(value = "/unified-diagrams/{id}", method = RequestMethod.GET)
	public ResponseEntity<UnifiedDiagram> getUnifiedDiagramById(
		@PathVariable String id,
		HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		return unifiedDiagramProvider.getDiagramById(id)
			.map(diagram -> {
				projectGuard.require(user, diagram.getFolderId(), Action.VIEW);
				return ResponseEntity.ok(diagram);
			})
			.orElse(ResponseEntity.notFound().build());
	}

	@RequestMapping(value = "/deployment/create", method = RequestMethod.POST)
	public Deployment deployBpmn(
			@Parameter(description = "Metadata of the diagram to be deployed (deployment-name, deployment-source, deploy-changed-only)") @RequestParam MultiValueMap<String, Object> data,
			@Parameter(description = "Diagram to be deployed") @RequestParam MultiValueMap<String, MultipartFile> file,
			HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		return bpmProvider.deployBpmn(data, file, user);
	}
	

	@Operation(summary = "Starts the latest definition with the process key, of the tenant it was deployed for")
	@RequestMapping(value = "/deployment/start/{key}", method = RequestMethod.POST)
	public ProcessStart startProcess(
			@PathVariable String key,
			@Parameter(description = "Tenant the process was deployed for; without one, the definition of no tenant is started")
			@RequestParam(required = false) String tenantId,
			@RequestBody Map<String, Object> data,
			HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		// The engine finds a definition deployed for a tenant only when asked with key and tenant together
		String tenant = StringUtils.hasText(tenantId) ? tenantId.strip() : null;
		requirePathSegment("Process key", key);
		if (tenant != null) requirePathSegment("Tenant ID", tenant);
		return bpmProvider.startProcess(key, tenant, data, user);
	}

	// Characters that would change the engine URL key and tenant are placed in, as path segments;
	// ';' starts a matrix parameter there
	private static final Pattern UNSAFE_IN_PATH = Pattern.compile("[/\\\\?#%;\\s]");

	private static void requirePathSegment(String what, String value) {
		if (value.isEmpty() || ".".equals(value) || "..".equals(value) || UNSAFE_IN_PATH.matcher(value).find()) {
			throw new InvalidPathValueException(what, value);
		}
	}
	
	@RequestMapping(value = "/deployment/create/reduce", method = RequestMethod.POST)
	public Deployment deployBpmnReduce(
			@Parameter(description = "Metadata of the diagram to be deployed (deployment-name, deployment-source, deploy-changed-only)") @RequestParam String deploymentName,
			@Parameter(description = "Diagram to be deployed") @RequestParam MultiValueMap<String, MultipartFile> file,
			@Parameter(description = "The folder of the diagram; the latest one the user may see when absent")
			@RequestParam(required = false) String folderId,
			HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity diagramEntity = checked(user, editableDiagramByKey(user, deploymentName, folderId), Action.EDIT);
		if (diagramEntity == null) throw new SystemException(new IllegalArgumentException("Diagram not found for key: " + deploymentName));
		String type = diagramEntity.getType();
		if (type.contains("bpmn")) type = "bpmn";
	    MultiValueMap<String, MultipartFile> multiValueMapFile = byteArrayToMultiValueMap(file.getFirst("file"), deploymentName, type);
	    return bpmProvider.deployBpmn(createDefaultmultiValueMap(deploymentName), multiValueMapFile, user);
	}
	
	@RequestMapping(value = "/process/create", method = RequestMethod.POST)
	public ProcessDiagramEntity createProcessFromFile(@Parameter(description = "Process diagram to be created") @RequestParam MultiValueMap<String, MultipartFile> file, @RequestParam boolean overwrite, @RequestParam(required = false) String folderId, HttpServletRequest rq) throws Exception {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = new ProcessDiagramEntity();
		MultipartFile multipartFile = file.getFirst("file");
		if (multipartFile == null) throw new SystemException(new IllegalArgumentException("Uploaded file is missing"));
		String originalFilename = multipartFile.getOriginalFilename() != null ? multipartFile.getOriginalFilename() : "";
		String tagName = originalFilename.endsWith(".dmn") ? "decision" : "process";
		String type = originalFilename.endsWith(".dmn") ? "dmn" : "bpmn-c7";
		String targetFolder = folderFor(user, folderId);
		ProcessDiagramEntity artifactExists = null;
		if (multipartFile != null) {
			try {
				byte[] fileContent = multipartFile.getBytes();
	            String prefix = getBpmnPrefix(fileContent);
	    		entity.setName(getXmlAttribute(fileContent, tagName.equals("process") ? prefix + tagName : tagName, "name"));
	    		entity.setProcesskey(getXmlAttribute(fileContent, tagName.equals("process") ? prefix + tagName : tagName, "id"));
	    		entity.setActive(true);
				entity.setDiagram(fileContent);
				entity.setType(type);
				// A key is unique within a folder, so what the file may overwrite is the model with its
				// key in the folder it goes into, not one of the same name anywhere
				artifactExists = entity.getProcesskey() == null ? null
					: dbProcessDiagramProvider.findByProcessKeyInFolder(entity.getProcesskey(), targetFolder);

				if(artifactExists != null && overwrite) {
					checked(user, artifactExists, Action.EDIT);
					entity.setId(artifactExists.getId());
					artifactExists.setDiagram(fileContent);
					// The list shows the stored name, so it follows the file; a file without one keeps it
					if (entity.getName() != null && !entity.getName().isBlank()) artifactExists.setName(entity.getName());
					artifactExists.setUpdatedBy(user.getUserID());
					return dbProcessDiagramProvider.updateDiagram(artifactExists);
				}
				
	        } catch (IOException e) {}
		}
		entity.setFolderId(targetFolder);
		entity.setUpdatedBy(user.getUserID());
		return dbProcessDiagramProvider.createDiagram(entity);
	}

	@RequestMapping(value = "/deployment/create/{id}", method = RequestMethod.POST)
	public Deployment deployBpmnById(
			/*@Parameter(description = "Metadata of the diagram to be deployed (deployment-name, deployment-source, deploy-changed-only)") @RequestParam Optional<MultiValueMap<String, Object>> data,*/
			@Parameter(description = "id of the diagram") @PathVariable String id,
			HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = checked(user, dbProcessDiagramProvider.findById(id).get(), Action.EDIT);
		byte[] bytes = entity.getDiagram();
		String type = entity.getType();
		if (type.contains("bpmn")) type = "bpmn";
		MultiValueMap<String, MultipartFile> file = byteArrayToMultiValueMap(bytes, entity.getProcesskey(), type);
		return bpmProvider.deployBpmn(createDefaultmultiValueMap(entity.getProcesskey()), file, user);
	}
	
	private MultiValueMap<String, MultipartFile> byteArrayToMultiValueMap(byte[] bytes, String fileName, String type) {
	    MultipartFile multipartFile = new ByteArrayMultipartFile(fileName, fileName + "." + type, "application/octet-stream", bytes);
	    MultiValueMap<String, MultipartFile> multiValueMap = new LinkedMultiValueMap<>();
	    multiValueMap.add(fileName + "." + type, multipartFile);
	    return multiValueMap;
	}

	private MultiValueMap<String, MultipartFile> byteArrayToMultiValueMap(MultipartFile file, String fileName, String type) {
		try {
			byte[] bytes = file.getBytes();
			return byteArrayToMultiValueMap(bytes, fileName, type);
		} catch (IOException e) {
			throw new SystemException(e);
		}
	}
	
	private MultiValueMap<String, Object> createDefaultmultiValueMap(String name) {
	    MultiValueMap<String, Object> multiValueMap = new LinkedMultiValueMap<>();
	    multiValueMap.add("deployment-name", name);
	    multiValueMap.add("deployment-source", "CIB Seven process management");
	    multiValueMap.add("enable-duplicate-filtering", true);
	    return multiValueMap;			
	}
	
	@RequestMapping(value = "/deployment", method = RequestMethod.GET)
	@ResponseStatus(HttpStatus.OK)
	public void checkDeployBpmn(HttpServletRequest rq) {
		checkModelerAccess(rq);
	}

	@RequestMapping(value = "/process/save", method = RequestMethod.POST)
	public ProcessDiagramEntity save(@RequestParam MultiValueMap<String, String> data, @RequestParam MultiValueMap<String, MultipartFile> diagram, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = new ProcessDiagramEntity();
		if (data.containsKey("name")) entity.setName(data.get("name").get(0).toString());
		if (data.containsKey("processkey")) entity.setProcesskey(data.get("processkey").get(0).toString());
		if (data.containsKey("description")) entity.setDescription(data.get("description").get(0).toString());
		if (data.containsKey("active")) entity.setActive(true);
		if (data.containsKey("type")) entity.setType(data.get("type").get(0).toString());
		else entity.setActive(true);
		try {
			entity.setDiagram(diagram.getFirst("diagram").getInputStream().readAllBytes());
		} catch (IOException e) {
			entity.setDiagram(null);
		}
		entity.setFolderId(folderFor(user, data.containsKey("folderId") ? data.get("folderId").get(0) : null));
		entity.setUpdatedBy(user.getUserID());
		return dbProcessDiagramProvider.createDiagram(entity);
	}

	@Transactional(CibsevenJpa.TRANSACTION_MANAGER)
	@RequestMapping(value = "/session/save", method = RequestMethod.POST)
	public Object saveSession(@RequestParam MultiValueMap<String, String> data,
			@RequestParam MultiValueMap<String, MultipartFile> diagram, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		
		try {
			UserSessionEntity sessionEntity = new UserSessionEntity();
			sessionEntity.setUserId(user.getUserID());

			UserSessionEntity newSession = userSessionProvider.createSession(sessionEntity);
			
			 String type = data.getFirst("type"); 
		        if ("form".equalsIgnoreCase(type)) {
		            FormUsageEntity newFormUsageEntity = new FormUsageEntity();
		            newFormUsageEntity.setUserId(user.getUserID());
		            if (data.containsKey("id")) {
		                String formId = data.get("id").get(0);
		                FormEntity formEntity = checked(user, formProvider.findById(formId)
		                        .orElseThrow(() -> new RuntimeException("Form not found")), Action.EDIT);
		                newFormUsageEntity.setUserSession(newSession);
		                newFormUsageEntity.setForm(formEntity);
		            }
		            return formUsageProvider.createFormUsage(newFormUsageEntity);
		        } else {
		            DiagramUsageEntity newDiagramUsageEntity = new DiagramUsageEntity();
		            newDiagramUsageEntity.setUserId(user.getUserID());
		            if (data.containsKey("id")) {
		                String diagramId = data.get("id").get(0);
		                ProcessDiagramEntity diagramEntity = checked(user, dbProcessDiagramProvider.findById(diagramId)
		                        .orElseThrow(() -> new RuntimeException("Diagram not found")), Action.EDIT);

		                newDiagramUsageEntity.setUserSession(newSession);
		                newDiagramUsageEntity.setDiagram(diagramEntity);
		            }
		            return diagramUsageProvider.createDiagramUsage(newDiagramUsageEntity);
		        }
		    } catch (Exception e) {
		        throw e;
		    }
	}
	
	@Transactional(CibsevenJpa.TRANSACTION_MANAGER)
	@RequestMapping(value = "/session/close", method = RequestMethod.POST)
	public ResponseEntity<Object> closeSessions(@RequestParam MultiValueMap<String, String> data,
		HttpServletRequest rq) {

		CIBUser user = checkModelerAccess(rq);

		String sessionIdsString = data.getFirst("sessionId");
		if (sessionIdsString != null && data.containsKey("type")) {
			String[] sessionIds = sessionIdsString.split(",");
			String type = data.get("type").get(0);
			for (String id : sessionIds) {
				if (type.equals("form")) {
					FormUsageEntity existingFormUsageEntity = formUsageProvider.findBySessionId(id);
					// A lock may only be released by its owner, so a user cannot close someone else's session.
					if (existingFormUsageEntity != null && canReleaseSession(user, existingFormUsageEntity.getUserId())) {
						formUsageProvider.closeSession(existingFormUsageEntity);
					}
				} else {
					DiagramUsageEntity existingDiagramUsageEntity = diagramUsageProvider.findBySessionId(id);
					if (existingDiagramUsageEntity != null && canReleaseSession(user, existingDiagramUsageEntity.getUserId())) {
						diagramUsageProvider.closeSession(existingDiagramUsageEntity);
					}
				}
			}
		}

		return ResponseEntity.ok().build();
	}

	/** A modeler session (edit lock) may only be released by the user that owns it. */
	private boolean canReleaseSession(CIBUser user, String ownerUserId) {
		return ownerUserId != null && ownerUserId.equals(user.getUserID());
	}

	@RequestMapping(value = "/process/session/check/{id}", method = RequestMethod.GET)
	public ResponseEntity<Map<String, String>> checkProcessSession(@PathVariable String id,  HttpServletRequest rq) {

		CIBUser user = checkModelerAccess(rq);
		checked(user, dbProcessDiagramProvider.findById(id).orElse(null), Action.VIEW);
		DiagramUsageEntity newDiagramUsageEntity = diagramUsageProvider.checkSessionUser(id);
		Map<String, String> response = new HashMap<>();
		
		if (newDiagramUsageEntity == null) {
			response.put("message", "NO_SESSION");
	        return ResponseEntity.ok(response);
		}
		//response.put("entity", newDiagramUsageEntity);
		response.put("userId", newDiagramUsageEntity.getUserId());
		response.put("openedAt", newDiagramUsageEntity.getOpenedAt().toString());

		if (user.getUserID().equals(newDiagramUsageEntity.getUserId())) {
			// Only the owner receives the sessionId — it is the token used to release the lock.
			response.put("sessionId", newDiagramUsageEntity.getSessionId());
			response.put("message", "SAME_USER");
			return ResponseEntity.ok(response);
		}
		response.put("message", "SESSION_FOUND");
	    return ResponseEntity.ok(response);
	}
	
	@RequestMapping(value = "/form/session/check/{id}", method = RequestMethod.GET)
	public ResponseEntity<Map<String, String>> checkFormSession(@PathVariable String id,  HttpServletRequest rq) {
		
		CIBUser user = checkModelerAccess(rq);
		checked(user, formProvider.findById(id).orElse(null), Action.VIEW);
		FormUsageEntity newFormUsageEntity = formUsageProvider.checkSessionUser(id);
		Map<String, String> response = new HashMap<>();
		
		if (newFormUsageEntity == null) {
			response.put("message", "NO_SESSION");
	        return ResponseEntity.ok(response);
		}
		
		//response.put("entity", newFormUsageEntity.getSessionId());
		response.put("userId", newFormUsageEntity.getUserId());
		response.put("openedAt", newFormUsageEntity.getOpenedAt().toString());

		if (user.getUserID().equals(newFormUsageEntity.getUserId())) {
			// Only the owner receives the sessionId — it is the token used to release the lock.
			response.put("sessionId", newFormUsageEntity.getSessionId());
			response.put("message", "SAME_USER");
			return ResponseEntity.ok(response);
		}
		response.put("message", "SESSION_FOUND");
	    return ResponseEntity.ok(response);
	}

	@RequestMapping(value = "/process/save/object", method = RequestMethod.POST)
	public ProcessDiagramEntity saveProject(@RequestBody ProcessDiagramEntity data, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		String updatedBy = user.getUserID();
		Optional<ProcessDiagramEntity> entity = dbProcessDiagramProvider.findById(data.getId());
		
		if (entity.isEmpty()) {
			ProcessDiagramEntity newEntity = new ProcessDiagramEntity();
			newEntity.setName(data.getName());
			newEntity.setProcesskey(data.getProcesskey());
			newEntity.setDescription(data.getDescription());
			newEntity.setActive(data.getActive());
			newEntity.setType(data.getType());
			newEntity.setDiagram(data.getDiagram());
			newEntity.setFolderId(folderFor(user, data.getFolderId()));
			newEntity.setUpdatedBy(updatedBy);
			return dbProcessDiagramProvider.createDiagram(newEntity);
		} else {
			checked(user, entity.get(), Action.EDIT);
			entity.get().setName(data.getName());
			entity.get().setProcesskey(data.getProcesskey());
			entity.get().setDescription(data.getDescription());
			entity.get().setActive(data.getActive());
			entity.get().setType(data.getType());
			entity.get().setDiagram(data.getDiagram());
			entity.get().setUpdatedBy(updatedBy);
			return dbProcessDiagramProvider.updateDiagram(entity.get());
		}
	}
	
	@Transactional(CibsevenJpa.TRANSACTION_MANAGER)
	@RequestMapping(value = "/process/update", method = RequestMethod.POST)
	public ProcessDiagramEntity update(@RequestParam MultiValueMap<String, String> data, @RequestParam MultiValueMap<String, MultipartFile> diagram, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = new ProcessDiagramEntity();
		if (data.containsKey("id")) entity.setId(data.get("id").get(0).toString());
		if (data.containsKey("name")) entity.setName(data.get("name").get(0).toString());
		if (data.containsKey("processkey")) entity.setProcesskey(data.get("processkey").get(0).toString());
		if (data.containsKey("description")) entity.setDescription(data.get("description").get(0).toString());
		if (data.containsKey("active")) entity.setActive(true);
		if (data.containsKey("type")) entity.setType(data.get("type").get(0).toString());
		else entity.setActive(true);
		try {
			entity.setDiagram(diagram.getFirst("diagram").getInputStream().readAllBytes());
		} catch (IOException e) {
			entity.setDiagram(null);
		}
		entity.setUpdatedBy(user.getUserID());
		// The request carries no folder, so the stored diagram tells which project it is in
		if (entity.getId() != null) {
			checked(user, dbProcessDiagramProvider.findById(entity.getId()).orElse(null), Action.EDIT);
		}

		ProcessDiagramEntity updatedDiagram = dbProcessDiagramProvider.updateDiagram(entity);
		
		if (data.containsKey("id") && updatedDiagram != null) { //renew session
			DiagramUsageEntity diagramUsage = diagramUsageProvider.checkSessionUser(data.get("id").get(0).toString());
			if (diagramUsage != null && diagramUsage.getUserId().equals(user.getUserID())) {
				diagramUsageProvider.createDiagramUsage(diagramUsage);
			}
		}
		return updatedDiagram;
	}
	
	@RequestMapping(value = "/process/find-by-name/data", method = RequestMethod.POST)
	public ResponseEntity<byte[]> findByName(@RequestParam String name, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity diagram = checked(user, dbProcessDiagramProvider.findByName(name, projectGuard.hiddenProjects(user)), Action.VIEW);
		if (diagram == null) return ResponseEntity.notFound().build();
		byte[] file = diagram.getDiagram();
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM);
		headers.setAccept(Arrays.asList(MediaType.APPLICATION_OCTET_STREAM));
		return ResponseEntity.ok().headers(headers).body(file);
	}
	
	@RequestMapping(value = "/process/find-by-key/data", method = RequestMethod.POST)
	public ResponseEntity<byte[]> findByKey(@RequestParam String key,
			@Parameter(description = "The folder to look in; the latest diagram the user may see when absent")
			@RequestParam(required = false) String folderId,
			HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity diagram = checked(user, diagramByKey(user, key, folderId), Action.VIEW);
		if (diagram == null) return ResponseEntity.notFound().build();
		byte[] file = diagram.getDiagram();
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM);
		headers.setAccept(Arrays.asList(MediaType.APPLICATION_OCTET_STREAM));
		return ResponseEntity.ok().headers(headers).body(file);
	}
	
	@RequestMapping(value = "/process/{id}/data", method = RequestMethod.GET)
	public ResponseEntity<byte[]> findByIdData(@PathVariable String id,  HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = checked(user, dbProcessDiagramProvider.findById(id).orElse(null), Action.VIEW);
		if (entity == null) {
			return ResponseEntity.notFound().build();
		}
		byte[] file = entity.getDiagram();
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM);
		headers.setAccept(Arrays.asList(MediaType.APPLICATION_OCTET_STREAM));
		ResponseEntity<byte[]> response = ResponseEntity.ok().headers(headers).body(file);
		return response;
	}

	@RequestMapping(value = "/process/{id}", method = RequestMethod.GET)
	public ResponseEntity<ProcessDiagramEntity> findById(@PathVariable String id, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = checked(user, dbProcessDiagramProvider.findById(id).orElse(null), Action.VIEW);
		if (entity == null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok(entity);
	}

	@RequestMapping(value = "/process/find-by-key", method = RequestMethod.GET)
	public ResponseEntity<ProcessDiagramEntity> findByKeyEntity(@RequestParam String key,
			@Parameter(description = "The folder to look in; the latest diagram the user may see when absent")
			@RequestParam(required = false) String folderId,
			HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = checked(user, diagramByKey(user, key, folderId), Action.VIEW);
		if (entity == null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok(entity);
	}

	@Operation(
		summary = "Whether another diagram has the key",
		description = "<strong>Return: true when a diagram other than the one given has the key, in any folder, "
			+ "including those the user may not see; it names none of them. The engine keeps one definition per "
			+ "key, so deploying either adds a version to what the other deployed")
	@RequestMapping(value = "/process/key-in-use", method = RequestMethod.GET)
	public boolean isKeyInUse(@RequestParam String key,
			@Parameter(description = "The diagram to leave out, when it is saved") @RequestParam(required = false) String id,
			HttpServletRequest rq) {
		checkModelerAccess(rq);
		return dbProcessDiagramProvider.isKeyUsedElsewhere(key, id);
	}
	
	@RequestMapping(value = "/process/delete/{id}", method = RequestMethod.DELETE)
	public void delete(@PathVariable String id, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		checked(user, dbProcessDiagramProvider.findById(id).orElse(null), Action.EDIT);
		dbProcessDiagramProvider.delete(id);
	}
	
	@RequestMapping(value = "/form/save", method = RequestMethod.POST)
	public FormEntity saveForm(@RequestParam("formid") String formid, @RequestParam("form_schema") MultipartFile formSchema, @RequestParam(required = false) String folderId, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
	    FormEntity entity = new FormEntity();
	    entity.setFormId(formid);

	    try {
	        entity.setFormSchema(formSchema.getBytes());
	    } catch (IOException e) {
	        entity.setFormSchema(null);
	    }
	    entity.setFolderId(folderFor(user, folderId));
	    entity.setUpdatedBy(user.getUserID());
	    return formProvider.createForm(entity);
	}
	
	@Transactional(CibsevenJpa.TRANSACTION_MANAGER)
	@RequestMapping(value = "/form/delete/{id}", method = RequestMethod.DELETE)
	public void deleteForm(@PathVariable String id, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		checked(user, formProvider.findById(id).orElse(null), Action.EDIT);
		formProvider.delete(id);
	}
	
	@Transactional(CibsevenJpa.TRANSACTION_MANAGER)
	@RequestMapping(value = "/form/update", method = RequestMethod.POST)
	public FormEntity updateForm(@RequestParam("id") String id, @RequestParam("formid") String formid, 
		@RequestParam("form_schema") MultipartFile formSchema, HttpServletRequest rq) {
	    CIBUser user = checkModelerAccess(rq);
	    FormEntity entity = new FormEntity();
	    entity.setFormId(formid);
	    entity.setId(id);
	    try {
	        entity.setFormSchema(formSchema.getBytes());
	    } catch (IOException e) {
	        entity.setFormSchema(null);
	    }
	    entity.setUpdatedBy(user.getUserID());
	    checked(user, formProvider.findById(id).orElse(null), Action.EDIT);

	    FormEntity updatedForm = formProvider.updateForm(entity);
	    
	    if (updatedForm != null) { //renew session
			FormUsageEntity formUsage = formUsageProvider.checkSessionUser(id);
			if (formUsage != null && formUsage.getUserId().equals(user.getUserID())) {
				formUsageProvider.createFormUsage(formUsage);
			}
		}
		return updatedForm;
	}
	
	@RequestMapping(value = "/forms", method = RequestMethod.GET)
	public List<FormEntity> getForms(
		HttpServletRequest rq,
		@RequestParam int firstResult,
		@RequestParam int maxResults,
		@RequestParam(required = false) String keyword) {
		CIBUser user = checkModelerAccess(rq);
		return formProvider.getForms(keyword, projectGuard.hiddenProjects(user), firstResult, maxResults);
	}

	@RequestMapping(value = "/form/{id}/data", method = RequestMethod.GET)
	public ResponseEntity<byte[]> findFormById(@PathVariable String id,  HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		FormEntity form = checked(user, formProvider.findById(id).orElse(null), Action.VIEW);
		if (form == null) return ResponseEntity.notFound().build();
		byte[] file = form.getFormSchema();
		HttpHeaders headers = new HttpHeaders();
		headers.setContentType(MediaType.APPLICATION_JSON);
		return ResponseEntity.ok().headers(headers).body(file);
	}

	@RequestMapping(value = "/form/find-by-formid", method = RequestMethod.GET)
	public ResponseEntity<FormEntity> findByFormId(@RequestParam String formId,
			@Parameter(description = "The folder to look in; the latest form the user may see when absent")
			@RequestParam(required = false) String folderId,
			HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		FormEntity form = checked(user, formByFormId(user, formId, folderId), Action.VIEW);
		if (form == null) {
			return ResponseEntity.notFound().build();
		}
		return ResponseEntity.ok(form);
	}

	@Operation(
		summary = "The forms with a form id",
		description = "<strong>Return: the forms with this form id the user may see, the latest change first. "
			+ "A form id is unique only within a folder, so a reference to it may match several")
	@RequestMapping(value = "/form/find-all-by-formid", method = RequestMethod.GET)
	public List<FormEntity> findAllByFormId(@RequestParam String formId, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		return formProvider.findByFormId(formId, projectGuard.hiddenProjects(user));
	}

	@Operation(
		summary = "Whether another form has the form id",
		description = "<strong>Return: true when a form other than the one given has the form id, in any folder, "
			+ "including those the user may not see; it names none of them")
	@RequestMapping(value = "/form/key-in-use", method = RequestMethod.GET)
	public boolean isFormIdInUse(@RequestParam String formId,
			@Parameter(description = "The form to leave out, when it is saved") @RequestParam(required = false) String id,
			HttpServletRequest rq) {
		checkModelerAccess(rq);
		return formProvider.isFormIdUsedElsewhere(formId, id);
	}

	/**
	 * Builds a DocumentBuilderFactory hardened against XXE for parsing untrusted (uploaded)
	 * diagram XML: DOCTYPE declarations are rejected outright (BPMN/DMN never need one), which
	 * also closes external-entity file/SSRF reads and entity-expansion ("billion laughs") DoS.
	 */
	private static DocumentBuilderFactory newSecureDocumentBuilderFactory() throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
		factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
		factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
		factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
		factory.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true);
		factory.setXIncludeAware(false);
		factory.setExpandEntityReferences(false);
		return factory;
	}

	private static String getXmlAttribute(byte[] xmlBytes, String tagName, String propertyName) throws Exception {
		ByteArrayInputStream inputStream = new ByteArrayInputStream(xmlBytes);
        DocumentBuilderFactory factory = newSecureDocumentBuilderFactory();
        DocumentBuilder builder = factory.newDocumentBuilder();
        Document document = builder.parse(inputStream);
		NodeList nodeList = document.getElementsByTagName(tagName);
		if (nodeList.getLength() > 0) {
			Element processElement = (Element) nodeList.item(0);
			return processElement.getAttribute(propertyName);
		}
        return null;
    }

	private static String getBpmnPrefix(byte[] xmlBytes) throws Exception {
		ByteArrayInputStream inputStream = new ByteArrayInputStream(xmlBytes);
		DocumentBuilderFactory factory = newSecureDocumentBuilderFactory();
		DocumentBuilder builder = factory.newDocumentBuilder();
		Document document = builder.parse(inputStream);

		String[] prefixes = {"bpmn:", "bpmn2:"};
		for (String prefix : prefixes) {
			NodeList list = document.getElementsByTagName(prefix + "process");
			if (list.getLength() > 0) {
				return prefix;
			}
		}
		return "";
	}

	@Operation(
		summary = "Move a diagram to another folder",
		description = "<strong>Return: the diagram, keeping its id and key so deployments and links hold. A folder "
			+ "that has the key already refuses it")
	@RequestMapping(value = "/process/{id}/move", method = RequestMethod.POST)
	public ProcessDiagramEntity moveProcess(@PathVariable String id,
			@RequestBody Map<String, String> target, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity entity = dbProcessDiagramProvider.findById(id)
			.orElseThrow(() -> new NoObjectFoundException("No diagram with id " + id));
		String folderId = folderFor(target.get("folderId"));
		projectGuard.requireMove(user, entity.getFolderId(), folderId);
		entity.setFolderId(folderId);
		entity.setUpdatedBy(user.getUserID());
		return dbProcessDiagramProvider.updateDiagram(entity);
	}

	@Operation(
		summary = "Copy a diagram into a folder",
		description = "<strong>Return: the copy. It keeps the key unless one is given, which the model then carries too; only a folder that has the key "
			+ "already refuses it")
	@RequestMapping(value = "/process/{id}/copy", method = RequestMethod.POST)
	public ProcessDiagramEntity copyProcess(@PathVariable String id,
			@RequestBody Map<String, String> target, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		ProcessDiagramEntity source = checked(user, dbProcessDiagramProvider.findById(id)
			.orElseThrow(() -> new NoObjectFoundException("No diagram with id " + id)), Action.VIEW);
		String processkey = target.get("processkey");
		if (processkey == null || processkey.isBlank()) {
			processkey = source.getProcesskey();
		}

		ProcessDiagramEntity copy = new ProcessDiagramEntity();
		copy.setName(target.getOrDefault("name", source.getName()));
		copy.setProcesskey(processkey);
		copy.setDescription(source.getDescription());
		copy.setActive(true);
		copy.setType(source.getType());
		// A new key goes into the model too: the modeler saves the key it reads from there
		copy.setDiagram(processkey.equals(source.getProcesskey()) ? source.getDiagram()
			: ModelKeys.rekeyDiagram(source.getDiagram(), processkey));
		copy.setFolderId(folderFor(user, target.get("folderId")));
		copy.setUpdatedBy(user.getUserID());
		return dbProcessDiagramProvider.createDiagram(copy);
	}

	@Operation(
		summary = "Move a form to another folder",
		description = "<strong>Return: the form, keeping its id and form id. A folder that has the form id already "
			+ "refuses it")
	@RequestMapping(value = "/form/{id}/move", method = RequestMethod.POST)
	public FormEntity moveForm(@PathVariable String id,
			@RequestBody Map<String, String> target, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		FormEntity entity = formProvider.findById(id)
			.orElseThrow(() -> new NoObjectFoundException("No form with id " + id));
		String folderId = folderFor(target.get("folderId"));
		projectGuard.requireMove(user, entity.getFolderId(), folderId);
		entity.setFolderId(folderId);
		entity.setUpdatedBy(user.getUserID());
		return formProvider.updateForm(entity);
	}

	@Operation(
		summary = "Copy a form into a folder",
		description = "<strong>Return: the copy. It keeps the form id unless one is given, which the schema then carries too; only a folder that has the "
			+ "form id already refuses it")
	@RequestMapping(value = "/form/{id}/copy", method = RequestMethod.POST)
	public FormEntity copyForm(@PathVariable String id,
			@RequestBody Map<String, String> target, HttpServletRequest rq) {
		CIBUser user = checkModelerAccess(rq);
		FormEntity source = checked(user, formProvider.findById(id)
			.orElseThrow(() -> new NoObjectFoundException("No form with id " + id)), Action.VIEW);
		String formId = target.get("formId");
		if (formId == null || formId.isBlank()) {
			formId = source.getFormId();
		}

		FormEntity copy = new FormEntity();
		copy.setFormId(formId);
		copy.setDescription(source.getDescription());
		copy.setActive(true);
		copy.setFormSchema(formId.equals(source.getFormId()) ? source.getFormSchema()
			: ModelKeys.rekeyForm(source.getFormSchema(), formId));
		copy.setFolderId(folderFor(user, target.get("folderId")));
		copy.setUpdatedBy(user.getUserID());
		return formProvider.createForm(copy);
	}
}
