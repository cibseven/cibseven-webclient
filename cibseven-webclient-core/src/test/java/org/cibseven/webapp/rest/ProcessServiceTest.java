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
package org.cibseven.webapp.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ConnectException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.cibseven.webapp.Data;
import org.cibseven.webapp.auth.BaseUserProvider;
import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.exception.AccessDeniedException;
import org.cibseven.webapp.exception.EngineNotReachableException;
import org.cibseven.webapp.exception.PermissionDeniedException;
import org.cibseven.webapp.exception.UnknownEngineException;
import org.cibseven.webapp.exception.NoObjectFoundException;
import org.cibseven.webapp.providers.BpmProvider;
import org.cibseven.webapp.rest.model.Process;
import org.cibseven.webapp.rest.model.ProcessDiagram;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.InputStreamSource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletRequest;

/**
 * {@link ProcessService} is a thin REST facade that delegates to the {@link BpmProvider}, which
 * leaves the permission checks to the engine. These tests pin what each endpoint hands on, without
 * standing up a web context.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class ProcessServiceTest {

	// the image folder under two of the static locations ProcessService scans
	private static final String IMAGES_PATTERN = "classpath*:/public/assets/images/process/*.svg";
	private static final String META_INF_IMAGES_PATTERN = "classpath*:/META-INF/resources/assets/images/process/*.svg";
	private static final String WEBAPP_ROOT_IMAGES_PATTERN = "/assets/images/process/*.svg";
	private static final int IMAGE_LOCATION_COUNT = 5;

	@Mock
	private BpmProvider bpmProvider;

	@Mock
	private ResourcePatternResolver resolver;

	private ProcessService processService;
	private CIBUser user;

	@BeforeEach
	void setUp() throws IOException {
		// no images anywhere unless a test says otherwise; later, more specific stubs win
		when(resolver.getResources(anyString())).thenReturn(new Resource[0]);
		processService = createService();
		user = new CIBUser("demo");
	}

	private ProcessService createService() {
		ProcessService service = new ProcessService(resolver);
		ReflectionTestUtils.setField(service, "bpmProvider", bpmProvider);
		return service;
	}

	private static Process process(String key) {
		Process process = new Process();
		process.setKey(key);
		return process;
	}

	// ---------- delegation ----------

	@Test
	void findProcesses_returnsWhatTheProviderReturns() {
		Process process = new Process();
		process.setKey("invoice");
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process));

		assertThat(processService.findProcesses(Locale.ENGLISH, user))
			.singleElement().extracting(Process::getKey).isEqualTo("invoice");
	}

	// ---------- custom process images (CIB7-1780) ----------

	// The flag lets the start page skip the request for <key>.svg when there is no such file,
	// instead of firing one request per definition and falling back on the 404.
	@Test
	void findProcesses_flagsOnlyTheProcessesWhoseKeyHasAnImage() throws IOException {
		when(resolver.getResources(IMAGES_PATTERN)).thenReturn(new Resource[] {
			new FileSystemResource("images/invoice.svg"),
			new FileSystemResource("images/unrelated.svg")
		});
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice"), process("order")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.extracting(Process::getKey, Process::getCustomImageAvailable)
			.containsExactly(
				tuple("invoice", true),
				tuple("order", false));
	}

	// File names on the classpath are case-sensitive, so "Invoice.svg" is not the image of "invoice"
	@Test
	void findProcesses_matchesTheKeyCaseSensitively() throws IOException {
		when(resolver.getResources(IMAGES_PATTERN)).thenReturn(new Resource[] {
			new FileSystemResource("images/Invoice.svg")
		});
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.singleElement().extracting(Process::getCustomImageAvailable).isEqualTo(false);
	}

	// The scan runs once when the service is created; requests only look the key up
	@Test
	void findProcesses_scansEveryLocationOnlyOnce() throws IOException {
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice")));

		processService.findProcesses(Locale.ENGLISH, user);
		processService.findProcesses(Locale.ENGLISH, user);

		verify(resolver, times(1)).getResources(IMAGES_PATTERN);
		verify(resolver, times(1)).getResources(WEBAPP_ROOT_IMAGES_PATTERN);
		verify(resolver, times(IMAGE_LOCATION_COUNT)).getResources(anyString());
	}

	// Spring Boot serves static files from several locations (and a war from its root), so an
	// image counts wherever the browser could actually load it from
	@Test
	void findProcesses_findsImagesInEveryStaticLocation() throws IOException {
		when(resolver.getResources(META_INF_IMAGES_PATTERN)).thenReturn(new Resource[] {
			new FileSystemResource("images/invoice.svg")
		});
		when(resolver.getResources(WEBAPP_ROOT_IMAGES_PATTERN)).thenReturn(new Resource[] {
			new FileSystemResource("images/order.svg")
		});
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice"), process("order"), process("other")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.extracting(Process::getKey, Process::getCustomImageAvailable)
			.containsExactly(
				tuple("invoice", true),
				tuple("order", true),
				tuple("other", false));
	}

	// The same file in two locations is one image, not a reason to fail or double count
	@Test
	void findProcesses_acceptsTheSameImageInSeveralLocations() throws IOException {
		Resource[] invoice = { new FileSystemResource("images/invoice.svg") };
		when(resolver.getResources(IMAGES_PATTERN)).thenReturn(invoice);
		when(resolver.getResources(WEBAPP_ROOT_IMAGES_PATTERN)).thenReturn(invoice);
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.singleElement().extracting(Process::getCustomImageAvailable).isEqualTo(true);
	}

	// A location without the image folder throws FileNotFoundException (the servlet context does);
	// that is the normal case and must not hide the images found elsewhere
	@Test
	void findProcesses_skipsLocationsWithoutAnImageFolder() throws IOException {
		when(resolver.getResources(WEBAPP_ROOT_IMAGES_PATTERN))
			.thenThrow(new FileNotFoundException("ServletContext resource [/assets/images/process/] does not exist"));
		when(resolver.getResources(META_INF_IMAGES_PATTERN))
			.thenThrow(new FileNotFoundException("no such folder"));
		when(resolver.getResources(IMAGES_PATTERN)).thenReturn(new Resource[] {
			new FileSystemResource("images/invoice.svg")
		});
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.singleElement().extracting(Process::getCustomImageAvailable).isEqualTo(true);
	}

	// One unreadable location costs only its own images; the others are still scanned
	@Test
	void findProcesses_keepsTheImagesOfOtherLocationsWhenOneScanFails() throws IOException {
		when(resolver.getResources(IMAGES_PATTERN)).thenThrow(new IOException("unreadable"));
		when(resolver.getResources(WEBAPP_ROOT_IMAGES_PATTERN)).thenReturn(new Resource[] {
			new FileSystemResource("images/order.svg")
		});
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice"), process("order")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.extracting(Process::getKey, Process::getCustomImageAvailable)
			.containsExactly(
				tuple("invoice", false),
				tuple("order", true));
	}

	// A failing scan must not break the process list: every card falls back to the default image
	@Test
	void findProcesses_flagsNothingWhenTheClasspathScanFails() throws IOException {
		when(resolver.getResources(IMAGES_PATTERN)).thenThrow(new IOException("unreadable"));
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.singleElement().extracting(Process::getCustomImageAvailable).isEqualTo(false);
	}

	// Resource.getFilename() may return null; such entries are skipped instead of failing the scan
	@Test
	void findProcesses_ignoresResourcesWithoutAFileName() throws IOException {
		Resource nameless = mock(Resource.class);
		when(resolver.getResources(IMAGES_PATTERN)).thenReturn(new Resource[] {
			nameless, new FileSystemResource("images/invoice.svg")
		});
		ProcessService service = createService();
		when(bpmProvider.findProcesses(user)).thenReturn(List.of(process("invoice")));

		assertThat(service.findProcesses(Locale.ENGLISH, user))
			.singleElement().extracting(Process::getCustomImageAvailable).isEqualTo(true);
	}

	@Test
	void findProcessesWithInfo_delegatesToTheExtraInfoQuery() {
		when(bpmProvider.findProcessesWithInfo(user)).thenReturn(List.of());

		processService.findProcessesWithInfo(Locale.ENGLISH, user);

		verify(bpmProvider).findProcessesWithInfo(user);
		verify(bpmProvider, never()).findProcesses(any());
	}

	@Test
	void findProcessesWithFilters_passesAnEmptyStringWhenNoFilterIsSubmitted() {
		when(bpmProvider.findProcessesWithFilters("", user)).thenReturn(List.of());

		processService.findProcessesWithFilters(Optional.empty(), Locale.ENGLISH, user);

		// the provider builds a query string, so it must never receive null
		verify(bpmProvider).findProcessesWithFilters("", user);
	}

	@Test
	void findProcessesWithFilters_forwardsTheSubmittedFilter() {
		when(bpmProvider.findProcessesWithFilters("name=Invoice", user)).thenReturn(List.of());

		processService.findProcessesWithFilters(Optional.of("name=Invoice"), Locale.ENGLISH, user);

		verify(bpmProvider).findProcessesWithFilters("name=Invoice", user);
	}

	@Test
	void findProcessVersionsByDefinitionKey_forwardsTheTenantAndLazyLoadFlag() {
		when(bpmProvider.findProcessVersionsByDefinitionKey("invoice", "acme", Optional.of(true), user))
			.thenReturn(List.of());

		processService.findProcessVersionsByDefinitionKey(
			"invoice", "acme", Optional.of(true), Locale.ENGLISH, user);

		verify(bpmProvider).findProcessVersionsByDefinitionKey("invoice", "acme", Optional.of(true), user);
	}

	@Test
	void fetchDiagram_delegatesToTheProvider() {
		ProcessDiagram diagram = new ProcessDiagram("id-1", "<definitions/>");
		when(bpmProvider.fetchDiagram("id-1", user)).thenReturn(diagram);

		assertThat(processService.fetchDiagram("id-1", Locale.ENGLISH, user).getBpmn20Xml())
			.isEqualTo("<definitions/>");
	}

	@Test
	void findProcessStatistics_delegatesToTheProvider() {
		when(bpmProvider.findProcessStatistics("id-1", user)).thenReturn(List.of());

		processService.findProcessStatistics("id-1", Locale.ENGLISH, user);

		verify(bpmProvider).findProcessStatistics("id-1", user);
	}

	@Test
	void getProcessStatistics_forwardsTheQueryParameters() {
		Map<String, Object> queryParams = new HashMap<>();
		queryParams.put("failedJobs", "true");
		when(bpmProvider.getProcessStatistics(queryParams, user)).thenReturn(List.of());

		processService.getProcessStatistics(queryParams, Locale.ENGLISH, user);

		verify(bpmProvider).getProcessStatistics(queryParams, user);
	}

	// ---------- responses with no body ----------

	@Test
	void suspendProcessInstance_answers204() {
		ResponseEntity<Void> response =
			processService.suspendProcessInstance("pi-1", Boolean.TRUE, Locale.ENGLISH, user);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		assertThat(response.getBody()).isNull();
		verify(bpmProvider).suspendProcessInstance("pi-1", Boolean.TRUE, user);
	}

	@Test
	void deleteProcessInstance_answers204() {
		ResponseEntity<Void> response =
			processService.deleteProcessInstance("pi-1", Locale.ENGLISH, user);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		verify(bpmProvider).deleteProcessInstance("pi-1", user);
	}

	@Test
	void deleteProcessDefinition_answers204AndForwardsCascade() {
		ResponseEntity<Void> response =
			processService.deleteProcessDefinition("id-1", Optional.of(true), Locale.ENGLISH, user);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		verify(bpmProvider).deleteProcessDefinition("id-1", Optional.of(true), user);
	}

	@Test
	void suspendProcessDefinition_answers204AndForwardsEveryArgument() {
		ResponseEntity<Void> response = processService.suspendProcessDefinition(
			"id-1", Boolean.TRUE, Boolean.FALSE, Optional.of("2026-01-01T10:00:00"), Locale.ENGLISH, user);

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
		verify(bpmProvider).suspendProcessDefinition(
			"id-1", Boolean.TRUE, Boolean.FALSE, "2026-01-01T10:00:00", user);
	}

	@Test
	void suspendProcessDefinition_unwrapsAnAbsentExecutionDateToNull() {
		processService.suspendProcessDefinition(
			"id-1", Boolean.TRUE, Boolean.FALSE, Optional.empty(), Locale.ENGLISH, user);

		// null means "suspend now"; see ProcessProviderTest for what a non-null date does to the body
		verify(bpmProvider).suspendProcessDefinition("id-1", Boolean.TRUE, Boolean.FALSE, null, user);
	}

	// ---------- deployment resource data (CIB7-2556) ----------

	private static Data resourceData() {
		return new Data("probe.bpmn", "application/xml", new ByteArrayResource("<definitions/>".getBytes()), 14);
	}

	@Test
	void fetchDataFromDeploymentResource_handsTheAuthenticatedUserToTheProvider() throws Exception {
		MockHttpServletRequest rq = new MockHttpServletRequest();
		when(bpmProvider.fetchDataFromDeploymentResource(any(), eq("d1"), eq("r1"), eq("probe.bpmn"), eq(user)))
			.thenReturn(resourceData());

		ResponseEntity<InputStreamSource> response = processService.fetchDataFromDeploymentResource(
			"d1", "r1", "probe.bpmn", null, user, rq, new MockHttpServletResponse());

		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getContentType()).hasToString("application/xml");
		assertThat(response.getBody().getInputStream().readAllBytes()).isEqualTo("<definitions/>".getBytes());
		verify(bpmProvider).fetchDataFromDeploymentResource(any(), eq("d1"), eq("r1"), eq("probe.bpmn"), eq(user));
	}

	@Test
	void fetchDataFromDeploymentResource_neverTurnsTheTokenQueryValueIntoAnAuthorizationHeader() {
		MockHttpServletRequest rq = new MockHttpServletRequest();
		rq.addHeader("Authorization", "Bearer real");
		ArgumentCaptor<HttpServletRequest> forwarded = ArgumentCaptor.forClass(HttpServletRequest.class);
		when(bpmProvider.fetchDataFromDeploymentResource(forwarded.capture(), any(), any(), any(), any()))
			.thenReturn(resourceData());

		processService.fetchDataFromDeploymentResource(
			"d1", "r1", "probe.bpmn", "forged", user, rq, new MockHttpServletResponse());

		assertThat(forwarded.getValue().getHeader("Authorization")).isEqualTo("Bearer real");
		assertThat(Collections.list(forwarded.getValue().getHeaders("Authorization"))).containsExactly("Bearer real");
	}

	@Test
	void fetchDataFromDeploymentResource_redirectsToTheResourcePageAndRethrowsWhenTheProviderFails() {
		MockHttpServletResponse res = new MockHttpServletResponse();
		NoObjectFoundException notFound = new NoObjectFoundException("not found");
		when(bpmProvider.fetchDataFromDeploymentResource(any(), any(), any(), any(), any())).thenThrow(notFound);

		assertThatThrownBy(() -> processService.fetchDataFromDeploymentResource(
				"d1", "r1", "probe.bpmn", null, user, new MockHttpServletRequest(), res))
			.isSameAs(notFound);
		assertThat(res.getRedirectedUrl()).isEqualTo("../../../#/flow/auth/deployments/d1/resources/r1");
	}

	// ---------- content type of previews and downloads (CIB7-3230) ----------
	// Spring Framework 7.1 rejects a whole MIME type for one bad parameter, 7.0 accepted it.
	// Both call sites must give the same content type on Spring Boot 4.1 and 4.2.

	private ResponseEntity<byte[]> previewWithContentType(String contentType) {
		ReflectionTestUtils.setField(processService, "baseUserProvider", mock(BaseUserProvider.class));
		when(bpmProvider.fetchProcessInstanceVariableData(eq("pi-1"), eq("doc"), any()))
			.thenReturn(ResponseEntity.ok("data".getBytes()));

		return processService.findProcessInstanceVariableData(
			"pi-1", "doc", Optional.empty(), Optional.of(contentType), Locale.ENGLISH, new MockHttpServletRequest());
	}

	@Test
	void findProcessInstanceVariableData_previewKeepsTheTypeOfAContentTypeWithAValuelessParameter() {
		ResponseEntity<byte[]> response = previewWithContentType("application/pdf; name");

		assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PDF);
		assertThat(response.getHeaders().getFirst("Content-Disposition")).isEqualTo("inline");
		assertThat(response.getBody()).isEqualTo("data".getBytes());
	}

	@Test
	void findProcessInstanceVariableData_previewFallsBackToOctetStreamForAnUnusableContentType() {
		assertThat(previewWithContentType("not a mime type").getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_OCTET_STREAM);
		// a wildcard parses, but HttpHeaders.setContentType rejects it
		assertThat(previewWithContentType("image/*").getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_OCTET_STREAM);
	}

	private ResponseEntity<InputStreamSource> downloadDeploymentResourceWithContentType(String contentType) {
		when(bpmProvider.fetchDataFromDeploymentResource(any(), eq("d1"), eq("r1"), eq("probe.pdf"), eq(user)))
			.thenReturn(new Data("probe.pdf", contentType, new ByteArrayResource(new byte[] { 1, 2 }), 2));

		return processService.fetchDataFromDeploymentResource(
			"d1", "r1", "probe.pdf", null, user, new MockHttpServletRequest(), new MockHttpServletResponse());
	}

	@Test
	void fetchDataFromDeploymentResource_keepsTheTypeOfAContentTypeWithAValuelessParameter() {
		assertThat(downloadDeploymentResourceWithContentType("application/pdf; name").getHeaders().getContentType())
			.isEqualTo(MediaType.APPLICATION_PDF);
	}

	@Test
	void fetchDataFromDeploymentResource_fallsBackToOctetStreamForAnUnparseableContentType() {
		assertThat(downloadDeploymentResourceWithContentType("not a mime type").getHeaders().getContentType())
			.isEqualTo(MediaType.APPLICATION_OCTET_STREAM);
	}

	// ---------- permissions are the engine's job ----------

	@Test
	void leavesThePermissionCheckToTheEngine() {
		when(bpmProvider.findProcesses(user)).thenReturn(List.of());

		processService.findProcesses(Locale.ENGLISH, user);

		verify(bpmProvider, never()).getUserAuthorization(any());
	}

	@Test
	void passesTheEnginesRefusalThrough() {
		when(bpmProvider.findProcesses(user)).thenThrow(new AccessDeniedException("engine says no"));

		assertThatThrownBy(() -> processService.findProcesses(Locale.ENGLISH, user))
			.isInstanceOf(AccessDeniedException.class)
			.hasMessage("engine says no");
		verify(bpmProvider, never()).getUserAuthorization(any());
	}

	@Test
	void getDeployedStartForm_passesEngineErrorsOnUnwrapped() {
		EngineNotReachableException unreachable = new EngineNotReachableException(new ConnectException("Connection refused"));
		when(bpmProvider.getDeployedStartForm("def-1", user)).thenThrow(unreachable);

		assertThatThrownBy(() -> processService.getDeployedStartForm("def-1", Locale.ENGLISH, user)).isSameAs(unreachable);

		UnknownEngineException unknown = new UnknownEngineException();
		when(bpmProvider.getDeployedStartForm("def-2", user)).thenThrow(unknown);

		assertThatThrownBy(() -> processService.getDeployedStartForm("def-2", Locale.ENGLISH, user)).isSameAs(unknown);
	}

	@Test
	void getDeployedStartForm_passesARefusedPermissionOnForItsStatus() {
		PermissionDeniedException denied = new PermissionDeniedException("no READ on the definition", new RuntimeException());
		when(bpmProvider.getDeployedStartForm("def-1", user)).thenThrow(denied);

		assertThatThrownBy(() -> processService.getDeployedStartForm("def-1", Locale.ENGLISH, user)).isSameAs(denied);
	}

	@Test
	void uploadProcessInstanceVariableFileData_passesARefusedPermissionOnForItsStatus() {
		BaseUserProvider<?> userProvider = mock(BaseUserProvider.class);
		ReflectionTestUtils.setField(processService, "baseUserProvider", userProvider);
		HttpServletRequest request = mock(HttpServletRequest.class);
		when(userProvider.checkAuthorization(request, true)).thenReturn(user);
		MultipartFile file = new MockMultipartFile("data", "a.txt", "text/plain", new byte[] { 1 });
		PermissionDeniedException denied = new PermissionDeniedException("no UPDATE on the instance", new RuntimeException());
		doThrow(denied).when(bpmProvider).uploadProcessInstanceVariableFileData("pi-1", "doc", file, "File", user);

		assertThatThrownBy(() -> processService.uploadProcessInstanceVariableFileData("pi-1", "doc", file, Optional.empty(), Locale.ENGLISH, request))
			.isSameAs(denied);
	}
}
