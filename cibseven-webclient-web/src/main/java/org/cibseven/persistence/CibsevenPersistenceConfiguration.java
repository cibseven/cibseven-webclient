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
package org.cibseven.persistence;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import javax.sql.DataSource;

import org.cibseven.webapp.config.SevenWebclientProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.hibernate.engine.transaction.jta.platform.internal.NoJtaPlatform;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.boot.jpa.EntityManagerFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.type.AnnotatedTypeMetadata;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.Assert;
import org.springframework.util.StringUtils;

import com.zaxxer.hikari.HikariDataSource;

import jakarta.persistence.EntityManagerFactory;

/**
 * Gives the webclient its own persistence unit, separate from whatever JPA setup the surrounding
 * application has.
 *
 * <p>Neither bean is {@code @Primary} and neither uses the default names {@code entityManagerFactory}
 * or {@code transactionManager}, so an embedding application keeps full control of its own beans and
 * the webclient cannot be attached to the host's persistence unit by accident. Webclient entities
 * stay out of the host's unit as well, because this factory scans them rather than {@code @EntityScan}
 * contributing them to the auto-configured factory.</p>
 *
 * <p>A feature that stores data imports this configuration, which is what brings the unit up: there
 * is no unit without a feature to fill it. It adds its entity packages through
 * {@link CibsevenEntityPackages} and points its own {@code @EnableJpaRepositories} at these beans
 * instead of opening a second unit.</p>
 *
 * <p>Both beans are declared {@code defaultCandidate = false}: they are reachable only by the names
 * above, never by type. That keeps them out of the host application's autowiring, and it stops them
 * from suppressing Spring Boot's own {@code entityManagerFactory} and {@code transactionManager},
 * whose {@code @ConditionalOnMissingBean} ignores beans that are not default candidates.</p>
 */
@Configuration(proxyBeanMethods = false)
public class CibsevenPersistenceConfiguration {

	/**
	 * @param cibsevenDataSource a data source dedicated to the webclient, if the application defines
	 *        one under {@link CibsevenJpa#DATA_SOURCE} or configures one through the properties
	 * @param dataSource the application's data source, used when there is no dedicated one
	 * @param properties supplies the Hibernate settings of this unit
	 */
	@Bean(name = CibsevenJpa.ENTITY_MANAGER_FACTORY, defaultCandidate = false)
	LocalContainerEntityManagerFactoryBean cibsevenEntityManagerFactory(
			ObjectProvider<EntityManagerFactoryBuilder> builder,
			@Qualifier(CibsevenJpa.DATA_SOURCE) ObjectProvider<DataSource> cibsevenDataSource,
			ObjectProvider<DataSource> dataSource,
			ObjectProvider<CibsevenEntityPackages> contributedPackages,
			SevenWebclientProperties properties) {
		Set<String> packages = new LinkedHashSet<>();
		contributedPackages.forEach(contributor -> packages.addAll(contributor.packages()));
		// A feature that imports this without contributing its entities would get a unit that maps
		// nothing, and would only find out when a repository call failed
		Assert.notEmpty(packages, "The persistence unit needs at least one CibsevenEntityPackages bean");
		DataSource own = cibsevenDataSource.getIfAvailable();
		// Boot's builder carries the application's spring.jpa.* settings, which are meant for the application's
		// database: the database the properties configure gets a builder of its own. So does an application
		// without a single data source, for which Boot creates no builder. A data source bean of the
		// application keeps Boot's builder, as before the properties existed.
		EntityManagerFactoryBuilder unitBuilder = StringUtils.hasText(properties.getPersistence().getDatasource().getUrl())
			? ownBuilder()
			: builder.getIfAvailable(CibsevenPersistenceConfiguration::ownBuilder);
		return unitBuilder
			.dataSource(own != null ? own : dataSource.getObject())
			.packages(packages.toArray(String[]::new))
			.persistenceUnit(CibsevenJpa.PERSISTENCE_UNIT)
			// Independent of the application's global spring.jpa.* settings, see SevenWebclientProperties.Persistence
			.properties(properties.getPersistence().effectiveProperties())
			.build();
	}

