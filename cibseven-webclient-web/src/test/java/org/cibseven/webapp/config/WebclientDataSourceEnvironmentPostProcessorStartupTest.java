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

import javax.sql.DataSource;

import org.cibseven.modeler.config.ModelerAutoConfiguration;
import org.cibseven.webapp.SevenWebclientContext;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * A real start: Spring Boot finds the post-processor in META-INF/spring.factories on its own, and the
 * data source is there or not. Calling the post-processor directly cannot show whether Spring Boot
 * loads it at all, which it did not until CIB7-3006.
 */
class WebclientDataSourceEnvironmentPostProcessorStartupTest {

	@Test
	void modelerDisabledWithoutADataSourceStartsWithoutOne() {
		try (ConfigurableApplicationContext context = standalone()) {
			assertThat(context.getBeanNamesForType(DataSource.class)).isEmpty();
		}
	}

	@Test
	void aConfiguredDataSourceIsCreatedAsBefore() {
		try (ConfigurableApplicationContext context = standalone("spring.datasource.url=jdbc:h2:mem:startup-app")) {
			assertThat(context.getBeanNamesForType(DataSource.class)).containsExactly("dataSource");
		}
	}

	/** The modeler's tables are in the application's data source, so Spring Boot still creates it. */
	@Test
	void modelerEnabledKeepsSpringBootsDataSource() {
		try (ConfigurableApplicationContext context = standalone("cibseven.webclient.modeler.enabled=true")) {
			assertThat(context.getBeanNamesForType(DataSource.class)).containsExactly("dataSource");
		}
	}

	@Test
	void aWebclientDatabaseOfItsOwnNeedsNoApplicationDataSource() {
		try (ConfigurableApplicationContext context = standalone("cibseven.webclient.modeler.enabled=true",
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:startup-webclient")) {
			assertThat(context.getBeanNamesForType(DataSource.class)).isEmpty();
		}
	}

	@Test
	void theApplicationsOwnExclusionStaysInForce() {
		try (ConfigurableApplicationContext context = standalone(
				"spring.autoconfigure.exclude=org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration")) {
			assertThat(context.getBeanNamesForType(DataSource.class)).isEmpty();
			assertThat(context.containsBean("applicationTaskExecutor")).isFalse();
		}
	}

	/**
	 * The Spring Boot starter of the webapps brings the webclient into applications with the process
	 * engine, which may run on Spring Boot's default embedded database, as the get-started example does:
	 * no spring.datasource, modeler disabled. That database stays.
	 */
	@Test
	void anEmbeddedWebclientLeavesSpringBootsDefaultDatabaseAlone() {
		try (ConfigurableApplicationContext context = embedded()) {
			assertThat(context.getBeanNamesForType(DataSource.class)).containsExactly("dataSource");
		}
		try (ConfigurableApplicationContext context = embedded("cibseven.webclient.modeler.enabled=true",
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:startup-embedded-webclient")) {
			assertThat(context.getBeanNamesForType(DataSource.class)).containsExactly("dataSource");
		}
	}

	/** The webclient as its own application, with the defaults SevenWebclientApplication registers. */
	private static ConfigurableApplicationContext standalone(String... properties) {
		return builder(properties).properties(StandaloneDefaults.properties()).run();
	}

	/** The webclient as a part of another application, which does not register them. */
	private static ConfigurableApplicationContext embedded(String... properties) {
		return builder(properties).run();
	}

	private static SpringApplicationBuilder builder(String... properties) {
		return new SpringApplicationBuilder(Application.class).web(WebApplicationType.NONE).properties(properties);
	}

	/**
	 * Spring Boot's auto-configuration as an application gets it; the webclient's own context and the
	 * modeler are left out, as their beans need an engine and do not matter here.
	 */
	@SpringBootConfiguration
	@EnableAutoConfiguration(exclude = { SevenWebclientContext.class, ModelerAutoConfiguration.class })
	static class Application {
	}
}
