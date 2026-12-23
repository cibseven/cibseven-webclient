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
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import org.cibseven.webapp.auth.BaseUserProvider;
import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.auth.rest.StandardLogin;
import org.cibseven.webapp.config.EngineRestSource;
import org.cibseven.webapp.config.SevenWebclientProperties;
import org.cibseven.webapp.config.WebclientJsonMapper;
import org.cibseven.webapp.exception.BatchOperationException;
import org.cibseven.webapp.exception.DmnTransformationException;
import org.cibseven.webapp.exception.EngineNotReachableException;
import org.cibseven.webapp.exception.ExistingGroupRequestException;
import org.cibseven.webapp.exception.ExistingUserRequestException;
import org.cibseven.webapp.exception.ExpressionEvaluationException;
import org.cibseven.webapp.exception.InvalidAttributeValueException;
import org.cibseven.webapp.exception.InvalidPathValueException;
import org.cibseven.webapp.exception.InvalidUserIdException;
import org.cibseven.webapp.exception.InvalidValueHistoryTimeToLive;
import org.cibseven.webapp.exception.MissingVariableException;
import org.cibseven.webapp.exception.NoObjectFoundException;
import org.cibseven.webapp.exception.NoRessourcesFoundException;
import org.cibseven.webapp.exception.OptimisticLockingException;
import org.cibseven.webapp.exception.PasswordPolicyException;
import org.cibseven.webapp.exception.PermissionDeniedException;
import org.cibseven.webapp.exception.SubmitDeniedException;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.exception.UnknownEngineException;
import org.cibseven.webapp.exception.UnsupportedTypeException;
import org.cibseven.webapp.exception.VariableModificationException;
import org.cibseven.webapp.exception.WrongDeploymenIdException;
import org.cibseven.webapp.exception.InvalidGroupIdException;
import org.cibseven.webapp.rest.model.Authorization;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponents;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.MultiValueMap;

import org.cibseven.webapp.rest.CustomRestTemplate;
import lombok.extern.slf4j.Slf4j;

// RestTemplate is deprecated for removal from Spring Framework 7.1 on (Spring Boot 4.2, supported besides the default 4.1).
// The build on 4.2 runs with -Werror (CIB7-3228); the move to RestClient is CIB7-3234.
@SuppressWarnings("removal")
@Slf4j
public abstract class SevenProviderBase {

  protected static final String USER_ID_HEADER = "Context-User-ID";

	@Autowired(required = false)
	protected SevenWebclientProperties properties = new SevenWebclientProperties();

	@Autowired
	protected CustomRestTemplate customRestTemplate;

	@Autowired 
	@Lazy
	protected BaseUserProvider<? extends StandardLogin> baseUserProvider;

	/** Finds the default engine of the main engine-rest; not set in a provider built by hand. */
	@Autowired
	private ObjectProvider<IEngineProvider> engineProviders;

	/**
	 * The engine REST URL of the user's engine, see {@link #getEngineRestUrlForEngine(String)}.
	 *
	 * @param user the user object containing the engine ID
	 * @return the complete engine REST URL
	 */
	protected String getEngineRestUrl(CIBUser user) {
		return getEngineRestUrlForEngine(user != null ? user.getEngine() : null);
	}

	/**
	 * The engine REST URL of an engine id: an engine name of the main engine-rest, or
	 * {@code url|path|engineName} for an engine of a configured engine-rest server, e.g.
	 * {@code http://localhost:8080|/engine-rest|default}. The engine named exactly "default" is served
	 * at the base path, every other engine under {@code /engine/{name}}. A missing id is first resolved
	 * to the effective default engine, see {@link #resolveEngineId(String)}.
	 *
	 * @throws UnknownEngineException if the id names an engine-rest server that is not configured
	 */
	protected String getEngineRestUrlForEngine(String engineId) {
		String engine = resolveEngineId(engineId);
		if (IEngineProvider.isEngineUnspecified(engine)) {
			return getEngineRestUrl();
		}
		if (!IEngineProvider.isExternalEngine(engine)) {
			return engineUrl(getEngineRestUrl(), engine);
		}
		String[] parts = engine.split("\\|", 3);
		if (parts.length != 3) {
			log.warn("Invalid engine ID format, expected 'url|path|engineName'");
			return getEngineRestUrl();
		}
		return engineUrl(getConfiguredEngineRestUrl(parts[0], parts[1]), parts[2]);
	}

