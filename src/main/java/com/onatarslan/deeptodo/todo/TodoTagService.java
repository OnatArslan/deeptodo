package com.onatarslan.deeptodo.todo;

import java.util.List;
import java.util.UUID;

import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.tag.Tag;
import com.onatarslan.deeptodo.tag.TagService;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TodoTagService {

	private final TodoRepository todos;

	private final TodoTagRepository todoTags;

	private final TagService tagService;

	private final WorkspaceService workspaceService;

	public TodoTagService(TodoRepository todos, TodoTagRepository todoTags, TagService tagService,
			WorkspaceService workspaceService) {
		this.todos = todos;
		this.todoTags = todoTags;
		this.tagService = tagService;
		this.workspaceService = workspaceService;
	}

	@Transactional
	public void attach(UUID workspaceId, UUID todoId, UUID tagId) {
		requireActiveWorkspace(workspaceId);
		Tag tag = tagService.get(workspaceId, tagId);
		Todo todo = todos.findForUpdateByIdAndWorkspaceId(todoId, workspaceId)
			.orElseThrow(() -> new ResourceNotFoundException("Todo", todoId));
		if (!todoTags.existsByTodo_IdAndTag_Id(todoId, tagId)) {
			todoTags.save(new TodoTag(todo, tag));
		}
	}

	@Transactional
	public void detach(UUID workspaceId, UUID todoId, UUID tagId) {
		requireActiveWorkspace(workspaceId);
		requireTodo(workspaceId, todoId);
		tagService.get(workspaceId, tagId);
		todoTags.deleteLink(todoId, tagId);
	}

	public List<Tag> tagsOf(UUID workspaceId, UUID todoId) {
		requireTodo(workspaceId, todoId);
		return todoTags.findTagsOfTodo(todoId);
	}

	private void requireTodo(UUID workspaceId, UUID todoId) {
		if (!todos.existsByIdAndWorkspaceId(todoId, workspaceId)) {
			throw new ResourceNotFoundException("Todo", todoId);
		}
	}

	private void requireActiveWorkspace(UUID workspaceId) {
		workspaceService.get(workspaceId).ensureActive();
	}

}
