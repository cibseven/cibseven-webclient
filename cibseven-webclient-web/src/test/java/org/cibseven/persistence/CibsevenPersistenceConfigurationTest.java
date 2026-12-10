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

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.cibseven.modeler.config.ModelerPersistence;
import org.cibseven.modeler.config.contributed.ContributedEntity;
import org.cibseven.modeler.model.ProcessDiagramEntity;
import org.cibseven.webapp.config.SevenWebclientPropertiesAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.BeanFactoryAnnotationUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.support.BeanDefinitionOverrideException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseBuilder;
import org.springframework.jdbc.datasource.embedded.EmbeddedDatabaseType;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.zaxxer.hikari.HikariDataSource;

import jakarta.persistence.EntityManagerFactory;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The persistence unit the webclient owns: one unit, several features in it, and none of it
 * attached to the beans an embedding application brought.
 */
class CibsevenPersistenceConfigurationTest {

	/** A standalone webclient: Spring Boot auto-configures the application's JPA beans. */
	private final ApplicationContextRunner standalone = new ApplicationContextRunner()
		.withConfiguration(AutoConfigurations.of(SevenWebclientPropertiesAutoConfiguration.class))
		.withPropertyValues("spring.datasource.url=jdbc:h2:mem:standalone;DB_CLOSE_DELAY=-1",
			"cibseven.webclient.persistence.properties.hibernate.hbm2ddl.auto=create-drop")
		.withConfiguration(org.springframework.boot.autoconfigure.AutoConfigurations
			.of(DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class))
		.withUserConfiguration(CibsevenPersistenceConfiguration.class, ModelerLikeFeature.class);

	/** An embedding application that named its own JPA beans and left no default names behind. */
	private final ApplicationContextRunner embedded = standalone
		.withUserConfiguration(HostWithOwnPersistenceUnit.class);

