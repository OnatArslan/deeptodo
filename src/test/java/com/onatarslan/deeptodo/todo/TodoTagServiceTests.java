package com.onatarslan.deeptodo.todo;

import static com.onatarslan.deeptodo.TestClockConfiguration.T0;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.onatarslan.deeptodo.DatabaseCleaner;
import com.onatarslan.deeptodo.IntegrationTest;
import com.onatarslan.deeptodo.MutableClock;
import com.onatarslan.deeptodo.common.ResourceNotFoundException;
import com.onatarslan.deeptodo.project.ProjectService;
import com.onatarslan.deeptodo.tag.Tag;
import com.onatarslan.deeptodo.tag.TagRepository;
import com.onatarslan.deeptodo.tag.TagService;
import com.onatarslan.deeptodo.workspace.WorkspaceArchivedException;
import com.onatarslan.deeptodo.workspace.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@IntegrationTest
class TodoTagServiceTests {

	@Autowired
	TodoTagService service;

	@Autowired
	TodoTagRepository todoTagRepository;

	@Autowired
	TodoService todoService;

	@Autowired
	TodoRepository todoRepository;

	@Autowired
	TagService tagService;

	@Autowired
	TagRepository tagRepository;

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

	UUID todoId;

	UUID tagId;

	@BeforeEach
	void setUp() {
		databaseCleaner.clean();
		clock.setInstant(T0);
		workspaceId = workspaceService.create("Thesis Team").getId();
		UUID projectId = projectService.create(workspaceId, "Literature", null).getId();
		todoId = todoService.create(workspaceId, projectId, "Write introduction", null, null, null).getId();
		tagId = tagService.create(workspaceId, "urgent", "#E11D48").getId();
	}

	@Test
	void attachLinksTagToTodoWithAddedAt() {
		clock.advance(Duration.ofHours(1));

		service.attach(workspaceId, todoId, tagId);

		TodoTag link = todoTagRepository.findAll().getFirst();
		assertThat(link.getId().version()).isEqualTo(7);
		assertThat(link.getWorkspaceId()).isEqualTo(workspaceId);
		assertThat(link.getAddedAt()).isEqualTo(T0.plus(Duration.ofHours(1)));
		assertThat(service.tagsOf(workspaceId, todoId)).extracting(Tag::getId).containsExactly(tagId);
	}

	@Test
	void attachIsIdempotent() {
		service.attach(workspaceId, todoId, tagId);
		service.attach(workspaceId, todoId, tagId);

		assertThat(todoTagRepository.count()).isEqualTo(1);
	}

	@Test
	void attachDoesNotTouchTheTodoVersion() {
		service.attach(workspaceId, todoId, tagId);

		assertThat(todoService.get(workspaceId, todoId).getVersion()).isZero();
	}

	@Test
	void tagsOfTodoAreOrderedByName() {
		UUID blockedId = tagService.create(workspaceId, "Blocked", null).getId();
		UUID reviewId = tagService.create(workspaceId, "review", null).getId();
		service.attach(workspaceId, todoId, reviewId);
		service.attach(workspaceId, todoId, tagId);
		service.attach(workspaceId, todoId, blockedId);

		assertThat(service.tagsOf(workspaceId, todoId)).extracting(Tag::getName)
			.containsExactly("Blocked", "review", "urgent");
	}

	@Test
	void detachRemovesOnlyTheLink() {
		service.attach(workspaceId, todoId, tagId);

		service.detach(workspaceId, todoId, tagId);

		assertThat(todoTagRepository.count()).isZero();
		assertThat(todoRepository.existsById(todoId)).isTrue();
		assertThat(tagRepository.existsById(tagId)).isTrue();
	}

	@Test
	void detachOfMissingLinkIsNotAnError() {
		service.detach(workspaceId, todoId, tagId);

		assertThat(todoTagRepository.count()).isZero();
	}

