package com.onatarslan.deeptodo.workspace;

import java.util.List;
import java.util.UUID;

import com.onatarslan.deeptodo.common.NotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class WorkspaceService {

	private final WorkspaceRepository workspaces;

	public WorkspaceService(WorkspaceRepository workspaces) {
		this.workspaces = workspaces;
	}

	@Transactional
	public Workspace create(String name) {
		return workspaces.save(new Workspace(name));
	}

	public Workspace get(UUID id) {
		return workspaces.findById(id)
			.orElseThrow(() -> new NotFoundException("Workspace", id));
	}

	public Workspace getActive(UUID id) {
		Workspace workspace = get(id);
		workspace.ensureActive();
		return workspace;
	}

	public List<Workspace> list(WorkspaceStatus status) {
		return workspaces.findAllByStatusOrderByNameAscIdAsc(status);
	}

	@Transactional
	public Workspace rename(UUID id, String newName) {
		Workspace workspace = get(id);
		workspace.rename(newName);
		return workspace;
	}

	@Transactional
	public void archive(UUID id) {
		get(id).archive();
	}

}