	@Test
	void theUnitCarriesTheNameOfTheWebclient() {
		standalone.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasBean(CibsevenJpa.ENTITY_MANAGER_FACTORY);
			assertThat(context).hasBean(CibsevenJpa.TRANSACTION_MANAGER);
		});
	}

	@Test
	void autoConfiguredBeansOfTheApplicationAreLeftAlone() {
		standalone.run(context -> {
			// Boot's own beans still exist: the webclient adds a unit, it does not replace one.
			assertThat(context.getBeanNamesForType(EntityManagerFactory.class))
				.contains("entityManagerFactory", CibsevenJpa.ENTITY_MANAGER_FACTORY);
			assertThat(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class))
				.isNotSameAs(context.getBean("entityManagerFactory", EntityManagerFactory.class));
		});
	}

	@Test
	void neitherBeanIsPrimary() {
		standalone.run(context -> {
			assertThat(context.getBeanFactory().getBeanDefinition(CibsevenJpa.ENTITY_MANAGER_FACTORY).isPrimary())
				.isFalse();
			assertThat(context.getBeanFactory().getBeanDefinition(CibsevenJpa.TRANSACTION_MANAGER).isPrimary())
				.isFalse();
		});
	}

	@Test
	void theEntitiesOfAFeatureStayOutOfTheApplicationsUnit() {
		standalone.run(context -> {
			assertThat(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class)
				.getMetamodel().getEntities())
				.anyMatch(entity -> ProcessDiagramEntity.class.equals(entity.getJavaType()));
			assertThat(context.getBean("entityManagerFactory", EntityManagerFactory.class)
				.getMetamodel().getEntities())
				.noneMatch(entity -> ProcessDiagramEntity.class.equals(entity.getJavaType()));
		});
	}

	@Test
	void transactionalQualifierResolvesToTheWebclientsOwnManager() {
		standalone.run(context -> {
			TransactionManager resolved = BeanFactoryAnnotationUtils.qualifiedBeanOfType(
				context.getBeanFactory(), TransactionManager.class, CibsevenJpa.TRANSACTION_MANAGER);

			assertThat(((JpaTransactionManager) resolved).getEntityManagerFactory())
				.isSameAs(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class));
		});
	}

	/**
	 * The case the beans are named for: the host application called its own
	 * {@code appEntityManagerFactory} / {@code appTransactionManager}, so nothing is called
	 * {@code entityManagerFactory} and resolving that name would fail.
	 */
	@Test
	void worksWhenTheHostUsesNoDefaultBeanNames() {
		embedded.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeanNamesForType(EntityManagerFactory.class))
				.containsExactlyInAnyOrder("appEntityManagerFactory", CibsevenJpa.ENTITY_MANAGER_FACTORY);
			assertThat(context.getBeanNamesForType(PlatformTransactionManager.class))
				.containsExactlyInAnyOrder("appTransactionManager", CibsevenJpa.TRANSACTION_MANAGER);

			TransactionManager resolved = BeanFactoryAnnotationUtils.qualifiedBeanOfType(
				context.getBeanFactory(), TransactionManager.class, CibsevenJpa.TRANSACTION_MANAGER);
			assertThat(((JpaTransactionManager) resolved).getEntityManagerFactory())
				.isSameAs(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class));
		});
	}

	/**
	 * On the run distribution the engine shares the data source under Boot's {@code transactionManager},
	 * and the direct provider calls it inside webclient transactions (CIB7-2712).
	 */
	@Test
	void bootsTransactionManagerRunsInsideAWebclientTransaction() {
		standalone.run(context -> {
			PlatformTransactionManager webclient = context.getBean(CibsevenJpa.TRANSACTION_MANAGER, PlatformTransactionManager.class);
			PlatformTransactionManager boot = context.getBean("transactionManager", PlatformTransactionManager.class);
			EntityManagerFactory bootUnit = context.getBean("entityManagerFactory", EntityManagerFactory.class);
			assertThat(boot).isInstanceOf(JpaTransactionManager.class);

			Object result = new TransactionTemplate(webclient).execute(status -> new TransactionTemplate(boot)
				.execute(inner -> EntityManagerFactoryUtils.getTransactionalEntityManager(bootUnit)
					.createNativeQuery("select 1").getSingleResult()));

			assertThat(result).isEqualTo(1);
		});
	}

	/** Every feature that stores data joins this unit rather than opening one of its own. */
	@Test
	void featuresShareTheOneUnit() {
		standalone.withUserConfiguration(FeatureContributingEntities.class).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class)
				.getMetamodel().getEntities())
				.anyMatch(entity -> ProcessDiagramEntity.class.equals(entity.getJavaType()))
				.anyMatch(entity -> ContributedEntity.class.equals(entity.getJavaType()));
		});
	}

	@Test
	void aDedicatedDataSourceIsUsedWhenTheApplicationProvidesOne() {
		standalone.withUserConfiguration(HostWithDedicatedDataSource.class).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class)
				.getProperties().get("jakarta.persistence.nonJtaDataSource"))
				.isSameAs(context.getBean(CibsevenJpa.DATA_SOURCE, DataSource.class))
				.isNotSameAs(context.getBean("applicationDataSource", DataSource.class));
		});
	}

	/** Without the property nothing changes: the unit takes the application's data source. */
	@Test
	void withoutThePropertyTheUnitUsesTheApplicationsDataSource() {
		standalone.run(context -> {
			assertThat(context).doesNotHaveBean(CibsevenJpa.DATA_SOURCE);
			assertThat(dataSourceOfTheUnit(context)).isSameAs(context.getBean("dataSource", DataSource.class));
		});
	}

	@Test
	void thePropertyGivesTheUnitADataSourceOfItsOwn() {
		standalone.withPropertyValues(
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-own;DB_CLOSE_DELAY=-1",
				"cibseven.webclient.persistence.datasource.username=webclient")
			.run(context -> {
				assertThat(context).hasNotFailed();
				DataSource own = context.getBean(CibsevenJpa.DATA_SOURCE, DataSource.class);
				DataSource application = context.getBean("dataSource", DataSource.class);
				assertThat(dataSourceOfTheUnit(context)).isSameAs(own).isNotSameAs(application);

				try (Connection connection = own.getConnection()) {
					assertThat(connection.getMetaData().getURL()).startsWith("jdbc:h2:mem:webclient-own");
					assertThat(connection.getMetaData().getUserName()).isEqualToIgnoringCase("webclient");
				}
				// The tables of the unit are in the webclient's database, not in the application's
				assertThat(hasTable(own, "MOD_PROCESSES_DIAGRAMS")).isTrue();
				assertThat(hasTable(application, "MOD_PROCESSES_DIAGRAMS")).isFalse();
			});
	}

	/** Spring Boot still configures spring.datasource: the webclient's data source is no candidate by type. */
	@Test
	void theConfiguredDataSourceLeavesTheApplicationsOneAlone() {
		standalone.withPropertyValues("cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-alone")
			.run(context -> {
				assertThat(context.getBeanNamesForType(DataSource.class))
					.containsExactlyInAnyOrder("dataSource", CibsevenJpa.DATA_SOURCE);
				assertThat(context.getBean(DataSource.class)).isSameAs(context.getBean("dataSource", DataSource.class));
			});
	}

	@Test
	void theDriverIsDerivedFromTheUrlUnlessConfigured() {
		standalone.withPropertyValues("cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-driver")
			.run(context -> assertThat(context.getBean(CibsevenJpa.DATA_SOURCE, HikariDataSource.class).getDriverClassName())
				.isEqualTo("org.h2.Driver"));
		standalone.withPropertyValues("cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-driver",
				"cibseven.webclient.persistence.datasource.driver-class-name=" + StandInDriver.class.getName())
			.run(context -> assertThat(context.getBean(CibsevenJpa.DATA_SOURCE, HikariDataSource.class).getDriverClassName())
				.isEqualTo(StandInDriver.class.getName()));
	}

	/**
	 * The property and a bean of the application both define the data source: startup stops rather than
	 * pick one, unless the application allows bean definition overriding.
	 */
	@Test
	void thePropertyAndABeanOfTheApplicationDoNotGoTogether() {
		standalone.withUserConfiguration(HostWithDedicatedDataSource.class)
			.withPropertyValues("cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-both")
			.run(context -> assertThat(context).hasFailed().getFailure()
				.isInstanceOf(BeanDefinitionOverrideException.class)
				.hasMessageContaining(CibsevenJpa.DATA_SOURCE));
	}

	/** A deployment template that sets the url to an empty value by default changes nothing. */
	@Test
	void anEmptyUrlCountsAsUnset() {
		standalone.withPropertyValues("cibseven.webclient.persistence.datasource.url=")
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context).doesNotHaveBean(CibsevenJpa.DATA_SOURCE);
				assertThat(dataSourceOfTheUnit(context)).isSameAs(context.getBean("dataSource", DataSource.class));
			});
	}

	/**
	 * The application's spring.jpa.* settings are meant for its own database. A schema that exists only
	 * there would break the webclient's unit if they reached it: the tables could not be created.
	 */
	@Test
	void theApplicationsJpaSettingsStayAwayFromTheWebclientsDatabase() {
		standalone.withPropertyValues(
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-jpa;DB_CLOSE_DELAY=-1",
				"spring.jpa.properties.hibernate.default_schema=APPLICATION_ONLY")
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class).getProperties())
					.doesNotContainKey("hibernate.default_schema");
				assertThat(hasTable(context.getBean(CibsevenJpa.DATA_SOURCE, DataSource.class), "MOD_PROCESSES_DIAGRAMS"))
					.isTrue();
			});
	}

	/** A data source bean of the application keeps Boot's builder, and with it the spring.jpa.* settings. */
	@Test
	void aDedicatedDataSourceBeanKeepsTheApplicationsJpaSettings() {
		standalone.withUserConfiguration(HostWithDedicatedDataSource.class)
			.withPropertyValues("spring.jpa.properties.hibernate.jdbc.time_zone=UTC")
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class).getProperties())
					.containsEntry("hibernate.jdbc.time_zone", "UTC");
			});
	}

	/** A deployment template that leaves the other settings empty: they count as unset, like the url. */
	@Test
	void emptySettingsBesideTheUrlCountAsUnset() {
		standalone.withPropertyValues(
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-empty;DB_CLOSE_DELAY=-1",
				"cibseven.webclient.persistence.datasource.username=",
				"cibseven.webclient.persistence.datasource.password=",
				"cibseven.webclient.persistence.datasource.driver-class-name=")
			.run(context -> {
				assertThat(context).hasNotFailed();
				HikariDataSource own = context.getBean(CibsevenJpa.DATA_SOURCE, HikariDataSource.class);
				assertThat(own.getUsername()).isNull();
				assertThat(own.getPassword()).isNull();
				assertThat(own.getDriverClassName()).isEqualTo("org.h2.Driver");
				assertThat(hasTable(own, "MOD_PROCESSES_DIAGRAMS")).isTrue();
			});
	}

	/** The pool takes the hikari.* settings, as Spring Boot's pool takes spring.datasource.hikari.* (CIB7-3007). */
	@Test
	void thePoolTakesTheHikariSettings() {
		standalone.withPropertyValues(
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-pool;DB_CLOSE_DELAY=-1",
				"cibseven.webclient.persistence.datasource.hikari.maximum-pool-size=4",
				"cibseven.webclient.persistence.datasource.hikari.minimum-idle=1",
				"cibseven.webclient.persistence.datasource.hikari.connection-timeout=5000",
				"cibseven.webclient.persistence.datasource.hikari.idle-timeout=60000",
				"cibseven.webclient.persistence.datasource.hikari.max-lifetime=600000",
				"cibseven.webclient.persistence.datasource.hikari.pool-name=webclient-pool",
				"cibseven.webclient.persistence.datasource.hikari.data-source-properties.TRACE_LEVEL_SYSTEM_OUT=0")
			.run(context -> {
				assertThat(context).hasNotFailed();
				HikariDataSource own = context.getBean(CibsevenJpa.DATA_SOURCE, HikariDataSource.class);
				assertThat(own.getMaximumPoolSize()).isEqualTo(4);
				assertThat(own.getMinimumIdle()).isEqualTo(1);
				assertThat(own.getConnectionTimeout()).isEqualTo(5000);
				assertThat(own.getIdleTimeout()).isEqualTo(60000);
				assertThat(own.getMaxLifetime()).isEqualTo(600000);
				assertThat(own.getPoolName()).isEqualTo("webclient-pool");
				assertThat(own.getDataSourceProperties()).containsEntry("TRACE_LEVEL_SYSTEM_OUT", "0");
				// The url of the data source settings still applies
				assertThat(own.getJdbcUrl()).isEqualTo("jdbc:h2:mem:webclient-pool;DB_CLOSE_DELAY=-1");
				assertThat(hasTable(own, "MOD_PROCESSES_DIAGRAMS")).isTrue();
				// The running pool works with the settings, not only its configuration
				assertThat(own.isRunning()).isTrue();
				assertThat(own.getHikariPoolMXBean().getTotalConnections()).isBetween(1, 4);
			});
	}

	/** Each pool keeps its own settings: spring.datasource.hikari.* is the application's. */
	@Test
	void thePoolSettingsOfTheApplicationAndOfTheWebclientStayApart() {
		int defaultSize = new HikariDataSource().getMaximumPoolSize();
		standalone.withPropertyValues(
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-apart;DB_CLOSE_DELAY=-1",
				"spring.datasource.hikari.maximum-pool-size=7")
			.run(context -> {
				assertThat(context.getBean("dataSource", HikariDataSource.class).getMaximumPoolSize()).isEqualTo(7);
				assertThat(context.getBean(CibsevenJpa.DATA_SOURCE, HikariDataSource.class).getMaximumPoolSize())
					.isEqualTo(defaultSize);
			});
		standalone.withPropertyValues(
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-apart;DB_CLOSE_DELAY=-1",
				"cibseven.webclient.persistence.datasource.hikari.maximum-pool-size=4")
			.run(context -> {
				assertThat(context.getBean(CibsevenJpa.DATA_SOURCE, HikariDataSource.class).getMaximumPoolSize()).isEqualTo(4);
				assertThat(context.getBean("dataSource", HikariDataSource.class).getMaximumPoolSize()).isEqualTo(defaultSize);
			});
	}

	/** Pool settings alone do not create the data source: the url decides, as before. */
	@Test
	void poolSettingsWithoutAUrlChangeNothing() {
		standalone.withPropertyValues("cibseven.webclient.persistence.datasource.hikari.maximum-pool-size=4")
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context).doesNotHaveBean(CibsevenJpa.DATA_SOURCE);
				assertThat(dataSourceOfTheUnit(context)).isSameAs(context.getBean("dataSource", DataSource.class));
			});
	}

	/** A value the pool cannot take stops the startup instead of being ignored. */
	@Test
	void anInvalidPoolSettingStopsTheStartup() {
		standalone.withPropertyValues(
				"cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-invalid;DB_CLOSE_DELAY=-1",
				"cibseven.webclient.persistence.datasource.hikari.maximum-pool-size=many")
			.run(context -> assertThat(context).hasFailed().getFailure()
				.hasStackTraceContaining("cibseven.webclient.persistence.datasource.hikari.maximum-pool-size"));
	}

	/** As environment variables the names lose their dashes, as for every Spring Boot setting. */
	@Test
	void thePoolTakesItsSettingsFromEnvironmentVariables() {
		standalone.withPropertyValues("cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-env;DB_CLOSE_DELAY=-1")
			.withInitializer(context -> context.getEnvironment().getPropertySources().addFirst(
				new SystemEnvironmentPropertySource("test-systemEnvironment",
					Map.of("CIBSEVEN_WEBCLIENT_PERSISTENCE_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE", "6"))))
			.run(context -> assertThat(context.getBean(CibsevenJpa.DATA_SOURCE, HikariDataSource.class).getMaximumPoolSize())
				.isEqualTo(6));
	}

	/**
	 * Without a single data source of the application, for example when it leaves
	 * DataSourceAutoConfiguration out, Spring Boot creates no EntityManagerFactoryBuilder.
	 */
	@Test
	void worksWhenTheApplicationHasNoDataSource() {
		new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(SevenWebclientPropertiesAutoConfiguration.class,
				HibernateJpaAutoConfiguration.class))
			.withPropertyValues("cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-only;DB_CLOSE_DELAY=-1",
				"cibseven.webclient.persistence.properties.hibernate.hbm2ddl.auto=create-drop")
			.withUserConfiguration(CibsevenPersistenceConfiguration.class, ModelerLikeFeature.class)
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(dataSourceOfTheUnit(context)).isSameAs(context.getBean(CibsevenJpa.DATA_SOURCE, DataSource.class));
				assertThat(hasTable(context.getBean(CibsevenJpa.DATA_SOURCE, DataSource.class), "MOD_PROCESSES_DIAGRAMS"))
					.isTrue();
			});
	}

	/**
	 * An application that left HikariCP out still loads the configuration: the data source comes from the
	 * configuration without pool settings, and hikari.* is not applied.
	 */
	@Test
	void worksWithoutHikari() {
		new ApplicationContextRunner()
			.withClassLoader(new FilteredClassLoader(HikariDataSource.class))
			.withConfiguration(AutoConfigurations.of(SevenWebclientPropertiesAutoConfiguration.class,
				HibernateJpaAutoConfiguration.class))
			.withPropertyValues("cibseven.webclient.persistence.datasource.url=jdbc:h2:mem:webclient-no-hikari;DB_CLOSE_DELAY=-1",
				"cibseven.webclient.persistence.datasource.hikari.maximum-pool-size=4",
				"cibseven.webclient.persistence.properties.hibernate.hbm2ddl.auto=create-drop")
			.withUserConfiguration(CibsevenPersistenceConfiguration.class, ModelerLikeFeature.class)
			.run(context -> {
				assertThat(context).hasNotFailed();
				assertThat(context.getBeanFactory().getBeanDefinition(CibsevenJpa.DATA_SOURCE).getFactoryBeanName())
					.endsWith("PlainDataSourceConfiguration");
				DataSource own = context.getBean(CibsevenJpa.DATA_SOURCE, DataSource.class);
				assertThat(dataSourceOfTheUnit(context)).isSameAs(own);
				assertThat(hasTable(own, "MOD_PROCESSES_DIAGRAMS")).isTrue();
				// The test classpath has HikariCP, which the builder still finds, but the settings are not bound
				assertThat(((HikariDataSource) own).getMaximumPoolSize()).isEqualTo(new HikariDataSource().getMaximumPoolSize());
			});
	}

	private static Object dataSourceOfTheUnit(ApplicationContext context) {
		return context.getBean(CibsevenJpa.ENTITY_MANAGER_FACTORY, EntityManagerFactory.class)
			.getProperties().get("jakarta.persistence.nonJtaDataSource");
	}

	private static boolean hasTable(DataSource dataSource, String table) throws SQLException {
		try (Connection connection = dataSource.getConnection();
				ResultSet tables = connection.getMetaData().getTables(null, null, table, null)) {
			return tables.next();
		}
	}

	/** A driver class of another name than the one the url leads to, to see the setting applied. */
	public static class StandInDriver extends org.h2.Driver {
	}

	/** Stands in for the modeler, which contributes its entities like any other feature. */
	@Configuration(proxyBeanMethods = false)
	static class ModelerLikeFeature {

		@Bean
		CibsevenEntityPackages modelerEntityPackages() {
			return () -> List.of(ModelerPersistence.ENTITY_PACKAGE);
		}
	}

	@Configuration(proxyBeanMethods = false)
	static class HostWithOwnPersistenceUnit {

		@Bean
		org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean appEntityManagerFactory(
				org.springframework.boot.jpa.EntityManagerFactoryBuilder builder, DataSource dataSource) {
			// Deliberately scans a package without entities: the host's unit knows nothing of ours.
			return builder.dataSource(dataSource).packages("org.cibseven.modeler.config")
				.persistenceUnit("app").build();
		}

		@Bean
		PlatformTransactionManager appTransactionManager(
				@Qualifier("appEntityManagerFactory") EntityManagerFactory entityManagerFactory) {
			return new JpaTransactionManager(entityManagerFactory);
		}
	}

	@Configuration(proxyBeanMethods = false)
	static class FeatureContributingEntities {

		@Bean
		CibsevenEntityPackages contributedPackages() {
			return () -> List.of(ContributedEntity.class.getPackageName());
		}
	}

	/** Two data sources, so the assertion can tell which one the unit took. */
	@Configuration(proxyBeanMethods = false)
	static class HostWithDedicatedDataSource {

		@Bean(CibsevenJpa.DATA_SOURCE)
		DataSource cibsevenDataSource() {
			return new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2)
				.generateUniqueName(true).build();
		}

		@Bean
		@Primary
		DataSource applicationDataSource() {
			return new EmbeddedDatabaseBuilder().setType(EmbeddedDatabaseType.H2)
				.generateUniqueName(true).build();
		}
	}

}
