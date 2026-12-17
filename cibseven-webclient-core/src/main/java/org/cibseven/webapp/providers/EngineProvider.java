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

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.function.LongSupplier;

import org.cibseven.webapp.config.EngineRestProperties;
import org.cibseven.webapp.config.EngineRestSource;
import org.cibseven.webapp.exception.InvalidUserIdException;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.rest.model.Engine;
import org.cibseven.webapp.rest.model.EngineConfiguration;
import org.cibseven.webapp.rest.model.NewUser;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import lombok.extern.slf4j.Slf4j;

import tools.jackson.core.JacksonException;

@Slf4j
@Component
public class EngineProvider extends SevenProviderBase implements IEngineProvider {

	private static final String ENGINE_SUB_PATH = "/engine";

	/** How long the default engine of the main engine-rest is kept, so that one named "default" deployed later is found. */
	static final long MAIN_DEFAULT_KEPT_MILLIS = Duration.ofMinutes(1).toMillis();
	/** How long it is kept when no engine was found, so that an engine-rest that is down is not listed for every request. */
	static final long NO_MAIN_DEFAULT_KEPT_MILLIS = Duration.ofSeconds(5).toMillis();

	record MainDefault(String engineId, long readAt) {}

	private volatile MainDefault mainDefault;

	private String effectiveDefaultEngineName = null;

	LongSupplier clock = System::currentTimeMillis;

	/** This provider knows the engines itself, also when it is built by hand. */
	@Override
	protected IEngineProvider getEngineProviderForDefault() {
		return this;
	}

	@Override
	public Collection<Engine> getProcessEngineDefinitions() {
		List<Engine> allEngines = new ArrayList<>(listMainEngines());
		EngineRestProperties engineRestProperties = properties.getEngineRest();

		// Fetch engines from additional URLs
		if (engineRestProperties.getAdditionalEngineRest() != null) {
			for (EngineRestSource additional : engineRestProperties.getAdditionalEngineRest()) {
				try {
					String additionalPath = additional.effectivePath();
					String additionalUrl = buildEngineRestUrl(additional.getUrl(), additionalPath) + ENGINE_SUB_PATH;
					Engine[] additionalEngines = ((ResponseEntity<Engine[]>) doGet(additionalUrl, Engine[].class, null, false)).getBody();
					
					if (additionalEngines != null) {
						// Sort engines alphabetically by name within this source
						Arrays.sort(additionalEngines, (e1, e2) -> e1.getName().compareToIgnoreCase(e2.getName()));
						
						for (Engine engine : additionalEngines) {
							enrichEngine(engine, additional.getUrl(), additionalPath, additional.getDisplayName(), additional.getTooltip(), false);
							allEngines.add(engine);
						}
					}
				} catch (Exception e) {
					log.warn("Failed to fetch engines from additional URL {}: {}", additional.getUrl(), e.getMessage());
				}
			}
		}
		
		return allEngines;
	}

	/** The engines of the main engine-rest, sorted by name; none if it cannot be listed. */
	private List<Engine> listMainEngines() {
		List<Engine> engines = new ArrayList<>();
		EngineRestProperties engineRestProperties = properties.getEngineRest();
		String defaultUrl = engineRestProperties.getUrl();
		String defaultPath = engineRestProperties.getPath();
		try {
			String fullUrl = buildEngineRestUrl(defaultUrl, defaultPath) + ENGINE_SUB_PATH;
			Engine[] defaultEngines = ((ResponseEntity<Engine[]>) doGet(fullUrl, Engine[].class, null, false)).getBody();
			if (defaultEngines != null) {
				// Sort engines alphabetically by name within this source
				Arrays.sort(defaultEngines, (e1, e2) -> e1.getName().compareToIgnoreCase(e2.getName()));
				for (Engine engine : defaultEngines) {
					enrichEngine(engine, defaultUrl, defaultPath, engineRestProperties.getDisplayName(), engineRestProperties.getTooltip(), true);
					engines.add(engine);
				}
			}
		} catch (Exception e) {
			log.warn("Failed to fetch engines from default URL: {}", e.getMessage());
		}
		return engines;
	}
	
