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

import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

import org.cibseven.webapp.auth.CIBUser;
import org.cibseven.webapp.auth.SevenResourceType;
import org.cibseven.webapp.auth.rest.StandardLogin;
import org.cibseven.webapp.exception.InvalidUserIdException;
import org.cibseven.webapp.exception.SystemException;
import org.cibseven.webapp.rest.model.Authorization;
import org.cibseven.webapp.rest.model.Authorizations;
import org.cibseven.webapp.rest.model.NewUser;
import org.cibseven.webapp.rest.model.SevenUser;
import org.cibseven.webapp.rest.model.SevenVerifyUser;
import org.cibseven.webapp.rest.model.User;
import org.cibseven.webapp.rest.model.UserGroup;
import org.springframework.http.ResponseEntity;

public interface IUserProvider {

	public long countUsers(Map<String, Object> filters, CIBUser user) throws SystemException;
	public Authorizations getUserAuthorization(CIBUser user);

	/**
	 * Whether the user holds a permission on a resource, as decided by the engine.
	 *
	 * <p>Asked of the engine rather than evaluated here on purpose: the engine evaluates with its own
	 * privileges, applies group and global grants, revokes, and answers true when authorization is
	 * disabled altogether.</p>
	 *
	 * @param resourceType numeric resource type, e.g. 0 for the application resource
	 * @param resourceId id of the resource, e.g. modeler
	 * @param permission permission to check, e.g. ACCESS
	 */
	public boolean isUserAuthorized(CIBUser user, int resourceType, String resourceId, String permission);
	public Collection<SevenUser> fetchUsers(CIBUser user) throws SystemException;
	public SevenVerifyUser verifyUser(StandardLogin login, CIBUser user) throws SystemException;
	public Collection<User> findUsers(Optional<String> id, Optional<String> firstName, Optional<String> firstNameLike, Optional<String> lastName, Optional<String> lastNameLike,
			Optional<String> email, Optional<String> emailLike, Optional<String> memberOfGroup, Optional<String> memberOfTenant, Optional<String> idIn,
			Optional<String> firstResult, Optional<String> maxResults, Optional<String> sortBy, Optional<String> sortOrder,
			Optional<Boolean> likePatternIgnoreCase, CIBUser user);

	public void createUser(NewUser user, CIBUser flowUser) throws InvalidUserIdException;
	public void updateUserProfile(String userId, User user, CIBUser flowUser);
	public void updateUserCredentials(String userId, Map<String, Object> data, CIBUser user);
	public void addMemberToGroup(String groupId, String userId, CIBUser user);
	public void deleteMemberFromGroup(String groupId, String userId, CIBUser user);
	public void deleteUser(String userId, CIBUser user);	
	public SevenUser getUserProfile(String userId, CIBUser user);
	
	public Collection<UserGroup> findGroups(Optional<String> id, Optional<String> name, Optional<String> nameLike, Optional<String> type,
			Optional<String> member, Optional<String> memberOfTenant, Optional<String> sortBy, Optional<String> sortOrder,
			Optional<String> firstResult, Optional<String> maxResults,CIBUser user);
	
	default Collection<UserGroup> findGroups(Optional<String> id, Optional<String> name, Optional<String> nameLike, Optional<String> type,
			Optional<String> member, Optional<String> memberOfTenant, Optional<String> idIn, Optional<String> sortBy, Optional<String> sortOrder,
			Optional<String> firstResult, Optional<String> maxResults, CIBUser user) {
		if (idIn.isEmpty())
			return findGroups(id, name, nameLike, type, member, memberOfTenant, sortBy, sortOrder, firstResult, maxResults, user);
		// One query per id; sorting and paging are not supported here.
		return Arrays.stream(idIn.get().split(","))
			.flatMap(groupId -> findGroups(Optional.of(groupId), name, nameLike, type, member, memberOfTenant,
				Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), user).stream())
			.toList();
	}
	
	/**
	 * The ids of the groups the user is a member of. Asked as the user, a remote engine names only
	 * the groups the user may read; a provider that can ask the engine directly does better.
	 */
	default Collection<String> findGroupIdsOfUser(CIBUser user) {
		return findGroups(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(user.getId()),
			Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), user)
			.stream().map(UserGroup::getId).toList();
	}

	public void createGroup(UserGroup group, CIBUser user);
	public void updateGroup(String groupId, UserGroup group, CIBUser user);
	public void deleteGroup(String groupId, CIBUser user);
	public Collection<Authorization> findAuthorization(Optional<String> id, Optional<String> type, Optional<String> userIdIn, Optional<String> groupIdIn,
			Optional<String> resourceType, Optional<String> resourceId, Optional<String> sortBy, Optional<String> sortOrder, Optional<String> firstResult, 
			Optional<String> maxResults, CIBUser user);
	
	public ResponseEntity<Authorization> createAuthorization(Authorization authorization, CIBUser user);
	public void updateAuthorization(String authorizationId, Map<String, Object> data, CIBUser user);
	public void deleteAuthorization(String authorizationId, CIBUser user);	
	
	/**
	 * Builds an {@link Authorizations} object by grouping the given authorizations by
	 * their resource type. Shared by all {@link IUserProvider} implementations.
	 */
	default Authorizations buildAuthorizations(Collection<Authorization> userAuthorizations) {
		Authorizations auths = new Authorizations();
		auths.setApplication(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.APPLICATION.getType()));
		auths.setFilter(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.FILTER.getType()));
		auths.setProcessDefinition(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.PROCESS_DEFINITION.getType()));
		auths.setProcessInstance(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.PROCESS_INSTANCE.getType()));
		auths.setTask(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.TASK.getType()));
		auths.setAuthorization(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.AUTHORIZATION.getType()));
		auths.setUser(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.USER.getType()));
		auths.setGroup(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.GROUP.getType()));
		auths.setDecisionDefinition(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.DECISION_DEFINITION.getType()));
		auths.setDecisionRequirementsDefinition(
				SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.DECISION_REQUIREMENTS_DEFINITION.getType()));
		auths.setDeployment(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.DEPLOYMENT.getType()));
		auths.setBatch(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.BATCH.getType()));
		auths.setGroupMembership(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.GROUP_MEMBERSHIP.getType()));
		auths.setHistoricTask(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.HISTORIC_TASK.getType()));
		auths.setHistoricProcessInstance(
				SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.HISTORIC_PROCESS_INSTANCE.getType()));
		auths.setTenant(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.TENANT.getType()));
		auths.setTenantMembership(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.TENANT_MEMBERSHIP.getType()));
		auths.setReport(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.REPORT.getType()));
		auths.setDashboard(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.DASHBOARD.getType()));
		auths.setUserOperationLogCategory(
				SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.USER_OPERATION_LOG_CATEGORY.getType()));
		auths.setSystem(SevenProviderBase.filterResources(userAuthorizations, SevenResourceType.SYSTEM.getType()));
		return auths;
	}
	
}
