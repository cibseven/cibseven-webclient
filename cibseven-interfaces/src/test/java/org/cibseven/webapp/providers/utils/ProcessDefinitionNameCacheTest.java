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

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.cibseven.webapp.rest.model.Task;
import org.junit.jupiter.api.Test;

class ProcessDefinitionNameCacheTest {

	private final ProcessDefinitionNameCache cache = new ProcessDefinitionNameCache();
	private final List<Collection<String>> lookups = new ArrayList<>();

	private Function<Collection<String>, Map<String, String>> resolver(Map<String, String> known) {
		return ids -> {
			lookups.add(List.copyOf(ids));
			Map<String, String> names = new HashMap<>();
			ids.stream().filter(known::containsKey).forEach(id -> names.put(id, known.get(id)));
			return names;
		};
	}

	private static Task task(String processDefinitionId) {
		Task task = new Task();
		task.setProcessDefinitionId(processDefinitionId);
		return task;
	}

	@Test
	void enrich_namesEveryTaskAfterItsOwnDefinitionWithOneLookup() {
		List<Task> tasks = List.of(task("order:1:aaa"), task("order:2:bbb"), task("order:1:aaa"));

		cache.enrich(tasks, "engine", resolver(Map.of("order:1:aaa", "Order (v1)", "order:2:bbb", "Order (v2)")));

		assertThat(tasks).extracting(Task::getProcessDefinitionName).containsExactly("Order (v1)", "Order (v2)", "Order (v1)");
		assertThat(lookups).containsExactly(List.of("order:1:aaa", "order:2:bbb"));
	}

	@Test
	void enrich_needsNoLookupOnceTheNamesAreKnown() {
		Map<String, String> known = Map.of("order:1:aaa", "Order (v1)");
		cache.enrich(List.of(task("order:1:aaa")), "engine", resolver(known));

		Task again = task("order:1:aaa");
		cache.enrich(List.of(again), "engine", resolver(known));

		assertThat(again.getProcessDefinitionName()).isEqualTo("Order (v1)");
		assertThat(lookups).hasSize(1);
	}

	@Test
	void enrich_keepsTheEnginesApart() {
		cache.enrich(List.of(task("order:1:aaa")), "engine-a", resolver(Map.of("order:1:aaa", "From A")));
		Task onB = task("order:1:aaa");

		cache.enrich(List.of(onB), "engine-b", resolver(Map.of("order:1:aaa", "From B")));

		assertThat(onB.getProcessDefinitionName()).isEqualTo("From B");
		assertThat(lookups).hasSize(2);
	}

	@Test
	void enrich_leavesTasksWithoutADefinitionAlone() {
		Task standalone = task(null);
		Task empty = task("");

		cache.enrich(List.of(standalone, empty), "engine", resolver(Map.of()));

		assertThat(standalone.getProcessDefinitionName()).isNull();
		assertThat(empty.getProcessDefinitionName()).isNull();
		assertThat(lookups).isEmpty();
	}

	@Test
	void enrich_remembersANamelessDefinitionWithoutNamingTheTask() {
		Map<String, String> nameless = new HashMap<>();
		nameless.put("order:1:aaa", null);
		Task first = task("order:1:aaa");

		cache.enrich(List.of(first), "engine", ids -> { lookups.add(ids); return nameless; });
		cache.enrich(List.of(task("order:1:aaa")), "engine", resolver(Map.of()));

		assertThat(first.getProcessDefinitionName()).isNull();
		assertThat(lookups).hasSize(1);
	}

	@Test
	void enrich_asksAgainForADefinitionTheUserCouldNotRead() {
		cache.enrich(List.of(task("order:1:aaa")), "engine", resolver(Map.of()));
		Task later = task("order:1:aaa");

		cache.enrich(List.of(later), "engine", resolver(Map.of("order:1:aaa", "Order (v1)")));

		assertThat(later.getProcessDefinitionName()).isEqualTo("Order (v1)");
		assertThat(lookups).hasSize(2);
	}

	@Test
	void enrich_leavesTheTasksAsTheyAreWhenTheLookupFails() {
		Task task = task("order:1:aaa");

		cache.enrich(List.of(task), "engine", ids -> { throw new IllegalStateException("engine down"); });

		assertThat(task.getProcessDefinitionName()).isNull();
		assertThat(cache.size()).isZero();
	}

	@Test
	void enrich_toleratesANullAnswer() {
		Task task = task("order:1:aaa");

		cache.enrich(List.of(task), "engine", ids -> null);

		assertThat(task.getProcessDefinitionName()).isNull();
	}

	@Test
	void enrich_looksUpManyIdsInBatches() {
		// a request line with hundreds of ids would exceed the server's limit
		Map<String, String> known = new HashMap<>();
		List<Task> tasks = new ArrayList<>();
		for (int i = 0; i < 120; i++) {
			known.put("def-" + i, "Process " + i);
			tasks.add(task("def-" + i));
		}

		cache.enrich(tasks, "engine", resolver(known));

		assertThat(lookups).extracting(Collection::size).containsExactly(50, 50, 20);
		assertThat(tasks).extracting(Task::getProcessDefinitionName).doesNotContainNull();
	}

	@Test
	void enrich_keepsTheOtherBatchesWhenOneFails() {
		List<Task> tasks = new ArrayList<>();
		for (int i = 0; i < 60; i++) tasks.add(task("def-" + i));

		cache.enrich(tasks, "engine", ids -> {
			if (ids.contains("def-0")) throw new IllegalStateException("engine hiccup");
			Map<String, String> names = new HashMap<>();
			ids.forEach(id -> names.put(id, "Name of " + id));
			return names;
		});

		assertThat(tasks.get(0).getProcessDefinitionName()).isNull();
		assertThat(tasks.get(59).getProcessDefinitionName()).isEqualTo("Name of def-59");
	}

	@Test
	void enrich_namesTheCachedTasksOfACallThatClearsTheCache() {
		Map<String, String> many = new HashMap<>();
		List<Task> fill = new ArrayList<>();
		for (int i = 0; i < ProcessDefinitionNameCache.MAX_ENTRIES; i++) {
			many.put("def-" + i, "Process " + i);
			fill.add(task("def-" + i));
		}
		cache.enrich(fill, "engine", resolver(many));
		Task cached = task("def-0");
		Task fresh = task("def-new");

		// the new id pushes the cache past its limit, so it is cleared during this very call
		cache.enrich(List.of(cached, fresh), "engine", resolver(Map.of("def-new", "New")));

		assertThat(cached.getProcessDefinitionName()).isEqualTo("Process 0");
		assertThat(fresh.getProcessDefinitionName()).isEqualTo("New");
	}

	@Test
	void enrich_startsOverInsteadOfGrowingPastItsLimit() {
		Map<String, String> many = new HashMap<>();
		List<Task> tasks = new ArrayList<>();
		for (int i = 0; i < ProcessDefinitionNameCache.MAX_ENTRIES; i++) {
			many.put("def-" + i, "Process " + i);
			tasks.add(task("def-" + i));
		}
		cache.enrich(tasks, "engine", resolver(many));
		assertThat(cache.size()).isEqualTo(ProcessDefinitionNameCache.MAX_ENTRIES);

		Task next = task("def-new");
		cache.enrich(List.of(next), "engine", resolver(Map.of("def-new", "New")));

		assertThat(next.getProcessDefinitionName()).isEqualTo("New");
		assertThat(cache.size()).isEqualTo(1);
	}
}
