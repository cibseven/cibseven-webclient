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
package org.cibseven.webapp.exception;

import lombok.NonNull;

/**
 * The engine did not take a webclient request as authenticated and does not report authorization as
 * disabled (it has it enabled, or does not tell), so it cannot answer a permission check: engine-rest
 * has no authentication configured, or rejected the credentials. A configuration problem, so a
 * SystemException, with a message that says so.
 */
public class EngineRestNotAuthenticatedException extends SystemException {

	private static final long serialVersionUID = 1L;

	private static final String REASON = "engine-rest did not take the request as authenticated, and the engine does not "
		+ "report authorization as disabled, so the permission cannot be checked. Configure authentication for engine-rest.";

	public EngineRestNotAuthenticatedException(@NonNull Throwable cause) {
		super(REASON, cause);
	}

	/** The reason, without the "unexpected technical problem" prefix of a SystemException. */
	@Override
	public String getMessage() {
		return REASON;
	}
}