	private static String engineUrl(String engineRestUrl, String engineName) {
		return IEngineProvider.isNamedDefaultEngine(engineName) ? engineRestUrl : engineRestUrl + "/engine/" + engineName;
	}

	/**
	 * A missing engine id resolves to the default engine of the main engine-rest: its engine named
	 * "default", otherwise its first one. The base path serves only an engine named "default", so
	 * without one a request would reach no engine.
	 * <p>
	 * A request without an engine stays on the main engine-rest, as other code such as the embedded
	 * form URL assumes; the other engine-rest servers are not asked. Without an engine provider, or
	 * when the main engine-rest lists no engine, the id stays missing and the request goes to the base path.
	 */
	protected String resolveEngineId(String engineId) {
		if (!IEngineProvider.isEngineUnspecified(engineId)) {
			return engineId;
		}
		IEngineProvider engineProvider = getEngineProviderForDefault();
		String mainDefault = engineProvider != null ? engineProvider.getMainDefaultEngineId() : null;
		return mainDefault != null && !IEngineProvider.isExternalEngine(mainDefault) ? mainDefault : engineId;
	}

	/** The engine provider that knows the default engine, or null if there is none or more than one. */
	protected IEngineProvider getEngineProviderForDefault() {
		return engineProviders != null ? engineProviders.getIfUnique() : null;
	}

	/**
	 * Constructs the base engine REST URL without engine context.
	 * Use this for engine-agnostic operations.
	 * @return the base engine REST URL
	 */
	protected String getEngineRestUrl() {
		return buildEngineRestUrl(properties.getEngineRest().getUrl(), properties.getEngineRest().getPath());
	}

	/**
	 * The engine REST base URL of the server named by the url and path of an engine id
	 * {@code url|path|engineName}. Only a server configured in {@code cibseven.webclient.engineRest}
	 * (the default one or an {@code additionalEngineRest}) is used, with the URL from the configuration.
	 *
	 * @throws UnknownEngineException if no configured engine REST server has this url and path
	 */
	protected String getConfiguredEngineRestUrl(String url, String path) {
		EngineRestSource source = properties.getEngineRest().findEngineRestSource(url, path)
			.orElseThrow(() -> {
				log.warn("Rejected an engine id whose engine REST server is not configured: {}|{}", url, path);
				return new UnknownEngineException();
			});
		return buildEngineRestUrl(source.getUrl(), source.effectivePath());
	}

	/**
	 * Joins an engine REST server URL and its REST path, e.g. {@code http://host/} and
	 * {@code engine-rest} to {@code http://host/engine-rest}.
	 */
	protected static String buildEngineRestUrl(String url, String path) {
		String baseUrl = url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
		String restPath = path.startsWith("/") ? path : "/" + path;
		return baseUrl + restPath;
	}

	/**
	 * The engine REST URL of the user's engine with each of {@code pathSegments} as one encoded path
	 * segment, so a value such as a variable name with {@code ; ? # %} or a space reaches the engine unchanged.
	 */
	protected URI engineRestUri(CIBUser user, String... pathSegments) {
		return engineRestUri(user, Map.of(), pathSegments);
	}

	/**
	 * Like {@link #engineRestUri(CIBUser, String...)}, with {@code queryParams} as encoded query parameters.
	 * A collection value becomes a comma-separated list with each element encoded, the way engine-rest
	 * reads list parameters such as {@code variableNames}. A null value leaves the parameter out, and null
	 * elements are dropped, so neither reaches the engine as the text "null".
	 */
	protected URI engineRestUri(CIBUser user, Map<String, ?> queryParams, String... pathSegments) {
		UriComponentsBuilder builder = engineRestUriBuilder(user, pathSegments);
		queryParams.forEach((name, value) -> {
			if (value != null)
				builder.queryParam(UriUtils.encode(name, StandardCharsets.UTF_8), encodeQueryValue(value));
		});
		return builder.build(true).toUri();
	}