	@Test
	void todoAndTagMustBelongToTheWorkspace() {
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		UUID otherProjectId = projectService.create(otherWorkspaceId, "Marketing", null).getId();
		UUID otherTodoId = todoService.create(otherWorkspaceId, otherProjectId, "Launch", null, null, null).getId();
		UUID otherTagId = tagService.create(otherWorkspaceId, "urgent", null).getId();

		assertThatThrownBy(() -> service.attach(workspaceId, todoId, otherTagId))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.attach(workspaceId, otherTodoId, tagId))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.attach(workspaceId, todoId, UUID.randomUUID()))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.detach(workspaceId, todoId, otherTagId))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.detach(workspaceId, otherTodoId, tagId))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThatThrownBy(() -> service.tagsOf(workspaceId, otherTodoId))
			.isInstanceOf(ResourceNotFoundException.class);
		assertThat(todoTagRepository.count()).isZero();
	}

	@Test
	void archivedWorkspaceIsReadOnlyForLinks() {
		service.attach(workspaceId, todoId, tagId);
		workspaceService.archive(workspaceId);

		assertThatThrownBy(() -> service.attach(workspaceId, todoId, tagId))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThatThrownBy(() -> service.detach(workspaceId, todoId, tagId))
			.isInstanceOf(WorkspaceArchivedException.class);
		assertThat(service.tagsOf(workspaceId, todoId)).hasSize(1);
	}

	@Test
	void deletingTodoRemovesItsLinksButKeepsTags() {
		service.attach(workspaceId, todoId, tagId);

		todoService.delete(workspaceId, todoId);

		assertThat(todoRepository.existsById(todoId)).isFalse();
		assertThat(todoTagRepository.count()).isZero();
		assertThat(tagRepository.existsById(tagId)).isTrue();
	}

	@Test
	void concurrentAttachOfTheSameTagCreatesOneLinkAndBothSucceed() throws Exception {
		TransactionTemplate tx = new TransactionTemplate(transactionManager);
		CountDownLatch firstAttached = new CountDownLatch(1);
		CountDownLatch releaseFirst = new CountDownLatch(1);
		try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
			Future<?> first = executor.submit(() -> tx.executeWithoutResult(status -> {
				service.attach(workspaceId, todoId, tagId);
				firstAttached.countDown();
				await(releaseFirst);
			}));
			assertThat(firstAttached.await(5, TimeUnit.SECONDS)).isTrue();

			Future<?> second = executor.submit(() -> service.attach(workspaceId, todoId, tagId));
			Thread.sleep(300);
			assertThat(second.isDone()).isFalse();

			releaseFirst.countDown();
			first.get(5, TimeUnit.SECONDS);
			second.get(5, TimeUnit.SECONDS);
		}

		assertThat(todoTagRepository.count()).isEqualTo(1);
	}

	@Test
	void databaseEnforcesSameWorkspaceAndSingleLink() {
		UUID otherWorkspaceId = workspaceService.create("Startup").getId();
		UUID otherTagId = tagService.create(otherWorkspaceId, "urgent", null).getId();
		String insert = "INSERT INTO todo_tags (id, workspace_id, todo_id, tag_id, added_at) VALUES (?, ?, ?, ?, now())";

		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, todoId, otherTagId))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_todo_tags_tag_workspace");
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), otherWorkspaceId, todoId, otherTagId))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_todo_tags_todo_workspace");
		assertThat(jdbc.update(insert, UUID.randomUUID(), workspaceId, todoId, tagId)).isEqualTo(1);
		assertThatThrownBy(() -> jdbc.update(insert, UUID.randomUUID(), workspaceId, todoId, tagId))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("uq_todo_tags_todo_tag");
		assertThatThrownBy(() -> jdbc.update("DELETE FROM tags WHERE id = ?", tagId))
			.isInstanceOf(DataIntegrityViolationException.class)
			.hasMessageContaining("fk_todo_tags_tag_workspace");
	}

	static void await(CountDownLatch latch) {
		try {
			if (!latch.await(5, TimeUnit.SECONDS)) {
				throw new IllegalStateException("Latch was not released in time");
			}
		}
		catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(ex);
		}
	}

}
