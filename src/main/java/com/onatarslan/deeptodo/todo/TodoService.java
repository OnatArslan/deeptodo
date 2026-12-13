package com.onatarslan.deeptodo.todo;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.project.Project;
import com.onatarslan.deeptodo.project.ProjectService;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TodoService {

	private final TodoRepository todos;

	private final TodoTagRepository todoTags;

	private final ProjectService projectService;

	private final WorkspaceService workspaceService;

	private final Clock clock;

	public TodoService(TodoRepository todos, TodoTagRepository todoTags, ProjectService projectService,
			WorkspaceService workspaceService, Clock clock) {
		this.todos = todos;
		this.todoTags = todoTags;
		this.projectService = projectService;
		this.workspaceService = workspaceService;
		this.clock = clock;
	}

	@Transactional
	public Todo create(UUID workspaceId, UUID projectId, String title, String description, TodoPriority priority,
			Instant dueAt) {
		requireActiveWorkspace(workspaceId);
		Project project = projectService.get(workspaceId, projectId);
		return todos.save(new Todo(project, title, description, priority, dueAt));
	}

	public Todo get(UUID workspaceId, UUID id) {
		return todos.findByIdAndWorkspaceId(id, workspaceId)
			.orElseThrow(() -> new ResourceNotFoundException("Todo", id));
	}

	@Transactional
	public Todo changeStatus(UUID workspaceId, UUID id, long expectedVersion, TodoStatus newStatus) {
		requireActiveWorkspace(workspaceId);
		Todo todo = get(workspaceId, id);
		if (todo.getVersion() != expectedVersion) {
			throw new TodoVersionConflictException(id, expectedVersion, todo.getVersion());
		}
		todo.changeStatus(newStatus, Instant.now(clock));
		return todo;
	}

	@Transactional
	public void delete(UUID workspaceId, UUID id) {
		requireActiveWorkspace(workspaceId);
		Todo todo = get(workspaceId, id);
		todoTags.deleteLinksOfTodo(todo.getId());
		todos.delete(todo);
	}

	private void requireActiveWorkspace(UUID workspaceId) {
		workspaceService.get(workspaceId).ensureActive();
	}

}
