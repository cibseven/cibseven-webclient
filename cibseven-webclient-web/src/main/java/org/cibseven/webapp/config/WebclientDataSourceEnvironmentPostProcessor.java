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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.context.properties.source.ConfigurationPropertySource;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.IterableConfigurationPropertySource;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.util.StringUtils;

/**
 * Leaves {@code DataSourceAutoConfiguration} out when nothing needs the application's data source: no
 * webclient feature stores its data there (the modeler is disabled, or the webclient tables have a
 * database of their own), and the application configures no data source. Spring Boot would otherwise
 * create an embedded database nobody uses, or fail to start without an embedded database driver.
 *
 * <p>Only when the webclient is the application itself ({@link SevenWebclientProperties#STANDALONE}). Embedded
 * into another application, such as one with the process engine, the webclient cannot know what else
 * needs a data source: the engine may run on Spring Boot's default embedded database, or the data source
 * may come from Docker Compose or Testcontainers, none of which shows in the environment.</p>
 *
 * <p>Registered in {@code META-INF/spring.factories}. Runs last, so the application's configuration
 * files and the webclient's own are already in the environment.</p>
 */
public class WebclientDataSourceEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    static final String DATA_SOURCE_AUTO_CONFIGURATION =
        "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration";
    static final String PROPERTY_SOURCE_NAME = "webclientDataSourceExclusion";

    private static final String EXCLUDE_PROPERTY = "spring.autoconfigure.exclude";
    private static final ConfigurationPropertyName APPLICATION_DATA_SOURCE = ConfigurationPropertyName.of("spring.datasource");
    /** url, jdbc-url and jndi-name in their uniform form, as relaxed binding compares them. */
    private static final Set<String> LOCATING_KEYS = Set.of("url", "jdbcurl", "jndiname");
    /** What a property source that cannot be listed, such as the JNDI environment of a war, is asked for by name. */
    private static final List<String> LOCATING_PROPERTIES = List.of("spring.datasource.url", "spring.datasource.jndi-name");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        Binder binder = Binder.get(environment);
        if (!binder.bind(SevenWebclientProperties.STANDALONE, Boolean.class).orElse(false)
                || configuresDataSource(environment, binder)
                || needsApplicationDataSource(binder)) {
            return;
        }
        List<String> excluded = new ArrayList<>(
            binder.bind(EXCLUDE_PROPERTY, Bindable.listOf(String.class)).orElse(List.of()));
        if (excluded.contains(DATA_SOURCE_AUTO_CONFIGURATION)) {
            return;
        }
        excluded.add(DATA_SOURCE_AUTO_CONFIGURATION);
        // Highest precedence, with the application's own exclusions merged in: they stay, and so does this one.
        // Exclusions of a source added later, such as an @PropertySource, would be hidden; the webclient has none
        environment.getPropertySources().addFirst(
            new MapPropertySource(PROPERTY_SOURCE_NAME, Map.of(EXCLUDE_PROPERTY, String.join(",", excluded))));
    }

    /**
     * Whether the application configures a data source: a {@code url}, {@code jdbc-url} or {@code jndi-name}
     * that is not empty anywhere under {@code spring.datasource}, whichever pool it is for, environment
     * variables included. Credentials or a driver without a url locate no database, so they do not count.
     * Sources that cannot be listed, such as a Tomcat {@code <Environment>} entry, show only
     * {@code spring.datasource.url} and {@code spring.datasource.jndi-name}.
     */
    private static boolean configuresDataSource(ConfigurableEnvironment environment, Binder binder) {
        if (LOCATING_PROPERTIES.stream().anyMatch(name -> hasText(binder, name))) {
            return true;
        }
        for (ConfigurationPropertySource source : ConfigurationPropertySources.get(environment)) {
            if (source instanceof IterableConfigurationPropertySource iterable && iterable.stream()
                    .filter(name -> APPLICATION_DATA_SOURCE.isAncestorOf(name)
                        && LOCATING_KEYS.contains(name.getLastElement(ConfigurationPropertyName.Form.UNIFORM)))
                    .map(iterable::getConfigurationProperty)
                    .anyMatch(property -> property != null && property.getValue() != null
                        && StringUtils.hasText(property.getValue().toString()))) {
                return true;
            }
        }
        return false;
    }

    /** Whether a webclient feature stores its data in the application's data source. */
    private boolean needsApplicationDataSource(Binder binder) {
        return storesData(binder)
            && !hasText(binder, SevenWebclientProperties.PERSISTENCE_DATASOURCE_PREFIX + ".url");
    }

    /** Whether a webclient feature that stores data is enabled. */
    private boolean storesData(Binder binder) {
        return binder.bind(SevenWebclientProperties.MODELER_PREFIX + ".enabled", Boolean.class).orElse(false);
    }

    private static boolean hasText(Binder binder, String name) {
        return binder.bind(name, String.class).map(StringUtils::hasText).orElse(false);
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
