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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;

import org.cibseven.webapp.config.EngineRestSource;
import org.cibseven.webapp.exception.UnknownEngineException;
import org.cibseven.webapp.rest.TestRestTemplateConfiguration;
import org.cibseven.webapp.rest.model.Engine;
import org.cibseven.webapp.rest.model.EngineConfiguration;
import org.cibseven.webapp.rest.model.NewUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

public class EngineProviderTest {

	private static final String ENGINE_CONFIG_JSON =
			"{\"engineName\":\"default\",\"historyLevel\":\"full\",\"authorizationEnabled\":true,\"enablePasswordPolicy\":false}";

	private MockWebServer mockWebServer;
	private EngineProvider provider;

	@BeforeEach
	public void setUp() throws IOException {
		mockWebServer = new MockWebServer();
		mockWebServer.start();

		provider = new EngineProvider();
		ReflectionTestUtils.setField(provider, "customRestTemplate", TestRestTemplateConfiguration.webclientCustomRestTemplate());
		provider.properties.getEngineRest().setUrl("http://localhost:" + mockWebServer.getPort());
		provider.properties.getEngineRest().setPath("/engine-rest");
		provider.properties.getCustom().getSpring().getJackson().getParser().setMaxSize(20_000_000);
	}

	@AfterEach
	public void tearDown() throws IOException {
		mockWebServer.shutdown();
	}

