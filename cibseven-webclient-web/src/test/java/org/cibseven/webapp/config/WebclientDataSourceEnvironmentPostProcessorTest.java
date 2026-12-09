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
package org.cibseven.webapp.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

/**
 * When the webclient leaves Spring Boot's data source out: only as the application itself, and only
 * when nothing needs it.
 */
class WebclientDataSourceEnvironmentPostProcessorTest {

	private static final String DATA_SOURCE = WebclientDataSourceEnvironmentPostProcessor.DATA_SOURCE_AUTO_CONFIGURATION;

	@Test
	void modelerDisabledWithoutAnyDataSourceExcludesIt() {
		assertThat(excludedAfter(Map.of())).containsExactly(DATA_SOURCE);
	}

	/**
	 * Embedded into another application, for example next to the process engine on Spring Boot's
	 * default embedded database, the webclient does not touch the data source, whatever it needs itself.
	 */
	@Test
	void anEmbeddedWebclientNeverExcludesIt() {
		StandardEnvironment embedded = environment(Map.of());
		embedded.getPropertySources().remove("defaultProperties");
		assertThat(process(embedded)).isEmpty();

		StandardEnvironment embeddedWithItsOwnDatabase = environment(Map.of("cibseven.webclient.modeler.enabled", "true",
			"cibseven.webclient.persistence.datasource.url", "jdbc:h2:mem:webclient"));
		embeddedWithItsOwnDatabase.getPropertySources().remove("defaultProperties");
		assertThat(process(embeddedWithItsOwnDatabase)).isEmpty();
	}

	@Test
	void theStandaloneMarkerCanBeTurnedOff() {
		assertThat(excludedAfter(Map.of(SevenWebclientProperties.STANDALONE, "false"))).isEmpty();
	}

	@Test
	void anyWayOfConfiguringADataSourceKeepsIt() {
		assertThat(excludedAfter(Map.of("spring.datasource.url", "jdbc:h2:mem:app"))).isEmpty();
		assertThat(excludedAfter(Map.of("spring.datasource.jndi-name", "java:jboss/datasources/ProcessEngine"))).isEmpty();
		assertThat(excludedAfter(Map.of("spring.datasource.hikari.jdbc-url", "jdbc:h2:mem:app"))).isEmpty();
		// The urls of the other pools, in any relaxed form
		assertThat(excludedAfter(Map.of("spring.datasource.tomcat.url", "jdbc:h2:mem:app"))).isEmpty();
		assertThat(excludedAfter(Map.of("spring.datasource.dbcp2.url", "jdbc:h2:mem:app"))).isEmpty();
		assertThat(excludedAfter(Map.of("spring.datasource.oracleucp.url", "jdbc:oracle:thin:@db:1521/app"))).isEmpty();
		assertThat(excludedAfter(Map.of("spring.datasource.hikari.jdbcUrl", "jdbc:h2:mem:app"))).isEmpty();
	}

	/** Credentials or a driver left in a configuration file locate no database: Spring Boot could not use them. */
	@Test
	void credentialsWithoutAUrlDoNotCount() {
		assertThat(excludedAfter(Map.of("spring.datasource.username", "app", "spring.datasource.password", "secret",
			"spring.datasource.driver-class-name", "org.postgresql.Driver", "spring.datasource.hikari.maximum-pool-size", "5")))
			.containsExactly(DATA_SOURCE);
	}

	/** Environment variables in Spring Boot's own form count as well. */
	@Test
	void environmentVariablesConfigureADataSourceToo() {
		assertThat(excludedAfterEnvironmentVariables(Map.of("SPRING_DATASOURCE_URL", "jdbc:h2:mem:app"))).isEmpty();
		assertThat(excludedAfterEnvironmentVariables(Map.of("SPRING_DATASOURCE_HIKARI_JDBCURL", "jdbc:h2:mem:app"))).isEmpty();
		assertThat(excludedAfterEnvironmentVariables(Map.of("SPRING_DATASOURCE_TOMCAT_URL", "jdbc:h2:mem:app"))).isEmpty();
		assertThat(excludedAfterEnvironmentVariables(Map.of("SPRING_DATASOURCE_URL", ""))).containsExactly(DATA_SOURCE);
		assertThat(excludedAfterEnvironmentVariables(Map.of())).containsExactly(DATA_SOURCE);
	}

