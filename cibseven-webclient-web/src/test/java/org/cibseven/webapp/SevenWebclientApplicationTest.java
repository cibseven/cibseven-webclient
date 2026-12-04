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
package org.cibseven.webapp;

import static org.assertj.core.api.Assertions.assertThat;

import org.cibseven.webapp.config.SevenWebclientProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/**
 * The webclient deployed as a war: the application server starts it through {@code configure()}, not
 * {@code main()}, and it still has to know it is the application itself.
 */
class SevenWebclientApplicationTest {

	@Test
	void aDeployedWarMarksTheWebclientAsTheApplicationItself() {
		try (ConfigurableApplicationContext context = deployedWar().run()) {
			assertThat(context.getEnvironment().getProperty(SevenWebclientProperties.STANDALONE, Boolean.class)).isTrue();
		}
	}

	/** A default property only: the application's own configuration still decides. */
	@Test
	void theConfigurationOfTheApplicationOverridesTheMarker() {
		try (ConfigurableApplicationContext context = deployedWar().run("--" + SevenWebclientProperties.STANDALONE + "=false")) {
			assertThat(context.getEnvironment().getProperty(SevenWebclientProperties.STANDALONE, Boolean.class)).isFalse();
		}
	}

	/** An application that embeds the webclient starts through its own class, which sets nothing. */
	@Test
	void anApplicationOfItsOwnIsNotMarked() {
		try (ConfigurableApplicationContext context = new SpringApplicationBuilder(Empty.class)
				.web(WebApplicationType.NONE).run()) {
			assertThat(context.getEnvironment().containsProperty(SevenWebclientProperties.STANDALONE)).isFalse();
		}
	}

	/** What the application server does with the war: its builder, configured by the webclient. */
	private static SpringApplicationBuilder deployedWar() {
		return new SevenWebclientApplication().configure(new SpringApplicationBuilder(Empty.class))
			.web(WebApplicationType.NONE);
	}

	/** Stands in for the application's sources, so the test starts nothing of the webclient itself. */
	@Configuration(proxyBeanMethods = false)
	static class Empty {
	}
}
