package com.onatarslan.deeptodo.project;

import java.util.List;
import java.util.UUID;

import com.onatarslan.deeptodo.common.NotFoundException;
import com.onatarslan.deeptodo.workspace.Workspace;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProjectService {

	static final String NAME_UNIQUE_CONSTRAINT = "uq_projects_workspace_name";

	private final ProjectRepository projects;

	private final WorkspaceService workspaces;

	public ProjectService(ProjectRepository projects, WorkspaceService workspaces) {
		this.projects = projects;
		this.workspaces = workspaces;
	}

	@Transactional
	public Project create(UUID workspaceId, String name, String description) {
		Workspace workspace = workspaces.getActive(workspaceId);
		Project project = new Project(workspace, name, description);
		requireNameFree(workspaceId, project.getName(), null);
		try {
			return projects.saveAndFlush(project);
		}
		catch (DataIntegrityViolationException e) {
			throw translateNameConflict(e, workspaceId, project.getName());
		}
	}

	public Project get(UUID workspaceId, UUID id) {
		return projects.findByIdAndWorkspace_Id(id, workspaceId)
			.orElseThrow(() -> new NotFoundException("Project", id));
	}

	public List<Project> list(UUID workspaceId, ProjectStatus status) {
		workspaces.get(workspaceId);
		return projects.findAllByWorkspace_IdAndStatusOrderByNameAscIdAsc(workspaceId, status);
	}

	@Transactional
	public Project rename(UUID workspaceId, UUID id, String newName) {
		workspaces.getActive(workspaceId);
		Project project = get(workspaceId, id);
		project.ensureActive();
		String normalized = Project.normalizeName(newName);
		requireNameFree(workspaceId, normalized, id);
		project.rename(normalized);
		try {
			projects.flush();
		}
		catch (DataIntegrityViolationException e) {
			throw translateNameConflict(e, workspaceId, normalized);
		}
		return project;
	}

	@Transactional
	public Project changeDescription(UUID workspaceId, UUID id, String newDescription) {
		workspaces.getActive(workspaceId);
		Project project = get(workspaceId, id);
		project.changeDescription(newDescription);
		return project;
	}

	@Transactional
	public void archive(UUID workspaceId, UUID id) {
		workspaces.getActive(workspaceId);
		get(workspaceId, id).archive();
	}

	private void requireNameFree(UUID workspaceId, String name, UUID excludedId) {
		if (projects.existsNameInWorkspace(workspaceId, name, excludedId)) {
			throw new ProjectNameTakenException(workspaceId, name);
		}
	}

	private static RuntimeException translateNameConflict(DataIntegrityViolationException e, UUID workspaceId,
			String name) {
		if (e.getCause() instanceof ConstraintViolationException violation
				&& NAME_UNIQUE_CONSTRAINT.equals(violation.getConstraintName())) {
			ProjectNameTakenException conflict = new ProjectNameTakenException(workspaceId, name);
			conflict.initCause(e);
			return conflict;
		}
		return e;
	}

}
