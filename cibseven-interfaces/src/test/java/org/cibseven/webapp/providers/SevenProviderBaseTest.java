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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;

import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.config.EngineRestSource;
import org.cibseven.webapp.exception.InvalidValueHistoryTimeToLive;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.exception.UnknownEngineException;
import org.cibseven.webapp.rest.CustomRestTemplate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;

/**
 * Test class for SevenProviderBase to verify configurable engine REST path functionality
 */
public class SevenProviderBaseTest {

    /**
     * Test provider implementation for testing purposes
     */
    private static class TestProvider extends SevenProviderBase {
        // Empty implementation for testing
    }

    /**
     * The engine refuses a deployment whose model has no history time to live. Without this
     * mapping it arrives as a SystemException, which the frontend reports as an unexpected
     * technical error and offers to send a bug report for.
     */
    @Test
    public void wrapException_missingHistoryTimeToLiveOnDeployment() {
        String engineMessage = "History Time To Live (TTL) cannot be null. "
            + "TTL is necessary for the History Cleanup to work. The following options are possible:\n"
            + "* Set historyTimeToLive in the model\n"
            + "* Set a default historyTimeToLive as a global process engine configuration\n"
            + "* (Not recommended) Deactivate the enforceTTL config to disable this check";

        RuntimeException wrapped = SevenProviderBase.wrapException(serverError(engineMessage), null);

        assertEquals(InvalidValueHistoryTimeToLive.class, wrapped.getClass());
    }

    /** The other way the same value is refused, when it is set to null on an existing definition. */
    @Test
    public void wrapException_nullHistoryTimeToLiveOnUpdate() {
        RuntimeException wrapped = SevenProviderBase.wrapException(
            serverError("Null historyTimeToLive values are not allowed"), null);

        assertEquals(InvalidValueHistoryTimeToLive.class, wrapped.getClass());
    }

    /** Anything unmapped stays a SystemException, which is what the frontend treats as unexpected. */
    @Test
    public void wrapException_unknownEngineError() {
        RuntimeException wrapped = SevenProviderBase.wrapException(serverError("Something else broke"), null);

        assertEquals(SystemException.class, wrapped.getClass());
    }

    private static HttpServerErrorException serverError(String body) {
        return HttpServerErrorException.create(HttpStatus.INTERNAL_SERVER_ERROR, "Internal Server Error",
            HttpHeaders.EMPTY, body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
    }

    // ---------- per-call RestTemplate (CIB7-2206) ----------

    @Test
    public void createPatchRestTemplate_sharesTheRequestFactoryOfTheCustomRestTemplate() {
        HttpComponentsClientHttpRequestFactory factory = new HttpComponentsClientHttpRequestFactory();
        TestProvider provider = new TestProvider();
        ReflectionTestUtils.setField(provider, "customRestTemplate", new CustomRestTemplate(factory));

        assertSame(factory, provider.createPatchRestTemplate().getRequestFactory());
    }

    // the request going out through the configured client is tested against a mock engine in
    // cibseven-webclient-core: SevenProviderBaseHttpClientTest

    // ---------- engine REST URL ----------

    @Test
    public void testGetEngineRestUrl_DefaultPath() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        String result = provider.getEngineRestUrl();
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_CustomPath() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/different-path");

        String result = provider.getEngineRestUrl();
        assertEquals("http://localhost:8080/different-path", result);
    }

    @Test
    public void testGetEngineRestUrl_BaseUrlWithTrailingSlash() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080/");
        provider.properties.getEngineRest().setPath("/engine-rest");

        String result = provider.getEngineRestUrl();
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_PathWithoutLeadingSlash() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("engine-rest");

        String result = provider.getEngineRestUrl();
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_BothWithSlashes() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080/");
        provider.properties.getEngineRest().setPath("/engine-rest");

        String result = provider.getEngineRestUrl();
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_RelativeBaseUrl() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("./");
        provider.properties.getEngineRest().setPath("/engine-rest");