	private static String encodeQueryValue(Object value) {
		if (value instanceof Collection<?> values)
			return values.stream().filter(element -> element != null).map(SevenProviderBase::encodeQueryValue)
				.collect(Collectors.joining(","));
		return UriUtils.encode(String.valueOf(value), StandardCharsets.UTF_8);
	}

	/** Holds encoded values, so it must be built with {@code build(true)}. */
	private UriComponentsBuilder engineRestUriBuilder(CIBUser user, String... pathSegments) {
		// pathSegment() drops empty segments, and a proxy folds "." and ".." (also as %2E): either would
		// point the request at another endpoint, e.g. ".." at the task itself. Tomcat rejects an encoded "/" or "\"
		for (String segment : pathSegments) {
			if (segment == null || segment.isEmpty() || ".".equals(segment) || "..".equals(segment)
					|| segment.contains("/") || segment.contains("\\"))
				throw new InvalidPathValueException("Value", String.valueOf(segment));
		}
		UriComponents base = UriComponentsBuilder.fromUriString(getEngineRestUrl(user)).build();
		// encode() and pathSegment() would leave ";" as it is, which engine-rest reads as a matrix parameter
		String[] segments = Stream.concat(
				base.getPathSegments().stream().map(SevenProviderBase::encodeConfiguredSegment),
				Arrays.stream(pathSegments).map(segment -> UriUtils.encode(segment, StandardCharsets.UTF_8)))
			.toArray(String[]::new);
		// host and port as configured, so an underscore in the host stays valid
		return UriComponentsBuilder.newInstance()
			.scheme(base.getScheme()).userInfo(base.getUserInfo()).host(base.getHost()).port(base.getPort())
			.pathSegment(segments);
	}

	/**
	 * A segment of the configured engine-rest path or the engine name, encoded once: an escape such as
	 * {@code %20} is kept, a space or an umlaut is encoded.
	 */
	private static String encodeConfiguredSegment(String segment) {
		String decoded;
		try {
			decoded = UriUtils.decode(segment, StandardCharsets.UTF_8);
		} catch (IllegalArgumentException e) {
			decoded = segment; // a "%" that starts no escape is meant literally
		}
		return UriUtils.encodePathSegment(decoded, StandardCharsets.UTF_8);
	}

	/**
	 * Creates new Http headers and adds Authorization User token
	 * @param user user with authorization to add if null No authorization is added
	 * @return
	 */
	protected HttpHeaders createAuthHeader(CIBUser user) {
		HttpHeaders headers =  new HttpHeaders();
		if (user != null) {
		  headers.add(HttpHeaders.AUTHORIZATION, baseUserProvider.getEngineRestToken(user));
		  headers.add(USER_ID_HEADER, user.getId());
		}
		return headers;
	}

	/** Creates an HttpEntity with body and headers. */
	protected <T> HttpEntity<T> httpEntity(T body, HttpHeaders httpHeaders) {
		return new HttpEntity<>(body, httpHeaders);
	}

	/** Headers-only variant — used for GET-style requests that send no body. */
	protected HttpEntity<?> httpEntity(HttpHeaders httpHeaders) {
		return new HttpEntity<>(httpHeaders);
	}

	protected <T> ResponseEntity<T> doGet(String url, Class<T> neededClass, CIBUser user, Boolean encoded) {
		return doGet(UriComponentsBuilder.fromUriString(url).build(encoded).toUri(), neededClass, user);
	}