	@Bean(name = CibsevenJpa.TRANSACTION_MANAGER, defaultCandidate = false)
	PlatformTransactionManager cibsevenTransactionManager(
			@Qualifier(CibsevenJpa.ENTITY_MANAGER_FACTORY) EntityManagerFactory entityManagerFactory) {
		return new CibsevenTransactionManager(entityManagerFactory);
	}

	/**
	 * The webclient's own data source, configured through
	 * {@code cibseven.webclient.persistence.datasource.*} instead of a bean of the application. Not a
	 * default candidate either, so the application's {@code spring.datasource} is still auto-configured.
	 * Its pool takes the settings under {@code cibseven.webclient.persistence.datasource.hikari.*}, as
	 * Spring Boot's pool takes {@code spring.datasource.hikari.*}.
	 *
	 * <p>A class of its own, so that an application without HikariCP can still load this configuration.</p>
	 */
	@Configuration(proxyBeanMethods = false)
	@ConditionalOnClass(HikariDataSource.class)
	static class HikariDataSourceConfiguration {

		@Bean(name = CibsevenJpa.DATA_SOURCE, defaultCandidate = false)
		@Conditional(DataSourceUrlConfigured.class)
		@ConfigurationProperties(SevenWebclientProperties.PERSISTENCE_DATASOURCE_PREFIX + ".hikari")
		HikariDataSource cibsevenDataSource(SevenWebclientProperties properties) {
			return dataSourceBuilder(properties).type(HikariDataSource.class).build();
		}
	}

	/** Without HikariCP the data source takes the pool Spring Boot finds, with its default settings. */
	@Configuration(proxyBeanMethods = false)
	@ConditionalOnMissingClass("com.zaxxer.hikari.HikariDataSource")
	static class PlainDataSourceConfiguration {

		@Bean(name = CibsevenJpa.DATA_SOURCE, defaultCandidate = false)
		@Conditional(DataSourceUrlConfigured.class)
		DataSource cibsevenDataSource(SevenWebclientProperties properties) {
			return dataSourceBuilder(properties).build();
		}
	}

	private static DataSourceBuilder<?> dataSourceBuilder(SevenWebclientProperties properties) {
		SevenWebclientProperties.Persistence.Datasource settings = properties.getPersistence().getDatasource();
		DataSourceBuilder<?> builder = DataSourceBuilder.create(CibsevenPersistenceConfiguration.class.getClassLoader())
			.url(settings.getUrl());
		// Unset or empty values are left out, as spring.datasource does, so the driver is still derived from the url
		Optional.ofNullable(settings.getUsername()).filter(StringUtils::hasText).ifPresent(builder::username);
		Optional.ofNullable(settings.getPassword()).filter(StringUtils::hasText).ifPresent(builder::password);
		Optional.ofNullable(settings.getDriverClassName()).filter(StringUtils::hasText).ifPresent(builder::driverClassName);
		return builder;
	}

	/** Like the application's own unit when it has no JTA transaction manager, as Spring Boot would set it up. */
	private static EntityManagerFactoryBuilder ownBuilder() {
		return new EntityManagerFactoryBuilder(new HibernateJpaVendorAdapter(),
			ds -> Map.of("hibernate.transaction.jta.platform", NoJtaPlatform.class.getName()), null);
	}

	/** An empty url, as a deployment template may set by default, counts as unset. */
	static class DataSourceUrlConfigured implements Condition {

		@Override
		public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
			return StringUtils.hasText(context.getEnvironment()
				.getProperty(SevenWebclientProperties.PERSISTENCE_DATASOURCE_PREFIX + ".url"));
		}
	}
}
