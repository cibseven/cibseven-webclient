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
package org.cibseven.webapp.providers.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.cibseven.webapp.exception.AccessDeniedException;
import org.cibseven.webapp.exception.NoObjectFoundException;
import org.cibseven.webapp.exception.PermissionDeniedException;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.rest.model.Process;
import org.cibseven.webapp.rest.model.Task;

import lombok.extern.slf4j.Slf4j;

/**
 * Sets {@link Task#getProcessDefinitionName()} on a list of tasks, resolving each distinct
 * process definition id once (CIB7-2246).
 *
 * <p>The name has to come from the task's own definition id: neither the id format
 * ({@code key:version:uuid} is only used up to 64 characters) nor the latest version of the
 * key says which definition a task belongs to. A deployed definition never changes, so the
 * resolved names are kept per engine and the task list needs no extra engine call once warm.
 *
 * <p>The cache is shared across users on purpose and does not check READ permission on the
 * definition: a user who may see a task but not read its process definition sees the name once
 * another user has loaded it, and a revoked permission takes effect only once the entry is
 * evicted. Only the name is exposed, of a task the user can already see, and the Camunda 7
 * Tasklist's cache behaves the same way. A per-user cache would store the same name once per user
 * and ask the engine again for every new session.
 */
@Slf4j
public class ProcessDefinitionNameCache {

	static final int MAX_ENTRIES = 10_000;
	/** Ids per lookup: a long list of ids in one query string can exceed the server's request line limit. */
	static final int BATCH_SIZE = 50;

	private final Map<String, String> names = new ConcurrentHashMap<>();

	/**
	 * @param tasks    the tasks to enrich; tasks without a definition id are left alone
	 * @param engine   identifies the engine the ids belong to
	 * @param resolver loads the names of the given definition ids (at most {@link #BATCH_SIZE}),
	 *                 as a map id → name; ids the user may not read are simply missing from it
	 */
	public void enrich(Collection<Task> tasks, String engine,
			Function<Collection<String>, Map<String, String>> resolver) {
		// the names of this call are kept apart from the shared cache, which another request may clear meanwhile
		Map<String, String> found = new HashMap<>();
		List<String> missing = new ArrayList<>();
		tasks.stream()
			.map(Task::getProcessDefinitionId)
			.filter(id -> id != null && !id.isEmpty())
			.distinct()
			.forEach(id -> {
				String cached = names.get(cacheKey(engine, id));
				if (cached != null) found.put(id, cached);
				else missing.add(id);
			});

		for (int from = 0; from < missing.size(); from += BATCH_SIZE) {
			List<String> batch = new ArrayList<>(missing.subList(from, Math.min(from + BATCH_SIZE, missing.size())));
			try {
				Map<String, String> resolved = resolver.apply(batch);
				if (resolved == null) continue;
				if (names.size() + resolved.size() > MAX_ENTRIES) names.clear();
				resolved.forEach((id, name) -> {
					// a nameless definition is cached as "" so it is not asked for again
					String value = name != null ? name : "";
					names.put(cacheKey(engine, id), value);
					found.put(id, value);
				});
			} catch (Exception e) {
				log.warn("Could not resolve the process definition names of the tasks: {}", e.getMessage());
			}
		}

		for (Task task : tasks) {
			String name = found.get(task.getProcessDefinitionId());
			if (name != null && !name.isEmpty()) task.setProcessDefinitionName(name);
		}
	}

	/**
	 * Looks the names up one definition at a time, for providers without a batched query (the
	 * default of {@code IProcessProvider.findProcessDefinitionNames}). A definition the user may
	 * not read, or one that is gone, is left out. Any other failure is passed on, so the cache
	 * logs it instead of every task silently losing its name.
	 */
	public static Map<String, String> resolveOneByOne(Collection<String> ids, Function<String, Process> findById) {
		Map<String, String> names = new HashMap<>();
		for (String id : ids) {
			try {
				Process process = findById.apply(id);
				// HashMap, not Map.of: a nameless definition has a null name
				if (process != null) names.put(id, process.getName());
			} catch (RuntimeException e) {
				if (!isUnreadableOrGone(e)) throw e instanceof SystemException se ? se : new SystemException(e);
				log.debug("Process definition {} left out of the task list names: {}", id, e.toString());
			}
		}
		return names;
	}

	/** The embedded engine's own exception, matched by name: this module cannot depend on the engine. */
	static final String ENGINE_AUTHORIZATION_EXCEPTION = "org.cibseven.bpm.engine.AuthorizationException";

	static boolean isUnreadableOrGone(RuntimeException e) {
		return e instanceof NoObjectFoundException || e instanceof PermissionDeniedException
			|| e instanceof AccessDeniedException
			|| ENGINE_AUTHORIZATION_EXCEPTION.equals(e.getClass().getName());
	}

	int size() {
		return names.size();
	}

	private static String cacheKey(String engine, String processDefinitionId) {
		return engine + '\n' + processDefinitionId;
	}
}
