package com.collabboard.repository;

import com.collabboard.entity.*;
import com.collabboard.security.OrgContext;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import java.util.*;

public interface TaskRepository extends Repository<Task, UUID> {
    List<Task> findByOrganization_IdAndAssignedTo_IdOrderByDueDateAscIdAsc(UUID org, UUID actor);
    Task save(Task entity);
    Task saveAndFlush(Task entity);
    void delete(Task entity);
    Optional<Task> findByIdAndOrganization_Id(UUID id, UUID organizationId);

    @Query("""
            select new com.collabboard.security.OrgContext(m.organization.id, m.role)
            from OrganizationMember m, Task t
            where t.id=:id and t.organization.id=m.organization.id and m.user.id=:actor
            """)
    Optional<OrgContext> contextForMember(UUID id, UUID actor);

    @Query("""
            select t from Task t where t.organization.id=:org and t.project.id=:project
            and (:allStatuses=true or t.status=:status) and (:allPriorities=true or t.priority=:priority)
            and (:allAssignees=true or t.assignedTo.id=:assignee)
            and locate(lower(:title), lower(t.title)) > 0
            """)
    Page<Task> search(UUID org, UUID project, boolean allStatuses, TaskStatus status,
                      boolean allPriorities, Priority priority, boolean allAssignees, UUID assignee, String title, Pageable page);

    Page<Task> findByOrganization_IdAndProject_IdAndStatus(UUID org, UUID project, TaskStatus status, Pageable page);

    @Query("select coalesce(max(t.position),0.0) from Task t where t.organization.id=:org and t.project.id=:project and t.status=:status")
    double lastPosition(UUID org, UUID project, TaskStatus status);
}