        String result = provider.getEngineRestUrl();
        assertEquals("./engine-rest", result);
    }

    // Tests for getEngineRestUrl(CIBUser user)

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormat() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");
        addEngineRestSource(provider, "http://remote:9090", "/custom-path");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("http://remote:9090|/custom-path|myengine");

        String result = provider.getEngineRestUrl(user);
        assertEquals("http://remote:9090/custom-path/engine/myengine", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormatWithTrailingSlash() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");
        addEngineRestSource(provider, "http://remote:9090", "/custom-path");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("http://remote:9090/|custom-path|myengine");

        String result = provider.getEngineRestUrl(user);
        assertEquals("http://remote:9090/custom-path/engine/myengine", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_LegacyFormatNonDefault() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("myengine");

        String result = provider.getEngineRestUrl(user);
        assertEquals("http://localhost:8080/engine-rest/engine/myengine", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_LegacyFormatDefault() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("default");

        String result = provider.getEngineRestUrl(user);
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_NullEngine() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn(null);

        String result = provider.getEngineRestUrl(user);
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_EmptyEngine() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("");

        String result = provider.getEngineRestUrl(user);
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_NullUser() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        String result = provider.getEngineRestUrl(null);
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_IncompletePipeFormat() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        CIBUser user = mock(CIBUser.class);
        // Pipe format but incomplete (only 2 parts instead of 3)
        when(user.getEngine()).thenReturn("http://remote:9090|/custom-path");

        String result = provider.getEngineRestUrl(user);
        // Should fall back to default behavior
        assertEquals("http://localhost:8080/engine-rest", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormatWithDefaultEngine() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");
        addEngineRestSource(provider, "http://remote:9090", "/custom-path");

        CIBUser user = mock(CIBUser.class);
        // Pipe format with "default" as engine name
        when(user.getEngine()).thenReturn("http://remote:9090|/custom-path|default");

        String result = provider.getEngineRestUrl(user);
        // Should use base engine REST URL for "default" engine (without /engine/default suffix)
        assertEquals("http://remote:9090/custom-path", result);
    }

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormatUnconfiguredServer_IsRejected() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");
        addEngineRestSource(provider, "http://remote:9090", "/custom-path");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("http://unknown.example:8080|/engine-rest|default");

        UnknownEngineException e = assertThrows(UnknownEngineException.class, () -> provider.getEngineRestUrl(user));
        assertFalse(e.getMessage().contains("unknown.example"), "the message must not repeat the requested url");
    }

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormatConfiguredUrlOtherPath_IsRejected() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");
        addEngineRestSource(provider, "http://remote:9090", "/custom-path");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("http://remote:9090|/other-path|myengine");

        assertThrows(UnknownEngineException.class, () -> provider.getEngineRestUrl(user));
    }

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormatWithoutAdditionalSources_IsRejected() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("http://other.example:8080|/engine-rest|default");

        assertThrows(UnknownEngineException.class, () -> provider.getEngineRestUrl(user));
    }

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormatNamingDefaultServer() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080/");
        provider.properties.getEngineRest().setPath("/engine-rest");

        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn("http://localhost:8080|engine-rest|myengine");

        assertEquals("http://localhost:8080/engine-rest/engine/myengine", provider.getEngineRestUrl(user));
    }

    // ---------- the engine named "default", case-sensitive like the engine ----------

    @Test
    public void testGetEngineRestUrl_WithUser_LegacyFormatDefaultInAnotherCase() {
        TestProvider provider = mainEngineRest();

        assertEquals("http://localhost:8080/engine-rest/engine/DEFAULT", provider.getEngineRestUrl(userOf("DEFAULT")));
        assertEquals("http://localhost:8080/engine-rest/engine/Default", provider.getEngineRestUrl(userOf("Default")));
    }

    @Test
    public void testGetEngineRestUrl_WithUser_PipeFormatDefaultInAnotherCase() {
        TestProvider provider = mainEngineRest();
        addEngineRestSource(provider, "http://remote:9090", "/custom-path");

        assertEquals("http://remote:9090/custom-path/engine/Default",
            provider.getEngineRestUrl(userOf("http://remote:9090|/custom-path|Default")));
    }

    // ---------- a missing engine resolves to the effective default engine ----------

    @Test
    public void testGetEngineRestUrl_WithoutEngine_ReachesTheEffectiveDefaultEngine() {
        TestProvider provider = withEffectiveDefaultEngine(mainEngineRest(), "alpha");

        assertEquals("http://localhost:8080/engine-rest/engine/alpha", provider.getEngineRestUrl(userOf(null)));
        assertEquals("http://localhost:8080/engine-rest/engine/alpha", provider.getEngineRestUrl(userOf("")));
        assertEquals("http://localhost:8080/engine-rest/engine/alpha", provider.getEngineRestUrl(null));
    }

    @Test
    public void testGetEngineRestUrl_WithoutEngine_EffectiveDefaultNamedDefault_UsesTheBasePath() {
        TestProvider provider = withEffectiveDefaultEngine(mainEngineRest(), "default");

        assertEquals("http://localhost:8080/engine-rest", provider.getEngineRestUrl(userOf(null)));
    }

    /**
     * A request without an engine stays on the main engine-rest, which e.g. the embedded form URL assumes:
     * an effective default on another server, as while the main one is down, is not used.
     */
    @Test
    public void testGetEngineRestUrl_WithoutEngine_EffectiveDefaultOnAnotherServer_StaysOnTheMainEngineRest() {
        TestProvider provider = withEffectiveDefaultEngine(mainEngineRest(), "http://remote:9090|/custom-path|alpha");
        addEngineRestSource(provider, "http://remote:9090", "/custom-path");

        assertEquals("http://localhost:8080/engine-rest", provider.getEngineRestUrl(userOf(null)));
    }

    /** No engine known, e.g. engine-rest not reachable: the base path, as before. */
    @Test
    public void testGetEngineRestUrl_WithoutEngine_NoEffectiveDefault_UsesTheBasePath() {
        TestProvider provider = withEffectiveDefaultEngine(mainEngineRest(), null);

        assertEquals("http://localhost:8080/engine-rest", provider.getEngineRestUrl(userOf(null)));
    }

    /** None or several engine providers in the context: the base path, as before. */
    @Test
    public void testGetEngineRestUrl_WithoutEngine_NoUniqueEngineProvider_UsesTheBasePath() {
        TestProvider provider = mainEngineRest();
        ReflectionTestUtils.setField(provider, "engineProviders", mock(ObjectProvider.class));

        assertEquals("http://localhost:8080/engine-rest", provider.getEngineRestUrl(userOf(null)));
    }

    @Test
    public void testGetEngineRestUrl_WithEngine_DoesNotAskForTheEffectiveDefault() {
        TestProvider provider = withEffectiveDefaultEngine(mainEngineRest(), "alpha");

        assertEquals("http://localhost:8080/engine-rest/engine/beta", provider.getEngineRestUrl(userOf("beta")));
        verify(provider.getEngineProviderForDefault(), never()).getEffectiveDefaultEngineId();
    }

    @Test
    public void testGetConfiguredEngineRestUrl_BuildsUrlFromConfiguration() {
        TestProvider provider = new TestProvider();
        // A configured source without a path serves /engine-rest
        addEngineRestSource(provider, "http://remote:9090/", null);

        assertEquals("http://remote:9090/engine-rest", provider.getConfiguredEngineRestUrl("http://remote:9090", ""));
    }

    private static TestProvider mainEngineRest() {
        TestProvider provider = new TestProvider();
        provider.properties.getEngineRest().setUrl("http://localhost:8080");
        provider.properties.getEngineRest().setPath("/engine-rest");
        return provider;
    }

    @SuppressWarnings("unchecked")
    private static TestProvider withEffectiveDefaultEngine(TestProvider provider, String engineId) {
        IEngineProvider engineProvider = mock(IEngineProvider.class);
        when(engineProvider.getEffectiveDefaultEngineId()).thenReturn(engineId);
        ObjectProvider<IEngineProvider> engineProviders = mock(ObjectProvider.class);
        when(engineProviders.getIfUnique()).thenReturn(engineProvider);
        ReflectionTestUtils.setField(provider, "engineProviders", engineProviders);
        return provider;
    }

    private static CIBUser userOf(String engine) {
        CIBUser user = mock(CIBUser.class);
        when(user.getEngine()).thenReturn(engine);
        return user;
    }

    private static void addEngineRestSource(TestProvider provider, String url, String path) {
        EngineRestSource source = new EngineRestSource();
        source.setUrl(url);
        source.setPath(path);
        provider.properties.getEngineRest().getAdditionalEngineRest().add(source);
    }
}