	protected <T> ResponseEntity<T> doGet(URI uri, Class<T> neededClass, CIBUser user) {
		try {
			HttpHeaders headers = createAuthHeader(user);

			RestTemplate rest = createPatchRestTemplate();

			return rest.exchange(uri, HttpMethod.GET, httpEntity(headers), neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	// doGet with accept all headers, some endpoints from engine-rest returns text/plain data or special data so we need to accept it
	protected <T> ResponseEntity<T> doGetWithHeader(String url, Class<T> neededClass, CIBUser user, Boolean encoded, MediaType mediaType) {
		return doGetWithHeader(UriComponentsBuilder.fromUriString(url).build(encoded).toUri(), neededClass, user, mediaType);
	}

	protected <T> ResponseEntity<T> doGetWithHeader(URI uri, Class<T> neededClass, CIBUser user, MediaType mediaType) {
		try {
			HttpHeaders headers = createAuthHeader(user);
	        headers.setAccept(Collections.singletonList(mediaType));

			// Create a new RestTemplate instance instead of using the shared customRestTemplate
			// This avoids potential ConcurrentModificationExceptions in multi-threaded environments
			RestTemplate rest = createPatchRestTemplate();

			// Add ByteArrayHttpMessageConverter if we're expecting octet-stream data
			// This is necessary for handling binary data like files
			if (MediaType.APPLICATION_OCTET_STREAM.equals(mediaType) && byte[].class.equals(neededClass)) {
				rest.getMessageConverters().add(new org.springframework.http.converter.ByteArrayHttpMessageConverter());
			}

			return rest.exchange(uri, HttpMethod.GET, httpEntity(headers), neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	// TODO: Replace this get method from the one above - Main difference is that
	// this method handle special characters.
	protected <T> ResponseEntity<T> doGet(UriComponentsBuilder builder, Class<T> neededClass, CIBUser user) {
		try {
			HttpHeaders headers = createAuthHeader(user);

			RestTemplate rest = createPatchRestTemplate();

			return rest.exchange(builder.build(true).toUri(), HttpMethod.GET, httpEntity(headers), neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected <T> ResponseEntity<T> doGet(String url, ParameterizedTypeReference<T> neededClass, CIBUser user) {
		return doGet(UriComponentsBuilder.fromUriString(url).build().toUri(), neededClass, user);
	}

	protected <T> ResponseEntity<T> doGet(URI uri, ParameterizedTypeReference<T> neededClass, CIBUser user) {
		try {
			HttpHeaders headers = createAuthHeader(user);

			RestTemplate rest = createPatchRestTemplate();

			return rest.exchange(uri, HttpMethod.GET, httpEntity(headers), neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected <T> ResponseEntity<T> doPost(String url, Map<String, Object> body, Class<T> neededClass, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);
		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);

		HttpEntity<Object> request = httpEntity(body, headers);

		try {
			return customRestTemplate.exchange(builder.build().toUri(), HttpMethod.POST, request, neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected <T> ResponseEntity<T> doPost(String url, ObjectNode body, Class<T> neededClass, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);
		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);

		HttpEntity<Object> request = httpEntity(body, headers);

		try {
			return customRestTemplate.exchange(builder.build().toUri(), HttpMethod.POST, request, neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected <T> ResponseEntity<T> doPostParameterized(String url, Map<String, Object> body, ParameterizedTypeReference<T> neededClass, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);
		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);

		HttpEntity<Object> request = httpEntity(body, headers);

		try {
			return customRestTemplate.exchange(builder.build().toUri(), HttpMethod.POST, request, neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected <T> ResponseEntity<T> doPost(String url, String body, Class<T> neededClass, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);
		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);

		HttpEntity<Object> request = httpEntity(body, headers);
		try {
			ResponseEntity<T> response = customRestTemplate.exchange(builder.build().toUri(), HttpMethod.POST, request, neededClass);
			return response;
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	/**
	 * Performs a POST request with multipart form data
	 * @param url the URL to post to
	 * @param formData the multipart form data containing files and parameters
	 * @param neededClass the expected response class
	 * @param user the user context for authentication
	 * @return the response entity
	 */
	protected <T> ResponseEntity<T> doPostMultipart(String url, MultiValueMap<String, Object> formData, Class<T> neededClass, CIBUser user) {
		return doPostMultipart(UriComponentsBuilder.fromUriString(url).build().toUri(), formData, neededClass, user);
	}

	protected <T> ResponseEntity<T> doPostMultipart(URI uri, MultiValueMap<String, Object> formData, Class<T> neededClass, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.MULTIPART_FORM_DATA);

		HttpEntity<MultiValueMap<String, Object>> request = httpEntity(formData, headers);
		try {
			return customRestTemplate.exchange(uri, HttpMethod.POST, request, neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected void doPut(String url, String body, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);
		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);
		HttpEntity<Object> request = httpEntity(body, headers);
		try {
			customRestTemplate.put(builder.build().toUri(), request);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected void doPut(String url, Map<String, Object> body, CIBUser user) {
		doPut(UriComponentsBuilder.fromUriString(url).build().toUri(), body, user);
	}

	protected void doPut(URI uri, Map<String, Object> body, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);
		HttpEntity<Map<String, Object>> request = httpEntity(body, headers);
		try {
			customRestTemplate.put(uri, request);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected void doDelete(String url, CIBUser user) {
		doDelete(UriComponentsBuilder.fromUriString(url).build().toUri(), user);
	}

	protected void doDelete(URI uri, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		HttpEntity<String> request = httpEntity("", headers);
		try {
			// rest.delete doesn't work
			customRestTemplate.exchange(uri, HttpMethod.DELETE, request, String.class);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected <T> ResponseEntity<T> doPatch(String url, Map<String, Object> body, Class<T> neededClass, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);

		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);
		HttpEntity<Map<String, Object>> request = httpEntity(body, headers);
		try {
			// Using customRestTemplate which should be configured to support PATCH
			return customRestTemplate.exchange(builder.build().toUri(), HttpMethod.PATCH, request, neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	protected <T> ResponseEntity<T> doPatch(String url, String body, Class<T> neededClass, CIBUser user) {
		HttpHeaders headers = createAuthHeader(user);
		headers.setContentType(MediaType.APPLICATION_JSON);

		UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);
		HttpEntity<String> request = httpEntity(body, headers);
		try {
			// Using customRestTemplate which should be configured to support PATCH
			return customRestTemplate.exchange(builder.build().toUri(), HttpMethod.PATCH, request, neededClass);
		} catch (HttpStatusCodeException e) {
			throw wrapException(e, user);
		} catch (ResourceAccessException e) {
			throw new EngineNotReachableException(e);
		}
	}

	/**
	 * Creates a new RestTemplate instance configured for PATCH operations.
	 * 
	 * IMPORTANT: This method creates a new RestTemplate instance instead of modifying the shared customRestTemplate.
	 * Modifying the shared RestTemplate would cause ConcurrentModificationException in multi-threaded environments
	 * for the following reasons:
	 * 
	 * 1. RestTemplate's message converters list is not thread-safe for modifications
	 * 2. When multiple threads simultaneously call methods that use RestTemplate (like doGet),
	 *    they can attempt to modify the message converters list at the same time
	 * 3. This causes java.util.ConcurrentModificationException in ArrayList$ArrayListSpliterator.forEachRemaining
	 *    when the RestTemplate tries to iterate through its converters while another thread is modifying them
	 * 
	 * By creating a new RestTemplate instance for each call, we avoid shared state modification
	 * while still benefiting from the configuration of the customRestTemplate by copying its converters
	 * and its request factory.
	 * 
	 * @return A newly configured RestTemplate instance
	 */
	protected RestTemplate createPatchRestTemplate() {
        // Create a new RestTemplate instance instead of modifying the shared one
        RestTemplate restTemplate = new RestTemplate();

        // Share the request factory, so these calls run on the pooled HTTP client with the configured
        // timeouts instead of a plain HttpURLConnection, whose read timeout is infinite (CIB7-2206).
        // When the customRestTemplate has interceptors, its getRequestFactory() already wraps them,
        // so they apply here too; setting them again on this template would run them twice.
        restTemplate.setRequestFactory(customRestTemplate.getRequestFactory());

        // A mapper with Jackson 2's defaults, as before, only limited to the configured string length
        JsonMapper jsonMapper = WebclientJsonMapper.builderWithJackson2Defaults(
                properties.getCustom().getSpring().getJackson().getParser().getMaxSize()).build();

        // Add all converters from the customRestTemplate to the new instance
        // Create a copy of the converters list to avoid concurrent modification issues
		// It's important to create a defensive copy of the shared message converters.
		// This avoids potential ConcurrentModificationExceptions if the shared CustomRestTemplate
		// is accessed by multiple threads simultaneously.
        restTemplate.setMessageConverters(new ArrayList<>(customRestTemplate.getMessageConverters()));

        // Add the custom message converter to the new RestTemplate instance
        restTemplate.getMessageConverters().add(new JacksonJsonHttpMessageConverter(jsonMapper));

        return restTemplate;
	}

	/**
	 * Answers a rendered form fetched from engine-rest as {@code text/html;charset=UTF-8}, the way the
	 * direct provider does. engine-rest sends {@code application/xhtml+xml} without a charset, so a client
	 * reading this endpoint into a String would fall back to ISO-8859-1. Its headers are not forwarded:
	 * the body is a decoded String by now, so the engine's Content-Length no longer has to match the bytes
	 * Spring writes, and Spring computes the length itself when it is absent (CIB7-2206).
	 */
	protected static ResponseEntity<String> renderedFormResponse(ResponseEntity<String> engineResponse) {
		return ResponseEntity.status(engineResponse.getStatusCode())
				.contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
				.body(engineResponse.getBody());
	}


	public static Collection<Authorization> filterResources(Collection<Authorization> authorizations, int resourceType) {
		Set<Integer> resourceFilter = Arrays.asList(resourceType).stream().collect(Collectors.toSet());
		return authorizations.stream().filter(authorization -> resourceFilter.contains(authorization.getResourceType())).collect(Collectors.toList());
	}

	protected static RuntimeException wrapException(HttpStatusCodeException cause, CIBUser user) {
		String technicalErrorMsg = cause.getResponseBodyAsString();
		RuntimeException wrapperException = null;
		if (technicalErrorMsg.matches(".*Cannot change tenantId of Task.*Tenant id to set.*")) {
			String invalidValue = technicalErrorMsg.replaceFirst(".*Tenant id to set '", "").replaceFirst("'.*", "");
			wrapperException = new InvalidAttributeValueException(Optional.of(invalidValue), cause);
		} else if (technicalErrorMsg.matches(".*Valid values for property.*but was.*")) {
			String invalidValue = technicalErrorMsg.replaceFirst(".*but was '", "").replaceFirst("'.*", "");
			wrapperException = new InvalidAttributeValueException(Optional.of(invalidValue), cause);
		} else if (technicalErrorMsg.matches(".*Cannot set query parameter.*to value.*")) {
			String invalidValue = technicalErrorMsg.replaceFirst(".*to value '", "").replaceFirst("'.*", "");
			wrapperException = new InvalidAttributeValueException(Optional.of(invalidValue), cause);
		} else if (technicalErrorMsg.matches(".*Cannot instantiate process definition.*Unsupported value type.*")) {
			wrapperException = new UnsupportedTypeException(cause);
		} else if (technicalErrorMsg
				.matches(".*Cannot instantiate process definition.*Error while evaluating expression.*")) {
			wrapperException = new ExpressionEvaluationException(cause);
		} else if (technicalErrorMsg.matches(".*Cannot submit task form.*Cannot find task with id.*")) {
			// This check has to precede every other check for "... Cannot find task with id ..."
			wrapperException = new SubmitDeniedException(cause);
		} else if (technicalErrorMsg.matches(".*The user already exists.*")) {
			wrapperException = new ExistingUserRequestException(cause);
		} else if (technicalErrorMsg.matches(".*The group already exists.*")) {
			wrapperException = new ExistingGroupRequestException(cause);
		} else if (technicalErrorMsg.matches(".*Group has an invalid id.*")) {
			wrapperException = new InvalidGroupIdException(cause);
		} else if (technicalErrorMsg.matches(".*The given authenticated user password is not valid.*")) {
			wrapperException = new SystemException(cause); // TODO? Create a specific exception this error.
		} else if (technicalErrorMsg.matches(".*Cannot modify variables for execution.*execution.*doesn't exist: execution is null.*")) {
			wrapperException = new VariableModificationException(cause);
		} else if (technicalErrorMsg.matches(".*No matching task with id.*")
				|| technicalErrorMsg.matches(".*Process instance with id.*does not exist.*")
				|| technicalErrorMsg.matches(".*Cannot find task with id.*")
				|| technicalErrorMsg.matches(".*Historic process instance with id.*does not exist.*")
				|| technicalErrorMsg.matches(".*No matching definition with id.*")
				|| technicalErrorMsg.matches(".*Cannot get start form data for process definition.*")
				|| technicalErrorMsg.matches(".*Cannot get process instance variable.*execution.*exist.*")
				|| technicalErrorMsg.matches(".*process instance variable with name.*does not exist.*")
				|| technicalErrorMsg.matches(".*Filter with id.*does not exist.*")
				|| technicalErrorMsg.matches(".*Variable instance with Id.*does not exist.*")
				|| technicalErrorMsg.matches(".*Cannot delete execution variable.*execution.*doesn't exist: execution is null.*")) {
			wrapperException = new NoObjectFoundException(cause);
		} else if (technicalErrorMsg.matches(".*OptimisticLockingException.*")) {
			wrapperException = new OptimisticLockingException(cause);
		} else if (technicalErrorMsg.matches(".*task variable with name.*does not exist.*")) {
			wrapperException = new MissingVariableException(cause);
		} else if (technicalErrorMsg.matches(".*Password does not match policy.*")) {
			wrapperException = new PasswordPolicyException(cause);
		} else if (technicalErrorMsg.matches(".*User has an invalid id.*")) {
			wrapperException = new InvalidUserIdException(cause);
		} else if (technicalErrorMsg.matches(".*Null historyTimeToLive values are not allowed.*")
				|| technicalErrorMsg.matches("(?s).*History Time To Live \\(TTL\\) cannot be null.*")) {
			wrapperException = new InvalidValueHistoryTimeToLive(cause);
		} else if (technicalErrorMsg.matches(".*processInstanceIds is empty.*")) {
			wrapperException = new BatchOperationException(cause);
		} else if (technicalErrorMsg.matches(".*Deployment with id .*does not exist.*")) {
			wrapperException = new WrongDeploymenIdException(cause);
		} else if (technicalErrorMsg.matches(".*Deployment resources for deployment id .*do not exist.*")) {
			wrapperException = new NoRessourcesFoundException(cause);
		} else if (technicalErrorMsg.matches(".*Unable to transform DMN resource.*")) {
			wrapperException = new DmnTransformationException(cause);
		}
		// No specific meaning found: a permission the engine refused keeps its 403, so it is not reported as a server failure
		if (wrapperException == null) {
			if (cause.getStatusCode().value() == HttpStatus.FORBIDDEN.value()) wrapperException = new PermissionDeniedException(engineMessage(technicalErrorMsg), cause);
			else wrapperException = new SystemException(technicalErrorMsg, cause);
		}
		if (wrapperException instanceof NoObjectFoundException || wrapperException instanceof PermissionDeniedException) {
			log.debug("Exception when calling engine-rest:", wrapperException);
		} else if (!(wrapperException instanceof MissingVariableException)){
			log.error("Exception when calling engine-rest:", wrapperException);	
		}
		return wrapperException;
	}

	/**
	 * The message of an engine-rest 403 body, the same text the direct provider passes on. Any other body, such as
	 * a proxy's HTML error page, is not shown to the user; the reason phrase "Forbidden" stands in for it.
	 */
	static String engineMessage(String body) {
		try {
			JsonNode tree = WebclientJsonMapper.plain().readTree(body);
			JsonNode message = tree == null ? null : tree.get("message");
			if (message != null && message.isString() && !message.asString().isBlank()) return message.asString();
		} catch (JacksonException e) {
			// not JSON
		}
		return HttpStatus.FORBIDDEN.getReasonPhrase();
	}

	protected String addQueryParameter(String param, String name, Optional<String> value, boolean encode) {
		if (value.isPresent()) {
			try {
				String val = encode ? URLEncoder.encode(value.get(), "UTF-8") : value.get();
				return (param.isEmpty() ? "?" : "&") + name + "=" + val;
			} catch (UnsupportedEncodingException e) {
				throw new SystemException(e);
			}
		}
		return "";
	}

	protected String encodeQueryParams(Map<String, Object> queryParams) {
		StringBuilder paramStr = new StringBuilder();
		for (Map.Entry<String, Object> entry : queryParams.entrySet()) {
			if (entry.getValue() != null) {
				paramStr.append(addQueryParameter(paramStr.toString(), entry.getKey(), Optional.ofNullable(entry.getValue().toString()), true));
			}
		}
		return paramStr.toString();
	}

}