	@Test
	public void testGetEffectiveDefaultEngineConfiguration_callsCorrectUrl() throws InterruptedException {
		// First request: getProcessEngineDefinitions() lists engines from the default source (/engine).
		mockWebServer.enqueue(new MockResponse()
				.setBody("[{\"name\":\"default\"}]")
				.addHeader("Content-Type", "application/json"));
		// Second request: configuration of the resolved effective default engine.
		mockWebServer.enqueue(new MockResponse()
				.setBody(ENGINE_CONFIG_JSON)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEffectiveDefaultEngineConfiguration();

		RecordedRequest listRequest = mockWebServer.takeRequest();
		assertEquals("/engine-rest/engine", listRequest.getPath());
		RecordedRequest request = mockWebServer.takeRequest();
		assertEquals("/engine-rest/configuration", request.getPath());
		assertNotNull(result);
		assertEquals("full", result.getHistoryLevel());
		assertTrue(result.isAuthorizationEnabled());
		assertFalse(result.isEnablePasswordPolicy());
	}

	@Test
	public void testGetEngineConfiguration_withNullName_asksTheEngineNamedDefault() throws InterruptedException {
		enqueueJson("[{\"name\":\"other\"},{\"name\":\"default\"}]");
		enqueueJson(ENGINE_CONFIG_JSON);

		assertNotNull(provider.getEngineConfiguration(null));

		assertEquals("/engine-rest/engine", mockWebServer.takeRequest().getPath());
		assertEquals("/engine-rest/configuration", mockWebServer.takeRequest().getPath());
	}

	/** Without an engine named "default" the base path reaches no engine: ask the effective default engine. */
	@Test
	public void testGetEngineConfiguration_withEmptyName_andNoEngineNamedDefault_asksTheFirstEngine() throws InterruptedException {
		enqueueJson("[{\"name\":\"beta\"},{\"name\":\"alpha\"}]");
		enqueueJson(ENGINE_CONFIG_JSON);

		assertNotNull(provider.getEngineConfiguration(""));

		assertEquals("/engine-rest/engine", mockWebServer.takeRequest().getPath());
		assertEquals("/engine-rest/engine/alpha/configuration", mockWebServer.takeRequest().getPath());
	}

	/** The effective default engine is looked up once, then every request without an engine reuses it. */
	@Test
	public void testGetEngineConfiguration_withoutName_listsTheEnginesOnce() throws InterruptedException {
		enqueueJson("[{\"name\":\"alpha\"}]");
		enqueueJson(ENGINE_CONFIG_JSON);
		enqueueJson(ENGINE_CONFIG_JSON);

		provider.getEngineConfiguration(null);
		provider.getEngineConfiguration(null);

		assertEquals("/engine-rest/engine", mockWebServer.takeRequest().getPath());
		assertEquals("/engine-rest/engine/alpha/configuration", mockWebServer.takeRequest().getPath());
		assertEquals("/engine-rest/engine/alpha/configuration", mockWebServer.takeRequest().getPath());
	}

	/** No engine can be listed: the base path, as before. */
	@Test
	public void testGetEngineConfiguration_withoutName_andNoEngineListed_callsTheBasePath() throws InterruptedException {
		enqueueJson("[]");
		enqueueJson(ENGINE_CONFIG_JSON);

		provider.getEngineConfiguration(null);

		assertEquals("/engine-rest/engine", mockWebServer.takeRequest().getPath());
		assertEquals("/engine-rest/configuration", mockWebServer.takeRequest().getPath());
	}

	/** An engine named "default" deployed later is found once the main default has been kept a minute. */
	@Test
	public void testGetMainDefaultEngineId_isListedAgainAfterAMinute() throws InterruptedException {
		AtomicLong now = new AtomicLong(1_000);
		provider.clock = now::get;
		enqueueJson("[{\"name\":\"alpha\"}]");
		enqueueJson("[{\"name\":\"alpha\"},{\"name\":\"default\"}]");

		assertEquals("alpha", provider.getMainDefaultEngineId());
		now.addAndGet(EngineProvider.MAIN_DEFAULT_KEPT_MILLIS - 1);
		assertEquals("alpha", provider.getMainDefaultEngineId());
		now.incrementAndGet();
		assertEquals("default", provider.getMainDefaultEngineId());

		assertEquals(2, mockWebServer.getRequestCount());
	}

	/** An engine-rest that lists no engine, e.g. while it is down, is not listed again for every request, but soon. */
	@Test
	public void testGetMainDefaultEngineId_noEngine_isListedAgainAfterAFewSeconds() throws InterruptedException {
		AtomicLong now = new AtomicLong(1_000);
		provider.clock = now::get;
		mockWebServer.enqueue(new MockResponse().setResponseCode(503));
		enqueueJson("[{\"name\":\"alpha\"}]");

		assertNull(provider.getMainDefaultEngineId());
		now.addAndGet(EngineProvider.NO_MAIN_DEFAULT_KEPT_MILLIS - 1);
		assertNull(provider.getMainDefaultEngineId());
		now.incrementAndGet();
		assertEquals("alpha", provider.getMainDefaultEngineId());

		assertEquals(2, mockWebServer.getRequestCount());
	}

	/**
	 * A request without an engine lists only the main engine-rest: another server, slow or with an engine
	 * named "default", neither holds it up nor takes it elsewhere.
	 */
	@Test
	public void testGetEngineConfiguration_withoutName_doesNotListTheOtherEngineRestServers() throws InterruptedException {
		EngineRestSource additional = new EngineRestSource();
		additional.setUrl("http://127.0.0.1:" + mockWebServer.getPort() + "/");
		additional.setPath("other-rest");
		provider.properties.getEngineRest().getAdditionalEngineRest().add(additional);
		enqueueJson("[{\"name\":\"alpha\"}]");
		enqueueJson(ENGINE_CONFIG_JSON);

		assertNotNull(provider.getEngineConfiguration(null));

		assertEquals("/engine-rest/engine", mockWebServer.takeRequest().getPath());
		assertEquals("/engine-rest/engine/alpha/configuration", mockWebServer.takeRequest().getPath());
		assertEquals(2, mockWebServer.getRequestCount());
	}

	/** Case-sensitive like the engine: "Default" is an engine of its own, under /engine/Default. */
	@Test
	public void testGetEngineConfiguration_withDefaultInAnotherCase_includesEngineInUrl() throws InterruptedException {
		enqueueJson(ENGINE_CONFIG_JSON);
		enqueueJson(ENGINE_CONFIG_JSON);

		provider.getEngineConfiguration("Default");
		provider.getEngineConfiguration("http://localhost:" + mockWebServer.getPort() + "|/engine-rest|DEFAULT");

		assertEquals("/engine-rest/engine/Default/configuration", mockWebServer.takeRequest().getPath());
		assertEquals("/engine-rest/engine/DEFAULT/configuration", mockWebServer.takeRequest().getPath());
	}

	private void enqueueJson(String body) {
		mockWebServer.enqueue(new MockResponse().setBody(body).addHeader("Content-Type", "application/json"));
	}

	@Test
	public void testGetEngineConfiguration_withDefaultName_callsDefaultUrl() throws InterruptedException {
		mockWebServer.enqueue(new MockResponse()
				.setBody(ENGINE_CONFIG_JSON)
				.addHeader("Content-Type", "application/json"));

		provider.getEngineConfiguration("default");

		RecordedRequest request = mockWebServer.takeRequest();
		assertEquals("/engine-rest/configuration", request.getPath());
	}

	@Test
	public void testGetEngineConfiguration_withEngineName_includesEngineInUrl() throws InterruptedException {
		String engineJson =
				"{\"engineName\":\"myEngine\",\"historyLevel\":\"audit\",\"authorizationEnabled\":false,\"enablePasswordPolicy\":true}";
		mockWebServer.enqueue(new MockResponse()
				.setBody(engineJson)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("myEngine");

		RecordedRequest request = mockWebServer.takeRequest();
		assertEquals("/engine-rest/engine/myEngine/configuration", request.getPath());
		assertNotNull(result);
		assertEquals("audit", result.getHistoryLevel());
		assertFalse(result.isAuthorizationEnabled());
		assertTrue(result.isEnablePasswordPolicy());
	}

	@Test
	public void testGetEngineConfiguration_missingNewFields_areUnknown() {
		// An engine-rest before 3.0.0 doesn't report these two fields. They must stay null
		// ("unknown") instead of falling back to the engine defaults (-1 / true): such an engine
		// may well have enforcement switched off, and a made-up `true` would make the UI block
		// choices the engine actually allows.
		mockWebServer.enqueue(new MockResponse()
				.setBody(ENGINE_CONFIG_JSON)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNotNull(result);
		assertNull(result.getHistoryTimeToLive());
		assertNull(result.getEnforceHistoryTimeToLive());
	}

	@Test
	public void testGetEngineConfiguration_noDefaultConfigured_isMinusOneNotUnknown() {
		// An engine-rest since 3.0.0 always reports both fields; "no engine default configured"
		// arrives as -1 and must be kept as -1, distinguishable from "unknown" (null).
		String json =
				"{\"engineName\":\"default\",\"historyLevel\":\"full\",\"authorizationEnabled\":true,"
				+ "\"enablePasswordPolicy\":false,\"historyTimeToLive\":-1,\"enforceHistoryTimeToLive\":true}";
		mockWebServer.enqueue(new MockResponse()
				.setBody(json)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNotNull(result);
		assertEquals(-1, result.getHistoryTimeToLive());
		assertTrue(result.getEnforceHistoryTimeToLive());
	}

	@Test
	public void testGetEngineConfiguration_nullNewFields_areUnknown() {
		// Engines never send explicit nulls for these fields, but if one does, null must be read
		// as "unknown", exactly like a missing property.
		String nullJson =
				"{\"engineName\":\"default\",\"historyLevel\":\"full\",\"authorizationEnabled\":true,"
				+ "\"enablePasswordPolicy\":false,\"historyTimeToLive\":null,\"enforceHistoryTimeToLive\":null}";
		mockWebServer.enqueue(new MockResponse()
				.setBody(nullJson)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNotNull(result);
		assertNull(result.getHistoryTimeToLive());
		assertNull(result.getEnforceHistoryTimeToLive());
	}

	@Test
	public void testGetEngineConfiguration_reportedNewFields_areDeserialized() {
		String partialJson =
				"{\"engineName\":\"default\",\"historyLevel\":\"full\",\"authorizationEnabled\":true,"
				+ "\"enablePasswordPolicy\":false,\"historyTimeToLive\":30,\"enforceHistoryTimeToLive\":false}";
		mockWebServer.enqueue(new MockResponse()
				.setBody(partialJson)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNotNull(result);
		assertEquals(30, result.getHistoryTimeToLive());
		assertFalse(result.getEnforceHistoryTimeToLive());
	}

	@Test
	public void testGetEngineConfiguration_isoStringHistoryTimeToLive_isReadInDays() {
		// engine-rest builds between the first exposure of the field and the typed DTO report the
		// raw configured string. "P180D" used to fail the whole response (and with it
		// /info/properties and the frontend startup); it must be read as 180 days instead.
		String json =
				"{\"engineName\":\"default\",\"historyLevel\":\"audit\",\"authorizationEnabled\":false,"
				+ "\"enablePasswordPolicy\":false,\"historyTimeToLive\":\"P180D\",\"enforceHistoryTimeToLive\":true}";
		mockWebServer.enqueue(new MockResponse()
				.setBody(json)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNotNull(result);
		assertEquals(180, result.getHistoryTimeToLive());
		assertTrue(result.getEnforceHistoryTimeToLive());
		assertEquals("audit", result.getHistoryLevel());
		assertFalse(result.isAuthorizationEnabled());
	}

	@Test
	public void testGetEngineConfiguration_unparsableHistoryTimeToLive_isUnknownAndKeepsTheRest() {
		// An unexpected TTL value is read as unknown (null) without losing the rest of the engine
		// configuration - the engine's real history level and authorization setting still apply.
		String json =
				"{\"engineName\":\"default\",\"historyLevel\":\"audit\",\"authorizationEnabled\":false,"
				+ "\"enablePasswordPolicy\":false,\"historyTimeToLive\":\"forever\",\"enforceHistoryTimeToLive\":false}";
		mockWebServer.enqueue(new MockResponse()
				.setBody(json)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNotNull(result);
		assertNull(result.getHistoryTimeToLive());
		assertFalse(result.getEnforceHistoryTimeToLive());
		assertEquals("audit", result.getHistoryLevel());
		assertFalse(result.isAuthorizationEnabled());
	}

	@Test
	public void testGetEngineConfiguration_unreadableResponse_fallsBackToLegacyConfiguration() {
		// Last line of defense: a response that cannot be mapped at all (here: a field in a shape
		// the webclient does not know) must not fail /info/properties with HTTP 500, which would
		// leave the frontend blank on startup. null makes InfoService use the legacy configuration,
		// like for an engine without the configuration endpoint.
		String json =
				"{\"engineName\":\"default\",\"historyLevel\":\"full\",\"authorizationEnabled\":{\"enabled\":true}}";
		mockWebServer.enqueue(new MockResponse()
				.setBody(json)
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNull(result);
	}

	@Test
	public void testGetEngineConfiguration_malformedJson_fallsBackToLegacyConfiguration() {
		mockWebServer.enqueue(new MockResponse()
				.setBody("{\"engineName\":\"default\",")
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNull(result);
	}

	@Test
	public void testGetEngineConfiguration_serverError_isNotSwallowed() {
		// Only unreadable responses fall back; real errors keep their handling.
		mockWebServer.enqueue(new MockResponse().setResponseCode(500));

		assertThrows(RuntimeException.class, () -> provider.getEngineConfiguration("default"));
	}

	@Test
	void testGetEngineConfiguration_notFound_returnsNull() {
		mockWebServer.enqueue(new MockResponse().setResponseCode(404));

		EngineConfiguration result = provider.getEngineConfiguration("default");

		assertNull(result);
	}

	@Test
	public void testRequiresSetup_withDefaultEngine_callsCorrectUrl() throws InterruptedException {
		mockWebServer.enqueue(new MockResponse()
				.setBody("false")
				.addHeader("Content-Type", "application/json"));

		Boolean result = provider.requiresSetup("default");

		RecordedRequest request = mockWebServer.takeRequest();
		assertEquals("/engine-rest/setup/status", request.getPath());
		assertFalse(result);
	}

	@Test
	public void testRequiresSetup_withNamedEngine_includesEngineInUrl() throws InterruptedException {
		mockWebServer.enqueue(new MockResponse()
				.setBody("true")
				.addHeader("Content-Type", "application/json"));

		Boolean result = provider.requiresSetup("myEngine");

		RecordedRequest request = mockWebServer.takeRequest();
		assertEquals("/engine-rest/engine/myEngine/setup/status", request.getPath());
		assertTrue(result);
	}

	@Test
	public void testRequiresSetup_withUnconfiguredEngineRestServer_isRejectedWithoutARequest() {
		// The mock server itself, but under a url that is not configured
		String engineId = "http://127.0.0.1:" + mockWebServer.getPort() + "|/engine-rest|default";

		assertThrows(UnknownEngineException.class, () -> provider.requiresSetup(engineId));
		assertEquals(0, mockWebServer.getRequestCount());
	}

	@Test
	public void testCreateSetupUser_withUnconfiguredEngineRestServer_isRejectedWithoutARequest() {
		String engineId = "http://127.0.0.1:" + mockWebServer.getPort() + "|/engine-rest|default";

		assertThrows(UnknownEngineException.class, () -> provider.createSetupUser(new NewUser(), engineId));
		assertEquals(0, mockWebServer.getRequestCount());
	}

	@Test
	public void testRequiresSetup_withConfiguredAdditionalEngineRestServer_callsIt() throws InterruptedException {
		EngineRestSource additional = new EngineRestSource();
		additional.setUrl("http://127.0.0.1:" + mockWebServer.getPort() + "/");
		additional.setPath("other-rest");
		provider.properties.getEngineRest().getAdditionalEngineRest().add(additional);
		mockWebServer.enqueue(new MockResponse()
				.setBody("true")
				.addHeader("Content-Type", "application/json"));

		Boolean result = provider.requiresSetup("http://127.0.0.1:" + mockWebServer.getPort() + "|/other-rest|default");

		RecordedRequest request = mockWebServer.takeRequest();
		assertEquals("/other-rest/setup/status", request.getPath());
		assertTrue(result);
	}

	@Test
	public void testGetEngineConfiguration_withNamedEngineOfAdditionalServer_includesEngineInUrl() throws InterruptedException {
		EngineRestSource additional = new EngineRestSource();
		additional.setUrl("http://127.0.0.1:" + mockWebServer.getPort() + "/");
		additional.setPath("other-rest");
		provider.properties.getEngineRest().getAdditionalEngineRest().add(additional);
		mockWebServer.enqueue(new MockResponse()
				.setBody("{\"authorizationEnabled\":false}")
				.addHeader("Content-Type", "application/json"));

		EngineConfiguration config = provider.getEngineConfiguration("http://127.0.0.1:" + mockWebServer.getPort() + "|/other-rest|second");

		// The engine the requests for this id go to (SevenProviderBase.getEngineRestUrl), not the server's default one
		assertEquals("/other-rest/engine/second/configuration", mockWebServer.takeRequest().getPath());
		assertFalse(config.isAuthorizationEnabled());
	}

	@Test
	public void testGetProcessEngineDefinitions_additionalPathWithoutLeadingSlash_isNormalizedInTheEngineId() throws InterruptedException {
		String additionalUrl = "http://127.0.0.1:" + mockWebServer.getPort();
		EngineRestSource additional = new EngineRestSource();
		additional.setUrl(additionalUrl);
		additional.setPath("other-rest");
		provider.properties.getEngineRest().getAdditionalEngineRest().add(additional);
		String engines = "[{\"name\":\"default\"}]";
		mockWebServer.enqueue(new MockResponse().setBody(engines).addHeader("Content-Type", "application/json"));
		mockWebServer.enqueue(new MockResponse().setBody(engines).addHeader("Content-Type", "application/json"));

		List<Engine> result = List.copyOf(provider.getProcessEngineDefinitions());

		assertEquals("/engine-rest/engine", mockWebServer.takeRequest().getPath());
		assertEquals("/other-rest/engine", mockWebServer.takeRequest().getPath());
		assertEquals(2, result.size());
		Engine additionalEngine = result.get(1);
		assertEquals("/other-rest", additionalEngine.getPath());
		assertEquals(additionalUrl + "|/other-rest|default", additionalEngine.getId());
		// the id the client sends back names the configured server
		assertTrue(provider.properties.getEngineRest().findEngineRestSource(additionalUrl, additionalEngine.getPath()).isPresent());
	}
}
