package com.onatarslan.deeptodo.todo;

import static com.onatarslan.deeptodo.TestClockConfiguration.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import com.onatarslan.deeptodo.DatabaseCleaner;
import com.onatarslan.deeptodo.IntegrationTest;
import com.onatarslan.deeptodo.MutableClock;
import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.project.ProjectArchivedException;
import com.onatarslan.deeptodo.project.ProjectService;
import com.onatarslan.deeptodo.workspace.WorkspaceArchivedException;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class TodoServiceTests {

	static final Duration HOUR = Duration.ofHours(1);

	@Autowired
	TodoService service;

	@Autowired
	TodoRepository todoRepository;

	@Autowired
	ProjectService projectService;

	@Autowired
	WorkspaceService workspaceService;

	@Autowired
	PlatformTransactionManager transactionManager;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	MutableClock clock;

	@Autowired
	DatabaseCleaner databaseCleaner;

	UUID workspaceId;

	UUID projectId;

	@BeforeEach
	void setUp() {
		databaseCleaner.clean();
		clock.setInstant(T0);
		workspaceId = workspaceService.create("Thesis Team").getId();
		projectId = projectService.create(workspaceId, "Literature", null).getId();
	}

	UUID createTodo() {
		return service.create(workspaceId, projectId, "Write introduction", null, null, null).getId();
	}

	@Test
	void createStoresTodoInProjectWithDefaults() {
		Instant pastDueAt = T0.minus(Duration.ofDays(3));

		UUID id = service.create(workspaceId, projectId, "  Write introduction  ", null, null, pastDueAt).getId();

		Todo stored = service.get(workspaceId, id);
		assertThat(stored.getId().version()).isEqualTo(7);
		assertThat(stored.getWorkspaceId()).isEqualTo(workspaceId);
		assertThat(stored.getProjectId()).isEqualTo(projectId);
		assertThat(stored.getTitle()).isEqualTo("Write introduction");
		assertThat(stored.getStatus()).isEqualTo(TodoStatus.TODO);
		assertThat(stored.getPriority()).isEqualTo(TodoPriority.MEDIUM);
		assertThat(stored.getDueAt()).isEqualTo(pastDueAt);
		assertThat(stored.getCompletedAt()).isNull();
		assertThat(stored.getVersion()).isZero();
		assertThat(stored.getCreatedAt()).isEqualTo(T0);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0);
	}

	@Test
	void createKeepsGivenPriority() {
		UUID id = service.create(workspaceId, projectId, "Write introduction", null, TodoPriority.HIGH, null).getId();

		assertThat(service.get(workspaceId, id).getPriority()).isEqualTo(TodoPriority.HIGH);
	}

	@Test
	void createRequiresProjectOfTheSameWorkspace() {
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		UUID otherProjectId = projectService.create(otherWorkspaceId, "Marketing", null).getId();

		assertThatThrownBy(() -> service.create(workspaceId, otherProjectId, "Write introduction", null, null, null))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.create(workspaceId, UUID.randomUUID(), "Write introduction", null, null, null))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThat(todoRepository.count()).isZero();
	}

	@Test
	void createRejectsArchivedProject() {
		projectService.archive(workspaceId, projectId);

		assertThatThrownBy(this::createTodo).isInstanceOf(ProjectArchivedException.class);
		assertThat(todoRepository.count()).isZero();
	}

	@Test
	void unknownWorkspaceIsNotFound() {
		assertThatThrownBy(() -> service.create(UUID.randomUUID(), projectId, "Write introduction", null, null, null))
			.isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void changeStatusToDoneSetsCompletedAtAndIncrementsVersion() {
		UUID id = createTodo();
		clock.advance(HOUR);

		Todo returned = service.changeStatus(workspaceId, id, 0, TodoStatus.DONE);

		assertThat(returned.getVersion()).isEqualTo(1);
		Todo stored = service.get(workspaceId, id);
		assertThat(stored.getStatus()).isEqualTo(TodoStatus.DONE);
		assertThat(stored.getCompletedAt()).isEqualTo(T0.plus(HOUR));
		assertThat(stored.getVersion()).isEqualTo(1);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0.plus(HOUR));
	}

	@Test
	void staleVersionIsRejected() {
		UUID id = createTodo();
		service.changeStatus(workspaceId, id, 0, TodoStatus.IN_PROGRESS);

		assertThatThrownBy(() -> service.changeStatus(workspaceId, id, 0, TodoStatus.DONE))
			.isInstanceOf(TodoVersionConflictException.class);
		Todo stored = service.get(workspaceId, id);
		assertThat(stored.getStatus()).isEqualTo(TodoStatus.IN_PROGRESS);
		assertThat(stored.getVersion()).isEqualTo(1);
	}

	@Test
	void sameStatusDoesNotTouchTheRow() {
		UUID id = createTodo();
		service.changeStatus(workspaceId, id, 0, TodoStatus.DONE);
		clock.advance(HOUR);

		service.changeStatus(workspaceId, id, 1, TodoStatus.DONE);

		Todo stored = service.get(workspaceId, id);
		assertThat(stored.getVersion()).isEqualTo(1);
		assertThat(stored.getCompletedAt()).isEqualTo(T0);
		assertThat(stored.getUpdatedAt()).isEqualTo(T0);
	}

	@Test
	void invalidTransitionLeavesTheRowUnchanged() {
		UUID id = createTodo();
		service.changeStatus(workspaceId, id, 0, TodoStatus.CANCELLED);

		assertThatThrownBy(() -> service.changeStatus(workspaceId, id, 1, TodoStatus.DONE))
			.isInstanceOf(InvalidStatusTransitionException.class);
		Todo stored = service.get(workspaceId, id);
		assertThat(stored.getStatus()).isEqualTo(TodoStatus.CANCELLED);
		assertThat(stored.getVersion()).isEqualTo(1);
	}

	@Test
	void concurrentUpdateIsCaughtByVersionColumn() {
		UUID id = createTodo();
		TransactionTemplate outer = new TransactionTemplate(transactionManager);
		TransactionTemplate inner = new TransactionTemplate(transactionManager);
		inner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

		assertThatThrownBy(() -> outer.executeWithoutResult(tx -> {
			Todo todo = todoRepository.findById(id).orElseThrow();
			inner.executeWithoutResult(innerTx -> service.changeStatus(workspaceId, id, 0, TodoStatus.IN_PROGRESS));
			todo.changeStatus(TodoStatus.DONE, Instant.now(clock));
		})).isInstanceOf(ObjectOptimisticLockingFailureException.class);

		Todo stored = service.get(workspaceId, id);
		assertThat(stored.getStatus()).isEqualTo(TodoStatus.IN_PROGRESS);
		assertThat(stored.getVersion()).isEqualTo(1);
	}

	@Test
	void todoOfAnotherWorkspaceIsNotFound() {
		UUID id = createTodo();
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();

		assertThatThrownBy(() -> service.get(otherWorkspaceId, id)).isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.changeStatus(otherWorkspaceId, id, 0, TodoStatus.DONE))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.delete(otherWorkspaceId, id)).isInstanceOf(ResourceNotFoundException.class);
		Todo stored = service.get(workspaceId, id);
		assertThat(stored.getStatus()).isEqualTo(TodoStatus.TODO);
		assertThat(stored.getVersion()).isZero();
	}

	@Test
	void deleteRemovesTheRow() {
		UUID id = createTodo();

		service.delete(workspaceId, id);

		assertThat(todoRepository.existsById(id)).isFalse();
		assertThatThrownBy(() -> service.get(workspaceId, id)).isInstanceOf(ResourceNotFoundException.class);
	}

	@Test
	void todoOfArchivedProjectCanStillChangeStatusAndBeDeleted() {
		UUID id = createTodo();
		projectService.archive(workspaceId, projectId);

		service.changeStatus(workspaceId, id, 0, TodoStatus.DONE);
		assertThat(service.get(workspaceId, id).getStatus()).isEqualTo(TodoStatus.DONE);

		service.delete(workspaceId, id);
		assertThat(todoRepository.existsById(id)).isFalse();
	}

	@Test
	void archivedWorkspaceIsReadOnlyForTodos() {
		UUID id = createTodo();
		workspaceService.archive(workspaceId);

		assertThatThrownBy(this::createTodo).isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.changeStatus(workspaceId, id, 0, TodoStatus.DONE))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.delete(workspaceId, id)).isInstanceOf(WorkspaceArchivedException.class);
		assertThat(service.get(workspaceId, id).getStatus()).isEqualTo(TodoStatus.TODO);
	}

	@Test
	void databaseEnforcesSameWorkspaceAndStatusChecks() {
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		String insert = "INSERT INTO todos (id, workspace_id, project_id, title, status, priority, completed_at, version, "
				+ "created_at, updated_at) VALUES (?, ?, ?, 'Write introduction', ?, ?, ?, 0, now(), now())";
		Timestamp completedAt = Timestamp.from(T0);

		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), otherWorkspaceId, projectId, "TODO", "MEDIUM", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_todos_project_workspace");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, projectId, "DONE", "MEDIUM", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_todos_completed_at_matches_status");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, projectId, "TODO", "MEDIUM", completedAt))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_todos_completed_at_matches_status");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, projectId, "TODO", "CRITICAL", null))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("ck_todos_priority");
		assertThat(jdbc.update(insert, UUID.randomUUID(), workspaceId, projectId, "DONE", "MEDIUM", completedAt)).isEqualTo(1);
	}

}
