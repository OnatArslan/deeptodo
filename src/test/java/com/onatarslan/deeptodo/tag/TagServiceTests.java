package com.onatarslan.deeptodo.tag;

import static com.onatarslan.deeptodo.TestClockConfiguration.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import com.onatarslan.deeptodo.DatabaseCleaner;
import com.onatarslan.deeptodo.IntegrationTest;
import com.onatarslan.deeptodo.MutableClock;
import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.project.ProjectService;
import com.onatarslan.deeptodo.todo.TodoRepository;
import com.onatarslan.deeptodo.todo.TodoService;
import com.onatarslan.deeptodo.todo.TodoTagRepository;
import com.onatarslan.deeptodo.todo.TodoTagService;
import com.onatarslan.deeptodo.workspace.WorkspaceArchivedException;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@IntegrationTest
class TagServiceTests {

	@Autowired
	TagService service;

	@Autowired
	TagRepository tagRepository;

	@Autowired
	TodoTagService todoTagService;

	@Autowired
	TodoTagRepository todoTagRepository;

	@Autowired
	TodoService todoService;

	@Autowired
	TodoRepository todoRepository;

	@Autowired
	ProjectService projectService;

	@Autowired
	WorkspaceService workspaceService;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	DatabaseCleaner databaseCleaner;

	UUID workspaceId;

	@BeforeEach
	void setUp() {
		databaseCleaner.clean();
		clock.setInstant(T0);
		workspaceId = workspaceService.create("Thesis Team").getId();
	}

	@Test
	void createStoresNormalizedTag() {
		UUID id = service.create(workspaceId, "  urgent ", "#e11d48").getId();

		Tag stored = service.get(workspaceId, id);
		assertThat(stored.getId().version()).isEqualTo(7);
		assertThat(stored.getWorkspaceId()).isEqualTo(workspaceId);
		assertThat(stored.getName()).isEqualTo("urgent");
		assertThat(stored.getColor()).isEqualTo("#E11D48");
		assertThat(stored.getCreatedAt()).isEqualTo(T0);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0);
	}

	@Test
	void nameIsUniqueInWorkspaceIgnoringCase() {
		service.create(workspaceId, "urgent", null);

		assertThatThrownBy(() -> service.create(workspaceId, "URGENT", null))
			.isInstanceOf(DuplicateTagNameException.class);
		service.create(workspaceId, "ACİL", null);
		assertThatThrownBy(() -> service.create(workspaceId, "acil", null))
			.isInstanceOf(DuplicateTagNameException.class);
		assertThat(tagRepository.count()).isEqualTo(2);
	}

	@Test
	void sameNameIsAllowedInAnotherWorkspace() {
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		service.create(workspaceId, "urgent", null);

		service.create(otherWorkspaceId, "Urgent", null);

		assertThat(tagRepository.count()).isEqualTo(2);
	}

	@Test
	void renameChecksUniquenessExceptItself() {
		UUID urgentId = service.create(workspaceId, "urgent", null).getId();
		service.create(workspaceId, "blocked", null);
		clock.advance(Duration.ofHours(1));

		service.rename(workspaceId, urgentId, "URGENT");

		Tag renamed = service.get(workspaceId, urgentId);
		assertThat(renamed.getName()).isEqualTo("URGENT");
		assertThat(renamed.getUpdatedAt()).isEqualTo(T0.plus(Duration.ofHours(1)));
		assertThatThrownBy(() -> service.rename(workspaceId, urgentId, "Blocked"))
			.isInstanceOf(DuplicateTagNameException.class);
		assertThat(service.get(workspaceId, urgentId).getName()).isEqualTo("URGENT");
	}

	@Test
	void changeColorSetsAndClears() {
		UUID id = service.create(workspaceId, "urgent", null).getId();

		service.changeColor(workspaceId, id, "#00ff00");
		assertThat(service.get(workspaceId, id).getColor()).isEqualTo("#00FF00");

		service.changeColor(workspaceId, id, null);
		assertThat(service.get(workspaceId, id).getColor()).isNull();
	}

	@Test
	void listIsOrderedByNameIgnoringCase() {
		service.create(workspaceId, "blocked", null);
		service.create(workspaceId, "Urgent", null);
		service.create(workspaceId, "after-review", null);
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		service.create(otherWorkspaceId, "aaa", null);

		assertThat(service.list(workspaceId)).extracting(Tag::getName)
			.containsExactly("after-review", "blocked", "Urgent");
	}

	@Test
	void listOfUnknownWorkspaceIsNotFound() {
		assertThatThrownBy(() -> service.list(UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void tagOfAnotherWorkspaceIsNotFound() {
		UUID id = service.create(workspaceId, "urgent", null).getId();
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();

		assertThatThrownBy(() -> service.get(otherWorkspaceId, id)).isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.rename(otherWorkspaceId, id, "blocked"))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.changeColor(otherWorkspaceId, id, "#000000"))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.delete(otherWorkspaceId, id)).isInstanceOf(ResourceNotFoundException.class);
		assertThat(service.get(workspaceId, id).getName()).isEqualTo("urgent");
	}

	@Test
	void deleteRemovesLinksButKeepsTodos() {
		UUID projectId = projectService.create(workspaceId, "Literature", null).getId();
		UUID firstTodoId = todoService.create(workspaceId, projectId, "Write introduction", null, null, null).getId();
		UUID secondTodoId = todoService.create(workspaceId, projectId, "Find sources", null, null, null).getId();
		UUID urgentId = service.create(workspaceId, "urgent", null).getId();
		UUID blockedId = service.create(workspaceId, "blocked", null).getId();
		todoTagService.attach(workspaceId, firstTodoId, urgentId);
		todoTagService.attach(workspaceId, secondTodoId, urgentId);
		todoTagService.attach(workspaceId, firstTodoId, blockedId);

		service.delete(workspaceId, urgentId);

		assertThat(tagRepository.existsById(urgentId)).isFalse();
		assertThat(todoRepository.count()).isEqualTo(2);
		assertThat(todoTagRepository.count()).isEqualTo(1);
		assertThat(todoTagService.tagsOf(workspaceId, firstTodoId)).extracting(Tag::getName).containsExactly("blocked");
	}

	@Test
	void archivedWorkspaceIsReadOnlyForTags() {
		UUID id = service.create(workspaceId, "urgent", null).getId();
		workspaceService.archive(workspaceId);

		assertThatThrownBy(() -> service.create(workspaceId, "blocked", null))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.rename(workspaceId, id, "blocked"))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.changeColor(workspaceId, id, "#000000"))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.delete(workspaceId, id)).isInstanceOf(WorkspaceArchivedException.class);
		assertThat(service.list(workspaceId)).extracting(Tag::getName).containsExactly("urgent");
	}

	@Test
	void databaseEnforcesNameAndColorRules() {
		String insert = "INSERT INTO tags (id, workspace_id, name, color, created_at, updated_at) "
				+ "VALUES (?, ?, ?, ?, now(), now())";
		jdbc.update(insert, UUID.randomUUID(), workspaceId, "urgent", null);

		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, "URGENT", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("uq_tags_workspace_name");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, "   ", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tags_name_not_blank");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, "blocked", "#e11d48"))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_tags_color");
		assertThat(jdbc.update(insert, UUID.randomUUID(), workspaceId, "blocked", "#E11D48")).isEqualTo(1);
	}

}
