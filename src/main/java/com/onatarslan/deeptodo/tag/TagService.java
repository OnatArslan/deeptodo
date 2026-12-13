package com.onatarslan.deeptodo.tag;

import java.util.List;
import java.util.UUID;

import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.todo.TodoTagRepository;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TagService {

	private final TagRepository tags;

	private final TodoTagRepository todoTags;

	private final WorkspaceService workspaceService;

	public TagService(TagRepository tags, TodoTagRepository todoTags, WorkspaceService workspaceService) {
		this.tags = tags;
		this.todoTags = todoTags;
		this.workspaceService = workspaceService;
	}

	@Transactional
	public Tag create(UUID workspaceId, String name, String color) {
		requireActiveWorkspace(workspaceId);
		Tag tag = new Tag(workspaceId, name, color);
		if (tags.existsNameInWorkspace(workspaceId, tag.getName())) {
			throw new DuplicateTagNameException(tag.getName());
		}
		return tags.save(tag);
	}

	public Tag get(UUID workspaceId, UUID id) {
		return tags.findByIdAndWorkspaceId(id, workspaceId)
			.orElseThrow(() -> new ResourceNotFoundException("Tag", id));
	}

	public List<Tag> list(UUID workspaceId) {
		workspaceService.requireExists(workspaceId);
		return tags.findAllInWorkspaceOrderByName(workspaceId);
	}

	@Transactional
	public Tag rename(UUID workspaceId, UUID id, String newName) {
		requireActiveWorkspace(workspaceId);
		Tag tag = get(workspaceId, id);
		String name = Tag.normalizeName(newName);
		if (tags.existsNameInWorkspaceExcept(workspaceId, name, id)) {
			throw new DuplicateTagNameException(name);
		}
		tag.rename(name);
		return tag;
	}

	@Transactional
	public Tag changeColor(UUID workspaceId, UUID id, String newColor) {
		requireActiveWorkspace(workspaceId);
		Tag tag = get(workspaceId, id);
		tag.changeColor(newColor);
		return tag;
	}

	@Transactional
	public void delete(UUID workspaceId, UUID id) {
		requireActiveWorkspace(workspaceId);
		Tag tag = get(workspaceId, id);
		todoTags.deleteLinksOfTag(tag.getId());
		tags.delete(tag);
	}

	private void requireActiveWorkspace(UUID workspaceId) {
		workspaceService.get(workspaceId).ensureActive();
	}

}