	/**
	 * A source that cannot be listed, such as the JNDI environment of a war with a Tomcat {@code <Environment>}
	 * entry, is asked for the url and the JNDI name.
	 */
	@Test
	void sourcesThatCannotBeListedCountToo() {
		assertThat(excludedAfterUnlistedSource(Map.of("spring.datasource.url", "jdbc:h2:mem:app"))).isEmpty();
		assertThat(excludedAfterUnlistedSource(Map.of("spring.datasource.jndi-name", "java:comp/env/jdbc/app"))).isEmpty();
		assertThat(excludedAfterUnlistedSource(Map.of("spring.datasource.url", " "))).containsExactly(DATA_SOURCE);
		assertThat(excludedAfterUnlistedSource(Map.of())).containsExactly(DATA_SOURCE);
	}

	/** A deployment template, such as the Helm chart, may set every key to an empty value by default. */
	@Test
	void blankValuesCountAsUnset() {
		assertThat(excludedAfter(Map.of("spring.datasource.url", " "))).containsExactly(DATA_SOURCE);
		assertThat(excludedAfter(Map.of("spring.datasource.url", "", "spring.datasource.username", "",
			"spring.datasource.password", "", "spring.datasource.hikari.jdbc-url", ""))).containsExactly(DATA_SOURCE);
	}

	/** The modeler stores its tables in the application's data source, which Spring Boot then has to create. */
	@Test
	void modelerEnabledKeepsIt() {
		assertThat(excludedAfter(Map.of("cibseven.webclient.modeler.enabled", "true"))).isEmpty();
	}

	@Test
	void modelerWithADatabaseOfItsOwnNeedsNone() {
		assertThat(excludedAfter(Map.of("cibseven.webclient.modeler.enabled", "true",
			"cibseven.webclient.persistence.datasource.url", "jdbc:h2:mem:webclient")))
			.containsExactly(DATA_SOURCE);
		assertThat(excludedAfter(Map.of("cibseven.webclient.modeler.enabled", "true",
			"cibseven.webclient.persistence.datasource.url", "jdbc:h2:mem:webclient",
			"spring.datasource.url", "jdbc:h2:mem:app"))).isEmpty();
	}

	/** The application's own exclusions stay, in either form, and the data source is added to them. */
	@Test
	void theApplicationsExclusionsAreMergedNotReplaced() {
		assertThat(excludedAfter(Map.of("spring.autoconfigure.exclude", "com.example.OneAutoConfiguration,com.example.TwoAutoConfiguration")))
			.containsExactly("com.example.OneAutoConfiguration", "com.example.TwoAutoConfiguration", DATA_SOURCE);
		assertThat(excludedAfter(Map.of("spring.autoconfigure.exclude[0]", "com.example.OneAutoConfiguration")))
			.containsExactly("com.example.OneAutoConfiguration", DATA_SOURCE);
	}

	@Test
	void anExclusionThatIsAlreadyThereIsNotAddedTwice() {
		StandardEnvironment environment = environment(Map.of("spring.autoconfigure.exclude", DATA_SOURCE));
		new WebclientDataSourceEnvironmentPostProcessor().postProcessEnvironment(environment, null);
		assertThat(environment.getPropertySources().contains(WebclientDataSourceEnvironmentPostProcessor.PROPERTY_SOURCE_NAME)).isFalse();
	}

	private static List<String> excludedAfter(Map<String, Object> properties) {
		return process(environment(properties));
	}

	private static List<String> excludedAfterEnvironmentVariables(Map<String, Object> variables) {
		StandardEnvironment environment = environment(Map.of());
		// Spring Boot maps SPRING_DATASOURCE_URL and the like only for a source carrying this name, as the real one does
		environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource(
			StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, new HashMap<>(variables)));
		return process(environment);
	}

	private static List<String> excludedAfterUnlistedSource(Map<String, Object> properties) {
		StandardEnvironment environment = environment(Map.of());
		// Answers by name only, as Spring's JndiPropertySource does
		environment.getPropertySources().addFirst(new PropertySource<Map<String, Object>>("jndiProperties", properties) {
			@Override
			public Object getProperty(String name) {
				return getSource().get(name);
			}
		});
		return process(environment);
	}

	private static StandardEnvironment environment(Map<String, Object> properties) {
		StandardEnvironment environment = new StandardEnvironment();
		// No real environment variables or system properties: the machine running the test must not matter
		environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
		environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
		environment.getPropertySources().addFirst(new MapPropertySource("test", new HashMap<>(properties)));
		// What SevenWebclientApplication registers as the webclient's own application, as default properties
		environment.getPropertySources().addLast(new MapPropertySource("defaultProperties", StandaloneDefaults.properties()));
		ConfigurationPropertySources.attach(environment);
		return environment;
	}

	private static List<String> process(StandardEnvironment environment) {
		new WebclientDataSourceEnvironmentPostProcessor().postProcessEnvironment(environment, null);
		return Binder.get(environment).bind("spring.autoconfigure.exclude", Bindable.listOf(String.class)).orElse(List.of());
	}
}
