package com.onatarslan.deeptodo.project;

import java.util.List;
import java.util.UUID;

import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.workspace.Workspace;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProjectService {

	private final ProjectRepository projects;

	private final WorkspaceService workspaceService;

	public ProjectService(ProjectRepository projects, WorkspaceService workspaceService) {
		this.projects = projects;
		this.workspaceService = workspaceService;
	}

	@Transactional
	public Project create(UUID workspaceId, String name, String description) {
		Workspace workspace = activeWorkspace(workspaceId);
		Project project = new Project(workspace, name, description);
		if (projects.existsNameInWorkspace(workspaceId, project.getName())) {
			throw new DuplicateProjectNameException(project.getName());
		}
		return projects.save(project);
	}

	public Project get(UUID workspaceId, UUID id) {
		return projects.findByIdAndWorkspace_Id(id, workspaceId)
			.orElseThrow(() -> new ResourceNotFoundException("Project", id));
	}

	public List<Project> list(UUID workspaceId, ProjectStatus status) {
		workspaceService.requireExists(workspaceId);
		return projects.findAllByWorkspace_IdAndStatusOrderByNameAscIdAsc(workspaceId, status);
	}

	@Transactional
	public Project rename(UUID workspaceId, UUID id, String newName) {
		activeWorkspace(workspaceId);
		Project project = get(workspaceId, id);
		project.ensureActive();
		String name = Project.normalizeName(newName);
		if (projects.existsNameInWorkspaceExcept(workspaceId, name, id)) {
			throw new DuplicateProjectNameException(name);
		}
		project.rename(name);
		return project;
	}

	@Transactional
	public Project changeDescription(UUID workspaceId, UUID id, String newDescription) {
		activeWorkspace(workspaceId);
		Project project = get(workspaceId, id);
		project.changeDescription(newDescription);
		return project;
	}

	@Transactional
	public void archive(UUID workspaceId, UUID id) {
		activeWorkspace(workspaceId);
		get(workspaceId, id).archive();
	}

	private Workspace activeWorkspace(UUID workspaceId) {
		Workspace workspace = workspaceService.get(workspaceId);
		workspace.ensureActive();
		return workspace;
	}

}
