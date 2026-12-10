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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.exception.NoObjectFoundException;
import org.cibseven.webapp.exception.PermissionDeniedException;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.rest.model.Process;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * CIB7-2246: a provider without a batched query, such as the embedded-engine provider, still
 * resolves the definition names of the task list, one definition at a time.
 */
class IProcessProviderTest {

	private final CIBUser user = new CIBUser("demo");
	private IProcessProvider provider;

	private static Process definition(String id, String name) {
		Process process = new Process();
		process.setId(id);
		process.setName(name);
		return process;
	}

	@BeforeEach
	void setUp() {
		provider = mock(IProcessProvider.class, CALLS_REAL_METHODS);
	}

	@Test
	void findProcessDefinitionNames_looksUpEachDefinitionById() {
		doReturn(definition("order:1:aaa", "Order (v1)")).when(provider).findProcessById("order:1:aaa", Optional.of(false), user);
		doReturn(definition("order:2:bbb", "Order (v2)")).when(provider).findProcessById("order:2:bbb", Optional.of(false), user);

		assertThat(provider.findProcessDefinitionNames(List.of("order:1:aaa", "order:2:bbb"), user))
			.isEqualTo(Map.of("order:1:aaa", "Order (v1)", "order:2:bbb", "Order (v2)"));
	}

	/** Shares only the simple name with the engine's exception. */
	static class AuthorizationException extends RuntimeException {
		AuthorizationException(String message) { super(message); }
	}

	@Test
	void findProcessDefinitionNames_leavesOutWhatCannotBeReadOrIsGone() {
		doReturn(definition("order:1:aaa", "Order (v1)")).when(provider).findProcessById("order:1:aaa", Optional.of(false), user);
		doThrow(new PermissionDeniedException("not authorized", new RuntimeException("403")))
			.when(provider).findProcessById("secret:1:bbb", Optional.of(false), user);
		// what the embedded engine throws when the provider calls itself, past its proxy
		doThrow(new org.cibseven.bpm.engine.AuthorizationException("demo may not read secret:2:ccc"))
			.when(provider).findProcessById("secret:2:ccc", Optional.of(false), user);
		doThrow(new NoObjectFoundException("no definition gone:1:ddd")).when(provider).findProcessById("gone:1:ddd", Optional.of(false), user);
		doReturn(null).when(provider).findProcessById("gone:2:eee", Optional.of(false), user);

		assertThat(provider.findProcessDefinitionNames(
			List.of("order:1:aaa", "secret:1:bbb", "secret:2:ccc", "gone:1:ddd", "gone:2:eee"), user))
			.containsOnlyKeys("order:1:aaa");
	}

	@Test
	void findProcessDefinitionNames_passesAnUnexpectedFailureOn() {
		// an outage or a provider bug must reach the log, not leave every task silently without a name
		doThrow(new IllegalStateException("engine broken")).when(provider).findProcessById("order:1:aaa", Optional.of(false), user);

		assertThatThrownBy(() -> provider.findProcessDefinitionNames(List.of("order:1:aaa"), user))
			.isInstanceOf(SystemException.class)
			.hasCauseInstanceOf(IllegalStateException.class);
	}

	@Test
	void findProcessDefinitionNames_passesOnAnotherExceptionWithTheEngineExceptionsSimpleName() {
		doThrow(new AuthorizationException("not the engine's")).when(provider).findProcessById("order:1:aaa", Optional.of(false), user);

		assertThatThrownBy(() -> provider.findProcessDefinitionNames(List.of("order:1:aaa"), user))
			.isInstanceOf(SystemException.class)
			.hasCauseInstanceOf(AuthorizationException.class);
	}

	@Test
	void findProcessDefinitionNames_passesASystemExceptionOnUnwrapped() {
		SystemException failure = new SystemException("No matching definition with id order:1:aaa");
		doThrow(failure).when(provider).findProcessById("order:1:aaa", Optional.of(false), user);

		assertThatThrownBy(() -> provider.findProcessDefinitionNames(List.of("order:1:aaa"), user)).isSameAs(failure);
	}

	@Test
	void findProcessDefinitionNames_keepsANamelessDefinitionWithANullName() {
		doReturn(definition("order:1:aaa", null)).when(provider).findProcessById("order:1:aaa", Optional.of(false), user);

		assertThat(provider.findProcessDefinitionNames(List.of("order:1:aaa"), user))
			.containsOnlyKeys("order:1:aaa").containsEntry("order:1:aaa", null);
	}
}