	/**
	 * Enriches an engine with id, url, path, displayName, and tooltip.
	 * @param engine the engine to enrich
	 * @param sourceUrl the base URL of the engine REST server
	 * @param sourcePath the REST path of the engine server
	 * @param baseDisplayName the base display name from config
	 * @param baseTooltip the base tooltip from config
	 * @param isDefaultSource true if from default source, false if from additional source
	 */
	private void enrichEngine(Engine engine, String sourceUrl, String sourcePath, String baseDisplayName, String baseTooltip, boolean isDefaultSource) {
		// Store the URL and path so engine knows where it came from
		engine.setUrl(sourceUrl);
		engine.setPath(sourcePath);
		
		// Set ID format based on source:
		// - Default engine: simple format (just engine name) for backward compatibility and relative URLs in embedded forms
		// - Additional engine: full format (url|path|engineName) for unique identification across servers
		if (isDefaultSource) {
			engine.setId(engine.getName());
		} else {
			engine.setId(sourceUrl + "|" + sourcePath + "|" + engine.getName());
		}
		
		// Set displayName: append engine name in parentheses if not "default"
		if (baseDisplayName != null && !baseDisplayName.isEmpty()) {
			if (IEngineProvider.isNamedDefaultEngine(engine.getName())) {
				engine.setDisplayName(baseDisplayName);
			} else {
				engine.setDisplayName(baseDisplayName + " (" + engine.getName() + ")");
			}
		} else {
			engine.setDisplayName(engine.getName());
		}

		// Set tooltip: append engine name in parentheses if not "default"
		if (baseTooltip != null && !baseTooltip.isEmpty()) {
			if (IEngineProvider.isNamedDefaultEngine(engine.getName())) {
				engine.setTooltip(baseTooltip);
			} else {
				engine.setTooltip(baseTooltip + " (" + engine.getName() + ")");
			}
		}
	}

	@Override
	@Nullable
	public EngineConfiguration getEngineConfiguration(String engineId) {
		String url = getEngineRestUrlForEngine(engineId) + "/configuration";
		try {
			return doGet(url, EngineConfiguration.class, null, false).getBody();
		} catch (RestClientException e) {
			// The endpoint answered, but its body cannot be mapped onto EngineConfiguration.
			// EngineConfiguration's own readers are lenient (e.g. historyTimeToLive accepts "P180D"),
			// so this is a last line of defense against engine-rest builds that report a field in a
			// shape this webclient does not know. Rethrowing would make /info/properties fail with
			// HTTP 500, and the frontend, which waits for it on startup, would stay blank. Instead,
			// fall back to the legacy configuration, like for an engine without this endpoint.
			// Only unreadable responses are handled here: connection errors and HTTP errors keep
			// their current handling.
			if (isUnreadableResponse(e)) {
				log.warn("Engine configuration at {} could not be read, falling back to legacy configuration", url, e);
				return null;
			}
			throw e;
		} catch (SystemException e) {
			if (e.getCause() instanceof HttpClientErrorException.NotFound ||
				// for CIB seven before 2.2.0, with auth enabled, the endpoint returns 401 instead of 404 when not found
				e.getCause() instanceof HttpClientErrorException.Unauthorized) {
				log.warn("Engine configuration endpoint not found or secured at {}, falling back to legacy configuration", url);
				return null;
			}
			throw e;
		}
	}

	/**
	 * Whether the given error means that a response arrived but its body could not be read into
	 * the expected type (Spring wraps the {@link HttpMessageNotReadableException} of the message
	 * converter into a {@link RestClientException}).
	 */
	private static boolean isUnreadableResponse(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause()) {
			if (cause instanceof HttpMessageNotReadableException) {
				return true;
			}
			if (cause.getCause() == cause) {
				break;
			}
		}
		return false;
	}

	@Override
	public String getEffectiveDefaultEngineId() {
		if (effectiveDefaultEngineName == null) {
			effectiveDefaultEngineName = IEngineProvider.super.getEffectiveDefaultEngineId();
		}
		return effectiveDefaultEngineName;
	}

	/**
	 * Lists only the main engine-rest, so a slow or unreachable other server does not hold up requests.
	 * Listed again once kept long enough: it decides where requests without an engine go, so an engine
	 * named "default" deployed later, or an engine-rest that is back, must be found.
	 */
	@Override
	public String getMainDefaultEngineId() {
		long now = clock.getAsLong();
		MainDefault known = mainDefault;
		if (known == null || now - known.readAt() >= (known.engineId() != null ? MAIN_DEFAULT_KEPT_MILLIS : NO_MAIN_DEFAULT_KEPT_MILLIS)) {
			known = new MainDefault(IEngineProvider.effectiveDefaultEngineId(listMainEngines()), now);
			mainDefault = known;
		}
		return known.engineId();
	}

	@Override
	public Boolean requiresSetup(String engineId) {
		String url = getEngineRestUrlForEngine(engineId) + "/setup/status";
		return doGet(url, Boolean.class, null, false).getBody();
	}

	@Override
	public void createSetupUser(NewUser user, String engineId) throws InvalidUserIdException {
		String url = getEngineRestUrlForEngine(engineId) + "/setup/user/create";
		try {
			//	A JSON object with the following properties:
			//	Name 	Type 	Description
			//	profile 	Array 	A JSON object containing variable key-value pairs. The object contains the following properties: id (String), firstName (String), lastName (String) and email (String).
			//	credentials 	Array 	A JSON object containing variable key-value pairs. The object contains the following property: password (String). 	 * 

			String body = "{\"profile\":"
					+ user.getProfile().json()
					+ ",\"credentials\":"
					+ user.getCredentials().json()
					+ "}";

			doPost(url, body , null, null);

		} catch (JacksonException e) {
			SystemException se = new SystemException(e);
			log.info("Exception in createUser(...):", se);
			throw se;
		}

	}
}
