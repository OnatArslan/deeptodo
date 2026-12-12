package com.onatarslan.deeptodo.todo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import com.onatarslan.deeptodo.project.Project;
import com.onatarslan.deeptodo.project.ProjectArchivedException;
import com.onatarslan.deeptodo.workspace.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class TodoTest {

	static final Instant NOW = Instant.parse("2026-01-01T09:00:00Z");

	static final Instant LATER = NOW.plus(Duration.ofHours(1));

	Project project = new Project(new Workspace("Thesis Team"), "Literature", null);

	Todo newTodo() {
		return new Todo(project, "Write introduction", null, null, null);
	}

	Todo todoIn(TodoStatus status) {
		Todo todo = newTodo();
		todo.changeStatus(status, NOW);
		return todo;
	}

	@ParameterizedTest(name = "{0} -> {1}: allowed = {2}")
	@CsvSource({
			"TODO,        IN_PROGRESS, true",
			"TODO,        DONE,        true",
			"TODO,        CANCELLED,   true",
			"IN_PROGRESS, TODO,        true",
			"IN_PROGRESS, DONE,        true",
			"IN_PROGRESS, CANCELLED,   true",
			"DONE,        TODO,        true",
			"DONE,        IN_PROGRESS, true",
			"DONE,        CANCELLED,   false",
			"CANCELLED,   TODO,        true",
			"CANCELLED,   IN_PROGRESS, false",
			"CANCELLED,   DONE,        false"
	})
	void transitionFollowsTheTable(TodoStatus from, TodoStatus to, boolean allowed) {
		Todo todo = todoIn(from);

		if (allowed) {
			todo.changeStatus(to, LATER);
			assertThat(todo.getStatus()).isEqualTo(to);
		}
		else {
			assertThatThrownBy(() -> todo.changeStatus(to, LATER)).isInstanceOf(InvalidStatusTransitionException.class);
			assertThat(todo.getStatus()).isEqualTo(from);
		}
	}

	@ParameterizedTest
	@EnumSource(TodoStatus.class)
	void movingToTheSameStatusChangesNothing(TodoStatus status) {
		Todo todo = todoIn(status);
		Instant completedAt = todo.getCompletedAt();

		todo.changeStatus(status, LATER);

		assertThat(todo.getStatus()).isEqualTo(status);
		assertThat(todo.getCompletedAt()).isEqualTo(completedAt);
	}

	@Test
	void enteringDoneSetsCompletedAtAndLeavingClearsIt() {
		Todo todo = todoIn(TodoStatus.IN_PROGRESS);
		assertThat(todo.getCompletedAt()).isNull();

		todo.changeStatus(TodoStatus.DONE, LATER);
		assertThat(todo.getCompletedAt()).isEqualTo(LATER);

		todo.changeStatus(TodoStatus.TODO, LATER.plus(Duration.ofHours(1)));
		assertThat(todo.getCompletedAt()).isNull();
	}

	@Test
	void doneToDoneKeepsTheOriginalCompletionTime() {
		Todo todo = todoIn(TodoStatus.DONE);

		todo.changeStatus(TodoStatus.DONE, LATER);

		assertThat(todo.getCompletedAt()).isEqualTo(NOW);
	}

	@Test
	void newTodoStartsInTodoWithMediumPriorityAndTrimmedTitle() {
		Todo todo = new Todo(project, "  Write introduction  ", "  Two pages  ", null, null);

		assertThat(todo.getTitle()).isEqualTo("Write introduction");
		assertThat(todo.getDescription()).isEqualTo("Two pages");
		assertThat(todo.getStatus()).isEqualTo(TodoStatus.TODO);
		assertThat(todo.getPriority()).isEqualTo(TodoPriority.MEDIUM);
		assertThat(todo.getCompletedAt()).isNull();
		assertThat(todo.getVersion()).isZero();
	}

	@Test
	void givenPriorityIsKept() {
		assertThat(new Todo(project, "Write introduction", null, TodoPriority.HIGH, null).getPriority())
			.isEqualTo(TodoPriority.HIGH);
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   "})
	void blankTitleIsRejected(String title) {
		assertThatThrownBy(() -> new Todo(project, title, null, null, null)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void titleAndDescriptionLengthsAreLimited() {
		assertThat(new Todo(project, "a".repeat(200), "b".repeat(2000), null, null).getTitle()).hasSize(200);
		assertThatThrownBy(() -> new Todo(project, "a".repeat(201), null, null, null))
			.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new Todo(project, "Write introduction", "b".repeat(2001), null, null))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void blankDescriptionBecomesNull() {
		assertThat(new Todo(project, "Write introduction", "   ", null, null).getDescription()).isNull();
	}

	@Test
	void archivedProjectCannotTakeNewTodos() {
		project.archive();

		assertThatThrownBy(this::newTodo).isInstanceOf(ProjectArchivedException.class);
	}

}
